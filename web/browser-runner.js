// Runs Java OpModes fully inside the browser with CheerpJ 5 (static site mode).
// The same checks as serve.py run_auto() protect the Java entry points.
const CHEERPJ_LOADER = 'https://cjrtnc.leaningtech.com/5.0/loader.js';
const LIBRARY_JARS = [
  'pedro-core.jar', 'pedro-revhub.jar', 'ivy-core.jar',
  'ivy-pedro.jar', 'annotations.jar', 'kotlin-stdlib.jar',
];
const SIM_VERSION = '__SIM_VERSION__';
const SIM_BASE = SIM_VERSION.startsWith('__') ? '/app/sim' : '/app/sim/' + SIM_VERSION;
const SIM_JAR = SIM_BASE + '/sim.jar';
const SIM_CLASSPATH = [SIM_JAR, ...LIBRARY_JARS.map((name) => SIM_BASE + '/lib/' + name)].join(':');
const MOTOR_ROLES = [0, 1, 2, 3, 4, 6, 7];
const DEFAULT_MOTOR_TYPE = 'gobilda312';
const PREDEFINED_MOTOR_TYPES = new Set([
  'gobilda312', 'gobilda435', 'gobilda223', 'gobilda117', 'gobilda60',
  'gobilda1150', 'gobilda1620', 'revhd20', 'revhd40', 'revcorehex', 'neverest20',
]);
const CUSTOM_MOTOR = /^custom:(\d+(?:\.\d+)?):(\d+(?:\.\d+)?)$/;
const MAX_IMPORT_BYTES = 2_500_000;
const TAB_ID = (() => {
  try {
    const key = 'biobuzz-browser-tab';
    let id = sessionStorage.getItem(key);
    if (!id) {
      id = Math.random().toString(36).slice(2, 10);
      sessionStorage.setItem(key, id);
    }
    return id;
  } catch (error) {
    return Math.random().toString(36).slice(2, 10);
  }
})();

let javaRuntime;
let loaderPromise;

function loadCheerpJ() {
  if (typeof window.cheerpjInit === 'function') return Promise.resolve();
  if (!loaderPromise) {
    loaderPromise = new Promise((resolve, reject) => {
      const script = document.createElement('script');
      script.src = CHEERPJ_LOADER;
      script.onload = () => resolve();
      script.onerror = () => {
        loaderPromise = undefined;
        reject(new Error('The browser Java runtime (CheerpJ) could not load. Check the internet connection and try again.'));
      };
      document.head.append(script);
    });
  }
  return loaderPromise;
}

async function ensureJava(onStage) {
  if (!javaRuntime) {
    javaRuntime = (async () => {
      onStage('LOADING JAVA');
      await loadCheerpJ();
      if (typeof window.cheerpjInit !== 'function') {
        throw new Error('The browser Java runtime (CheerpJ) did not start.');
      }
      await window.cheerpjInit({ version: 17, status: 'none' });
    })().catch((error) => {
      javaRuntime = undefined;
      throw error;
    });
  }
  return javaRuntime;
}

function normalizeMotorTypes(raw) {
  if (raw === undefined || raw === null) {
    return Array.from({ length: 9 }, (_, index) => MOTOR_ROLES.includes(index) ? DEFAULT_MOTOR_TYPE : '-');
  }
  if (!Array.isArray(raw) || raw.length !== 9) throw new Error('Provide a motor type for nine devices.');
  return raw.map((original, index) => {
    if (!MOTOR_ROLES.includes(index)) return '-';
    let value = original;
    if (value === undefined || value === null || value === '') value = DEFAULT_MOTOR_TYPE;
    if (typeof value !== 'string') throw new Error('Invalid motor type.');
    value = value.trim();
    if (PREDEFINED_MOTOR_TYPES.has(value)) return value;
    const match = CUSTOM_MOTOR.exec(value);
    if (!match) throw new Error('Unknown motor type: ' + value.slice(0, 40));
    const rpm = Number(match[1]);
    const ticks = Number(match[2]);
    if (!(rpm > 0 && rpm <= 12000)) {
      throw new Error('Custom motor RPM must be greater than 0 and at most 12000.');
    }
    if (!(ticks > 0 && ticks <= 100000)) {
      throw new Error('Custom motor encoder ticks per revolution must be greater than 0 and at most 100000.');
    }
    if (rpm * ticks / 60 > 1000000) {
      throw new Error('Custom motor RPM times ticks per revolution must give at most 1,000,000 ticks/s.');
    }
    return 'custom:' + match[1] + ':' + match[2];
  });
}

