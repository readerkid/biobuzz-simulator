// Clip-space depth scale shared by the CAD shader and 3D scene occluders.
const CAD_DEPTH_SCALE = 0.4;
const MAX_FILE_BYTES = 80 * 1024 * 1024;
const MAX_TRIANGLES = 1_000_000;
// Rotation axes for imported parts in the simulator's Z-up frame
// (+X forward, +Y left, +Z up), matched to the Main Robot joint metadata.
// Wheels, intake rollers and the hood turn about the lateral axis; the
// turret turns about vertical; the flywheel and feed blocker turn the
// opposite way about the lateral axis.
const AXES = {
  wheel: [1, 0, 0],
  frontLeft: [0, 1, 0],
  frontRight: [0, 1, 0],
  backLeft: [0, 1, 0],
  backRight: [0, 1, 0],
  intake: [0, 1, 0],
  shooter: [0, -1, 0],
  turret: [0, 0, 1],
  hood: [0, -1, 0],
  feeder: [0, -1, 0],
};
const ROLE_COLORS = {
  chassis: [0.43, 0.58, 0.75],
  wheel: [0.32, 0.37, 0.45],
  frontLeft: [0.32, 0.37, 0.45], frontRight: [0.32, 0.37, 0.45],
  backLeft: [0.32, 0.37, 0.45], backRight: [0.32, 0.37, 0.45],
  intake: [0.25, 0.74, 0.80],
  shooter: [0.56, 0.68, 0.84],
  turret: [0.58, 0.61, 0.94],
  hood: [0.95, 0.66, 0.37],
  feeder: [0.92, 0.55, 0.38],
  vision: [0.37, 0.80, 0.62],
};
const PALETTE = [
  [0.50, 0.66, 0.84], [0.40, 0.55, 0.72], [0.53, 0.72, 0.76],
  [0.62, 0.65, 0.85], [0.75, 0.75, 0.80],
];
const IDENTITY = [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1];
const BASIS = [[1, 0, 0], [0, 1, 0], [0, 0, 1]];
const decoder = new TextDecoder();

function part(name, vertices, color) {
  return { name, vertices, color };
}

function glbMotionVector(value) {
  // Convention for optional motion metadata in the bundled asset: GLB world axes.
  return Array.isArray(value) && value.length === 3 && value.every(Number.isFinite)
    ? [value[0], -value[2], value[1]] : undefined;
}

function parseStl(buffer, name) {
  const view = new DataView(buffer);
  const count = buffer.byteLength >= 84 ? view.getUint32(80, true) : 0;
  const binaryLength = 84 + count * 50;
  const asciiHeader = /^\s*solid(?:\s|$)/i.test(decoder.decode(buffer.slice(0, 200)));
  if (count && (binaryLength === buffer.byteLength ||
      (binaryLength < buffer.byteLength && !asciiHeader))) {
    if (count > MAX_TRIANGLES) throw new Error('The model has more than one million triangles.');
    const vertices = new Float32Array(count * 9);
    for (let face = 0; face < count; face++) {
      for (let coordinate = 0; coordinate < 9; coordinate++) {
        vertices[face * 9 + coordinate] = view.getFloat32(96 + face * 50 + coordinate * 4, true);
      }
    }
    return [part(name, vertices)];
  }

  const parts = [];
  const input = decoder.decode(buffer);
  if (!asciiHeader) throw new Error('The STL file is truncated or has an invalid header.');
  let current;
  let vertexCount = 0;
  for (const line of input.split(/\r?\n/)) {
    const match = line.match(/^\s*(solid|endsolid|vertex)\b(.*)/i);
    if (!match) continue;
    switch (match[1].toLowerCase()) {
      case 'solid':
        current = part(match[2].trim() || name, []);
        parts.push(current);
        break;
      case 'endsolid':
        current = undefined;
        break;
      case 'vertex': {
        if (!current) throw new Error('An STL vertex is outside a solid.');
        const coordinates = readCoordinates(match[2].trim().split(/\s+/));
        current.vertices.push(...coordinates);
        vertexCount++;
        if (vertexCount > MAX_TRIANGLES * 3) throw new Error('The model has more than one million triangles.');
        break;
      }
    }
  }
  if (parts.some(({ vertices }) => vertices.length % 9 !== 0)) {
    throw new Error('An STL solid contains an incomplete triangle.');
  }
  return parts;
}

function readCoordinates(fields) {
  const coordinates = fields.slice(0, 3).map(Number);
  if (coordinates.length !== 3 || fields[0] === '' || !coordinates.every(Number.isFinite)) {
    throw new Error('The model contains an invalid vertex.');
  }
  return coordinates;
}

