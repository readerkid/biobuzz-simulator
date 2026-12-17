import { loadCad, drawCad } from './cad.js';
import { drawReplay3D, panReplay3D } from './replay3d.js';

const byId = (id) => document.getElementById(id);
const field = byId('field');
const field3d = byId('field3d');
const robot = byId('robot');
const ctx = field.getContext('2d');
const modelCtx = robot.getContext('2d');
const opmode = byId('opmode');
const timeline = byId('timeline');
const play = byId('play');
const run = byId('run');
const status = byId('run-status');
const size = 144;
const radians = (degrees) => degrees * Math.PI / 180;
const clamp = (value, min, max) => Math.max(min, Math.min(max, value));
const pieceColors = ['#ffd760', '#72baff', '#ff8e7d'];
const pollenDiameter = 2.85;
const metersPerInch = .0254;
const devices = [
  ['Front left', 'frontLeft'], ['Front right', 'frontRight'],
  ['Back left', 'backLeft'], ['Back right', 'backRight'],
  ['Turret', 'turret'], ['Hood servo', 'hood'],
  ['Intake motor', 'intake'], ['Shooter motor', 'shooter'], ['Feed servo', 'feeder'],
];
const cadRoleLabels = {
  chassis: 'Fixed', wheel: 'Wheel (shared)', frontLeft: 'Front left motor', frontRight: 'Front right motor',
  backLeft: 'Back left motor', backRight: 'Back right motor', intake: 'Intake motor',
  shooter: 'Shooter motor', turret: 'Turret', hood: 'Hood servo', feeder: 'Feed servo', vision: 'Limelight',
};
const cadRolePatterns = [
  ['frontLeft', /^front left wheel$/], ['frontRight', /^front right wheel$/],
  ['backLeft', /^back left wheel$/], ['backRight', /^back right wheel$/],
  ['intake', /^(intake|transfer) roller\b/], ['shooter', /^shooter flywheel\b/],
  ['turret', /^turret stage\b/], ['hood', /^shooter hood\b/], ['feeder', /^feed blocker\b/],
  ['vision', /^limelight\b/],
];
const importedRolePatterns = [
  ['wheel', /wheel|mecanum/], ['intake', /intake|roller/], ['turret', /turret|shooter/],
  ['hood', /hood/], ['vision', /limelight|camera/],
];
const names = [];
const signs = [];
const mirror = ([x, y]) => [size - x, size - y];
const blueLoading = [132, 25, 12, 23];
const flowers = [[140, 96], [48, 140], [4, 48], [96, 4]];
const gardens = [[119.4, 140.1, 22.7, 2], [1.9, 1.9, 22.7, 2]];
let session;
let files = [];
let importedClasses = [];
let configuredOpMode = '';
let replay;
let runSettings;
let playing = false;
let submitted = false;
let pointer = 0;
let playbackBaseTime = 0;
let playbackStartedAt = 0;
let cadModel;
let mapping = Object.create(null);
let modelRequest = 0;
let mainRobotTop;
let fieldView = '3d';
const defaultView3d = { azimuth: -55 * Math.PI / 180, elevation: 30 * Math.PI / 180, zoom: 1, panX: 0, panY: 0, panZ: 0 };
const view3d = { ...defaultView3d };
const NUMBER_RE = '[-+]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][-+]?\\d+)?';

function parseStartValue(expr) {
  const text = expr.trim();
  let match = text.match(new RegExp('^Math\\.toRadians\\(\\s*(' + NUMBER_RE + ')\\s*\\)$'));
  if (match) return { kind: 'radians', value: Number(match[1]), degrees: Number(match[1]) };
  match = text.match(new RegExp('^Math\\.toDegrees\\(\\s*(' + NUMBER_RE + ')\\s*\\)$'));
  if (match) return { kind: 'degrees', value: Number(match[1]), degrees: Number(match[1]) * 180 / Math.PI };
  if (new RegExp('^' + NUMBER_RE + '$').test(text)) return { kind: 'number', value: Number(text) };
  return null;
}

function extractStart(source) {
  const values = {};
  for (const key of ['START_X', 'START_Y', 'START_HEADING']) {
    const match = source.match(new RegExp('\\b' + key + '\\s*=\\s*([^;]+);'));
    if (!match) return null;
    const parsed = parseStartValue(match[1]);
    if (!parsed) return null;
    values[key] = parsed;
  }
  const heading = values.START_HEADING;
  const headingDeg = heading.kind === 'radians' || heading.kind === 'degrees'
    ? heading.degrees : (Math.abs(heading.value) <= 2 * Math.PI + 0.01 ? heading.value * 180 / Math.PI : heading.value);
  return { x: values.START_X.value, y: values.START_Y.value, headingDeg };
}

function extractRouteStart(source) {
  const match = source.match(new RegExp('super\\(\\s*POSES\\.of\\(\\s*(' + NUMBER_RE + ')\\s*,\\s*(' + NUMBER_RE + ')\\s*,\\s*(' + NUMBER_RE + ')\\s*\\)'));
  return match ? { x: Number(match[1]), y: Number(match[2]), headingDeg: Number(match[3]) } : null;
}

function importedStart() {
  const simple = opmode.value.split('.').at(-1);
  const file = files.find((entry) => entry.name === simple + '.java');
  if (!file) return null;
  let source = file.source;
  const direct = extractStart(source);
  if (direct) return direct;
  const routeNames = [...source.matchAll(/new\s+(\w+)\s*\(\s*\)/g)].map((match) => match[1]);
  for (const routeName of routeNames) {
    const route = files.find((entry) => entry.name === routeName + '.java');
    if (route) {
      const routeStart = extractRouteStart(route.source);
      if (routeStart) return routeStart;
    }
  }
  const seen = new Set();
  let parent = source.match(/\bclass\s+\w+\s+extends\s+(\w+)/);
  while (parent && !seen.has(parent[1])) {
    seen.add(parent[1]);
    const parentFile = files.find((entry) => entry.name === parent[1] + '.java');
    if (!parentFile) break;
    const parentStart = extractStart(parentFile.source) || extractRouteStart(parentFile.source);
    if (parentStart) return parentStart;
    parent = parentFile.source.match(/\bclass\s+\w+\s+extends\s+(\w+)/);
  }
  return null;
}