function buildRuntimeArgs(payload, expectedStart) {
  const settings = payload.settings;
  if (!settings || typeof settings !== 'object') throw new Error('Run settings are missing.');
  const names = settings.names;
  if (!Array.isArray(names) || names.length !== 9 || new Set(names).size !== 9 ||
      names.some((name) => typeof name !== 'string' || !/^[\w .-]{1,64}$/.test(name))) {
    throw new Error('Enter nine distinct hardware names with no commas.');
  }
  const alliance = settings.alliance;
  if (alliance !== 'red' && alliance !== 'blue') throw new Error('Choose a valid alliance.');
  let orientations = settings.orientations;
  if (orientations === undefined || orientations === null) {
    const polarity = settings.polarity;
    if (polarity !== undefined && polarity !== null &&
        (typeof polarity !== 'string' || !/^[+-]{4}$/.test(polarity))) {
      throw new Error('Invalid wheel mounting directions.');
    }
    const intakePolarity = settings.intakePolarity === undefined ? 1 : settings.intakePolarity;
    if (!Number.isInteger(intakePolarity) || (intakePolarity !== 1 && intakePolarity !== -1)) {
      throw new Error('Invalid intake mounting direction.');
    }
    if (polarity === undefined || polarity === null) throw new Error('Invalid wheel mounting directions.');
    orientations = polarity + '++' + (intakePolarity < 0 ? '-' : '+') + '++';
  } else if (typeof orientations !== 'string' || !/^[+-]{9}$/.test(orientations)) {
    throw new Error('Invalid device mounting directions.');
  }
  const polarity = orientations.slice(0, 4);
  const intakePolarity = orientations[6] === '-' ? -1 : 1;
  const feederOpensLow = settings.feederOpensLow ?? false;
  const pollenPortrait = settings.pollenPortrait ?? false;
  if (typeof feederOpensLow !== 'boolean' || typeof pollenPortrait !== 'boolean') {
    throw new Error('Invalid feeder or camera configuration.');
  }
  const motorTypes = normalizeMotorTypes(settings.motorTypes);
  const wheelLayout = settings.wheelLayout ?? 'x';
  if (!['x', 'o', 'tank'].includes(wheelLayout)) throw new Error('Choose a valid drive wheel layout.');
  const geometry = [];
  for (const [key, minimum, maximum] of [
    ['x', 0, 144], ['y', 0, 144], ['heading', -360, 360], ['width', 8, 24], ['length', 8, 24],
  ]) {
    const value = Number(settings[key]);
    if (!Number.isFinite(value) || value < minimum || value > maximum) {
      throw new Error(key + ' must be between ' + minimum + ' and ' + maximum + '.');
    }
    geometry.push(String(value));
  }
  const className = payload.className;
  if (typeof className !== 'string' || !className.trim()) {
    throw new Error('Select or import an autonomous OpMode.');
  }
  const expected = expectedStart &&
    [expectedStart.x, expectedStart.y, expectedStart.headingDeg].every(Number.isFinite)
    ? [String(expectedStart.x), String(expectedStart.y), String(expectedStart.headingDeg)]
    : ['', '', ''];
  return [
    className, alliance, names.join(','), ...geometry, polarity, 'true',
    String(intakePolarity), String(feederOpensLow), String(pollenPortrait),
    ...expected, motorTypes.join(','), orientations, wheelLayout,
  ];
}

function autoClass(source, filename) {
  if (!/@\s*(?:[\w.]+\.)?Autonomous\b/.test(source)) return null;
  const simple = filename.replace(/\.java$/, '');
  const escaped = simple.replace(/[$()*+.?[\\\]^{|}]/g, '\\$&');
  if (!new RegExp('\\bclass\\s+' + escaped + '\\b').test(source)) return null;
  const packageName = /^\s*package\s+([\w.]+)\s*;/m.exec(source)?.[1];
  return packageName ? packageName + '.' + simple : simple;
}