function parseObj(buffer, name) {
  const points = [];
  const parts = [];
  let current = part(name, []);
  let objectName;
  let triangles = 0;
  parts.push(current);

  const input = decoder.decode(buffer).replace(/\\\r?\n/g, ' ');
  for (const rawLine of input.split(/\r?\n/)) {
    const line = rawLine.split('#', 1)[0].trim();
    if (!line) continue;
    const separator = line.search(/\s/);
    const command = separator < 0 ? line : line.slice(0, separator);
    const value = separator < 0 ? '' : line.slice(separator).trim();
    switch (command) {
      case 'v':
        points.push(readCoordinates(value.split(/\s+/)));
        break;
      case 'o':
      case 'g': {
        if (command === 'o') objectName = value;
        const partName = command === 'g' && objectName && value && objectName !== value
          ? objectName + ' / ' + value
          : value || objectName || name;
        if (current.vertices.length) {
          current = part(partName, []);
          parts.push(current);
        } else {
          current.name = partName;
        }
        break;
      }
      case 'f': {
        const face = value.split(/\s+/).map((token) => {
          const field = token.split('/', 1)[0];
          const index = Number(field);
          const vertex = points[index > 0 ? index - 1 : points.length + index];
          if (!Number.isInteger(index) || !index || !vertex) {
            throw new Error('An OBJ face references a missing vertex.');
          }
          return vertex;
        });
        if (face.length < 3) throw new Error('An OBJ face needs at least three vertices.');
        triangles += face.length - 2;
        if (triangles > MAX_TRIANGLES) throw new Error('The model has more than one million triangles.');
        for (let i = 1; i < face.length - 1; i++) {
          current.vertices.push(...face[0], ...face[i], ...face[i + 1]);
        }
        break;
      }
    }
  }
  return parts;
}

function multiply(a, b) {
  return a.map((_, index) => {
    const row = index % 4;
    const column = index - row;
    return a[row] * b[column] + a[row + 4] * b[column + 1] +
      a[row + 8] * b[column + 2] + a[row + 12] * b[column + 3];
  });
}

function nodeMatrix(node) {
  if (node.matrix) return node.matrix;
  const [x, y, z, w] = node.rotation || [0, 0, 0, 1];
  const [sx, sy, sz] = node.scale || [1, 1, 1];
  const [tx, ty, tz] = node.translation || [0, 0, 0];
  return [
    sx * (1 - 2 * (y * y + z * z)), sx * 2 * (x * y + z * w), sx * 2 * (x * z - y * w), 0,
    sy * 2 * (x * y - z * w), sy * (1 - 2 * (x * x + z * z)), sy * 2 * (y * z + x * w), 0,
    sz * 2 * (x * z + y * w), sz * 2 * (y * z - x * w), sz * (1 - 2 * (x * x + y * y)), 0,
    tx, ty, tz, 1,
  ];
}

function readGlbAccessor(document, chunk, index, type, allowedTypes) {
  const accessor = document.accessors?.[index];
  if (!accessor || accessor.type !== type || !allowedTypes.includes(accessor.componentType) ||
      !Number.isInteger(accessor.count) || accessor.count < 1 || accessor.count > MAX_TRIANGLES * 3) {
    throw new Error('A GLB accessor uses an unsupported or invalid geometry format.');
  }
  const componentCount = type === 'VEC3' ? 3 : 1;
  const types = {
    5121: [1, 'getUint8'], 5123: [2, 'getUint16'],
    5125: [4, 'getUint32'], 5126: [4, 'getFloat32'],
  };
  const result = type === 'VEC3'
    ? new Float32Array(accessor.count * componentCount)
    : new Uint32Array(accessor.count);
  function reader(viewId, componentType, width, count, offset = 0, packed = false) {
    const [size, get] = types[componentType] || [];
    const view = document.bufferViews?.[viewId];
    if (!view || view.buffer !== 0 || !size) {
      throw new Error('The GLB requires a missing buffer or an unsupported buffer format.');
    }
    const start = (view.byteOffset || 0) + offset;
    const stride = packed ? size * width : view.byteStride || size * width;
    const last = (count - 1) * stride + size * width;
    if (offset < 0 || start < 0 || stride < size * width ||
        last + offset > view.byteLength || last + start > chunk.byteLength) {
      throw new Error('A GLB accessor references bytes outside its buffer.');
    }
    return (element, component = 0) => chunk[get](start + element * stride + component * size, true);
  }

  if (accessor.bufferView !== undefined) {
    const read = reader(accessor.bufferView, accessor.componentType, componentCount,
      accessor.count, accessor.byteOffset);
    for (let item = 0; item < accessor.count; item++) {
      for (let component = 0; component < componentCount; component++) {
        result[item * componentCount + component] = read(item, component);
      }
    }
  }

  const sparse = accessor.sparse;
  if (sparse) {
    if (!Number.isInteger(sparse.count) || sparse.count < 1 || sparse.count > accessor.count ||
        ![5121, 5123, 5125].includes(sparse.indices?.componentType)) {
      throw new Error('A GLB sparse accessor is invalid.');
    }
    const readIndex = reader(sparse.indices.bufferView, sparse.indices.componentType, 1,
      sparse.count, sparse.indices.byteOffset, true);
    const readValue = reader(sparse.values.bufferView, accessor.componentType, componentCount,
      sparse.count, sparse.values.byteOffset, true);
    for (let item = 0; item < sparse.count; item++) {
      const index = readIndex(item);
      if (index >= accessor.count) throw new Error('A GLB sparse index is out of range.');
      for (let component = 0; component < componentCount; component++) {
        result[index * componentCount + component] = readValue(item, component);
      }
    }
  }
  return result;
}