function currentStart() {
  if (!opmode.value) return null;
  if (files.length) return importedStart();
  return session?.starts?.[opmode.value] ?? null;
}

function formatNumber(value) {
  return String(Number(Number(value).toFixed(2)));
}

function formatPose(start) {
  return '(' + formatNumber(start.x) + ', ' + formatNumber(start.y) + ') in, ' +
    formatNumber(start.headingDeg) + '°';
}

function angleDifference(a, b) {
  return Math.atan2(Math.sin(radians(a - b)), Math.cos(radians(a - b))) * 180 / Math.PI;
}

function updateStartWarning() {
  const warning = byId('start-warning');
  const start = currentStart();
  if (!start) {
    warning.hidden = true;
    warning.textContent = '';
    return;
  }
  const settings = getSettings();
  const mismatch = Math.hypot(settings.x - start.x, settings.y - start.y) > 0.75 ||
    Math.abs(angleDifference(settings.heading, start.headingDeg)) > 2.5;
  if (mismatch) {
    warning.textContent = 'Start warning: field pose (' + formatNumber(settings.x) + ', ' +
      formatNumber(settings.y) + ') in, ' + formatNumber(settings.heading) +
      '° differs from OpMode startingPose() ' + formatPose(start) +
      '. The OpMode initializes its own pose. Choose the OpMode start preset to match.';
    warning.hidden = false;
  } else {
    warning.hidden = true;
    warning.textContent = '';
  }
}

function element(tag, options = {}) {
  const result = document.createElement(tag);
  Object.assign(result, options);
  return result;
}

for (const [index, [label, defaultName]] of devices.entries()) {
  const input = element('input', { type: 'text', value: defaultName, maxLength: 64 });
  input.setAttribute('aria-label', label + ' hardware name');
  names.push(input);
  const row = element('div', { className: 'device' });
  row.append(element('span', { textContent: label }), input);
  if (index < 4) {
    const direction = element('select');
    direction.setAttribute('aria-label', label + ' mounting sign');
    direction.append(new Option('+', '+'), new Option('−', '-'));
    row.append(direction);
    signs.push(direction);
  }
  byId('device-names').append(row);
}

function getSettings() {
  return {
    alliance: byId('alliance').value,
    x: byId('x').valueAsNumber, y: byId('y').valueAsNumber,
    heading: byId('heading').valueAsNumber, width: byId('width').valueAsNumber,
    length: byId('length').valueAsNumber, names: names.map((input) => input.value.trim()),
    polarity: signs.map((input) => input.value).join(''),
    intakePolarity: Number(byId('intake-polarity').value),
    feederOpensLow: byId('feeder-position').value === 'low',
    pollenPortrait: byId('pollen-portrait').value === 'pollen',
  };
}

function preview(settings) {
  const options = { x: 9, y: 72, heading: 0, width: 18, length: 18 };
  for (const key of Object.keys(options)) {
    if (Number.isFinite(settings[key])) options[key] = settings[key];
  }
  const yaw = radians(options.heading);
  const rx = (Math.abs(Math.cos(yaw)) * options.length + Math.abs(Math.sin(yaw)) * options.width) / 2;
  const ry = (Math.abs(Math.sin(yaw)) * options.length + Math.abs(Math.cos(yaw)) * options.width) / 2;
  const pieces = [];
  const flowerPieces = [];
  for (const center of flowers) {
    for (let i = 0; i < 4; i++) {
      flowerPieces.push([center[0], center[1], 0, (i + 0.5) * pollenDiameter]);
    }
  }
  for (let i = 0; i < 4; i++) {
    const redPollen = [(i + .5) * pollenDiameter, pollenDiameter / 2];
    pieces.push([...redPollen, 0, 0], [...mirror(redPollen), 0, 0]);
  }
  return {
    x: clamp(options.x, rx, size - rx), y: clamp(options.y, ry, size - ry),
    t: 0, phase: 'AUTO', yaw, turret: 0, hood: 0, intake: 0, shooter: 0, wheelAngle: 0, intakeAngle: 0,
    hive: 3, cellPollen: 0, cellNectar: 3, tips: 0, pieces, flowerPieces, cargo: [0, 0, 0, 0],
  };
}

function showStatus(label, error = false) {
  status.textContent = label;
  status.dataset.error = String(error);
}

function stopPlayback() {
  playing = false;
  play.textContent = '▶';
  play.setAttribute('aria-label', 'Play replay');
}

function clearReplay() {
  stopPlayback();
  replay = null;
  pointer = 0;
  timeline.value = '0';
  timeline.disabled = true;
  play.disabled = true;
  for (const id of ['score', 'auto', 'teleop', 'hive', 'leave', 'park', 'flower', 'garden', 'cell']) {
    byId(id).textContent = '—';
  }
  byId('breakdown').textContent = 'Score breakdown —';
  byId('log').textContent = 'Run an OpMode to see telemetry, field events and Java diagnostics.';
  showStatus('READY');
  draw();
}

