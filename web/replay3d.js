import { drawCad, cadClipDepth } from './cad.js';

const PIECE_COLORS = ['#ffd760', '#72baff', '#ff8e7d'];
const PIECE_DARK = ['#8d6a12', '#20548d', '#8c3e31'];
const PIECE_RADII = [2.85 / 2, 3.62 / 2, 3.62 / 2];
const OUTCOMES = {
  in: { label: 'IN', color: '#a1ebc8' },
  over: { label: 'OVER', color: '#ffb15e' },
  under: { label: 'UNDER', color: '#8fc7ff' },
  miss: { label: 'MISS', color: '#ff9a91' },
  flower: { label: 'FLOWER', color: '#d7b6ff' },
};

// CELL opening geometry from the official BIOBUZZ field CAD (am-5850).
// Opening profile is a ~20 x 14 in. gable/pentagon; plane tilts ~30 deg from vertical.
// Simulator field coordinates: x = 72 + CAD X, y = 72 - CAD Z, z = CAD Y.
const CELL_PROFILE = { halfWidth: 9.95, bottom: -4.58, shoulder: 2.80, peak: 9.32, depth: 11.0 };
const HIVE_CELLS = {
  blue: [
    { alliance: 'blue', up: true, x: 84.708, y: 88.623, z: 57.302, normal: [0, 0.8720, 0.4895] },
    { alliance: 'blue', up: false, x: 84.808, y: 52.126, z: 36.230, normal: [0, -0.8599, -0.5104] },
  ],
  red: [
    { alliance: 'red', up: true, x: 59.292, y: 55.377, z: 57.302, normal: [0, -0.8720, 0.4895] },
    { alliance: 'red', up: false, x: 59.192, y: 91.874, z: 36.230, normal: [0, 0.8599, -0.5104] },
  ],
};
const FLOWERS = [[140, 96], [48, 140], [4, 48], [96, 4]];
const HIVE_COLORS = {
  blue: {
    wall: '#3f6ea6', inner: '#152838', rim: '#9bc7ff', highlight: '#c8b1ff',
    mutedWall: '#596d78', mutedInner: '#18241f', mutedRim: '#7f9096',
  },
  red: {
    wall: '#98473f', inner: '#2d1b19', rim: '#ff9b8d', highlight: '#c8b1ff',
    mutedWall: '#77605d', mutedInner: '#221b19', mutedRim: '#978782',
  },
};