function parseGlb(buffer) {
  const view = new DataView(buffer);
  if (buffer.byteLength < 12 || view.getUint32(0, true) !== 0x46546c67 ||
      view.getUint32(4, true) !== 2 || view.getUint32(8, true) !== buffer.byteLength) {
    throw new Error('The file needs a valid GLB 2.0 header.');
  }

  let document;
  let data;
  for (let offset = 12; offset < view.byteLength;) {
    if (offset + 8 > view.byteLength) throw new Error('The GLB contains a truncated chunk header.');
    const length = view.getUint32(offset, true);
    const type = view.getUint32(offset + 4, true);
    offset += 8;
    if (offset + length > view.byteLength) throw new Error('The GLB contains a truncated chunk.');
    if (type === 0x4e4f534a) {
      document = JSON.parse(decoder.decode(new Uint8Array(buffer, offset, length)));
    } else if (type === 0x004e4942) {
      data = new DataView(buffer, offset, length);
    }
    offset += length;
  }
  if (!document || !data || document.buffers?.[0]?.uri) {
    throw new Error('Export a GLB with its geometry embedded in the file.');
  }
  if (document.extensionsRequired?.some((entry) =>
    ['KHR_draco_mesh_compression', 'EXT_meshopt_compression', 'KHR_mesh_quantization'].includes(entry))) {
    throw new Error('Export the GLB with uncompressed, full-precision geometry.');
  }

  const parts = [];
  const nodes = document.nodes || [];
  const childIds = new Set(nodes.flatMap((node) => node.children || []));
  const roots = document.scenes?.[document.scene ?? 0]?.nodes ||
    nodes.flatMap((_, index) => childIds.has(index) ? [] : [index]);
  let triangles = 0;
  const visited = new Set();

  function visit(id, parent, depth) {
    if (visited.has(id) || depth > 128) throw new Error('The GLB node hierarchy is invalid.');
    visited.add(id);
    const node = nodes[id];
    if (!node) throw new Error('A GLB node references missing geometry.');
    const matrix = multiply(parent, nodeMatrix(node));
    if (node.mesh !== undefined) {
      const mesh = document.meshes?.[node.mesh];
      if (!mesh) throw new Error('A GLB node references a missing mesh.');
      for (const primitive of mesh.primitives) {
        const mode = primitive.mode ?? 4;
        if (![4, 5, 6].includes(mode)) continue;
        const positions = readGlbAccessor(document, data, primitive.attributes?.POSITION, 'VEC3', [5126]);
        const indices = primitive.indices === undefined ? null :
          readGlbAccessor(document, data, primitive.indices, 'SCALAR', [5121, 5123, 5125]);
        const count = indices?.length ?? positions.length / 3;
        const faces = mode === 4 ? count / 3 : count - 2;
        if (faces < 1 || !Number.isInteger(faces)) throw new Error('A GLB mesh has an incomplete triangle.');
        triangles += faces;
        if (triangles > MAX_TRIANGLES) throw new Error('The model has more than one million triangles.');

        const output = new Float32Array(faces * 9);
        function copyPoint(source, target) {
          const offset = (indices ? indices[source] : source) * 3;
          if (offset >= positions.length) throw new Error('A GLB triangle references a missing vertex.');
          const x = positions[offset];
          const y = positions[offset + 1];
          const z = positions[offset + 2];
          // Rotate the glTF Y-up basis into the simulator’s Z-up basis.
          output[target] = matrix[0] * x + matrix[4] * y + matrix[8] * z + matrix[12];
          output[target + 1] = -(matrix[2] * x + matrix[6] * y + matrix[10] * z + matrix[14]);
          output[target + 2] = matrix[1] * x + matrix[5] * y + matrix[9] * z + matrix[13];
        }
        for (let index = 0; index < faces; index++) {
          if (mode === 4) {
            copyPoint(index * 3, index * 9);
            copyPoint(index * 3 + 1, index * 9 + 3);
            copyPoint(index * 3 + 2, index * 9 + 6);
          } else {
            const strip = mode === 5;
            copyPoint(strip ? index + (index % 2) : 0, index * 9);
            copyPoint(strip ? index + (1 - index % 2) : index + 1, index * 9 + 3);
            copyPoint(index + 2, index * 9 + 6);
          }
        }
        const color = document.materials?.[primitive.material]?.pbrMetallicRoughness?.baseColorFactor?.slice(0, 3);
        const baseName = node.name || mesh.name || 'Mesh ' + (node.mesh + 1);
        const meshPart = part(baseName, output, color);
        meshPart.group = id;
        meshPart.motionPivot = glbMotionVector(node.extras?.simPivot);
        meshPart.motionAxis = glbMotionVector(node.extras?.simAxis);
        if (typeof node.extras?.simParent === 'string') meshPart.motionParent = node.extras.simParent;
        parts.push(meshPart);
      }
    }
    for (const child of node.children || []) visit(child, matrix, depth + 1);
  }

  for (const id of roots) visit(id, IDENTITY, 0);
  return parts;
}