function updateOpModes() {
  const previous = opmode.value;
  const classes = files.length ? importedClasses : (session?.classes ?? []);
  opmode.replaceChildren();
  if (!classes.length) opmode.add(new Option('No @Autonomous class found', ''));
  for (const name of classes) opmode.add(new Option(name.split('.').at(-1), name));
  if (classes.includes(previous)) {
    opmode.value = previous;
  } else {
    const preferred = classes.find((name) => name.split('.').at(-1) === 'PedroPollenShootAndPark') ?? classes[0] ?? '';
    opmode.value = preferred;
  }
  opmode.disabled = classes.length === 0;
  byId('use-team').hidden = !files.length;
  byId('refresh-team').hidden = Boolean(files.length);
  if (opmode.value !== configuredOpMode) {
    const setup = byId('opmode-setup');
    const name = opmode.value.split('.').at(-1);
    if (name === 'PedroPollenShootAndPark') {
      const hardware = ['frontLeftMotor', 'frontRightMotor', 'backLeftMotor', 'backRightMotor',
        'turret', 'shooterSize', 'intake', 'shooter', 'blocker'];
      names.forEach((input, i) => { input.value = hardware[i]; });
      signs.forEach((input, i) => { input.value = i % 2 === 0 ? '-' : '+'; });
      byId('intake-polarity').value = '-1';
      byId('feeder-position').value = 'low';
      byId('pollen-portrait').value = 'pollen';
    }
    const start = currentStart();
    const option = byId('preset-opmode');
    if (start) {
      option.hidden = false;
      option.textContent = 'OpMode start ' + formatPose(start);
      byId('alliance').value = start.x < size / 2 ? 'red' : 'blue';
      byId('preset').value = 'opmode';
      applyPreset();
      setup.textContent = 'OpMode startingPose(): ' + formatPose(start) +
        '. The default preset matches this pose; changing the field pose shows a warning.';
      setup.hidden = false;
    } else {
      option.hidden = true;
      if (byId('preset').value === 'opmode') {
        byId('preset').value = 'side';
        applyPreset();
      }
      setup.hidden = true;
    }
    configuredOpMode = opmode.value;
  }
  updateStartWarning();
  run.disabled = !session || submitted || !opmode.value;
}

async function loadSession() {
  try {
    const response = await fetch('/api/session');
    if (!response.ok) throw new Error('The local server did not provide a session.');
    session = await response.json();
    updateOpModes();
    draw();
  } catch (error) {
    showStatus('SERVER UNAVAILABLE', true);
    byId('log').textContent = error.message;
  }
}

byId('code').addEventListener('change', async ({ target }) => {
  const selected = [...target.files];
  if (!selected.length) return;
  target.value = '';
  try {
    if (selected.length > 50 || selected.reduce((sum, file) => sum + file.size, 0) > 2_500_000) {
      throw new Error('Choose up to 50 Java sources totaling under 2.5 MB.');
    }
    files = await Promise.all(selected.map(async (file) => ({ name: file.name, source: await file.text() })));
    importedClasses = files.flatMap(({ source, name }) => {
      const simple = name.replace(/\.java$/, '');
      if (!/@\s*(?:[\w.]+\.)?Autonomous\b/.test(source) ||
          !/^[A-Za-z_$][\w$]*\.java$/.test(name)) return [];
      const packageName = source.match(/^\s*package\s+([\w.]+)\s*;/m)?.[1];
      return [packageName ? packageName + '.' + simple : simple];
    });
    byId('code-hint').textContent = importedClasses.length ?
      files.length + ' Java source file(s) selected. Only run Java you trust.' :
      'No @Autonomous class found. Include the OpMode’s .java file with its helpers.';
    updateOpModes();
    clearReplay();
  } catch (error) {
    byId('code-hint').textContent = error.message;
  }
});

byId('refresh-team').addEventListener('click', loadSession);

byId('use-team').addEventListener('click', () => {
  files = [];
  importedClasses = [];
  byId('code-hint').textContent = 'Select a Java OpMode from TeamCode or import trusted local sources.';
  updateOpModes();
  clearReplay();
  loadSession();
});

function applyPreset() {
  const preset = byId('preset').value;
  if (preset === 'custom') return;
  if (preset === 'opmode') {
    const start = currentStart();
    if (!start) return;
    byId('x').value = start.x;
    byId('y').value = start.y;
    byId('heading').value = Math.round(start.headingDeg * 100) / 100;
    return;
  }
  const red = byId('alliance').value === 'red';
  const halfLength = byId('length').valueAsNumber / 2 || 9;
  const end = preset === 'end';
  const redPose = end ? [52, halfLength, 90] : [halfLength, 72, 0];
  byId('x').value = red ? redPose[0] : size - redPose[0];
  byId('y').value = red ? redPose[1] : size - redPose[1];
  byId('heading').value = redPose[2] - (red ? 0 : 180);
}

for (const id of ['alliance', 'preset', 'length']) {
  byId(id).addEventListener('change', () => {
    applyPreset();
    updateStartWarning();
    clearReplay();
  });
}
for (const id of ['x', 'y', 'heading', 'width']) {
  byId(id).addEventListener('change', () => {
    if (id !== 'width') byId('preset').value = 'custom';
    updateStartWarning();
    clearReplay();
  });
}
for (const id of ['x', 'y', 'heading']) {
  byId(id).addEventListener('input', updateStartWarning);
}
opmode.addEventListener('change', () => {
  updateOpModes();
  clearReplay();
});

