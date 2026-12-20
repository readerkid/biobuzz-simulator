import { loadCad, drawCad } from './cad.js';
import { drawReplay3D, panReplay3D } from './replay3d.js';
import { runInBrowser } from './browser-runner.js';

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
  ['Front left', 'frontLeft', 'drive'], ['Front right', 'frontRight', 'drive'],
  ['Back left', 'backLeft', 'drive'], ['Back right', 'backRight', 'drive'],
  ['Turret', 'turret', 'motor'], ['Hood', 'hood', 'servo'],
  ['Intake', 'intake', 'motor'], ['Shooter', 'shooter', 'motor'], ['Feed', 'feeder', 'servo'],
];
const genericNames = ['frontLeft', 'frontRight', 'backLeft', 'backRight', 'turret', 'hood', 'intake', 'shooter', 'feeder'];
const teamNames = ['frontLeftMotor', 'frontRightMotor', 'backLeftMotor', 'backRightMotor', 'turret', 'shooterSize', 'intake', 'shooter', 'blocker'];
const teamOrientations = '-+-+++-++';
const orientationDefaults = '+++++++++';
const motorPresets = [
  { id: 'gobilda312', label: 'goBILDA 312 RPM (default)', short: 'goBILDA 312 RPM', rpm: 312, ticks: 537.7 },
  { id: 'gobilda435', label: 'goBILDA 435 RPM', short: 'goBILDA 435 RPM', rpm: 435, ticks: 384.5 },
  { id: 'gobilda223', label: 'goBILDA 223 RPM', short: 'goBILDA 223 RPM', rpm: 223, ticks: 751.8 },
  { id: 'gobilda117', label: 'goBILDA 117 RPM', short: 'goBILDA 117 RPM', rpm: 117, ticks: 1425.1 },
  { id: 'gobilda60', label: 'goBILDA 60 RPM', short: 'goBILDA 60 RPM', rpm: 60, ticks: 2786.2 },
  { id: 'gobilda1150', label: 'goBILDA 1150 RPM', short: 'goBILDA 1150 RPM', rpm: 1150, ticks: 145.1 },
  { id: 'gobilda1620', label: 'goBILDA 1620 RPM', short: 'goBILDA 1620 RPM', rpm: 1620, ticks: 103.8 },
  { id: 'revhd20', label: 'REV HD Hex 20:1 (300 RPM)', short: 'REV HD Hex 20:1', rpm: 300, ticks: 560 },
  { id: 'revhd40', label: 'REV HD Hex 40:1 (150 RPM)', short: 'REV HD Hex 40:1', rpm: 150, ticks: 1120 },
  { id: 'revcorehex', label: 'REV Core Hex (125 RPM)', short: 'REV Core Hex', rpm: 125, ticks: 288 },
  { id: 'neverest20', label: 'NeveRest Orbital 20 (344 RPM)', short: 'NeveRest Orbital 20', rpm: 344, ticks: 537.6 },
  { id: 'custom', label: 'Custom motor…', short: 'Custom motor', rpm: NaN, ticks: NaN },
];
const motorPresetById = new Map(motorPresets.map((preset) => [preset.id, preset]));
const DEFAULT_MOTOR_TYPE = 'gobilda312';
const DRIVE_REFERENCE_RPM = 312.44;
const HARDWARE_STORAGE_KEY = 'biobuzz.hardware.v1';
const CAD_ROLES_STORAGE_KEY = 'biobuzz.cad-roles.v1';
const CAD_UNITS = [
  { id: 'auto', label: 'Auto-detect' },
  { id: 'm', label: 'Meters (m)', meters: 1 },
  { id: 'cm', label: 'Centimeters (cm)', meters: 0.01 },
  { id: 'mm', label: 'Millimeters (mm)', meters: 0.001 },
  { id: 'in', label: 'Inches (in)', meters: 0.0254 },
];
const CAD_UNIT_METERS = Object.fromEntries(CAD_UNITS.filter((unit) => unit.meters)
  .map((unit) => [unit.id, unit]));
const MOTOR_ROLE = [true, true, true, true, true, false, true, true, false];
const layoutShort = { x: 'Mecanum X', o: 'Mecanum O', tank: 'Tank' };
const deviceRoles = devices.map(([, key]) => key);
const cadRoleLabels = {
  frontLeft: 'Front left drive', frontRight: 'Front right drive',
  backLeft: 'Back left drive', backRight: 'Back right drive',
  turret: 'Turret motor', intake: 'Intake motor', shooter: 'Shooter motor',
  hood: 'Hood servo', feeder: 'Feed servo',
  wheel: 'All wheels (shared)', vision: 'Limelight', chassis: 'Fixed',
};
const roleGroups = [
  ['Drive motors', ['frontLeft', 'frontRight', 'backLeft', 'backRight']],
  ['Mechanism motors', ['turret', 'intake', 'shooter']],
  ['Servos', ['hood', 'feeder']],
  ['Other', ['wheel', 'vision', 'chassis']],
];
const cadRolePatterns = [
  ['frontLeft', /^front left wheel$/], ['frontRight', /^front right wheel$/],
  ['backLeft', /^back left wheel$/], ['backRight', /^back right wheel$/],
  ['intake', /^(intake|transfer) roller\b/], ['shooter', /^shooter flywheel\b/],
  ['turret', /^turret stage\b/], ['hood', /^shooter hood\b/], ['feeder', /^feed blocker\b/],
  ['vision', /^limelight\b/],
];
// Keyword guesses for an imported CAD file. Hood is checked before shooter so
// "Shooter Hood" goes to the hood servo, and "Front Left Wheel" gets its own
// drive motor before the generic wheel rule matches.
const importedRolePatterns = [
  ['frontLeft', /(?<![a-z])(?:front[\s_-]*left|left[\s_-]*front|fl[\s_-]*(?:wheel|drive|motor))(?![a-z])/],
  ['frontRight', /(?<![a-z])(?:front[\s_-]*right|right[\s_-]*front|fr[\s_-]*(?:wheel|drive|motor))(?![a-z])/],
  ['backLeft', /(?<![a-z])(?:(?:back|rear)[\s_-]*left|left[\s_-]*(?:back|rear)|bl[\s_-]*(?:wheel|drive|motor))(?![a-z])/],
  ['backRight', /(?<![a-z])(?:(?:back|rear)[\s_-]*right|right[\s_-]*(?:back|rear)|br[\s_-]*(?:wheel|drive|motor))(?![a-z])/],
  ['hood', /(?<![a-z])hood(?![a-z])/],
  ['feeder', /(?<![a-z])(?:feed[\s_-]*blocker|blocker|feeder|feed[\s_-]*gate)(?![a-z])/],
  ['vision', /(?<![a-z])(?:limelight|camera|vision)(?![a-z])/],
  ['turret', /(?<![a-z])turret(?![a-z])/],
  ['intake', /(?<![a-z])(?:intake|roller|transfer)(?![a-z])/],
  ['shooter', /(?<![a-z])(?:shooter|flywheel|launcher)(?![a-z])/],
  ['wheel', /(?<![a-z])(?:wheel|wheels|mecanum)(?![a-z])/],
];
const names = [];
const orientations = [];
const typeSelects = devices.map(() => null);
const customRpmInputs = devices.map(() => null);
const customTicksInputs = devices.map(() => null);
const customBoxes = devices.map(() => null);
const deviceCad = devices.map(() => null);
const partSelects = [];
let hardwareLocked = false;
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
let robotTop;
let cadUnits = 'auto';
let modelPreviewKey = '';
let modelPreviewModel = null;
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