function bounds() {
  return { min: [Infinity, Infinity, Infinity], max: [-Infinity, -Infinity, -Infinity] };
}

function includePoint(box, vertices, index) {
  for (let axis = 0; axis < 3; axis++) {
    const value = vertices[index + axis];
    if (!Number.isFinite(value)) throw new Error('The model contains an invalid vertex.');
    box.min[axis] = Math.min(box.min[axis], value);
    box.max[axis] = Math.max(box.max[axis], value);
  }
}

function center(box) {
  return box.min.map((value, axis) => value / 2 + box.max[axis] / 2);
}

let occtLoader;

function loadOcct() {
  if (!occtLoader) {
    occtLoader = new Promise((resolve, reject) => {
      const script = document.createElement('script');
      script.src = '/vendor/occt/occt-import-js.js';
      script.onload = () => {
        if (typeof window.occtimportjs !== 'function') {
          reject(new Error('The STEP/IGES converter is unavailable.'));
          return;
        }
        Promise.resolve(window.occtimportjs()).then(resolve, reject);
      };
      script.onerror = () => reject(new Error('The STEP/IGES converter could not load.'));
      document.head.append(script);
    }).catch((error) => {
      occtLoader = undefined;
      throw error;
    });
  }
  return occtLoader;
}

async function parseExchange(buffer, extension) {
  const occt = await loadOcct();
  let result;
  try {
    const bytes = new Uint8Array(buffer);
    if (extension === 'brep') result = occt.ReadBrepFile(bytes, null);
    else if (extension === 'iges' || extension === 'igs') result = occt.ReadIgesFile(bytes, null);
    else result = occt.ReadStepFile(bytes, null);
  } catch (error) {
    throw new Error('The CAD file could not be read. Export it again as STEP, IGES, or STL.');
  }
  if (!result || result.success === false || !Array.isArray(result.meshes)) {
    throw new Error('The CAD file could not be read. Export it again as STEP, IGES, or STL.');
  }
  const parts = [];
  let triangles = 0;
  for (const [index, mesh] of result.meshes.entries()) {
    const positions = mesh?.attributes?.position?.array;
    const indices = mesh?.index?.array;
    if (!positions || !indices || positions.length % 3 || indices.length % 3) continue;
    const count = indices.length / 3;
    if (!count) continue;
    triangles += count;
    if (triangles > MAX_TRIANGLES) throw new Error('The model has more than one million triangles.');
    const vertices = new Float32Array(count * 9);
    for (let triangle = 0; triangle < count; triangle++) {
      for (let corner = 0; corner < 3; corner++) {
        const vertex = indices[triangle * 3 + corner];
        if (!Number.isInteger(vertex) || vertex < 0 || vertex * 3 + 2 >= positions.length) {
          throw new Error('The CAD file contains an invalid triangle.');
        }
        for (let axis = 0; axis < 3; axis++) {
          const value = positions[vertex * 3 + axis];
          if (!Number.isFinite(value)) throw new Error('The CAD file contains an invalid vertex.');
          vertices[triangle * 9 + corner * 3 + axis] = value;
        }
      }
    }
    const color = Array.isArray(mesh.color) && mesh.color.length >= 3 &&
      mesh.color.slice(0, 3).every(Number.isFinite)
      ? mesh.color.slice(0, 3).map((value) => Math.max(0, Math.min(1, value))) : undefined;
    const partName = typeof mesh.name === 'string' && mesh.name.trim()
      ? mesh.name.trim() : 'Part ' + (index + 1);
    parts.push(part(partName, vertices, color));
  }
  return parts;
}