run.addEventListener('click', async () => {
  const settings = getSettings();
  const invalid = ['x', 'y', 'heading', 'width', 'length'].find((id) =>
    !byId(id).validity.valid || !Number.isFinite(settings[id]));
  if (invalid) {
    if (['width', 'length'].includes(invalid)) byId('hardware').open = true;
    byId(invalid).reportValidity();
    byId(invalid).focus();
    return;
  }
  clearReplay();
  submitted = true;
  updateOpModes();
  showStatus('COMPILING & RUNNING');
  byId('log').textContent = session.realtime
    ? 'Running Java. Pedro and Ivy use real-time timers, so this can take about 30 seconds.'
    : 'Running Java…';
  try {
    const response = await fetch('/api/run', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-Simulator-Session': session.token },
      body: JSON.stringify({ className: opmode.value, settings, files }),
    });
    const data = await response.json();
    if (!response.ok) throw new Error(data.error);
    replay = data;
    runSettings = settings;
    timeline.max = data.frames.length - 1;
    timeline.disabled = false;
    play.disabled = false;
    const result = data.result;
    if (!data.error) {
      byId('score').textContent = result.score;
      byId('auto').textContent = result.autoScore;
      byId('teleop').textContent = result.teleopScore;
      byId('hive').textContent = result.tips;
      byId('leave').textContent = result.leave;
      byId('park').textContent = (result.autoPark ?? 0) + (result.teleopPark ?? 0);
      byId('flower').textContent = result.flower;
      byId('garden').textContent = result.garden;
      byId('cell').textContent = result.cell;
      byId('breakdown').textContent = 'LEAVE ' + result.leave +
        ' · AUTO PARK ' + result.autoPark + ' · TELEOP PARK ' + result.teleopPark +
        ' · TIPS ' + result.autoTips + ' AUTO / ' + (result.tips - result.autoTips) + ' TELEOP' +
        ' · FLOWER ' + result.flowerOwned + ' + ' + result.flowerBottom + ' bonus' +
        ' · GARDEN ' + result.gardenPieces + ' pcs · CELL ' + result.cellPieces + ' pcs' +
        (result.nectarEntered ? ' · NECTAR IN ' + result.nectarEntered : '') +
        (result.g410Violations ? ' · G410 x' + result.g410Violations : '');
    }
    const output = [...data.events, data.error, data.console].filter(Boolean).join('\n');
    byId('log').textContent = output;
    showStatus(data.error ? 'OPMODE ERROR' : 'REPLAY READY', Boolean(data.error));
    draw();
    if (!data.error) startPlayback();
  } catch (error) {
    showStatus('RUN FAILED', true);
    byId('log').textContent = error.message;
  } finally {
    submitted = false;
    updateOpModes();
  }
});

function frameIndexAt(time) {
  let low = 0, high = replay.frames.length - 1;
  while (low < high) {
    const middle = Math.ceil((low + high) / 2);
    if (replay.frames[middle].t <= time + 1e-6) low = middle;
    else high = middle - 1;
  }
  return low;
}

function startPlayback() {
  if (!replay || playing) return;
  if (pointer >= replay.frames.length - 1) pointer = 0;
  playing = true;
  play.textContent = '❚❚';
  play.setAttribute('aria-label', 'Pause replay');
  playbackBaseTime = replay.frames[pointer]?.t ?? 0;
  playbackStartedAt = performance.now();
  requestAnimationFrame(animate);
}

function animate(now) {
  if (!playing || !replay) return;
  const lastTime = replay.frames[replay.frames.length - 1].t;
  const speed = Number(byId('speed').value);
  const time = playbackBaseTime + (now - playbackStartedAt) * speed / 1000;
  const next = frameIndexAt(Math.min(time, lastTime));
  if (next !== pointer) {
    pointer = next;
    timeline.value = String(pointer);
    draw();
  }
  if (time < lastTime) requestAnimationFrame(animate);
  else {
    pointer = replay.frames.length - 1;
    timeline.value = String(pointer);
    draw();
    stopPlayback();
  }
}

play.addEventListener('click', () => playing ? stopPlayback() : startPlayback());
timeline.addEventListener('input', () => {
  stopPlayback();
  pointer = Number(timeline.value);
  draw();
});
byId('speed').addEventListener('change', () => {
  if (playing && replay) {
    playbackBaseTime = replay.frames[pointer]?.t ?? 0;
    playbackStartedAt = performance.now();
  }
});

function showCad(model, builtIn = false) {
  cadModel = model;
  mapping = Object.create(null);
  mainRobotTop = undefined;
  byId('model-name').textContent = builtIn ? 'Main Robot' : cadModel.name;
  if (builtIn) {
    const [length, width, height] = model.dimensions.map((meters) => (meters / metersPerInch).toFixed(1));
    byId('cad-info').textContent = 'CAD envelope ' + length + ' × ' + width + ' × ' + height +
      ' in. Collision footprint is set in Hardware configuration.';
  } else {
    byId('cad-info').textContent = cadModel.parts.length + ' part(s) · ' +
      cadModel.triangleCount.toLocaleString() + ' triangles';
  }
  const partList = byId('parts');
  partList.replaceChildren();
  for (const part of cadModel.parts) {
    const name = part.name.toLowerCase();
    const exactRole = cadRolePatterns.find(([, pattern]) => pattern.test(name))?.[0];
    const importedRole = builtIn ? undefined : importedRolePatterns.find(([, pattern]) => pattern.test(name))?.[0];
    mapping[part.id] = exactRole ?? importedRole ?? 'chassis';
    const label = element('label', { className: 'part', textContent: part.name });
    const select = element('select');
    for (const [key, title] of Object.entries(cadRoleLabels)) select.add(new Option(title, key));
    select.value = mapping[part.id];
    select.addEventListener('change', () => {
      mapping[part.id] = select.value;
      draw();
    });
    label.append(select);
    partList.append(label);
  }
  byId('mapping').hidden = false;
  byId('generic').hidden = false;
  byId('default-robot').hidden = builtIn;
  if (builtIn) mainRobotTop = renderRobotTop(model);
  draw();
}