function importedFile(simple, packageName) {
  const named = files.filter((entry) => entry.name === simple + '.java');
  if (packageName === undefined) return named[0] ?? null;
  return named.find((entry) =>
    (entry.source.match(/^\s*package\s+([\w.]+)\s*;/m)?.[1] ?? '') === packageName) ?? named[0] ?? null;
}

function importedStart() {
  const full = opmode.value;
  const simple = full.split('.').at(-1);
  const packageName = full.includes('.') ? full.slice(0, -(simple.length + 1)) : '';
  const file = importedFile(simple, packageName);
  if (!file) return null;
  let source = file.source;
  const direct = extractStart(source);
  if (direct) return direct;
  const routeNames = [...source.matchAll(/new\s+(\w+)\s*\(\s*\)/g)].map((match) => match[1]);
  for (const routeName of routeNames) {
    const route = importedFile(routeName, packageName) ?? importedFile(routeName);
    if (route) {
      const routeStart = extractRouteStart(route.source);
      if (routeStart) return routeStart;
    }
  }
  const seen = new Set();
  let parent = source.match(/\bclass\s+\w+\s+extends\s+(\w+)/);
  while (parent && !seen.has(parent[1])) {
    seen.add(parent[1]);
    const parentFile = importedFile(parent[1]);
    if (!parentFile) break;
    const parentStart = extractStart(parentFile.source) || extractRouteStart(parentFile.source);
    if (parentStart) return parentStart;
    parent = parentFile.source.match(/\bclass\s+\w+\s+extends\s+(\w+)/);
  }
  return null;
}