function prepareImports(files, className, nonce, workDir) {
  if (files === undefined || files === null) return null;
  if (!Array.isArray(files)) throw new Error('Imports must be Java source files.');
  if (!files.length) return null;
  if (files.length > 100) throw new Error('Select up to 100 Java files.');
  const lines = [];
  let target = null;
  let total = 0;
  files.forEach((upload, index) => {
    if (!upload || typeof upload !== 'object') throw new Error('Imports must be Java source files.');
    const filename = upload.name;
    const source = upload.source;
    if (typeof filename !== 'string' || typeof source !== 'string') {
      throw new Error('Imports must be Java source files.');
    }
    if (!/^[A-Za-z_$][\w$]*\.java$/.test(filename)) throw new Error('Imports must be Java source files.');
    total += source.length;
    if (total > MAX_IMPORT_BYTES) throw new Error('Java imports must total less than 2.5 MB.');
    const packageName = /^\s*package\s+([\w.]+)\s*;/m.exec(source)?.[1];
    const relative = packageName ? packageName.split('.').join('/') + '/' + filename : filename;
    const strPath = '/str/biobuzz_' + nonce + '_' + index + '.java';
    window.cheerpOSAddStringFile(strPath, source);
    lines.push([index, relative, strPath].join('\t'));
    if (autoClass(source, filename) === className) {
      target = workDir + '/src/' + index + '/' + relative;
    }
  });
  if (!target) throw new Error('Choose a class marked @Autonomous.');
  return { lines, target };
}

async function readVirtualText(path) {
  try {
    const blob = await window.cjFileBlob(path);
    if (!blob) return null;
    return await blob.text();
  } catch (error) {
    return null;
  }
}

async function readVirtualJson(path) {
  const text = await readVirtualText(path);
  if (!text || !text.trim()) return null;
  try {
    return JSON.parse(text);
  } catch (error) {
    return null;
  }
}

export async function runInBrowser(payload, options = {}) {
  const onStage = typeof options.onStage === 'function' ? options.onStage : () => {};
  const runtimeArgs = buildRuntimeArgs(payload, options.expectedStart);
  const className = payload.className;
  const files = payload.files;
  if (files !== undefined && files !== null && !Array.isArray(files)) {
    throw new Error('Imports must be Java source files.');
  }
  const nonce = Date.now().toString(36) + Math.random().toString(36).slice(2, 8);
  const workDir = '/files/biobuzz/' + TAB_ID + '/' + nonce;
  await ensureJava(onStage);
  let runClasspath = SIM_CLASSPATH;
  const imports = prepareImports(files, className, nonce, workDir);
  if (imports) {
    onStage('COMPILING & RUNNING');
    const manifest = '/str/biobuzz_' + nonce + '_manifest.tsv';
    window.cheerpOSAddStringFile(manifest, imports.lines.join('\n') + '\n');
    const compiled = await window.cheerpjRunMain(
      'sim.BrowserCompile', SIM_JAR, workDir, manifest, imports.target, SIM_CLASSPATH);
    const compileStatus = await readVirtualJson(workDir + '/compile-status.json');
    if (!compileStatus) {
      throw new Error('The Java compiler did not finish' +
        (Number.isFinite(compiled) && compiled !== 0 ? ' (exit code ' + compiled + ').' : '.'));
    }
    if (!compileStatus.ok) throw new Error(compileStatus.error || 'Java compilation failed.');
    runClasspath = workDir + '/classes:' + SIM_CLASSPATH;
  }
  onStage('RUNNING JAVA');
  await window.cheerpjRunMain('sim.BrowserRunner', runClasspath, workDir, ...runtimeArgs);
  const runStatus = await readVirtualJson(workDir + '/run-status.json');
  if (!runStatus) {
    throw new Error('The Java run ended without a result. Check the browser console for details.');
  }
  if (!runStatus.ok) throw new Error(runStatus.error || 'Java simulation failed.');
  const resultText = await readVirtualText(workDir + '/result.json');
  if (!resultText) throw new Error('The Java simulation returned no result.');
  let data;
  try {
    data = JSON.parse(resultText);
  } catch (error) {
    throw new Error('The Java simulation returned unreadable output.');
  }
  const consoleText = await readVirtualText(workDir + '/console.txt');
  if (consoleText && consoleText.trim()) data.console = consoleText.slice(-12000);
  return data;
}