function renderRobotTop(model) {
  const canvas = document.createElement('canvas');
  canvas.width = 320;
  canvas.height = 320;
  const scale = 288;
  drawCad(canvas.getContext('2d'), model, { yaw: 0, top: true, scale, sourceColors: true });
  return {
    canvas,
    width: model.extents[0] * scale,
    height: model.extents[1] * scale,
    lengthInches: model.dimensions[0] / metersPerInch,
    widthInches: model.dimensions[1] / metersPerInch,
    heightInches: model.dimensions[2] / metersPerInch,
  };
}

async function showMainRobot() {
  const request = ++modelRequest;
  byId('cad-info').textContent = 'Loading Main Robot…';
  try {
    const response = await fetch('/assets/main-robot.glb');
    if (!response.ok) throw new Error('Main Robot asset unavailable. You can import a CAD mesh.');
    const buffer = await response.arrayBuffer();
    const model = await loadCad({
      name: 'Main Robot.glb',
      size: buffer.byteLength,
      arrayBuffer: async () => buffer,
    });
    if (request === modelRequest) showCad(model, true);
  } catch (error) {
    if (request === modelRequest) byId('cad-info').textContent = error.message;
  }
}

byId('default-robot').addEventListener('click', showMainRobot);

byId('cad').addEventListener('change', async ({ target }) => {
  const [file] = target.files;
  target.value = '';
  if (!file) return;
  const request = ++modelRequest;
  byId('cad-info').textContent = 'Reading model…';
  try {
    const model = await loadCad(file);
    if (request === modelRequest) showCad(model);
  } catch (error) {
    if (request === modelRequest) byId('cad-info').textContent = error.message;
  }
});

byId('generic').addEventListener('click', () => {
  modelRequest++;
  cadModel = null;
  mainRobotTop = undefined;
  byId('generic').hidden = true;
  byId('default-robot').hidden = false;
  byId('mapping').hidden = true;
  byId('model-name').textContent = 'Generic mecanum';
  byId('cad-info').textContent = 'STL, OBJ or GLB · Import an exported mesh.';
  draw();
});
byId('orbit').addEventListener('input', draw);

function disk(context, x, y, radius, color) {
  context.fillStyle = color;
  context.beginPath();
  context.arc(x, y, radius, 0, Math.PI * 2);
  context.fill();
}

function line(context, points, color, width) {
  context.strokeStyle = color;
  context.lineWidth = width;
  context.beginPath();
  points.forEach(([x, y], index) => index ? context.lineTo(x, y) : context.moveTo(x, y));
  context.stroke();
}

function bounds(context, x, y, width, height, fill, stroke) {
  context.fillStyle = fill;
  context.fillRect(x, y, width, height);
  if (stroke) {
    context.strokeStyle = stroke;
    context.lineWidth = .35;
    context.strokeRect(x, y, width, height);
  }
}

function loadingZone(rect, color, edge) {
  const [x, y, width, height] = rect;
  bounds(ctx, x, y, width, height, color, edge);
  ctx.save();
  ctx.translate(x + width / 2, y + height / 2);
  ctx.rotate(-Math.PI / 2);
  ctx.fillStyle = edge;
  ctx.font = '600 2.25px system-ui';
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText('LOADING', 0, 0);
  ctx.restore();
}

function target(frame, alliance) {
  // Upward-facing CELL opening center from the official BIOBUZZ field CAD.
  // Blue: scoring side (+Y). Red: audience side (-Y). Each tip swings the paired
  // CELL up on the opposite side of the same HIVE.
  const red = alliance === 'red';
  const flipped = ((frame?.tips ?? 0) % 2) === 1;
  if (red) return flipped ? [59.192, 88.623] : [59.292, 55.377];
  return flipped ? [84.808, 55.377] : [84.708, 88.623];
}

function drawHiveOpeningTop(alliance, active, countLabel, flipped = false) {
  const [cx, cy] = target({ tips: flipped ? 1 : 0 }, alliance);
  const blue = alliance === 'blue';
  const normalY = (blue ? 0.872 : -0.872) * (flipped ? -1 : 1);
  const ky = -Math.sign(normalY) * 0.4895;
  const backShift = normalY * 11;
  const hs = [-9.95, 9.95, 9.95, 0, -9.95];
  const ks = [-4.58, -4.58, 2.8, 9.32, 2.8];
  const front = hs.map((h, index) => [cx + h, size - (cy + ks[index] * ky)]);
  const back = front.map(([x, canvasY]) => [x, canvasY + backShift]);
  const trace = (points) => {
    ctx.beginPath();
    points.forEach(([x, canvasY], index) => index ? ctx.lineTo(x, canvasY) : ctx.moveTo(x, canvasY));
    ctx.closePath();
  };
  trace(back);
  ctx.fillStyle = active ? (blue ? 'rgba(102, 158, 226, .22)' : 'rgba(224, 112, 98, .22)') : 'rgba(100, 112, 108, .12)';
  ctx.fill();
  ctx.strokeStyle = active ? (blue ? 'rgba(143, 199, 255, .45)' : 'rgba(255, 154, 145, .45)') : 'rgba(160, 170, 165, .35)';
  ctx.lineWidth = .35;
  ctx.stroke();
  for (let i = 0; i < 5; i++) {
    const next = (i + 1) % 5;
    ctx.beginPath();
    ctx.moveTo(front[i][0], front[i][1]);
    ctx.lineTo(back[i][0], back[i][1]);
    ctx.lineTo(back[next][0], back[next][1]);
    ctx.strokeStyle = active ? 'rgba(189, 165, 255, .38)' : 'rgba(140, 150, 146, .24)';
    ctx.stroke();
  }
  trace(front);
  ctx.fillStyle = active ? (blue ? 'rgba(104, 160, 230, .18)' : 'rgba(225, 115, 100, .18)') : 'rgba(90, 104, 99, .10)';
  ctx.fill();
  ctx.strokeStyle = active ? '#c8b1ff' : 'rgba(160, 150, 178, .55)';
  ctx.lineWidth = active ? .75 : .45;
  ctx.stroke();
  ctx.save();
  ctx.fillStyle = active ? (blue ? '#cfe4ff' : '#ffe0da') : 'rgba(210, 200, 220, .65)';
  ctx.font = active ? '700 2.2px system-ui' : '600 2px system-ui';
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText(countLabel, cx, size - cy);
  ctx.restore();
}