function currentStart() {
  if (!opmode.value) return null;
  // Imported files that borrow a TeamCode helper can still use the TeamCode start.
  if (files.length) return importedStart() ?? session?.starts?.[opmode.value] ?? null;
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

function buildHardwareRows() {
  const container = byId('device-names');
  container.replaceChildren();
  let group = null;
  for (const [index, [label, defaultName, kind]] of devices.entries()) {
    if (index === 0 || index === 4) {
      group = element('div', { className: 'hw-group' });
      group.append(element('h3', { textContent: index === 0 ? 'Drive motors' : 'Mechanisms' }));
      container.append(group);
    }
    const roleLabel = kind === 'servo' ? label + ' servo' : label;
    const row = element('div', { className: 'device-row' });
    row.dataset.role = String(index);
    const top = element('div', { className: 'device-top' });
    top.append(element('span', { className: 'device-label', textContent: label }));
    if (kind === 'servo') top.append(element('span', { className: 'device-tag', textContent: 'Servo' }));
    const orientation = element('select', { className: 'orientation' });
    orientation.append(new Option('Normal (+)', '+'), new Option('Reversed (−)', '-'));
    orientation.value = '+';
    orientation.setAttribute('aria-label', roleLabel + ' orientation');
    orientation.title = 'Choose Reversed if the OpMode reverses this motor, so + still drives forward.';
    orientations.push(orientation);
    top.append(orientation);

    const controls = element('div', { className: kind === 'servo' ? 'device-controls single' : 'device-controls' });
    const input = element('input', { type: 'text', value: defaultName, maxLength: 64, className: 'device-name' });
    input.setAttribute('aria-label', roleLabel + ' hardware name');
    names.push(input);
    controls.append(input);
    row.append(top, controls);

    if (kind !== 'servo') {
      const type = element('select', { className: 'motor-type' });
      for (const preset of motorPresets) type.append(new Option(preset.label, preset.id));
      type.value = DEFAULT_MOTOR_TYPE;
      type.dataset.previous = DEFAULT_MOTOR_TYPE;
      type.setAttribute('aria-label', label + ' motor type');
      typeSelects[index] = type;
      controls.append(type);

      const custom = element('div', { className: 'custom-motor' });
      custom.hidden = true;
      const rpmLabel = element('label', { textContent: 'RPM' });
      const rpmInput = element('input', { type: 'number', step: 'any', min: '0.1', max: '12000', value: '312', required: true, className: 'custom-rpm' });
      rpmInput.setAttribute('aria-label', label + ' custom motor RPM');
      rpmLabel.append(rpmInput);
      const ticksLabel = element('label', { textContent: 'Encoder ticks / rev' });
      const ticksInput = element('input', { type: 'number', step: 'any', min: '1', max: '100000', value: '537.7', required: true, className: 'custom-ticks' });
      ticksInput.setAttribute('aria-label', label + ' custom motor encoder ticks per rev');
      ticksLabel.append(ticksInput);
      custom.append(rpmLabel, ticksLabel);
      customRpmInputs[index] = rpmInput;
      customTicksInputs[index] = ticksInput;
      customBoxes[index] = custom;
      row.append(custom);
    }
    const cadHolder = element('div', { className: 'device-cad' });
    cadHolder.hidden = true;
    deviceCad[index] = cadHolder;
    row.append(cadHolder);
    updateTypeTitle(index);
    group.append(row);
  }
}

function buildDriveTypeSelect() {
  const select = byId('drive-motor-type');
  select.replaceChildren();
  for (const preset of motorPresets) select.append(new Option(preset.label, preset.id));
  const mixed = new Option('Mixed (per wheel)', 'mixed');
  mixed.disabled = true;
  select.append(mixed);
  select.value = DEFAULT_MOTOR_TYPE;
}

function buildUnitSelect() {
  const select = byId('cad-units');
  select.replaceChildren();
  for (const unit of CAD_UNITS) select.add(new Option(unit.label, unit.id));
}

function formatMotorNumber(value) {
  return String(Number(Number(value).toFixed(4)));
}

function parseMotorType(value) {
  if (typeof value !== 'string') return null;
  if (value !== 'custom' && motorPresetById.has(value)) return { id: value };
  const match = value.match(/^custom:(\d+(?:\.\d+)?):(\d+(?:\.\d+)?)$/);
  if (match) {
    const rpm = Number(match[1]);
    const ticks = Number(match[2]);
    if (Number.isFinite(rpm) && rpm > 0 && rpm <= 12000 &&
        Number.isFinite(ticks) && ticks > 0 && ticks <= 100000 &&
        (rpm * ticks / 60) <= 1000000) {
      return { id: 'custom', rpm, ticks };
    }
  }
  return null;
}

function customMotorValue(index) {
  const rpm = customRpmInputs[index]?.valueAsNumber;
  const ticks = customTicksInputs[index]?.valueAsNumber;
  if (!Number.isFinite(rpm) || rpm <= 0 || rpm > 12000 ||
      !Number.isFinite(ticks) || ticks <= 0 || ticks > 100000 ||
      (rpm * ticks / 60) > 1000000) return '';
  return 'custom:' + formatMotorNumber(rpm) + ':' + formatMotorNumber(ticks);
}

function motorTypeValue(index) {
  const select = typeSelects[index];
  if (!select) return '';
  return select.value === 'custom' ? customMotorValue(index) : select.value;
}

function updateTypeTitle(index) {
  const select = typeSelects[index];
  if (!select) return;
  if (select.value === 'custom') {
    select.title = 'Enter the motor free speed in RPM and encoder counts per output revolution.';
    return;
  }
  const preset = motorPresetById.get(select.value);
  select.title = preset ? preset.rpm + ' RPM · ' + preset.ticks + ' ticks per rev' : '';
}

function ensureCustomDefaults(index, preset) {
  if (!preset || !Number.isFinite(preset.rpm) || !Number.isFinite(preset.ticks)) return;
  customRpmInputs[index].value = String(preset.rpm);
  customTicksInputs[index].value = String(preset.ticks);
}

function motorInfoFor(index) {
  const select = typeSelects[index];
  if (!select) return null;
  if (select.value === 'custom') {
    const rpm = customRpmInputs[index].valueAsNumber;
    const ticks = customTicksInputs[index].valueAsNumber;
    return { id: 'custom', short: 'Custom motor',
      rpm: Number.isFinite(rpm) && rpm > 0 ? rpm : NaN,
      ticks: Number.isFinite(ticks) && ticks > 0 ? ticks : NaN };
  }
  return motorPresetById.get(select.value) ?? null;
}

function roleOptionText(role) {
  const base = cadRoleLabels[role] ?? role;
  const index = deviceRoles.indexOf(role);
  if (index < 0) return base;
  const name = names[index]?.value.trim() || genericNames[index];
  const direction = orientations[index]?.value === '-' ? 'reversed' : 'normal';
  if (devices[index][2] === 'servo') return base + ' — ' + name + ' (servo, ' + direction + ')';
  const info = motorInfoFor(index);
  let motor = 'motor';
  if (info?.id === 'custom') {
    motor = Number.isFinite(info.rpm)
      ? 'custom ' + formatMotorNumber(info.rpm) + ' RPM' + (Number.isFinite(info.ticks)
        ? ', ' + formatMotorNumber(info.ticks) + ' ticks/rev' : '')
      : 'custom motor';
  } else if (info) {
    motor = info.short;
  }
  return base + ' — ' + name + ' (' + motor + ', ' + direction + ')';
}

function buildPartOptions(select) {
  select.replaceChildren();
  for (const [groupLabel, roles] of roleGroups) {
    const group = element('optgroup', { label: groupLabel });
    for (const role of roles) {
      const text = roleOptionText(role);
      const option = new Option(text, role);
      option.title = text;
      group.append(option);
    }
    select.append(group);
  }
}

function refreshPartOptions() {
  for (const entry of partSelects) {
    const current = mapping[entry.id] ?? 'chassis';
    for (const option of entry.select.options) {
      const text = roleOptionText(option.value);
      option.textContent = text;
      option.title = text;
    }
    entry.select.value = current;
    entry.select.title = roleOptionText(current);
  }
}

function summarizeParts(list) {
  return list.length <= 2 ? list.join(', ') : list.slice(0, 2).join(', ') + ' +' + (list.length - 2);
}

function syncDeviceParts() {
  let assigned = 0;
  if (cadModel) {
    for (const part of cadModel.parts) {
      if (deviceRoles.includes(mapping[part.id])) assigned++;
    }
  }
  for (const [index, holder] of deviceCad.entries()) {
    if (!holder) continue;
    if (!cadModel) {
      holder.hidden = true;
      holder.textContent = '';
      holder.removeAttribute('title');
      continue;
    }
    const role = deviceRoles[index];
    const parts = cadModel.parts.filter((part) => mapping[part.id] === role).map((part) => part.name);
    holder.hidden = false;
    holder.classList.toggle('empty', parts.length === 0);
    holder.textContent = parts.length
      ? (parts.length === 1 ? 'CAD part: ' : 'CAD parts: ') + summarizeParts(parts)
      : 'CAD part: none selected';
    holder.title = parts.length ? parts.join(', ')
      : 'Select a CAD part for this device under Motors & servos in Robot model.';
  }
  const meta = byId('mapping-meta');
  if (meta) meta.textContent = cadModel
    ? assigned + ' part' + (assigned === 1 ? '' : 's') + ' on motors/servos' : '';
}

function partKey(part) {
  return part.id + '|' + part.name;
}

function loadSavedRoles(modelName) {
  try {
    const parsed = JSON.parse(localStorage.getItem(CAD_ROLES_STORAGE_KEY) || 'null');
    const saved = parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed[modelName] : null;
    return saved && typeof saved === 'object' && !Array.isArray(saved) ? saved : null;
  } catch {
    return null;
  }
}

function persistCadRoles() {
  if (!cadModel || cadModel.parts.length > 300) return;
  try {
    let store = {};
    try {
      const parsed = JSON.parse(localStorage.getItem(CAD_ROLES_STORAGE_KEY) || 'null');
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) store = parsed;
    } catch { /* Replace invalid saved data. */ }
    delete store[cadModel.name];
    store[cadModel.name] = { $units: cadUnits, ...Object.fromEntries(
      cadModel.parts.map((part) => [partKey(part), mapping[part.id] ?? 'chassis'])) };
    const keys = Object.keys(store);
    for (let index = 0; index < keys.length - 12; index++) delete store[keys[index]];
    localStorage.setItem(CAD_ROLES_STORAGE_KEY, JSON.stringify(store));
  } catch { /* Storage can be disabled. */ }
}