const clamp = (value, low, high) => Math.max(low, Math.min(high, value));
const finiteOr = (value, fallback) => Number.isFinite(value) ? value : fallback;
const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
const cross = (a, b) => [
  a[1] * b[2] - a[2] * b[1],
  a[2] * b[0] - a[0] * b[2],
  a[0] * b[1] - a[1] * b[0],
];
const subtract = (a, b) => [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
const normalize = (a) => {
  const length = Math.hypot(...a) || 1;
  return a.map((value) => value / length);
};

function shadeHex(hex, factor) {
  const value = Number.parseInt(hex.slice(1), 16);
  const r = clamp(Math.round(((value >> 16) & 255) * factor), 0, 255);
  const g = clamp(Math.round(((value >> 8) & 255) * factor), 0, 255);
  const b = clamp(Math.round((value & 255) * factor), 0, 255);
  return `rgb(${r},${g},${b})`;
}

function roundRectPath(context, x, y, width, height, radius) {
  const r = Math.min(radius, width / 2, height / 2);
  context.beginPath();
  context.moveTo(x + r, y);
  context.lineTo(x + width - r, y);
  context.quadraticCurveTo(x + width, y, x + width, y + r);
  context.lineTo(x + width, y + height - r);
  context.quadraticCurveTo(x + width, y + height, x + width - r, y + height);
  context.lineTo(x + r, y + height);
  context.quadraticCurveTo(x, y + height, x, y + height - r);
  context.lineTo(x, y + r);
  context.quadraticCurveTo(x, y, x + r, y);
  context.closePath();
}

function label(context, text, x, y, color, font = '700 12px system-ui, sans-serif', align = 'left') {
  context.save();
  context.font = font;
  context.textAlign = align;
  context.textBaseline = 'alphabetic';
  context.lineJoin = 'round';
  context.strokeStyle = 'rgba(7, 14, 11, .92)';
  context.lineWidth = 3.5;
  context.strokeText(text, x, y);
  context.fillStyle = color;
  context.fillText(text, x, y);
  context.restore();
}

function cellBasis(cell) {
  const normal = normalize(cell.normal);
  const right = [1, 0, 0];
  let up = normalize(cross(right, normal));
  if (up[2] < 0) up = up.map((value) => -value);
  return { normal, right, up };
}

function cellPoint(cell, basis, h, k, nOffset = 0) {
  return [
    cell.x + basis.right[0] * h + basis.up[0] * k + basis.normal[0] * nOffset,
    cell.y + basis.right[1] * h + basis.up[1] * k + basis.normal[1] * nOffset,
    cell.z + basis.right[2] * h + basis.up[2] * k + basis.normal[2] * nOffset,
  ];
}

const HIVE_PIVOT = {
  blue: { y: 72, z: 43.95 },
  red: { y: 72, z: 43.95 },
};

function rotateCell(cell, angle, pivot) {
  if (!angle) return cell;
  const cosine = Math.cos(angle), sine = Math.sin(angle);
  const dy = cell.y - pivot.y, dz = cell.z - pivot.z;
  const ny = cell.normal[1], nz = cell.normal[2];
  return {
    ...cell,
    y: pivot.y + dy * cosine - dz * sine,
    z: pivot.z + dy * sine + dz * cosine,
    normal: [cell.normal[0], ny * cosine - nz * sine, ny * sine + nz * cosine],
  };
}

function hiveSwingAngle(frame, alliance) {
  if (Number.isFinite(frame?.hiveSwing)) return frame.hiveSwing;
  const flipped = ((frame?.tips ?? 0) % 2) === 1;
  return flipped ? (alliance === 'red' ? Math.PI / 3 : -Math.PI / 3) : 0;
}

function rotatedHiveCells(alliance, angle) {
  const pivot = HIVE_PIVOT[alliance] ?? HIVE_PIVOT.blue;
  return HIVE_CELLS[alliance].map((cell) => rotateCell(cell, angle, pivot));
}

function hiveActiveIndex(frame) {
  return ((frame?.tips ?? 0) % 2) === 1 ? 1 : 0;
}

function frameOpening(supplied, alliance, frame) {
  const profile = openingFromOptions(supplied, alliance);
  const cells = rotatedHiveCells(alliance, hiveSwingAngle(frame, alliance));
  const activeCell = cells[hiveActiveIndex(frame)] ?? cells[0];
  const basis = cellBasis(activeCell);
  return {
    ...profile,
    center: [activeCell.x, activeCell.y, activeCell.z],
    normal: basis.normal,
    up: basis.up,
    height: activeCell.z,
  };
}

function openingProfile(profile = CELL_PROFILE) {
  return [
    [-profile.halfWidth, profile.bottom],
    [profile.halfWidth, profile.bottom],
    [profile.halfWidth, profile.shoulder],
    [0, profile.peak],
    [-profile.halfWidth, profile.shoulder],
  ];
}

function openingFromOptions(supplied, alliance) {
  const activeCell = HIVE_CELLS[alliance].find((cell) => cell.up);
  const basis = cellBasis(activeCell);
  const vector = (value, fallback) => Array.isArray(value) && value.length === 3 &&
    value.every(Number.isFinite) ? normalize(value) : fallback;
  const number = (value, fallback) => Number.isFinite(value) ? value : fallback;
  const center = Array.isArray(supplied?.center) && supplied.center.length === 3 &&
    supplied.center.every(Number.isFinite) ? supplied.center : [activeCell.x, activeCell.y, activeCell.z];
  const halfWidth = number(supplied?.halfWidth, CELL_PROFILE.halfWidth);
  const bottom = number(supplied?.bottom, CELL_PROFILE.bottom);
  const shoulder = number(supplied?.shoulder, CELL_PROFILE.shoulder);
  const peak = number(supplied?.peak, CELL_PROFILE.peak);
  return {
    center,
    normal: vector(supplied?.normal, basis.normal),
    up: vector(supplied?.up, basis.up),
    height: number(supplied?.height, center[2]),
    radius: number(supplied?.radius, halfWidth),
    halfWidth, bottom, shoulder, peak,
    depth: number(supplied?.depth, CELL_PROFILE.depth),
    tiltDegrees: number(supplied?.tiltDegrees, 29.3),
  };
}

function makeCamera(view, canvas, opening) {
  const width = canvas.width;
  const height = canvas.height;
  const azimuth = Number.isFinite(view.azimuth) ? view.azimuth : -55 * Math.PI / 180;
  const elevation = clamp(Number.isFinite(view.elevation) ? view.elevation : 30 * Math.PI / 180,
    0.16, 1.45);
  const direction = [
    Math.cos(elevation) * Math.cos(azimuth),
    Math.cos(elevation) * Math.sin(azimuth),
    Math.sin(elevation),
  ];
  const look = direction.map((value) => -value);
  const right = normalize(cross(look, [0, 0, 1]));
  const up = cross(right, look);
  // Fit the whole field around a fixed reference center. Panning moves the
  // camera target in world space, so orbit and zoom stay centered on the
  // panned area while the fit scale stays stable.
  const fitTarget = [72, 72, 24];
  const pan = [finiteOr(view.panX, 0), finiteOr(view.panY, 0), finiteOr(view.panZ, 0)];
  const target = [fitTarget[0] + pan[0], fitTarget[1] + pan[1], fitTarget[2] + pan[2]];
  const toFitView = (point) => {
    const delta = [point[0] - fitTarget[0], point[1] - fitTarget[1], point[2] - fitTarget[2]];
    return [dot(delta, right), dot(delta, up), dot(delta, look)];
  };
  const toView = (point) => {
    const delta = [point[0] - target[0], point[1] - target[1], point[2] - target[2]];
    return [dot(delta, right), dot(delta, up), dot(delta, look)];
  };
  let minU = Infinity, maxU = -Infinity, minV = Infinity, maxV = -Infinity;
  const include = (point) => {
    const [u, v] = toFitView(point);
    minU = Math.min(minU, u); maxU = Math.max(maxU, u);
    minV = Math.min(minV, v); maxV = Math.max(maxV, v);
  };
  for (const x of [0, 144]) {
    for (const y of [0, 144]) {
      include([x, y, 0]);
      include([x, y, 16]);
    }
  }
  for (const cell of [...HIVE_CELLS.blue, ...HIVE_CELLS.red]) {
    include([cell.x, cell.y, cell.z]);
    include([cell.x - 11, cell.y - 8, cell.z - 5]);
    include([cell.x + 11, cell.y + 8, cell.z + 10]);
  }
  for (const openingCell of [opening]) {
    include([openingCell.center[0], openingCell.center[1], openingCell.center[2] + 12]);
  }
  include([72, 72, 82]);
  include([47.3, 72, 44]);
  include([96.7, 72, 44]);
  const topPad = 76, bottomPad = 30, sidePad = 28;
  const fit = Math.min((width - sidePad * 2) / (maxU - minU),
    (height - topPad - bottomPad) / (maxV - minV));
  const zoom = clamp(Number.isFinite(view.zoom) ? view.zoom : 1, 0.55, 2.6);
  const scale = fit * zoom;
  const centerU = (minU + maxU) / 2;
  const centerV = (minV + maxV) / 2;
  const centerX = width / 2;
  const centerY = topPad + (height - topPad - bottomPad) / 2;
  const project = (point) => {
    const [u, v] = toView(point);
    return [centerX + (u - centerU) * scale, centerY - (v - centerV) * scale];
  };
  const depth = (point) => toView(point)[2];
  return { project, depth, scale, azimuth, elevation, right, up, look };
}

/** Shift the 3D camera target so a screen drag pans the scene with the pointer. */
export function panReplay3D(view, dx, dy, canvas, opening, alliance) {
  const activeAlliance = alliance === 'red' ? 'red' : 'blue';
  const camera = makeCamera(view, canvas, openingFromOptions(opening, activeAlliance));
  if (!Number.isFinite(camera.scale) || camera.scale <= 0) return;
  const moveRight = -dx / camera.scale;
  const moveUp = dy / camera.scale;
  const nextX = 72 + finiteOr(view.panX, 0) + camera.right[0] * moveRight + camera.up[0] * moveUp;
  const nextY = 72 + finiteOr(view.panY, 0) + camera.right[1] * moveRight + camera.up[1] * moveUp;
  const nextZ = 24 + finiteOr(view.panZ, 0) + camera.right[2] * moveRight + camera.up[2] * moveUp;
  view.panX = clamp(nextX, 0, 144) - 72;
  view.panY = clamp(nextY, 0, 144) - 72;
  view.panZ = clamp(nextZ, 0, 82) - 24;
}

function groundPolygon(context, project, points, fill, stroke, width = 1) {
  context.beginPath();
  points.forEach((point, index) => {
    const [x, y] = project(point);
    if (index) context.lineTo(x, y); else context.moveTo(x, y);
  });
  context.closePath();
  if (fill) { context.fillStyle = fill; context.fill(); }
  if (stroke) { context.strokeStyle = stroke; context.lineWidth = width; context.stroke(); }
}

function segment(context, project, a, b, color, width = 1, dash = []) {
  const [ax, ay] = project(a);
  const [bx, by] = project(b);
  context.save();
  context.setLineDash(dash);
  context.strokeStyle = color;
  context.lineWidth = width;
  context.lineCap = 'round';
  context.beginPath();
  context.moveTo(ax, ay);
  context.lineTo(bx, by);
  context.stroke();
  context.restore();
}

function ringPoints(cx, cy, z, radius, count = 40) {
  const points = [];
  for (let index = 0; index < count; index++) {
    const angle = index / count * Math.PI * 2;
    points.push([cx + Math.cos(angle) * radius, cy + Math.sin(angle) * radius, z]);
  }
  return points;
}

function drawField(context, project, width, height) {
  const background = context.createLinearGradient(0, 0, 0, height);
  background.addColorStop(0, '#0c1712');
  background.addColorStop(1, '#12231b');
  context.fillStyle = background;
  context.fillRect(0, 0, width, height);

  groundPolygon(context, project, [[0, 0, 0], [144, 0, 0], [144, 144, 0], [0, 144, 0]],
    '#21352c', '#527062', 1.5);
  groundPolygon(context, project, [[0, 0, .02], [72, 0, .02], [72, 144, .02], [0, 144, .02]],
    'rgba(189, 88, 77, .10)');
  groundPolygon(context, project, [[72, 0, .02], [144, 0, .02], [144, 144, .02], [72, 144, .02]],
    'rgba(74, 131, 218, .11)');
  for (let line = 24; line < 144; line += 24) {
    segment(context, project, [line, 0, .03], [line, 144, .03], 'rgba(162, 188, 169, .15)', 1);
    segment(context, project, [0, line, .03], [144, line, .03], 'rgba(162, 188, 169, .15)', 1);
  }
  segment(context, project, [72, 0, .04], [72, 144, .04], 'rgba(205, 224, 210, .42)', 1.3);
  segment(context, project, [0, 0, .04], [144, 0, .04], 'rgba(183, 208, 191, .45)', 1.3);
  segment(context, project, [144, 0, .04], [144, 144, .04], 'rgba(183, 208, 191, .45)', 1.3);
  segment(context, project, [144, 144, .04], [0, 144, .04], 'rgba(183, 208, 191, .45)', 1.3);
  segment(context, project, [0, 144, .04], [0, 0, .04], 'rgba(183, 208, 191, .45)', 1.3);
  // Red loading zone (left/rear) and blue loading zone (right/audience), from field CAD tape.
  groundPolygon(context, project, [[0, 96, .05], [12, 96, .05], [12, 119, .05], [0, 119, .05]],
    'rgba(255, 151, 137, .20)', 'rgba(255, 151, 137, .55)');
  groundPolygon(context, project, [[132, 25, .05], [144, 25, .05], [144, 48, .05], [132, 48, .05]],
    'rgba(130, 185, 250, .23)', 'rgba(130, 185, 250, .58)');
  // GARDEN zones (red bottom-left, blue top-right) from field CAD tape.
  groundPolygon(context, project, [[1.9, 1.9, .05], [24.6, 1.9, .05], [24.6, 3.9, .05], [1.9, 3.9, .05]],
    'rgba(220, 107, 96, .75)');
  groundPolygon(context, project, [[119.4, 140.1, .05], [142.1, 140.1, .05], [142.1, 142.1, .05], [119.4, 142.1, .05]],
    'rgba(99, 156, 226, .75)');
  for (const [fx, fy] of FLOWERS) {
    groundPolygon(context, project, ringPoints(fx, fy, .05, 4.9, 24),
      'rgba(42, 57, 48, .55)', 'rgba(165, 186, 166, .40)', 1);
    groundPolygon(context, project, ringPoints(fx, fy, .05, 2.6, 20),
      'rgba(20, 30, 24, .45)');
  }
  const red = project([8, 139, 0]);
  const blue = project([136, 139, 0]);
  const audience = project([72, 3, 0]);
  const rear = project([72, 141, 0]);
  context.save();
  context.font = '800 11px system-ui, sans-serif';
  context.textAlign = 'center';
  context.fillStyle = 'rgba(255, 155, 143, .75)';
  context.fillText('RED', red[0], red[1]);
  context.fillStyle = 'rgba(141, 191, 255, .78)';
  context.fillText('BLUE', blue[0], blue[1]);
  context.font = '700 9px system-ui, sans-serif';
  context.fillStyle = 'rgba(173, 198, 181, .55)';
  context.fillText('AUDIENCE SIDE', audience[0], audience[1]);
  context.fillText('SCORING SIDE', rear[0], rear[1]);
  context.restore();
}

function drawFlowers(context, project) {
  const strokes = [];
  const addStroke = (a, b, width) => strokes.push({ a, b, width });
  const addRing = (points, width) => {
    for (let index = 0; index < points.length; index++) {
      addStroke(points[index], points[(index + 1) % points.length], width);
    }
  };
  for (const [fx, fy] of FLOWERS) {
    for (let index = 0; index < 4; index++) {
      const angle = Math.PI / 4 + index * Math.PI / 2;
      const px = fx + Math.cos(angle) * 3.5;
      const py = fy + Math.sin(angle) * 3.5;
      const bottom = [px, py, .7], top = [px, py, 21.5];
      segment(context, project, bottom, top, 'rgba(144, 163, 149, .55)', 1.2);
      addStroke(bottom, top, 1.2);
    }
    const middle = ringPoints(fx, fy, 4.7, 3.9, 20);
    const top = ringPoints(fx, fy, 21.5, 3.9, 20);
    groundPolygon(context, project, middle, null, 'rgba(164, 181, 159, .42)', 1.1);
    groundPolygon(context, project, top, 'rgba(61, 84, 66, .38)', 'rgba(201, 225, 184, .70)', 1.4);
    addRing(middle, 1.1);
    addRing(top, 1.4);
  }
  return strokes;
}

function addFace(faces, depth, points, baseColor, light, shadeScale = 1) {
  const a = points[0], b = points[1], c = points[2];
  const normal = normalize(cross(subtract(b, a), subtract(c, a)));
  const shade = clamp((0.56 + 0.44 * Math.abs(dot(normal, light))) * shadeScale, 0.35, 1.25);
  faces.push({
    points,
    depth: points.reduce((sum, point) => sum + depth(point), 0) / points.length,
    color: shadeHex(baseColor, shade),
  });
}

function drawHiveFrame(context, project) {
  const metal = 'rgba(168, 186, 174, .55)';
  const base = 'rgba(128, 146, 135, .32)';
  const xLeft = 72 - 24.7, xRight = 72 + 24.7;
  const strokes = [];
  const add = (a, b, color, width) => {
    segment(context, project, a, b, color, width);
    strokes.push({ a, b, width });
  };
  for (const x of [xLeft, xRight]) {
    add([x, 72 - 19.5, 0], [x, 72, 43.95], metal, 2);
    add([x, 72 + 19.5, 0], [x, 72, 43.95], metal, 2);
    add([x, 72 - 19.5, 0], [x, 72 + 19.5, 0], base, 1.2);
  }
  add([xLeft, 72, 43.95], [xRight, 72, 43.95], metal, 2.2);
  add([xLeft, 72, 43.95], [xRight, 72, 43.95], 'rgba(200, 214, 204, .30)', .8);
  return strokes;
}

function drawHives(context, project, depth, frame, settings, opening, scale) {
  const strokes = drawHiveFrame(context, project);
  const activeAlliance = settings?.alliance === 'red' ? 'red' : 'blue';
  const light = normalize([.35, -.45, .82]);
  const faces = [];
  const cellInfo = [];
  for (const alliance of ['red', 'blue']) {
    const palette = HIVE_COLORS[alliance];
    const swing = alliance === activeAlliance ? hiveSwingAngle(frame, alliance) : 0;
    const cells = rotatedHiveCells(alliance, swing);
    const activeIndex = hiveActiveIndex(frame);
    for (let index = 0; index < cells.length; index++) {
      const cell = cells[index];
      const up = alliance === activeAlliance ? index === activeIndex : Boolean(cell.up);
      const active = alliance === activeAlliance && up;
      const geometry = cell;
      const profileSpec = active ? opening : CELL_PROFILE;
      const basis = cellBasis(geometry);
      const profile = openingProfile(profileSpec);
      const outerProfile = [
        [-profileSpec.halfWidth - 0.75, profileSpec.bottom - 0.72],
        [profileSpec.halfWidth + 0.75, profileSpec.bottom - 0.72],
        [profileSpec.halfWidth + 0.75, profileSpec.shoulder + 0.55],
        [0, profileSpec.peak + 0.92],
        [-profileSpec.halfWidth - 0.75, profileSpec.shoulder + 0.55],
      ];
      const front = profile.map(([h, k]) => cellPoint(geometry, basis, h, k, 0.06));
      const outer = outerProfile.map(([h, k]) => cellPoint(geometry, basis, h, k, 0.16));
      const back = profile.map(([h, k]) => cellPoint(geometry, basis, h, k, -profileSpec.depth));
      const wallColor = active ? palette.wall : palette.mutedWall;
      const innerColor = active ? palette.inner : palette.mutedInner;
      const rimColor = active ? palette.rim : palette.mutedRim;
      addFace(faces, depth, back, innerColor, light, .9);
      for (let index = 0; index < 5; index++) {
        const next = (index + 1) % 5;
        addFace(faces, depth, [front[index], front[next], back[next], back[index]], wallColor, light, active ? 1 : .72);
        addFace(faces, depth, [outer[index], outer[next], front[next], front[index]], rimColor, light, active ? 1.08 : .78);
      }
      cellInfo.push({ cell: geometry, up, active, alliance, basis, front, palette, profile: profileSpec });
    }
  }
  faces.sort((a, b) => b.depth - a.depth);
  for (const face of faces) {
    context.beginPath();
    face.points.forEach((point, index) => {
      const [sx, sy] = project(point);
      if (index) context.lineTo(sx, sy); else context.moveTo(sx, sy);
    });
    context.closePath();
    context.fillStyle = face.color;
    context.fill();
    context.strokeStyle = 'rgba(7, 14, 11, .42)';
    context.lineWidth = .9;
    context.stroke();
  }
  for (const info of cellInfo) {
    if (info.active) {
      context.save();
      context.shadowColor = info.palette.highlight;
      context.shadowBlur = 12;
      context.beginPath();
      info.front.forEach((point, index) => {
        const [sx, sy] = project(point);
        if (index) context.lineTo(sx, sy); else context.moveTo(sx, sy);
      });
      context.closePath();
      context.strokeStyle = info.palette.highlight;
      context.lineWidth = 2.8;
      context.lineJoin = 'round';
      context.stroke();
      context.restore();
      const top = project(cellPoint(info.cell, info.basis, 0, info.profile.peak + 1.4, 0.16));
      label(context, `HIVE CELL · ${Math.round(opening.height)} in · ${Math.round(opening.tiltDegrees)}°`,
        top[0], top[1] - 10, info.palette.rim, '800 11px system-ui, sans-serif', 'center');
    }
    if (info.up) drawCellContents(context, project, info.cell, info.basis, info.alliance, frame,
      info.alliance === activeAlliance, scale, info.profile);
  }
  return { faces: faces.map((face) => face.points), strokes };
}

function clipOccluders(occluders, camera, width, height, anchor, spanInches) {
  const anchorDepth = camera.depth(anchor);
  const vertices = [];
  const toClip = (sx, sy, depth) => [
    2 * sx / width - 1, 1 - 2 * sy / height,
    clamp(cadClipDepth(depth - anchorDepth, spanInches), -0.99, 0.99),
  ];
  for (const points of occluders.faces ?? []) {
    for (let index = 1; index < points.length - 1; index++) {
      for (const point of [points[0], points[index], points[index + 1]]) {
        const [sx, sy] = camera.project(point);
        vertices.push(...toClip(sx, sy, camera.depth(point)));
      }
    }
  }
  for (const stroke of occluders.strokes ?? []) {
    const [ax, ay] = camera.project(stroke.a);
    const [bx, by] = camera.project(stroke.b);
    const dx = bx - ax, dy = by - ay;
    const length = Math.hypot(dx, dy);
    if (length < 0.01) continue;
    const half = stroke.width / 2 + 0.6;
    const nx = -dy / length * half, ny = dx / length * half;
    const za = toClip(0, 0, camera.depth(stroke.a))[2];
    const zb = toClip(0, 0, camera.depth(stroke.b))[2];
    const corner = (x, y, z) => [2 * x / width - 1, 1 - 2 * y / height, z];
    const a1 = corner(ax + nx, ay + ny, za), a2 = corner(ax - nx, ay - ny, za);
    const b1 = corner(bx + nx, by + ny, zb), b2 = corner(bx - nx, by - ny, zb);
    vertices.push(...a1, ...a2, ...b2, ...a1, ...b2, ...b1);
  }
  return new Float32Array(vertices);
}

function drawCellContents(context, project, cell, basis, alliance, frame, isOwn, scale, profile = CELL_PROFILE) {
  const pollen = isOwn ? (Number.isFinite(frame?.cellPollen) ? frame.cellPollen : 0) : 0;
  const nectar = isOwn
    ? (Number.isFinite(frame?.cellNectar) ? frame.cellNectar : (frame?.tips ? 0 : 3))
    : 3;
  const kinds = [];
  const nectarKind = alliance === 'red' ? 2 : 1;
  for (let index = 0; index < nectar; index++) kinds.push(nectarKind);
  for (let index = 0; index < pollen; index++) kinds.push(0);
  if (!kinds.length) return;
  const perRow = 5;
  kinds.forEach((kind, index) => {
    const row = Math.floor(index / perRow);
    const rowCount = Math.min(perRow, kinds.length - row * perRow);
    const column = index % perRow;
    const h = (column - (rowCount - 1) / 2) * 3.15;
    const k = profile.bottom + 1.65 + row * 2.55;
    const point = cellPoint(cell, basis, h, k, -profile.depth + 2.0);
    const [sx, sy] = project(point);
    const radius = Math.max(2.3, PIECE_RADII[kind] * scale * 1.08);
    drawSphere(context, sx, sy, radius, kind);
  });
}

function drawHeightRuler(context, opening, project) {
  const [cx, cy] = opening.center;
  const rx = cx + 16;
  const top = 86;
  const centerHeight = opening.height;
  const upZ = Math.max(0.2, opening.up?.[2] ?? 0.872);
  const bottomHeight = centerHeight + opening.bottom * upZ;
  const peakHeight = centerHeight + opening.peak * upZ;
  segment(context, project, [cx + opening.halfWidth, cy, centerHeight], [rx, cy, centerHeight],
    'rgba(161, 235, 200, .42)', 1, [3, 4]);
  segment(context, project, [rx, cy, 0], [rx, cy, top], 'rgba(199, 222, 208, .52)', 1.3);
  const ticks = [...new Set([0, 20, 40, Math.round(bottomHeight), Math.round(centerHeight),
    Math.round(peakHeight), 60, 80])].sort((a, b) => a - b);
  for (const height of ticks) {
    const important = Math.abs(height - centerHeight) < 0.75;
    const openingEdge = Math.abs(height - bottomHeight) < 0.75 || Math.abs(height - peakHeight) < 0.75;
    const tickWidth = important ? 5 : openingEdge ? 3.8 : 2.8;
    segment(context, project, [rx - tickWidth, cy, height], [rx + tickWidth, cy, height],
      important ? '#a1ebc8' : openingEdge ? 'rgba(161, 235, 200, .75)' : 'rgba(199, 222, 208, .55)',
      important ? 1.9 : 1.2);
    if (height < top) {
      const [sx, sy] = project([rx + tickWidth, cy, height]);
      label(context, important ? `${Math.round(centerHeight)} in opening` : `${height}`, sx + 5, sy + 3,
        important ? '#a1ebc8' : openingEdge ? 'rgba(161, 235, 200, .8)' : 'rgba(205, 224, 212, .72)',
        important ? '800 11px system-ui, sans-serif' : '600 10px system-ui, sans-serif');
    }
  }
  const [topX, topY] = project([rx, cy, top]);
  label(context, 'height (in)', topX + 5, topY - 3, 'rgba(193, 215, 201, .62)', '600 10px system-ui, sans-serif');
}

function drawSphere(context, x, y, radius, kind) {
  const color = PIECE_COLORS[kind] ?? PIECE_COLORS[0];
  const dark = PIECE_DARK[kind] ?? PIECE_DARK[0];
  const gradient = context.createRadialGradient(x - radius * .34, y - radius * .4, radius * .1, x, y, radius);
  gradient.addColorStop(0, '#fffbe7');
  gradient.addColorStop(.32, color);
  gradient.addColorStop(1, dark);
  context.beginPath();
  context.arc(x, y, radius, 0, Math.PI * 2);
  context.fillStyle = gradient;
  context.fill();
  context.strokeStyle = 'rgba(255, 255, 255, .34)';
  context.lineWidth = Math.max(.7, radius * .12);
  context.stroke();
}

function addBoxFaces(faces, depth, cx, cy, yaw, localX, localY, z0, z1, length, width, side, top) {
  const cosine = Math.cos(yaw), sine = Math.sin(yaw);
  const centerX = cx + localX * cosine - localY * sine;
  const centerY = cy + localX * sine + localY * cosine;
  const point = (lx, ly, z) => [
    centerX + lx * cosine - ly * sine,
    centerY + lx * sine + ly * cosine,
    z,
  ];
  const halfLength = length / 2, halfWidth = width / 2;
  const vertices = [
    point(-halfLength, -halfWidth, z0), point(halfLength, -halfWidth, z0),
    point(halfLength, halfWidth, z0), point(-halfLength, halfWidth, z0),
    point(-halfLength, -halfWidth, z1), point(halfLength, -halfWidth, z1),
    point(halfLength, halfWidth, z1), point(-halfLength, halfWidth, z1),
  ];
  const quads = [
    [[0, 1, 5, 4], side], [[1, 2, 6, 5], side],
    [[2, 3, 7, 6], side], [[3, 0, 4, 7], side], [[4, 5, 6, 7], top],
  ];
  const light = normalize([.35, -.45, .82]);
  for (const [indices, color] of quads) {
    const points = indices.map((index) => vertices[index]);
    const a = points[0], b = points[1], c = points[2];
    const normal = normalize(cross([b[0] - a[0], b[1] - a[1], b[2] - a[2]],
      [c[0] - a[0], c[1] - a[1], c[2] - a[2]]));
    const shade = .66 + .34 * Math.abs(dot(normal, light));
    faces.push({
      points,
      depth: points.reduce((sum, entry) => sum + depth(entry), 0) / points.length,
      color: shadeHex(color, shade),
    });
  }
}

function addPrismFaces(faces, depth, cx, cy, z0, z1, radius, sides, side, top) {
  const bottom = [], upper = [];
  for (let index = 0; index < sides; index++) {
    const angle = index / sides * Math.PI * 2;
    bottom.push([cx + Math.cos(angle) * radius, cy + Math.sin(angle) * radius, z0]);
    upper.push([cx + Math.cos(angle) * radius, cy + Math.sin(angle) * radius, z1]);
  }
  const light = normalize([.35, -.45, .82]);
  for (let index = 0; index < sides; index++) {
    const next = (index + 1) % sides;
    const points = [bottom[index], bottom[next], upper[next], upper[index]];
    const a = points[0], b = points[1], c = points[2];
    const normal = normalize(cross([b[0] - a[0], b[1] - a[1], b[2] - a[2]],
      [c[0] - a[0], c[1] - a[1], c[2] - a[2]]));
    const shade = .62 + .38 * Math.abs(dot(normal, light));
    faces.push({
      points,
      depth: points.reduce((sum, entry) => sum + depth(entry), 0) / points.length,
      color: shadeHex(side, shade),
    });
  }
  faces.push({
    points: upper,
    depth: upper.reduce((sum, entry) => sum + depth(entry), 0) / upper.length,
    color: top,
  });
}

function drawRobot(context, project, depth, frame, width, length, robotHeight, robot, camera, occluders) {
  const x = frame.x, y = frame.y, yaw = frame.yaw;
  const bodyHeight = clamp(robotHeight || 10, 7, 15);
  const shooterAngle = yaw + frame.turret;
  const intakeActive = frame.intake > .1;
  const shooterColor = frame.shooter > .32 ? '#e1ff8d' : 'rgba(177, 201, 185, .56)';
  const hoodColor = frame.hood >= .5 ? '#f0b66f' : '#d5e98b';
  segment(context, project, [x, y, .08], [x + Math.cos(yaw) * (length / 2 + 7), y + Math.sin(yaw) * (length / 2 + 7), .08],
    'rgba(161, 235, 200, .55)', 1.8);
  const cosine = Math.cos(yaw), sine = Math.sin(yaw);
  const footprint = [[-length / 2, -width / 2], [length / 2, -width / 2],
    [length / 2, width / 2], [-length / 2, width / 2]].map(([lx, ly]) => [
    x + lx * cosine - ly * sine, y + lx * sine + ly * cosine, .02,
  ]);
  groundPolygon(context, project, footprint, 'rgba(0, 0, 0, .28)');
  if (robot?.model) {
    const hasOccluders = (occluders?.faces?.length ?? 0) > 0 || (occluders?.strokes?.length ?? 0) > 0;
    const dimensions = robot.model.dimensions;
    const spanInches = Math.max(...dimensions) / 0.0254;
    const heightInches = dimensions[2] / 0.0254;
    const anchorWorld = [x, y, heightInches / 2];
    const anchor = project(anchorWorld);
    const wheelAngles = frame.wheelAngles ?? [frame.wheelAngle, frame.wheelAngle, frame.wheelAngle, frame.wheelAngle];
    const positions = {
      wheel: frame.wheelAngle ?? 0,
      frontLeft: wheelAngles[0] ?? 0, frontRight: wheelAngles[1] ?? 0,
      backLeft: wheelAngles[2] ?? 0, backRight: wheelAngles[3] ?? 0,
      intake: frame.intakeAngle ?? 0, shooter: frame.shooterAngle ?? 0,
      feeder: frame.feederOpen ? .62 : 0, turret: frame.turret ?? 0,
      hood: frame.hood >= .5 ? .45 : 0,
    };
    drawCad(context, robot.model, {
      width: context.canvas.width, height: context.canvas.height,
      yaw: camera.azimuth + Math.PI / 2 - yaw, elevation: camera.elevation,
      scale: camera.scale * spanInches, centerX: anchor[0], centerY: anchor[1],
      mapping: robot.mapping ?? {}, positions, sourceColors: Boolean(robot.sourceColors),
      occluders: hasOccluders ? clipOccluders(occluders, camera, context.canvas.width,
        context.canvas.height, anchorWorld, spanInches) : null,
    });
  } else {
    const faces = [];
    for (const forward of [-1, 1]) {
      for (const sideSign of [-1, 1]) {
        addBoxFaces(faces, depth, x, y, yaw,
          forward * (length / 2 - 3.1), sideSign * (width / 2 - 1.35),
          .35, 4.25, 4.7, 2.25, '#1a241f', '#35463c');
      }
    }
    addBoxFaces(faces, depth, x, y, yaw, 0, 0, 2.1, 5.25,
      length - 3.2, width - 4.1, '#587367', '#9ab5a7');
    addBoxFaces(faces, depth, x, y, yaw, length / 2 - 1.0, 0, 1.9, 4.55,
      2.4, width - 5.6, '#3b7192', intakeActive ? '#ffc661' : '#68a7cf');
    addPrismFaces(faces, depth, x, y, 5.25, 6.9, 4.7, 12, '#587366', '#aac0b3');
    addBoxFaces(faces, depth, x, y, shooterAngle, 2.1, 0, 6.9, Math.min(bodyHeight, 10.5),
      5.8, 5.0, '#6f828b', hoodColor);
    addBoxFaces(faces, depth, x, y, yaw, length / 2 - 3.0, 0, 5.3, 7.15,
      1.7, 3.0, '#367c60', '#7ce0b3');
    faces.sort((a, b) => b.depth - a.depth);
    for (const face of faces) {
      context.beginPath();
      face.points.forEach((point, index) => {
        const [sx, sy] = project(point);
        if (index) context.lineTo(sx, sy); else context.moveTo(sx, sy);
      });
      context.closePath();
      context.fillStyle = face.color;
      context.fill();
      context.strokeStyle = 'rgba(7, 14, 11, .5)';
      context.lineWidth = .9;
      context.stroke();
    }
  }
  const launchRadius = frame.hood >= .5 ? 1.81 : 1.425;
  const launchForward = -1.021, launchLeft = -0.119;
  const shotX = Number.isFinite(frame.launchX)
    ? frame.launchX : x + Math.cos(shooterAngle) * launchForward - Math.sin(shooterAngle) * launchLeft;
  const shotY = Number.isFinite(frame.launchY)
    ? frame.launchY : y + Math.sin(shooterAngle) * launchForward + Math.cos(shooterAngle) * launchLeft;
  const shotZ = Number.isFinite(frame.launchZ) ? frame.launchZ : 11.724 + 1.42 + launchRadius;
  const elevation = (Number.isFinite(frame.launchAngle)
    ? frame.launchAngle : (frame.hood >= .5 ? 57 : 60)) * Math.PI / 180;
  segment(context, project, [x, y, 9.3], [shotX, shotY, shotZ], shooterColor, 2.1);
  segment(context, project, [shotX, shotY, shotZ], [
    shotX + Math.cos(shooterAngle) * Math.cos(elevation) * 7,
    shotY + Math.sin(shooterAngle) * Math.cos(elevation) * 7,
    shotZ + Math.sin(elevation) * 7,
  ], shooterColor, 2.1);
}

function pointAtTime(shot, time) {
  let result = null;
  for (const point of shot.points) {
    if (point[0] <= time + 1e-6) result = point; else break;
  }
  return result;
}

function resolvedAt(shot, time) {
  return Boolean(shot.outcome) && Number.isFinite(shot.outcomeAt) && shot.outcomeAt <= time + 1e-6;
}

function drawHud(context, width, shots, time, activeBalls, opening) {
  context.save();
  context.fillStyle = 'rgba(11, 20, 16, .86)';
  roundRectPath(context, 14, 12, 580, 52, 9);
  context.fill();
  context.strokeStyle = 'rgba(130, 162, 143, .38)';
  context.lineWidth = 1;
  context.stroke();
  context.font = '800 11px system-ui, sans-serif';
  context.fillStyle = '#ddf680';
  context.fillText(`3D FIELD REPLAY · PENTAGON CELLS 20 × 14 IN · TILTED ~${Math.round(opening.tiltDegrees)}° · ${Math.round(opening.height)} IN CENTER`, 27, 31);
  context.font = '12px system-ui, sans-serif';
  context.fillStyle = '#d7e6dc';
  if (!shots.length) {
    context.fillText('Run an autonomous OpMode to see ball height, shot paths, and IN / OVER / UNDER outcomes.', 27, 49);
  } else {
    const counts = { in: 0, over: 0, under: 0, miss: 0 };
    let inFlight = 0;
    for (const shot of shots) {
      if (shot.launch > time + 1e-6) continue;
      if (resolvedAt(shot, time) && Object.hasOwn(counts, shot.outcome)) counts[shot.outcome]++;
      else inFlight++;
    }
    const highest = activeBalls.reduce((max, ball) => Math.max(max, ball.point[3]), 0);
    const line = `Seen: ${counts.in} IN · ${counts.over} OVER · ${counts.under} UNDER · ${counts.miss} MISS` +
      (inFlight ? ` · ${inFlight} in flight` : '') +
      (activeBalls.length ? ` · highest ${Math.round(highest)} in` : '');
    context.fillText(line, 27, 49);
  }
  const hint = 'Drag to orbit · right-drag to pan · scroll to zoom · double-click to reset';
  context.font = '11px system-ui, sans-serif';
  context.textAlign = 'right';
  context.fillStyle = 'rgba(159, 181, 165, .72)';
  context.fillText(hint, width - 17, 31);
  context.restore();
}

export function drawReplay3D(canvas, options) {
  const context = canvas.getContext('2d');
  const width = canvas.width, height = canvas.height;
  const frame = options.frame;
  const replay = options.replay;
  const time = frame.t;
  const settings = options.settings;
  const activeAlliance = settings?.alliance === 'red' ? 'red' : 'blue';
  const cameraOpening = openingFromOptions(options.opening, activeAlliance);
  const opening = frameOpening(options.opening, activeAlliance, frame);
  const robotLength = clamp(Number(settings?.length) || 18, 8, 24);
  const robotWidth = clamp(Number(settings?.width) || 18, 8, 24);
  const camera = makeCamera(options.view ?? {}, canvas, cameraOpening);
  const { project, depth, scale } = camera;
  const shots = Array.isArray(replay?.shots) ? replay.shots : [];

  drawField(context, project, width, height);
  const flowerStrokes = drawFlowers(context, project);
  const hiveOccluders = drawHives(context, project, depth, frame, settings, opening, scale);
  const occluders = {
    faces: hiveOccluders.faces,
    strokes: [...flowerStrokes, ...hiveOccluders.strokes],
  };
  drawHeightRuler(context, opening, project);

  for (const shot of shots) {
    if (shot.launch > time + 1e-6) continue;
    const points = shot.points.filter((point) => point[0] <= time + 1e-6);
    if (points.length < 2) continue;
    const color = PIECE_COLORS[shot.kind] ?? PIECE_COLORS[0];
    context.save();
    context.lineJoin = 'round';
    context.lineCap = 'round';
    for (const [stroke, lineWidth] of [['rgba(6, 12, 9, .55)', 4.4], [color, 2.2]]) {
      context.strokeStyle = stroke;
      context.lineWidth = lineWidth;
      context.beginPath();
      points.forEach((point, index) => {
        const [x, y] = project([point[1], point[2], Math.max(0, point[3])]);
        if (index) context.lineTo(x, y); else context.moveTo(x, y);
      });
      context.stroke();
    }
    context.restore();
  }

  const activeBalls = [];
  for (const shot of shots) {
    if (shot.launch > time + 1e-6 || resolvedAt(shot, time)) continue;
    const point = pointAtTime(shot, time);
    if (point) activeBalls.push({ shot, point });
  }
  for (const ball of activeBalls) {
    const [x, y, z] = ball.point;
    const ground = project([x, y, 0]);
    const top = project([x, y, Math.max(0, z)]);
    const color = PIECE_COLORS[ball.shot.kind] ?? PIECE_COLORS[0];
    const shadowRadius = Math.max(2.5, 1.4 * scale);
    context.save();
    context.fillStyle = 'rgba(0, 0, 0, .30)';
    context.beginPath();
    context.ellipse(ground[0], ground[1], shadowRadius * 1.25, shadowRadius * .55, 0, 0, Math.PI * 2);
    context.fill();
    context.restore();
    context.save();
    context.strokeStyle = color;
    context.globalAlpha = .48;
    context.lineWidth = 1.2;
    context.setLineDash([3, 4]);
    context.beginPath();
    context.moveTo(ground[0], ground[1]);
    context.lineTo(top[0], top[1]);
    context.stroke();
    context.restore();
  }

  const objects = [];
  objects.push({
    depth: depth([frame.x, frame.y, 6]),
    draw: () => drawRobot(context, project, depth, frame, robotWidth, robotLength,
      options.robotHeight, options.robot, camera, occluders),
  });
  for (const piece of frame.pieces) {
    if (piece[3] > 0) continue;
    const position = [piece[0], piece[1], 0];
    objects.push({
      depth: depth(position),
      draw: () => {
        const [sx, sy] = project(position);
        const radius = Math.max(3.2, (PIECE_RADII[piece[2]] ?? PIECE_RADII[0]) * scale * 1.15);
        drawSphere(context, sx, sy, radius, piece[2]);
      },
    });
  }
  for (const piece of frame.flowerPieces ?? []) {
    const position = [piece[0], piece[1], piece[3]];
    objects.push({
      depth: depth(position),
      draw: () => {
        const [sx, sy] = project(position);
        const radius = Math.max(3.2, (PIECE_RADII[piece[2]] ?? PIECE_RADII[0]) * scale * 1.15);
        drawSphere(context, sx, sy, radius, piece[2]);
      },
    });
  }
  for (const ball of activeBalls) {
    const position = [ball.point[1], ball.point[2], Math.max(0, ball.point[3])];
    objects.push({
      depth: depth(position),
      draw: () => {
        const [sx, sy] = project(position);
        const radius = Math.max(4.1, (PIECE_RADII[ball.shot.kind] ?? PIECE_RADII[0]) * scale * 1.2);
        drawSphere(context, sx, sy, radius, ball.shot.kind);
      },
    });
  }
  objects.sort((a, b) => b.depth - a.depth);
  for (const object of objects) object.draw();

  for (const ball of activeBalls) {
    const [x, y, z] = ball.point;
    const [sx, sy] = project([x, y, Math.max(0, z)]);
    label(context, `${Math.round(z)} in`, sx + 8, sy - 7,
      PIECE_COLORS[ball.shot.kind] ?? PIECE_COLORS[0], '800 11px system-ui, sans-serif');
  }

  const badges = [];
  for (const shot of shots) {
    if (!resolvedAt(shot, time) || !shot.points.length) continue;
    const last = shot.points[shot.points.length - 1];
    const anchor = Array.isArray(shot.outcomePos) ? shot.outcomePos : [last[1], last[2], last[3]];
    const [sx, sy] = project([anchor[0], anchor[1], Math.max(0, anchor[2])]);
    const info = OUTCOMES[shot.outcome];
    if (!info) continue;
    let text = info.label;
    if (shot.outcome === 'over' || shot.outcome === 'under') {
      const height = Array.isArray(shot.outcomePos) && Number.isFinite(shot.outcomePos[2])
        ? shot.outcomePos[2] : Number(shot.closestHeight) || 0;
      text += ` ${Math.round(height)} in`;
    }
    badges.push({ x: sx, y: sy, text, color: info.color });
  }
  const placed = [];
  context.font = '800 11px system-ui, sans-serif';
  for (const badge of badges) {
    const badgeWidth = context.measureText(badge.text).width + 16;
    let x = clamp(badge.x + 9, 8, width - badgeWidth - 8);
    let y = clamp(badge.y - 28, 72, height - 30);
    for (let tries = 0; tries < 10; tries++) {
      const overlaps = placed.some((entry) =>
        Math.abs(entry.x - x) < (entry.width + badgeWidth) / 2 + 4 && Math.abs(entry.y - y) < 22);
      if (!overlaps) break;
      y = y + 23 <= height - 30 ? y + 23 : 76;
    }
    placed.push({ x, y, width: badgeWidth });
    context.beginPath();
    context.arc(badge.x, badge.y, 3, 0, Math.PI * 2);
    context.fillStyle = badge.color;
    context.fill();
    roundRectPath(context, x, y, badgeWidth, 20, 6);
    context.fillStyle = 'rgba(10, 20, 16, .9)';
    context.fill();
    context.strokeStyle = badge.color;
    context.lineWidth = 1.1;
    context.stroke();
    context.fillStyle = badge.color;
    context.textAlign = 'left';
    context.textBaseline = 'middle';
    context.fillText(badge.text, x + 8, y + 10.5);
  }
  context.textBaseline = 'alphabetic';

  drawHud(context, width, shots, time, activeBalls, opening);
}