function drawField(frame, settings) {
  const scale = 4;
  const originX = (field.width - size * scale) / 2;
  const originY = (field.height - size * scale) / 2;
  ctx.clearRect(0, 0, field.width, field.height);
  ctx.save();
  ctx.translate(originX, originY);
  ctx.scale(scale, scale);
  bounds(ctx, 0, 0, size, size, '#273530');
  for (let ix = 0; ix < 6; ix++) {
    for (let iy = 0; iy < 6; iy++) {
      bounds(ctx, ix * 24, iy * 24, 24, 24, (ix + iy) % 2 ? '#25352f' : '#2b3a34', '#384841');
    }
  }
  bounds(ctx, 0, 0, 72, size, '#bd584d0c');
  bounds(ctx, 72, 0, 72, size, '#4a83da10');
  line(ctx, [[72, 0], [72, size]], '#b5c6b378', .4);
  ctx.strokeStyle = '#71877b';
  ctx.lineWidth = 1.25;
  ctx.strokeRect(0, 0, size, size);
  const [bx, by, bw, bh] = blueLoading;
  loadingZone([bx, size - by - bh, bw, bh], '#254778', '#82b9fa');
  loadingZone([0, by, bw, bh], '#59352e', '#fea79a');
  for (const [index, [x, y, w, h]] of gardens.entries()) {
    bounds(ctx, x, size - y - h, w, h, index ? '#dc6b60' : '#639ce2');
  }
  for (const [x, y] of flowers) {
    disk(ctx, x, size - y, 3.7, '#71795a');
    disk(ctx, x, size - y, 2.6, '#2c372a');
  }
  for (const x of [47, 96]) bounds(ctx, x, 52.5, 1.4, 39, '#8f9b8b');
  line(ctx, [[48, 72], [96, 72]], '#91a08a8f', .55);
  for (const opposite of [false, true]) {
    const alliance = opposite ? (settings.alliance === 'red' ? 'blue' : 'red') : settings.alliance;
    const pollen = opposite ? 0 : (frame.cellPollen ?? 0);
    const nectar = opposite ? 3 : (frame.cellNectar ?? (frame.tips ? 0 : 3));
    const flipped = !opposite && ((frame.tips ?? 0) % 2 === 1);
    drawHiveOpeningTop(alliance, !opposite, opposite ? '3N' : `${pollen}P/${nectar}N`, flipped);
  }
  if (replay && pointer > 0) {
    line(ctx, replay.frames.slice(0, pointer + 1).map(({ x, y }) => [x, size - y]), '#a8efc8b0', .55);
  }
  for (const [x, y, kind, height] of frame.pieces) {
    const radius = kind ? 1.7 : pollenDiameter / 2;
    if (height) disk(ctx, x, size - y, radius + height / 34, '#fef3b45a');
    disk(ctx, x, size - y, radius, pieceColors[kind]);
  }
  for (const [x, y, kind, height] of frame.flowerPieces ?? []) {
    const radius = kind ? 1.7 : pollenDiameter / 2;
    ctx.globalAlpha = 0.9;
    disk(ctx, x, size - y, radius * (0.75 + Math.min(height, 16) / 42), pieceColors[kind]);
    ctx.globalAlpha = 1;
  }

  ctx.save();
  ctx.translate(frame.x, size - frame.y);
  ctx.rotate(-frame.yaw);
  const length = Number.isFinite(settings.length) ? clamp(settings.length, 8, 24) : 18;
  const width = Number.isFinite(settings.width) ? clamp(settings.width, 8, 24) : 18;
  const viewColor = '#a4d9a623';
  ctx.beginPath();
  ctx.moveTo(length / 2 - 2, 0);
  ctx.arc(length / 2 - 2, 0, 26, -radians(31), radians(31));
  ctx.closePath();
  ctx.fillStyle = viewColor;
  ctx.fill();
  bounds(ctx, -length / 2, -width / 2, length, width, '#17251d', '#dce9cd');
  if (mainRobotTop) {
    const { canvas, width: imageWidth, height: imageHeight, lengthInches, widthInches } = mainRobotTop;
    ctx.drawImage(canvas, (canvas.width - imageWidth) / 2, (canvas.height - imageHeight) / 2,
      imageWidth, imageHeight, -lengthInches / 2, -widthInches / 2, lengthInches, widthInches);
    ctx.strokeStyle = '#dce9cd';
    ctx.lineWidth = .45;
    ctx.strokeRect(-length / 2, -width / 2, length, width);
    line(ctx, [[lengthInches / 2 - 1.1, -1.5], [lengthInches / 2 + 1.1, 0],
      [lengthInches / 2 - 1.1, 1.5]], '#dce9cd', .5);
  } else {
    drawGenericFieldRobot(frame, length, width);
  }
  ctx.restore();
  ctx.restore();

  ctx.fillStyle = '#8ca197';
  ctx.font = '12px system-ui';
  ctx.textAlign = 'center';
  ctx.fillText('AUDIENCE SIDE', field.width / 2, field.height - 13);
  ctx.fillStyle = '#ff9789';
  ctx.fillText('RED', originX + 31, 23);
  ctx.fillStyle = '#8abcff';
  ctx.fillText('BLUE', field.width - originX - 31, 23);
}