// Split camelCase and separators so "FrontLeftWheel" and "front_left_wheel"
// match the same keyword guesses as "Front Left Wheel".
function normalizePartName(name) {
  return String(name)
    .replace(/([a-z0-9])([A-Z])/g, '$1 $2')
    .replace(/([A-Z]+)([A-Z][a-z])/g, '$1 $2')
    .replace(/[\s_.-]+/g, ' ')
    .trim()
    .toLowerCase();
}

const staticPartPattern =
  /(?<![a-z])(?:mount|mounting|housing|bracket|support|frame|chassis|plate|rail|panel|cover|base|structure)(?![a-z])/;

function defaultPartRole(part, builtIn) {
  const lower = part.name.toLowerCase();
  const exactRole = cadRolePatterns.find(([, pattern]) => pattern.test(lower))?.[0];
  if (builtIn) return exactRole ?? 'chassis';
  const name = normalizePartName(part.name);
  const importedRole = staticPartPattern.test(name) ? undefined
    : importedRolePatterns.find(([, pattern]) => pattern.test(name))?.[0];
  return exactRole ?? importedRole ?? 'chassis';
}

function detectCadUnit(model) {
  const extension = String(model.name || '').split('.').pop().toLowerCase();
  if (extension === 'glb') return 'm';
  // OCCT converts STEP, IGES and BREP geometry to millimeters.
  if (['step', 'stp', 'iges', 'igs', 'brep'].includes(extension)) return 'mm';
  // OBJ and STL keep their file units; choose the unit closest to a typical
  // 18 in robot.
  const span = Math.max(...model.rawDimensions);
  let best = 'm';
  let bestScore = Infinity;
  for (const unit of CAD_UNITS) {
    if (!unit.meters) continue;
    const inches = span * unit.meters / metersPerInch;
    if (!(inches > 0)) continue;
    const score = Math.abs(Math.log(inches / 18));
    if (score < bestScore) {
      bestScore = score;
      best = unit.id;
    }
  }
  return best;
}

function applyCadUnits(model, choice) {
  if (!model.rawDimensions) model.rawDimensions = model.dimensions.slice();
  const resolved = choice === 'auto' ? detectCadUnit(model) : choice;
  const unit = CAD_UNIT_METERS[resolved] ?? CAD_UNIT_METERS.m;
  model.dimensions = model.rawDimensions.map((value) => value * unit.meters);
  model.unit = { id: resolved, auto: choice === 'auto' };
}

function updateCadInfo() {
  if (!cadModel) return;
  const [length, width, height] = cadModel.dimensions.map((meters) => (meters / metersPerInch).toFixed(1));
  const envelope = 'CAD envelope ' + length + ' × ' + width + ' × ' + height + ' in';
  const unit = cadModel.unit ? ' (' + (cadModel.unit.auto ? 'auto: ' : '') + cadModel.unit.id + ')' : '';
  if (cadModel.builtIn) {
    byId('cad-info').textContent = envelope + '. Collision footprint is set in Driver Station config.';
  } else {
    byId('cad-info').textContent = cadModel.parts.length + ' part(s) · ' +
      cadModel.triangleCount.toLocaleString() + ' triangles · ' + envelope + unit +
      '. Collision footprint is set in Driver Station config.';
  }
}

function syncDriveBulk() {
  const values = [0, 1, 2, 3].map((index) => motorTypeValue(index));
  const select = byId('drive-motor-type');
  if (!values[0] || !values.every((value) => value === values[0])) {
    select.value = 'mixed';
  } else {
    select.value = typeSelects[0].value === 'custom' ? 'custom' : typeSelects[0].value;
  }
}

function updateHardwareSummary() {
  const drive = [0, 1, 2, 3].map(motorInfoFor);
  const values = [0, 1, 2, 3].map((index) => motorTypeValue(index));
  const same = Boolean(values[0]) && values.every((value) => value === values[0]);
  const layout = layoutShort[byId('wheel-layout').value] ?? layoutShort.x;
  let driveLabel;
  if (same) {
    const entry = drive[0];
    if (entry?.id === 'custom') {
      driveLabel = Number.isFinite(entry.rpm) ? '4× Custom (' + formatMotorNumber(entry.rpm) + ' RPM)' : '4× Custom motor';
    } else {
      driveLabel = '4× ' + (entry?.short ?? 'goBILDA 312 RPM');
    }
  } else {
    driveLabel = 'Mixed drive motors';
  }
  const rpms = drive.map((entry) => entry?.rpm).filter(Number.isFinite);
  const average = rpms.length ? rpms.reduce((sum, rpm) => sum + rpm, 0) / rpms.length : NaN;
  const speed = 60 * average / DRIVE_REFERENCE_RPM;
  byId('hardware-summary').textContent = driveLabel + ' · ' +
    (Number.isFinite(speed) ? '~' + Math.round(speed) + ' in/s drive' : 'speed —') + ' · ' + layout;
  refreshPartOptions();
  syncDeviceParts();
}

function getHardwareState() {
  return {
    names: names.map((input) => input.value.trim()),
    motorTypes: devices.map((_, index) => typeSelects[index] ? motorTypeValue(index) : ''),
    orientations: orientations.map((select) => select.value).join(''),
    wheelLayout: byId('wheel-layout').value,
    feederOpensLow: byId('feeder-position').value === 'low',
    pollenPortrait: byId('pollen-portrait').value === 'pollen',
    width: byId('width').valueAsNumber,
    length: byId('length').valueAsNumber,
  };
}