export async function loadCad(file) {
  if (file.size > MAX_FILE_BYTES) throw new Error('Choose a CAD export smaller than 80 MB.');
  const extension = file.name.split('.').pop().toLowerCase();
  const name = file.name.replace(/\.[^.]*$/, '');
  const buffer = await file.arrayBuffer();
  let parts;
  switch (extension) {
    case 'stl':
      parts = parseStl(buffer, name);
      break;
    case 'obj':
      parts = parseObj(buffer, name);
      break;
    case 'glb':
      parts = parseGlb(buffer);
      break;
    case 'step':
    case 'stp':
    case 'iges':
    case 'igs':
    case 'brep':
      parts = await parseExchange(buffer, extension);
      break;
    default:
      throw new Error('Choose a GLB, STL, OBJ, STEP, IGES, or BREP file.');
  }
  parts = parts.filter(({ vertices }) => vertices.length);
  if (!parts.length) throw new Error('The file has no triangle meshes.');

  const box = bounds();
  const groupBounds = new Map();
  for (const [index, entry] of parts.entries()) {
    entry.id = String(entry.group ?? index);
    const local = groupBounds.get(entry.id) || bounds();
    for (let i = 0; i < entry.vertices.length; i += 3) {
      includePoint(box, entry.vertices, i);
      includePoint(local, entry.vertices, i);
    }
    groupBounds.set(entry.id, local);
  }
  const origin = center(box);
  const span = Math.max(...box.max.map((value, axis) => value - box.min[axis]));
  if (!span || !Number.isFinite(span)) throw new Error('The model needs a finite, nonzero size.');
  const meshes = [];
  const groups = new Map();
  const namedMeshes = new Map();
  for (const [index, entry] of parts.entries()) {
    const group = groups.get(entry.id) || { id: entry.id, name: entry.name, triangleCount: 0 };
    group.triangleCount += entry.vertices.length / 9;
    groups.set(entry.id, group);
    const local = groupBounds.get(entry.id);
    const pivot = (entry.motionPivot ?? center(local)).map((value, axis) => (value - origin[axis]) / span);
    const size = local.max.map((value, axis) => (value - local.min[axis]) / span);
    const vertices = Float32Array.from(entry.vertices, (value, i) => (value - origin[i % 3]) / span);
    const color = entry.color?.every(Number.isFinite) ? entry.color : PALETTE[index % PALETTE.length];
    const axisLength = entry.motionAxis ? Math.hypot(...entry.motionAxis) : 0;
    const axis = axisLength > 0 ? entry.motionAxis.map((value) => value / axisLength) : undefined;
    const mesh = { id: entry.id, pivot, size, vertices, color, axis, parent: entry.motionParent };
    meshes.push(mesh);
    if (!namedMeshes.has(entry.name)) namedMeshes.set(entry.name, mesh);
  }
  const assembledParts = [...groups.values()];
  const extents = box.max.map((value, axis) => (value - box.min[axis]) / span);
  return {
    name: file.name, parts: assembledParts, meshes, namedMeshes,
    extents,
    dimensions: extents.map((extent) => extent * span),
    radius: Math.hypot(...extents) / 2,
    triangleCount: assembledParts.reduce((sum, entry) => sum + entry.triangleCount, 0),
  };
}

const rendering = new WeakMap();

function camera(yaw, elevation) {
  const sine = Math.sin(yaw);
  const cosine = Math.cos(yaw);
  return {
    right: [cosine, sine, 0],
    up: [-sine * Math.sin(elevation), cosine * Math.sin(elevation), Math.cos(elevation)],
    toward: [sine * Math.cos(elevation), -cosine * Math.cos(elevation), Math.sin(elevation)],
  };
}

function transformVector(basis, vector) {
  const [x, y, z] = vector;
  return basis[0].map((value, i) => value * x + basis[1][i] * y + basis[2][i] * z);
}