function drawGenericFieldRobot(frame, length, width) {
  bounds(ctx, -length / 2 + 1, -width / 2 + 2.5, length - 2, width - 5, '#587468');
  for (const forward of [-1, 1]) {
    for (const side of [-1, 1]) {
      const x = forward * (length / 2 - 3);
      const y = side * (width / 2 - 1.5);
      bounds(ctx, x - 2, y - 1, 4, 2, '#0e1815');
      line(ctx, [[x - 1, y - .8], [x + .1, y + .8]], '#a8b5a9', .25);
    }
  }
  bounds(ctx, length / 2 - 2, -width / 2 + 2, 1.3, width - 4, frame.intake > .1 ? '#ffc661' : '#d58b50');
  bounds(ctx, length / 2 - 4, -1.65, 2, 3.3, '#a7e2ae');
  ctx.rotate(-frame.turret);
  disk(ctx, 0, 0, 4.35, '#a4b7ab');
  disk(ctx, 0, 0, 3.15, '#31463c');
  bounds(ctx, 0, -1.5, 6, 3, frame.shooter > .32 ? '#ddf680' : '#98a590');
}

function drawGeneric(frame, yaw) {
  const cos = Math.cos(yaw);
  const sin = Math.sin(yaw);
  const project = (x, y, z) => [320 + (x * cos - y * sin) * 11,
    237 + (x * sin + y * cos) * 4.5 - z * 9];
  function face(vertices, color, edge = '#111c17') {
    modelCtx.beginPath();
    vertices.forEach((vertex, i) => {
      const screen = project(...vertex);
      if (i) modelCtx.lineTo(...screen);
      else modelCtx.moveTo(...screen);
    });
    modelCtx.closePath();
    modelCtx.fillStyle = color;
    modelCtx.fill();
    modelCtx.strokeStyle = edge;
    modelCtx.lineWidth = 1.5;
    modelCtx.stroke();
  }
  function box(x, y, z, w, d, h, color, turn = 0) {
    const points = [[-w / 2, -d / 2], [w / 2, -d / 2], [w / 2, d / 2], [-w / 2, d / 2]]
      .map(([dx, dy]) => [x + dx * Math.cos(turn) - dy * Math.sin(turn),
        y + dx * Math.sin(turn) + dy * Math.cos(turn)]);
    for (let i = 0; i < 4; i++) {
      const a = points[i];
      const b = points[(i + 1) % 4];
      face([[...a, z], [...b, z], [...b, z + h], [...a, z + h]], i % 2 ? '#46584d' : '#2e4036');
    }
    face(points.map((point) => [...point, z + h]), color);
  }

  modelCtx.fillStyle = '#111c17a0';
  modelCtx.beginPath();
  modelCtx.ellipse(320, 254, 146, 44, 0, 0, Math.PI * 2);
  modelCtx.fill();
  const wheels = [-5.5, 5.5].flatMap((x) => [-8.2, 8.2].map((y) => [x, y]));
  wheels.sort((a, b) => project(...a, 0)[1] - project(...b, 0)[1]);
  for (const [x, y] of wheels) {
    box(x, y, 0, 4.3, 2.1, 3.1, '#263e34');
    for (let i = -1; i <= 1; i++) {
      box(x + i * 1.25 + Math.sin(frame.wheelAngle) * .32, y, 3.1, .6, 1.7, .2, '#95a79b', y > 0 ? -.35 : .35);
    }
  }
  box(0, 0, 1.7, 16, 14.2, 2.4, '#889d92');
  box(0, 0, 4.1, 14.3, 12.4, .25, '#395a4c');
  box(7.7, 0, 2, 1.25, 13.3, 1.0, '#e4a455');
  for (let i = -5; i <= 5; i++) {
    box(7.7 + Math.sin(frame.intakeAngle) * .28, i * 1.09, 3, 1.1, .38, .28, '#ffcc73');
  }
  box(5.7, 0, 4.35, 1.1, 2.1, 3.5, '#98ac9f');
  box(5.7, 0, 7.85, 1.6, 3.3, .8, '#b6dca5');
  box(-1.4, 0, 4.35, 7.7, 7.7, .95, '#94ac9f', frame.turret);
  const angle = frame.turret;
  box(-1.4, 0, 5.3, 6.7, 5.8, 3.1, '#487e65', angle);
  box(-1.4 + 1.2 * Math.cos(angle), 1.2 * Math.sin(angle), 8.4,
    4.8, 5.5, frame.hood >= .5 ? 2.4 : 1.2, '#d1e783', angle);
}