function applyHardwareState(state) {
  const source = state && typeof state === 'object' ? state : {};
  names.forEach((input, index) => {
    const value = Array.isArray(source.names) && typeof source.names[index] === 'string' && source.names[index].trim()
      ? source.names[index].trim().slice(0, 64) : genericNames[index];
    input.value = value;
    input.setCustomValidity('');
  });
  for (let index = 0; index < devices.length; index++) {
    if (!typeSelects[index]) continue;
    const parsed = parseMotorType(Array.isArray(source.motorTypes) ? source.motorTypes[index] : DEFAULT_MOTOR_TYPE)
      ?? { id: DEFAULT_MOTOR_TYPE };
    typeSelects[index].value = parsed.id;
    typeSelects[index].dataset.previous = parsed.id;
    if (parsed.id === 'custom') {
      customRpmInputs[index].value = String(parsed.rpm ?? 312);
      customTicksInputs[index].value = String(parsed.ticks ?? 537.7);
    } else {
      const preset = motorPresetById.get(parsed.id);
      customRpmInputs[index].value = String(preset?.rpm ?? 312);
      customTicksInputs[index].value = String(preset?.ticks ?? 537.7);
    }
    customRpmInputs[index].setCustomValidity('');
    customTicksInputs[index].setCustomValidity('');
    customBoxes[index].hidden = parsed.id !== 'custom';
    updateTypeTitle(index);
  }
  const orientationString = typeof source.orientations === 'string' && /^[+-]{9}$/.test(source.orientations)
    ? source.orientations : orientationDefaults;
  orientations.forEach((select, index) => { select.value = orientationString[index]; });
  byId('wheel-layout').value = ['x', 'o', 'tank'].includes(source.wheelLayout) ? source.wheelLayout : 'x';
  byId('feeder-position').value = source.feederOpensLow === true ? 'low' : 'high';
  byId('pollen-portrait').value = source.pollenPortrait === true ? 'pollen' : 'hive';
  const width = Number(source.width);
  const length = Number(source.length);
  if (Number.isFinite(width) && width >= 8 && width <= 24) byId('width').value = String(width);
  if (Number.isFinite(length) && length >= 8 && length <= 24) byId('length').value = String(length);
  syncDriveBulk();
  updateHardwareSummary();
}

function clearSavedHardware() {
  try { localStorage.removeItem(HARDWARE_STORAGE_KEY); } catch { /* Storage can be disabled. */ }
}

function restoreSavedHardware() {
  let raw;
  try { raw = localStorage.getItem(HARDWARE_STORAGE_KEY); } catch { return false; }
  if (!raw) return false;
  try {
    const parsed = JSON.parse(raw);
    const valid = Boolean(parsed) && typeof parsed === 'object' && !Array.isArray(parsed) &&
      Array.isArray(parsed.names) && parsed.names.length === 9 &&
      !parsed.names.some((name) => typeof name !== 'string' || !/^[\w .-]{1,64}$/.test(name.trim())) &&
      new Set(parsed.names.map((name) => name.trim())).size === 9 &&
      Array.isArray(parsed.motorTypes) && parsed.motorTypes.length === 9 &&
      devices.every((_, index) => !MOTOR_ROLE[index] || parseMotorType(parsed.motorTypes[index])) &&
      typeof parsed.orientations === 'string' && /^[+-]{9}$/.test(parsed.orientations) &&
      ['x', 'o', 'tank'].includes(parsed.wheelLayout) &&
      typeof parsed.feederOpensLow === 'boolean' && typeof parsed.pollenPortrait === 'boolean' &&
      Number.isFinite(parsed.width) && parsed.width >= 8 && parsed.width <= 24 &&
      Number.isFinite(parsed.length) && parsed.length >= 8 && parsed.length <= 24;
    if (!valid) {
      clearSavedHardware();
      return false;
    }
    applyHardwareState(parsed);
    return true;
  } catch {
    clearSavedHardware();
    return false;
  }
}

function persistHardware() {
  hardwareLocked = true;
  const state = getHardwareState();
  if (state.names.some((name) => !/^[\w .-]{1,64}$/.test(name)) || new Set(state.names).size !== 9) return;
  if (state.motorTypes.some((value, index) => MOTOR_ROLE[index] && !parseMotorType(value))) return;
  if (!Number.isFinite(state.width) || state.width < 8 || state.width > 24 ||
      !Number.isFinite(state.length) || state.length < 8 || state.length > 24) return;
  try {
    localStorage.setItem(HARDWARE_STORAGE_KEY, JSON.stringify(state));
  } catch {
    // Storage can be disabled in private contexts; the controls still work.
  }
}

function teamHardwareState() {
  return {
    names: teamNames,
    motorTypes: devices.map((_, index) => MOTOR_ROLE[index] ? DEFAULT_MOTOR_TYPE : ''),
    orientations: teamOrientations,
    wheelLayout: 'x',
    feederOpensLow: true,
    pollenPortrait: true,
    width: 18,
    length: 18,
  };
}

function applyTeamHardware() {
  applyHardwareState(teamHardwareState());
}

function applyGenericHardware() {
  applyHardwareState({
    names: genericNames,
    motorTypes: devices.map((_, index) => MOTOR_ROLE[index] ? DEFAULT_MOTOR_TYPE : ''),
    orientations: orientationDefaults,
    wheelLayout: 'x',
    feederOpensLow: false,
    pollenPortrait: false,
    width: 18,
    length: 18,
  });
}

function applyBulkDriveType(value) {
  if (value === 'mixed' || !motorPresetById.has(value)) {
    syncDriveBulk();
    return;
  }
  if (value === 'custom') {
    let rpm = 312;
    let ticks = 537.7;
    const existingCustom = [0, 1, 2, 3].find((index) => typeSelects[index].value === 'custom');
    if (existingCustom !== undefined) {
      const customRpm = customRpmInputs[existingCustom].valueAsNumber;
      const customTicks = customTicksInputs[existingCustom].valueAsNumber;
      if (Number.isFinite(customRpm) && customRpm > 0 && Number.isFinite(customTicks) && customTicks > 0) {
        rpm = customRpm;
        ticks = customTicks;
      }
    } else {
      const firstPreset = motorPresetById.get(typeSelects[0].value);
      if (firstPreset) { rpm = firstPreset.rpm; ticks = firstPreset.ticks; }
    }
    for (const index of [0, 1, 2, 3]) {
      const select = typeSelects[index];
      if (select.value !== 'custom') {
        customRpmInputs[index].value = String(rpm);
        customTicksInputs[index].value = String(ticks);
      }
      select.value = 'custom';
      select.dataset.previous = 'custom';
      customBoxes[index].hidden = false;
      updateTypeTitle(index);
    }
  } else {
    for (const index of [0, 1, 2, 3]) {
      const select = typeSelects[index];
      select.value = value;
      select.dataset.previous = value;
      customBoxes[index].hidden = true;
      updateTypeTitle(index);
    }
  }
  syncDriveBulk();
  updateHardwareSummary();
}