function jointTransform(mesh, mapping, positions) {
  const role = mapping[mesh.id];
  let axis = Object.hasOwn(AXES, role) ? AXES[role] : [0, 0, 1];
  if (mesh.axis && Object.hasOwn(AXES, role)) {
    axis = mesh.axis;
  } else if (role === 'wheel') {
    const narrowest = mesh.size.indexOf(Math.min(...mesh.size));
    axis = [0, 0, 0];
    axis[narrowest] = 1;
  }
  const angle = Object.hasOwn(AXES, role) && Number.isFinite(positions[role]) ? positions[role] : 0;
  const cosine = Math.cos(angle);
  const sine = Math.sin(angle);
  const basis = BASIS.map((vector) => {
    const crossProduct = cross(axis, vector);
    const axial = dot(axis, vector) * (1 - cosine);
    return vector.map((value, i) => value * cosine + crossProduct[i] * sine + axis[i] * axial);
  });
  const rotatedPivot = transformVector(basis, mesh.pivot);
  return { basis, offset: mesh.pivot.map((value, i) => value - rotatedPivot[i]) };
}

function parentMesh(mesh, model, mapping) {
  const explicit = model.namedMeshes.get(mesh.parent);
  if (explicit) return explicit;
  const role = mapping[mesh.id];
  if (role !== 'shooter' && role !== 'hood') return undefined;
  // On the real robot the flywheel and hood sit on the rotating turret. An
  // imported part mapped to shooter or hood follows the part mapped to turret.
  return model.meshes.find((other) => other.id !== mesh.id && mapping[other.id] === 'turret');
}

function pose(mesh, model, mapping, positions, sourceColors) {
  const role = mapping[mesh.id];
  const color = !sourceColors && Object.hasOwn(ROLE_COLORS, role) ? ROLE_COLORS[role] : mesh.color;
  const transform = jointTransform(mesh, mapping, positions);
  const parent = parentMesh(mesh, model, mapping);
  if (!parent || parent.id === mesh.id) return { ...transform, color };

  const parentTransform = jointTransform(parent, mapping, positions);
  const localOffset = transformVector(parentTransform.basis, transform.offset);
  return {
    basis: transform.basis.map((vector) => transformVector(parentTransform.basis, vector)),
    offset: parentTransform.offset.map((value, i) => value + localOffset[i]),
    color,
  };
}

function initWebGl(width, height) {
  const canvas = typeof OffscreenCanvas !== 'undefined'
    ? new OffscreenCanvas(width, height)
    : globalThis.document?.createElement('canvas');
  const gl = canvas?.getContext('webgl2', {
    alpha: true, antialias: true, preserveDrawingBuffer: true,
  });
  if (!gl) return null;

  function shader(type, source) {
    const compiled = gl.createShader(type);
    gl.shaderSource(compiled, source);
    gl.compileShader(compiled);
    const ok = gl.getShaderParameter(compiled, gl.COMPILE_STATUS);
    if (!ok) gl.deleteShader(compiled);
    return ok ? compiled : null;
  }
  const vertex = shader(gl.VERTEX_SHADER, `#version 300 es
    layout(location=0) in vec3 vertex;
    uniform mat3 rotation;
    uniform vec3 offset, right, up, toward;
    uniform vec2 scale, shift;
    out vec3 viewPoint;

    void main() {
      vec3 p = rotation * vertex + offset;
      viewPoint = vec3(dot(right, p), dot(up, p), dot(toward, p));
      gl_Position = vec4(viewPoint.xy * scale + shift, -${CAD_DEPTH_SCALE} * viewPoint.z, 1.0);
    }
  `);
  const fragment = shader(gl.FRAGMENT_SHADER, `#version 300 es
    precision highp float;
    uniform vec3 color;
    in vec3 viewPoint;
    out vec4 pixel;

    void main() {
      // Recover a flat face normal without uploading duplicate normals.
      vec3 normal = normalize(cross(dFdx(viewPoint), dFdy(viewPoint)));
      vec3 light = normalize(vec3(-0.4, 0.7, 0.6));
      float shade = 0.38 + 0.62 * max(0.0, dot(light, normal));
      pixel = vec4(color * shade, 1.0);
    }
  `);
  if (!vertex || !fragment) return null;

  const program = gl.createProgram();
  gl.attachShader(program, vertex);
  gl.attachShader(program, fragment);
  gl.linkProgram(program);
  gl.deleteShader(vertex);
  gl.deleteShader(fragment);
  if (!gl.getProgramParameter(program, gl.LINK_STATUS)) return null;

  const locations = Object.fromEntries(
    ['rotation', 'offset', 'right', 'up', 'toward', 'scale', 'shift', 'color']
      .map((key) => [key, gl.getUniformLocation(program, key)]),
  );

  // Depth-only pass for scene occluders. Occluder triangles are supplied in
  // clip coordinates so they share the robot's depth test exactly.
  const occluderVertex = shader(gl.VERTEX_SHADER, `#version 300 es
    layout(location=0) in vec3 clip;
    void main() {
      gl_Position = vec4(clip, 1.0);
    }
  `);
  const occluderFragment = shader(gl.FRAGMENT_SHADER, `#version 300 es
    precision highp float;
    out vec4 pixel;
    void main() { pixel = vec4(0.0); }
  `);
  if (!occluderVertex || !occluderFragment) return null;
  const occluderProgram = gl.createProgram();
  gl.attachShader(occluderProgram, occluderVertex);
  gl.attachShader(occluderProgram, occluderFragment);
  gl.linkProgram(occluderProgram);
  gl.deleteShader(occluderVertex);
  gl.deleteShader(occluderFragment);
  if (!gl.getProgramParameter(occluderProgram, gl.LINK_STATUS)) return null;
  const occluderLocation = gl.getAttribLocation(occluderProgram, 'clip');
  return { canvas, gl, program, locations, occluderProgram, occluderLocation,
    occluderBuffer: gl.createBuffer(), model: null, buffers: [] };
}