function draw() {
  const settings = replay ? runSettings : getSettings();
  const frame = replay?.frames[pointer] ?? preview(settings);
  if (fieldView === '3d') {
    field3d.hidden = false;
    field.hidden = true;
    drawReplay3D(field3d, {
      frame, replay, settings, view: view3d,
      opening: replay?.opening,
      robotHeight: mainRobotTop?.heightInches ?? 10,
      robot: cadModel ? {
        model: cadModel, mapping, sourceColors: Boolean(mainRobotTop),
      } : null,
    });
  } else {
    field.hidden = false;
    field3d.hidden = true;
    drawField(frame, settings);
  }
  const orbit = radians(Number(byId('orbit').value));
  modelCtx.clearRect(0, 0, robot.width, robot.height);
  if (cadModel) {
    const [frontLeft, frontRight, backLeft, backRight] = frame.wheelAngles ?? Array(4).fill(frame.wheelAngle);
    drawCad(modelCtx, cadModel, {
      yaw: orbit, mapping, sourceColors: Boolean(mainRobotTop), positions: {
        wheel: frame.wheelAngle, frontLeft, frontRight, backLeft, backRight, intake: frame.intakeAngle,
        shooter: frame.shooterAngle, feeder: frame.feederOpen ? .62 : 0,
        turret: frame.turret, hood: frame.hood >= .5 ? .45 : 0,
      },
    });
  } else {
    drawGeneric(frame, orbit);
  }
  const phase = frame.phase ?? (frame.t <= 30 ? 'AUTO' : frame.t < 38 ? 'TRANSITION' : 'TELEOP');
  byId('time').textContent = phase + ' ' + frame.t.toFixed(1).padStart(5, '0') + ' s';
  byId('pose').textContent = 'Pose ' + frame.x.toFixed(1) + ', ' + frame.y.toFixed(1) + ' in · ' +
    Math.round(frame.yaw / Math.PI * 180) + '°';
  const pollen = frame.cargo.filter((kind) => kind === 0).length;
  byId('cargo').textContent = 'Cargo ' + pollen + ' pollen / ' + (frame.cargo.length - pollen) + ' nectar';
  byId('hood').textContent = 'Hood ' + (frame.hood >= .5 ? 'nectar' : 'pollen');
  const [tx, ty] = target(frame, settings.alliance);
  const mount = (Number.isFinite(settings.length) ? settings.length : 18) / 2 - 2;
  const dx = tx - frame.x - Math.cos(frame.yaw) * mount;
  const dy = ty - frame.y - Math.sin(frame.yaw) * mount;
  const angle = frame.yaw - Math.atan2(dy, dx);
  const offset = Math.atan2(Math.sin(angle), Math.cos(angle)) * 180 / Math.PI;
  const visible = Math.abs(offset) <= 31 && Math.hypot(dx, dy) <= 132;
  if (settings.pollenPortrait) {
    byId('camera').textContent = frame.pollenVision
      ? 'Limelight pollen · ' + frame.pollenVision[1].toFixed(1) + '° horizontal'
      : (replay ? 'Limelight no pollen target' : 'Limelight pollen pipeline');
  } else {
    byId('camera').textContent = visible ? 'Limelight ' + offset.toFixed(1) + '° tx' : 'Limelight no target';
  }
}

function setFieldView(view) {
  fieldView = view;
  const is3d = view === '3d';
  byId('view-3d').setAttribute('aria-pressed', String(is3d));
  byId('view-top').setAttribute('aria-pressed', String(!is3d));
  byId('view-hint').hidden = !is3d;
  byId('reset-view').hidden = !is3d;
  draw();
}

function resetView() {
  Object.assign(view3d, defaultView3d);
  draw();
}

byId('view-3d').addEventListener('click', () => setFieldView('3d'));
byId('view-top').addEventListener('click', () => setFieldView('top'));
byId('reset-view').addEventListener('click', resetView);

let drag = null;
field3d.addEventListener('contextmenu', (event) => {
  if (fieldView === '3d') event.preventDefault();
});
field3d.addEventListener('pointerdown', (event) => {
  if (fieldView !== '3d' || (event.button !== 0 && event.button !== 2)) return;
  if (event.button === 2) event.preventDefault();
  drag = { id: event.pointerId, x: event.clientX, y: event.clientY,
    mode: event.button === 2 ? 'pan' : 'orbit' };
  field3d.setPointerCapture?.(event.pointerId);
  field3d.classList.add('dragging');
  field3d.classList.toggle('panning', drag.mode === 'pan');
});
field3d.addEventListener('pointermove', (event) => {
  if (!drag || drag.id !== event.pointerId || fieldView !== '3d') return;
  const dx = event.clientX - drag.x;
  const dy = event.clientY - drag.y;
  drag.x = event.clientX;
  drag.y = event.clientY;
  if (drag.mode === 'pan') {
    const rect = field3d.getBoundingClientRect();
    const scaleX = rect.width > 0 ? field3d.width / rect.width : 1;
    const scaleY = rect.height > 0 ? field3d.height / rect.height : 1;
    const settings = replay ? runSettings : getSettings();
    panReplay3D(view3d, dx * scaleX, dy * scaleY, field3d, replay?.opening, settings.alliance);
  } else {
    view3d.azimuth -= dx * .008;
    view3d.elevation = clamp(view3d.elevation + dy * .006, .16, 1.45);
  }
  draw();
});
function endDrag(event) {
  if (!drag || (event && drag.id !== event.pointerId)) return;
  drag = null;
  field3d.classList.remove('dragging', 'panning');
}
field3d.addEventListener('pointerup', endDrag);
field3d.addEventListener('pointercancel', endDrag);
field3d.addEventListener('lostpointercapture', endDrag);
field3d.addEventListener('wheel', (event) => {
  if (fieldView !== '3d') return;
  event.preventDefault();
  view3d.zoom = clamp(view3d.zoom * Math.exp(-event.deltaY * .0012), .55, 2.6);
  draw();
}, { passive: false });
field3d.addEventListener('dblclick', resetView);
field3d.addEventListener('keydown', (event) => {
  if (fieldView !== '3d') return;
  const actions = {
    ArrowLeft: () => { view3d.azimuth += .12; },
    ArrowRight: () => { view3d.azimuth -= .12; },
    ArrowUp: () => { view3d.elevation = clamp(view3d.elevation + .08, .16, 1.45); },
    ArrowDown: () => { view3d.elevation = clamp(view3d.elevation - .08, .16, 1.45); },
    '+': () => { view3d.zoom = clamp(view3d.zoom * 1.12, .55, 2.6); },
    '=': () => { view3d.zoom = clamp(view3d.zoom * 1.12, .55, 2.6); },
    '-': () => { view3d.zoom = clamp(view3d.zoom / 1.12, .55, 2.6); },
    '0': resetView,
  };
  const action = actions[event.key];
  if (!action) return;
  event.preventDefault();
  action();
  draw();
});

draw();
loadSession();
showMainRobot();