function handleRowTypeChange(index, select) {
  const oldType = select.dataset.previous || DEFAULT_MOTOR_TYPE;
  const newType = select.value;
  if (newType === 'custom' && oldType !== 'custom') {
    ensureCustomDefaults(index, motorPresetById.get(oldType));
  }
  select.dataset.previous = newType;
  customBoxes[index].hidden = newType !== 'custom';
  updateTypeTitle(index);
  syncDriveBulk();
  updateHardwareSummary();
}

function validateHardwareBeforeRun() {
  const seen = new Set();
  for (const input of names) {
    input.setCustomValidity('');
    const value = input.value.trim();
    let message = '';
    if (!/^[\w .-]{1,64}$/.test(value)) {
      message = 'Use 1–64 letters, numbers, spaces, dots, dashes or underscores.';
    } else if (seen.has(value)) {
      message = 'Each hardware name must be different.';
    }
    if (message) {
      input.setCustomValidity(message);
      return input;
    }
    seen.add(value);
  }
  for (let index = 0; index < devices.length; index++) {
    if (!typeSelects[index] || typeSelects[index].value !== 'custom') continue;
    for (const input of [customRpmInputs[index], customTicksInputs[index]]) {
      if (!input) continue;
      input.setCustomValidity('');
      if (!input.validity.valid) {
        if (input.validity.valueMissing) input.setCustomValidity('Enter a custom motor value.');
        else if (input.validity.rangeUnderflow) input.setCustomValidity('Enter a number greater than 0.');
        else if (input.validity.rangeOverflow) input.setCustomValidity('This value is too large.');
        else if (input.validity.badInput) input.setCustomValidity('Enter a number.');
        return input;
      }
      const value = input.valueAsNumber;
      if (!Number.isFinite(value) || value <= 0) {
        input.setCustomValidity('Enter a number greater than 0.');
        return input;
      }
    }
    const rpm = customRpmInputs[index].valueAsNumber;
    const ticks = customTicksInputs[index].valueAsNumber;
    if (Number.isFinite(rpm) && Number.isFinite(ticks) && (rpm * ticks / 60) > 1000000) {
      customTicksInputs[index].setCustomValidity(
        'RPM × ticks per revolution must give at most 1,000,000 ticks/s.');
      return customTicksInputs[index];
    }
  }
  return null;
}

buildHardwareRows();
buildDriveTypeSelect();
buildUnitSelect();

byId('drive-motor-type').addEventListener('change', (event) => {
  applyBulkDriveType(event.target.value);
  persistHardware();
  clearReplay(Boolean(replay));
});
byId('wheel-layout').addEventListener('change', () => {
  updateHardwareSummary();
  persistHardware();
  clearReplay(Boolean(replay));
});
for (const id of ['feeder-position', 'pollen-portrait']) {
  byId(id).addEventListener('change', () => {
    persistHardware();
    clearReplay();
  });
}
byId('team-defaults').addEventListener('click', () => {
  applyTeamHardware();
  persistHardware();
  updateStartWarning();
  clearReplay();
});
byId('generic-defaults').addEventListener('click', () => {
  applyGenericHardware();
  persistHardware();
  updateStartWarning();
  clearReplay();
});
byId('device-names').addEventListener('change', (event) => {
  const target = event.target;
  if (typeof target.setCustomValidity === 'function') target.setCustomValidity('');
  if (target.classList.contains('device-name')) {
    target.value = target.value.trim();
  } else if (target.classList.contains('motor-type')) {
    const index = Number(target.closest('.device-row')?.dataset.role);
    if (Number.isInteger(index) && devices[index]) handleRowTypeChange(index, target);
  } else if (target.classList.contains('custom-rpm') || target.classList.contains('custom-ticks')) {
    const index = Number(target.closest('.device-row')?.dataset.role);
    if (Number.isInteger(index) && devices[index]) updateTypeTitle(index);
    syncDriveBulk();
    updateHardwareSummary();
  } else if (!target.classList.contains('orientation')) {
    return;
  }
  updateHardwareSummary();
  persistHardware();
  clearReplay(Boolean(replay));
});
byId('device-names').addEventListener('input', (event) => {
  const target = event.target;
  if (target.classList.contains('device-name')) {
    target.setCustomValidity('');
    updateHardwareSummary();
  } else if (target.classList.contains('custom-rpm') || target.classList.contains('custom-ticks')) {
    target.setCustomValidity('');
    const index = Number(target.closest('.device-row')?.dataset.role);
    if (Number.isInteger(index) && devices[index]) updateTypeTitle(index);
    syncDriveBulk();
    updateHardwareSummary();
  }
});