function drawWebGl(ctx, renderer, model, width, height, scale, view, mapping, positions, sourceColors, shift, occluders) {
  const { canvas, gl, program, locations } = renderer;
  if (canvas.width !== width) canvas.width = width;
  if (canvas.height !== height) canvas.height = height;
  if (model !== renderer.model) {
    for (const buffer of renderer.buffers) gl.deleteBuffer(buffer);
    renderer.buffers = model.meshes.map((mesh) => {
      const buffer = gl.createBuffer();
      gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
      gl.bufferData(gl.ARRAY_BUFFER, mesh.vertices, gl.STATIC_DRAW);
      return buffer;
    });
    renderer.model = model;
  }
  gl.viewport(0, 0, width, height);
  gl.colorMask(true, true, true, true);
  gl.depthMask(true);
  gl.clearColor(0, 0, 0, 0);
  gl.clearDepth(1);
  gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
  gl.enable(gl.DEPTH_TEST);
  gl.depthFunc(gl.LESS);
  if (occluders?.length >= 9) {
    gl.useProgram(renderer.occluderProgram);
    gl.bindBuffer(gl.ARRAY_BUFFER, renderer.occluderBuffer);
    gl.bufferData(gl.ARRAY_BUFFER, occluders, gl.DYNAMIC_DRAW);
    gl.enableVertexAttribArray(renderer.occluderLocation);
    gl.vertexAttribPointer(renderer.occluderLocation, 3, gl.FLOAT, false, 0, 0);
    gl.colorMask(false, false, false, false);
    gl.depthMask(true);
    gl.drawArrays(gl.TRIANGLES, 0, occluders.length / 3);
    gl.disableVertexAttribArray(renderer.occluderLocation);
    gl.colorMask(true, true, true, true);
  }
  gl.useProgram(program);
  gl.enableVertexAttribArray(0);
  gl.uniform3fv(locations.right, view.right);
  gl.uniform3fv(locations.up, view.up);
  gl.uniform3fv(locations.toward, view.toward);
  gl.uniform2f(locations.scale, 2 * scale / width, 2 * scale / height);
  gl.uniform2f(locations.shift, shift?.[0] ?? 0, shift?.[1] ?? 0);
  for (const [index, mesh] of model.meshes.entries()) {
    const { basis, offset, color } = pose(mesh, model, mapping, positions, sourceColors);
    gl.bindBuffer(gl.ARRAY_BUFFER, renderer.buffers[index]);
    gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 0, 0);
    gl.uniformMatrix3fv(locations.rotation, false, basis.flat());
    gl.uniform3fv(locations.offset, offset);
    gl.uniform3fv(locations.color, color);
    gl.drawArrays(gl.TRIANGLES, 0, mesh.vertices.length / 3);
  }
  ctx.drawImage(canvas, 0, 0);
}

function dot(a, b) {
  return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
}

function cross(a, b) {
  return [
    a[1] * b[2] - a[2] * b[1],
    a[2] * b[0] - a[0] * b[2],
    a[0] * b[1] - a[1] * b[0],
  ];
}

// Convert a camera-depth delta (inches, positive farther from the camera) to
// the same clip-space depth that the CAD vertex shader uses.
export function cadClipDepth(depthDelta, spanInches) {
  return CAD_DEPTH_SCALE * depthDelta / spanInches;
}