function getSettings() {
  const orientationString = orientations.map((select) => select.value).join('');
  return {
    alliance: byId('alliance').value,
    x: byId('x').valueAsNumber, y: byId('y').valueAsNumber,
    heading: byId('heading').valueAsNumber, width: byId('width').valueAsNumber,
    length: byId('length').valueAsNumber, names: names.map((input) => input.value.trim()),
    polarity: orientationString.slice(0, 4),
    intakePolarity: orientationString[6] === '-' ? -1 : 1,
    feederOpensLow: byId('feeder-position').value === 'low',
    pollenPortrait: byId('pollen-portrait').value === 'pollen',
    orientations: orientationString,
    motorTypes: devices.map((_, index) => typeSelects[index] ? motorTypeValue(index) : ''),
    wheelLayout: byId('wheel-layout').value,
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

function clearReplay(redraw = true) {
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
  if (redraw) draw();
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
  byId('refresh-team').hidden = Boolean(files.length) || Boolean(session?.static);
  if (opmode.value !== configuredOpMode) {
    const setup = byId('opmode-setup');
    if (!files.length && !hardwareLocked) applyTeamHardware();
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
    let response;
    if (window.BIOBUZZ_STATIC) {
      response = await fetch('/session.json', { cache: 'no-store' });
      if (!response.ok) throw new Error('The static simulator session file is unavailable.');
    } else {
      response = await fetch('/api/session', { cache: 'no-store' });
      if (!response.ok) {
        response = await fetch('/session.json', { cache: 'no-store' });
        if (!response.ok) throw new Error('The local server did not provide a session.');
      }
    }
    session = await response.json();
    updateOpModes();
    draw();
  } catch (error) {
    showStatus(window.BIOBUZZ_STATIC ? 'SESSION UNAVAILABLE' : 'SERVER UNAVAILABLE', true);
    byId('log').textContent = error.message;
  }
}

byId('code').addEventListener('change', async ({ target }) => {
  const selected = [...target.files];
  if (!selected.length) return;
  target.value = '';
  try {
    if (selected.length > 100 || selected.reduce((sum, file) => sum + file.size, 0) > 2_500_000) {
      throw new Error('Choose up to 100 Java sources totaling under 2.5 MB.');
    }
    files = await Promise.all(selected.map(async (file) => ({ name: file.name, source: await file.text() })));
    importedClasses = files.flatMap(({ source, name }) => {
      const simple = name.replace(/\.java$/, '');
      if (!/@\s*(?:[\w.]+\.)?Autonomous\b/.test(source) ||
          !/^[A-Za-z_$][\w$]*\.java$/.test(name)) return [];
      const packageName = source.match(/^\s*package\s+([\w.]+)\s*;/m)?.[1];
      return [packageName ? packageName + '.' + simple : simple];
    });
    const fileCount = files.length;
    const classCount = importedClasses.length;
    byId('code-hint').textContent = classCount ?
      fileCount + ' Java source file' + (fileCount === 1 ? '' : 's') + ' selected · ' +
      classCount + ' autonomous class' + (classCount === 1 ? '' : 'es') +
      '. Only run Java you trust.' :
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
    if (id === 'length') persistHardware();
  });
}
for (const id of ['x', 'y', 'heading', 'width']) {
  byId(id).addEventListener('change', () => {
    if (id !== 'width') byId('preset').value = 'custom';
    updateStartWarning();
    clearReplay();
    if (id === 'width') persistHardware();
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
  const invalidHardware = validateHardwareBeforeRun();
  if (invalidHardware) {
    byId('hardware').open = true;
    invalidHardware.reportValidity();
    invalidHardware.focus();
    return;
  }
  clearReplay();
  submitted = true;
  updateOpModes();
  const staticRun = Boolean(session.static);
  showStatus(staticRun ? 'LOADING JAVA' : 'COMPILING & RUNNING');
  byId('log').textContent = staticRun
    ? 'Compiling and running Java in your browser. The first run downloads the Java runtime. Pedro and Ivy use real-time timers, so this can take a while.'
    : session.realtime
      ? 'Running Java. Pedro and Ivy use real-time timers, so this can take about 30 seconds.'
      : 'Running Java…';
  try {
    let data;
    if (staticRun) {
      data = await runInBrowser(
        { className: opmode.value, settings, files },
        { expectedStart: currentStart(), onStage: (stage) => showStatus(stage) },
      );
    } else {
      // A server restart makes the page's old session token stale. Refresh it once.
      const send = () => fetch('/api/run', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Simulator-Session': session.token },
        body: JSON.stringify({ className: opmode.value, settings, files }),
      });
      let response = await send();
      if (response.status === 403) {
        const refreshed = await fetch('/api/session');
        if (refreshed.ok) {
          session = await refreshed.json();
          response = await send();
        }
      }
      data = await response.json();
      if (!response.ok) throw new Error(data.error);
    }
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
  cadModel.builtIn = builtIn;
  mapping = Object.create(null);
  partSelects.length = 0;
  const saved = loadSavedRoles(cadModel.name);
  const savedUnits = saved && typeof saved.$units === 'string' ? saved.$units : '';
  cadUnits = builtIn ? 'm'
    : (savedUnits === 'auto' || Object.hasOwn(CAD_UNIT_METERS, savedUnits) ? savedUnits : 'auto');
  applyCadUnits(cadModel, cadUnits);
  byId('cad-units').value = builtIn ? 'm' : cadUnits;
  byId('units-row').hidden = builtIn;
  byId('model-name').textContent = builtIn ? 'Main Robot' : cadModel.name;
  updateCadInfo();
  robotTop = renderRobotTop(model);
  const partList = byId('parts');
  partList.replaceChildren();
  for (const part of cadModel.parts) {
    const savedRole = saved && typeof saved[partKey(part)] === 'string' &&
      Object.hasOwn(cadRoleLabels, saved[partKey(part)]) ? saved[partKey(part)] : undefined;
    mapping[part.id] = savedRole ?? defaultPartRole(part, builtIn);
    const label = element('label', { className: 'part' });
    const name = element('span', { className: 'part-name', textContent: part.name, title: part.name });
    const select = element('select');
    select.setAttribute('aria-label', part.name + ' role');
    buildPartOptions(select);
    select.value = mapping[part.id];
    select.addEventListener('change', () => {
      mapping[part.id] = select.value;
      select.title = roleOptionText(select.value);
      persistCadRoles();
      syncDeviceParts();
      draw();
    });
    partSelects.push({ id: part.id, select });
    label.append(name, select);
    partList.append(label);
  }
  const note = byId('mapping-note');
  note.hidden = cadModel.parts.length > 1;
  note.textContent = cadModel.parts.length > 1 ? '' :
    'This file has one CAD part, so the whole model can follow one motor, servo or role. ' +
    'Import an assembly with named parts to select individual mechanisms.';
  refreshPartOptions();
  byId('mapping').hidden = false;
  byId('mapping').open = !builtIn;
  byId('generic').hidden = false;
  byId('default-robot').hidden = builtIn;
  syncDeviceParts();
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

byId('open-config').addEventListener('click', () => {
  byId('hardware').open = true;
  byId('hardware-title').scrollIntoView({ block: 'start', behavior: 'smooth' });
});

byId('auto-assign').addEventListener('click', () => {
  if (!cadModel) return;
  for (const part of cadModel.parts) mapping[part.id] = defaultPartRole(part, Boolean(cadModel.builtIn));
  refreshPartOptions();
  syncDeviceParts();
  persistCadRoles();
  draw();
});

byId('cad-units').addEventListener('change', (event) => {
  if (!cadModel) return;
  cadUnits = event.target.value;
  applyCadUnits(cadModel, cadUnits);
  persistCadRoles();
  updateCadInfo();
  robotTop = renderRobotTop(cadModel);
  draw();
});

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
  robotTop = undefined;
  partSelects.length = 0;
  byId('generic').hidden = true;
  byId('default-robot').hidden = false;
  byId('mapping').hidden = true;
  byId('units-row').hidden = true;
  byId('model-name').textContent = 'Generic mecanum';
  byId('cad-info').textContent = 'STL, OBJ, GLB, STEP, IGES or BREP · Import an exported mesh.';
  syncDeviceParts();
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
  const activeFill = blue ? ['rgba(120, 178, 245, .34)', 'rgba(57, 103, 166, .16)'] : ['rgba(245, 142, 128, .32)', 'rgba(150, 66, 58, .16)'];
  const fill = active ? activeFill : ['rgba(120, 134, 128, .16)', 'rgba(76, 90, 84, .08)'];
  const ys = [...front, ...back].map(([, y]) => y);
  const top = Math.min(...ys);
  const bottom = Math.max(...ys);
  // Soft shadow under the cell and a shaded tunnel shell.
  ctx.save();
  ctx.translate(0, 1.15);
  trace(back);
  ctx.fillStyle = 'rgba(4, 10, 8, .28)';
  ctx.fill();
  ctx.restore();
  trace(back);
  const shellGradient = ctx.createLinearGradient(0, top, 0, bottom);
  shellGradient.addColorStop(0, fill[0]);
  shellGradient.addColorStop(1, fill[1]);
  ctx.fillStyle = shellGradient;
  ctx.fill();
  ctx.strokeStyle = active ? (blue ? 'rgba(157, 208, 255, .58)' : 'rgba(255, 165, 152, .58)') : 'rgba(160, 170, 165, .35)';
  ctx.lineWidth = active ? .5 : .35;
  ctx.stroke();
  // Tunnel walls between the back wall and the front rim.
  for (let i = 0; i < 5; i++) {
    const next = (i + 1) % 5;
    ctx.beginPath();
    ctx.moveTo(front[i][0], front[i][1]);
    ctx.lineTo(back[i][0], back[i][1]);
    ctx.lineTo(back[next][0], back[next][1]);
    ctx.moveTo(front[i][0], front[i][1]);
    ctx.lineTo(front[next][0], front[next][1]);
    ctx.lineTo(back[next][0], back[next][1]);
    ctx.strokeStyle = active ? 'rgba(198, 178, 255, .42)' : 'rgba(140, 150, 146, .24)';
    ctx.lineWidth = .3;
    ctx.stroke();
  }
  // Small honeycomb accents inside the opening.
  ctx.save();
  ctx.globalAlpha = active ? .5 : .28;
  const hexagons = [[cx - 5.2, size - cy + 2.1], [cx + 5.2, size - cy + 2.1], [cx, size - cy - 3.1]];
  for (const [hx, hy] of hexagons) {
    ctx.beginPath();
    for (let i = 0; i < 6; i++) {
      const angle = Math.PI / 6 + i * Math.PI / 3;
      const px = hx + Math.cos(angle) * 2.15;
      const py = hy + Math.sin(angle) * 2.15;
      if (i) ctx.lineTo(px, py); else ctx.moveTo(px, py);
    }
    ctx.closePath();
    ctx.strokeStyle = active ? (blue ? '#b9dcff' : '#ffd0c8') : 'rgba(190, 200, 195, .55)';
    ctx.lineWidth = .3;
    ctx.stroke();
  }
  ctx.restore();
  // Front rim with a soft halo when active.
  trace(front);
  const frontGradient = ctx.createLinearGradient(0, top, 0, bottom);
  frontGradient.addColorStop(0, active ? (blue ? 'rgba(118, 176, 242, .30)' : 'rgba(240, 136, 122, .30)') : 'rgba(96, 110, 105, .14)');
  frontGradient.addColorStop(1, active ? (blue ? 'rgba(58, 108, 174, .18)' : 'rgba(156, 72, 64, .18)') : 'rgba(74, 88, 83, .08)');
  ctx.fillStyle = frontGradient;
  ctx.fill();
  if (active) {
    trace(front);
    ctx.strokeStyle = blue ? 'rgba(200, 177, 255, .28)' : 'rgba(255, 196, 188, .28)';
    ctx.lineWidth = 2.4;
    ctx.stroke();
  }
  trace(front);
  ctx.strokeStyle = active ? '#d3bcff' : 'rgba(160, 150, 178, .6)';
  ctx.lineWidth = active ? .85 : .45;
  ctx.stroke();
  for (const [px, py] of front) {
    disk(ctx, px, py, active ? .62 : .45, active ? (blue ? '#d7eaff' : '#ffe2dc') : 'rgba(190, 198, 192, .6)');
  }
  ctx.save();
  ctx.font = active ? '800 2.3px system-ui' : '700 2px system-ui';
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.lineJoin = 'round';
  ctx.strokeStyle = 'rgba(5, 11, 8, .88)';
  ctx.lineWidth = active ? 1.15 : .9;
  ctx.strokeText(countLabel, cx, size - cy);
  ctx.fillStyle = active ? (blue ? '#e3f1ff' : '#ffe8e3') : 'rgba(216, 208, 224, .78)';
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
  if (robotTop) {
    const { canvas, width: imageWidth, height: imageHeight, lengthInches, widthInches } = robotTop;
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
      robotHeight: robotTop?.heightInches ?? 10,
      robot: cadModel ? {
        model: cadModel, mapping, sourceColors: Boolean(cadModel.builtIn),
      } : null,
    });
  } else {
    field.hidden = false;
    field3d.hidden = true;
    drawField(frame, settings);
  }
  const orbit = radians(Number(byId('orbit').value));
  const wheelAngles = frame.wheelAngles ?? Array(4).fill(frame.wheelAngle);
  const previewKey = [
    orbit, Boolean(cadModel?.builtIn),
    cadModel ? cadModel.parts.map((part) => mapping[part.id] ?? '').join(',') : '',
    frame.wheelAngle, ...wheelAngles, frame.intakeAngle, frame.shooterAngle,
    frame.shooter > .32 ? 1 : 0, frame.feederOpen ? 1 : 0, frame.turret, frame.hood >= .5 ? 1 : 0,
  ].join('|');
  if (previewKey !== modelPreviewKey || cadModel !== modelPreviewModel) {
    modelPreviewKey = previewKey;
    modelPreviewModel = cadModel;
    modelCtx.clearRect(0, 0, robot.width, robot.height);
    if (cadModel) {
      const [frontLeft, frontRight, backLeft, backRight] = wheelAngles;
      drawCad(modelCtx, cadModel, {
        yaw: orbit, mapping, sourceColors: Boolean(cadModel.builtIn), positions: {
          wheel: frame.wheelAngle, frontLeft, frontRight, backLeft, backRight, intake: frame.intakeAngle,
          shooter: frame.shooterAngle, feeder: frame.feederOpen ? .62 : 0,
          turret: frame.turret, hood: frame.hood >= .5 ? .45 : 0,
        },
      });
    } else {
      drawGeneric(frame, orbit);
    }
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

if (restoreSavedHardware()) hardwareLocked = true;
updateHardwareSummary();
draw();
loadSession();
showMainRobot();