function drawCanvas(ctx, model, width, height, scale, view, mapping, positions, sourceColors,
    centerX, centerY, occluders) {
  const faces = [];
  // Limit the number of faces sorted and painted on the CPU each frame.
  const stride = Math.max(1, Math.ceil(model.triangleCount / 12_000));
  for (const mesh of model.meshes) {
    const { basis, offset, color } = pose(mesh, model, mapping, positions, sourceColors);
    function project(index) {
      const point = transformVector(basis, mesh.vertices.subarray(index, index + 3));
      const spun = point.map((value, component) => value + offset[component]);
      return [dot(view.right, spun), dot(view.up, spun), dot(view.toward, spun)];
    }
    for (let i = 0; i < mesh.vertices.length; i += 9 * stride) {
      const a = project(i);
      const b = project(i + 3);
      const c = project(i + 6);
      const normal = cross(b.map((value, axis) => value - a[axis]),
        c.map((value, axis) => value - a[axis]));
      const magnitude = Math.hypot(...normal);
      if (!magnitude) continue;
      const light = dot(normal, [-0.4, 0.7, 0.6]) * Math.sign(normal[2]) / magnitude;
      const shade = 0.38 + 0.62 * Math.max(light, 0);
      faces.push({ a, b, c, depth: (a[2] + b[2] + c[2]) / 3,
        color: 'rgb(' + color.map((component) => Math.round(component * shade * 255)).join(',') + ')' });
    }
  }
  const clipped = occluders?.length >= 9;
  let target = ctx;
  let layer = null;
  if (clipped) {
    layer = ctx.canvas.ownerDocument.createElement('canvas');
    layer.width = ctx.canvas.width;
    layer.height = ctx.canvas.height;
    target = layer.getContext('2d');
    for (let i = 0; i + 8 < occluders.length; i += 9) {
      const points = [];
      let depth = 0;
      for (let corner = 0; corner < 3; corner++) {
        const offset = i + corner * 3;
        const clipX = occluders[offset], clipY = occluders[offset + 1], clipZ = occluders[offset + 2];
        points.push([(clipX + 1) * width / 2, (1 - clipY) * height / 2]);
        depth += -clipZ / CAD_DEPTH_SCALE;
      }
      faces.push({ points, depth: depth / 3, occluder: true });
    }
  }
  faces.sort((a, b) => a.depth - b.depth);
  target.save();
  target.lineWidth = 0.6;
  const paint = (item) => {
    target.beginPath();
    const points = item.points ?? [item.a, item.b, item.c].map((point) => [
      centerX + point[0] * scale, centerY - point[1] * scale,
    ]);
    points.forEach(([x, y], index) => index ? target.lineTo(x, y) : target.moveTo(x, y));
    target.closePath();
  };
  for (const item of faces) {
    if (item.occluder) {
      target.globalCompositeOperation = 'destination-out';
      paint(item);
      target.fillStyle = '#000';
      target.fill();
      target.globalCompositeOperation = 'source-over';
    } else {
      paint(item);
      target.fillStyle = item.color;
      target.strokeStyle = item.color;
      target.fill();
      target.stroke();
    }
  }
  target.restore();
  if (layer) ctx.drawImage(layer, 0, 0);
}

export function drawCad(ctx, model, options = {}) {
  const width = Math.round(options.width ?? ctx.canvas.width);
  const height = Math.round(options.height ?? ctx.canvas.height);
  if (!model || !Number.isFinite(width) || !Number.isFinite(height) || width < 1 || height < 1) return;
  const yaw = Number.isFinite(options.yaw) ? options.yaw : 0.6;
  const elevation = options.top ? Math.PI / 2
    : (Number.isFinite(options.elevation) ? options.elevation : Math.PI / 5);
  const view = camera(yaw, elevation);
  const scale = options.scale ?? 0.44 * Math.min(width, height) / model.radius;
  const mapping = options.mapping ?? {};
  const positions = options.positions ?? {};
  const sourceColors = options.sourceColors ?? false;
  const centerX = Number.isFinite(options.centerX) ? options.centerX : width / 2;
  const centerY = Number.isFinite(options.centerY) ? options.centerY : height / 2;
  const shift = [2 * (centerX - width / 2) / width, -2 * (centerY - height / 2) / height];
  if (!rendering.has(ctx)) rendering.set(ctx, initWebGl(width, height));
  const renderer = rendering.get(ctx);
  if (renderer && !renderer.gl.isContextLost()) {
    drawWebGl(ctx, renderer, model, width, height, scale, view, mapping, positions, sourceColors, shift,
      options.occluders);
  } else {
    drawCanvas(ctx, model, width, height, scale, view, mapping, positions, sourceColors,
      centerX, centerY, options.occluders);
  }
}
