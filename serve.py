#!/usr/bin/env python3
"""Serve the simulator and compile locally trusted Java OpModes."""

import argparse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import ipaddress
import json
import math
import os
from pathlib import Path
import re
import secrets
import shutil
import subprocess
import tempfile
from urllib.parse import urlsplit
from zipfile import BadZipFile, ZipFile


ROOT = Path(__file__).resolve().parent
WEB = ROOT / "web"
TEAM_SOURCE = Path("TeamCode/src/main/java")
DEFAULT_TEAM_PROJECT = ROOT if (ROOT / TEAM_SOURCE).is_dir() else ROOT.parent
ADAPTERS = ROOT / "java" / "adapters"
SDK = ROOT / "java" / "sdk"
RUNTIME = ROOT / "java" / "runtime"
BUNDLED_LIBRARIES = ROOT / "vendor" / "java-libs"
MAX_REQUEST = 3_000_000
SESSION = secrets.token_urlsafe(32)
STATIC = {
    "/": ("index.html", "text/html; charset=utf-8"),
    "/app.js": ("app.js", "text/javascript; charset=utf-8"),
    "/cad.js": ("cad.js", "text/javascript; charset=utf-8"),
    "/replay3d.js": ("replay3d.js", "text/javascript; charset=utf-8"),
    "/style.css": ("style.css", "text/css; charset=utf-8"),
    "/browser-runner.js": ("browser-runner.js", "text/javascript; charset=utf-8"),
    "/vendor/occt/occt-import-js.js": (ROOT / "vendor" / "occt-import-js" / "occt-import-js.js",
                                       "text/javascript; charset=utf-8"),
    "/vendor/occt/occt-import-js.wasm": (ROOT / "vendor" / "occt-import-js" / "occt-import-js.wasm",
                                         "application/wasm"),
    "/assets/main-robot.glb": (ROOT / "assets" / "main-robot.glb", "model/gltf-binary"),
}
ALLOWED_HOST_SUFFIXES = (
    ".agent37.app", ".freebuff.site", ".style.dev",
    ".pinggy-free.link",
)

# The desktop runtime uses the team's pure JVM libraries with simulated FTC
# hardware and Android adapters.
PEDRO_LIBRARIES = (
    ("com.pedropathing", "core", "3.0.1", "jar"),
    ("com.pedropathing", "revhub", "3.0.1", "aar"),
    ("com.pedropathing.ivy", "core", "1.1.1", "jar"),
    ("com.pedropathing.ivy", "pedro", "1.1.1", "aar"),
)

DEFAULT_MOTOR_TYPE = "gobilda312"
PREDEFINED_MOTOR_TYPES = {
    "gobilda312", "gobilda435", "gobilda223", "gobilda117", "gobilda60",
    "gobilda1150", "gobilda1620", "revhd20", "revhd40", "revcorehex", "neverest20",
}
# Device role order: FL, FR, BL, BR, turret, hood, intake, shooter, feeder.
MOTOR_ROLES = {0, 1, 2, 3, 4, 6, 7}
WHEEL_LAYOUTS = {"x", "o", "tank"}
CUSTOM_MOTOR = re.compile(r"custom:(\d+(?:\.\d+)?):(\d+(?:\.\d+)?)")


def normalize_motor_types(raw):
    if raw is None:
        return [DEFAULT_MOTOR_TYPE if index in MOTOR_ROLES else "-" for index in range(9)]
    if not isinstance(raw, list) or len(raw) != 9:
        raise ValueError("Provide a motor type for nine devices.")
    normalized = []
    for index, value in enumerate(raw):
        if index not in MOTOR_ROLES:
            normalized.append("-")
            continue
        if value is None or value == "":
            value = DEFAULT_MOTOR_TYPE
        if not isinstance(value, str):
            raise ValueError("Invalid motor type.")
        value = value.strip()
        if value in PREDEFINED_MOTOR_TYPES:
            normalized.append(value)
            continue
        match = CUSTOM_MOTOR.fullmatch(value)
        if not match:
            raise ValueError("Unknown motor type: " + value[:40])
        rpm = float(match.group(1))
        ticks = float(match.group(2))
        if not 0 < rpm <= 12000:
            raise ValueError("Custom motor RPM must be greater than 0 and at most 12000.")
        if not 0 < ticks <= 100000:
            raise ValueError(
                "Custom motor encoder ticks per revolution must be greater than 0 "
                "and at most 100000."
            )
        if rpm * ticks / 60 > 1_000_000:
            raise ValueError(
                "Custom motor RPM times ticks per revolution must give at most 1,000,000 ticks/s."
            )
        normalized.append(f"custom:{match.group(1)}:{match.group(2)}")
    return normalized


def desktop_artifacts(project, gradle_home):
    declarations = {}
    for relative in ("build.dependencies.gradle", "TeamCode/build.gradle"):
        path = project / relative
        if path.is_file():
            for group, module, version in re.findall(
                r"""(?m)^\s*(?:implementation|api)\s*\(?\s*['"]([\w.]+):([\w.-]+):([^'"]+)['"]""",
                path.read_text(encoding="utf-8"),
            ):
                declarations[group, module] = version
    revhub = declarations.get(("com.pedropathing", "revhub"))
    ivy = declarations.get(("com.pedropathing.ivy", "pedro"))
    if revhub is None and ivy is None:
        return ()
    if (revhub, ivy) != ("3.0.1", "1.1.1"):
        raise ValueError("This simulator supports Pedro Rev Hub 3.0.1 and Ivy Pedro 1.1.1.")

    cache = gradle_home / "caches" / "modules-2" / "files-2.1"

    def find(group, module, version, extension):
        filename = f"{module}-{version}.{extension}"
        for base in (cache, BUNDLED_LIBRARIES):
            directory = base / group / module / version
            direct = directory / filename
            if direct.is_file():
                return direct
            match = next(iter(sorted(directory.glob(f"*/{filename}"))), None)
            if match is not None:
                return match
        return None

    kotlin_group = "org.jetbrains.kotlin"
    # Rev Hub declares Kotlin 2.3.21. The Android build on this machine
    # caches a newer compatible JVM standard library.
    kotlin = find(kotlin_group, "kotlin-stdlib", "2.3.21", "jar") or find(
        kotlin_group, "kotlin-stdlib", "2.4.10", "jar"
    )
    artifacts = []
    for group, module, version, extension in (
        *PEDRO_LIBRARIES, ("org.jetbrains", "annotations", "13.0", "jar")
    ):
        path = find(group, module, version, extension)
        if path is None:
            raise ValueError(
                f"Missing Java library {group}:{module}:{version}. "
                f"Checked the Gradle cache ({cache}) and bundled libraries ({BUNDLED_LIBRARIES})."
            )
        artifacts.append(path)
    if kotlin is None:
        raise ValueError(
            "Missing Kotlin standard library 2.3.21 or 2.4.10. "
            f"Checked the Gradle cache ({cache}) and bundled libraries ({BUNDLED_LIBRARIES})."
        )
    return (*artifacts, kotlin)


def simulation_classpath(compiled, work, artifacts):
    jars = [compiled]
    for index, artifact in enumerate(artifacts):
        if artifact.suffix == ".jar":
            jars.append(artifact)
            continue
        target = work / f"{index}-{artifact.stem}.jar"
        try:
            with ZipFile(artifact) as archive, archive.open("classes.jar") as source:
                with target.open("wb") as destination:
                    shutil.copyfileobj(source, destination)
        except (BadZipFile, KeyError) as error:
            raise ValueError(f"Cannot load classes.jar from {artifact.name}.") from error
        jars.append(target)
    return os.pathsep.join(map(str, jars))


def auto_class(source, filename):
    if not re.search(r"@\s*(?:[\w.]+\.)?Autonomous\b", source):
        return None
    simple = Path(filename).stem
    if not re.search(r"\bclass\s+" + re.escape(simple) + r"\b", source):
        return None
    package = re.search(r"(?m)^\s*package\s+([\w.]+)\s*;", source)
    return f"{package[1]}.{simple}" if package else simple


def team_autos(team):
    autos = {}
    for file in sorted(team.rglob("*.java")):
        if name := auto_class(file.read_text(encoding="utf-8"), file.name):
            autos[name] = file
    return autos


NUMBER = r"[-+]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][-+]?\d+)?"


def field_value(expr):
    expr = expr.strip()
    match = re.fullmatch(rf"Math\.toRadians\(\s*({NUMBER})\s*\)", expr)
    if match:
        return "angle", float(match.group(1))
    match = re.fullmatch(rf"Math\.toDegrees\(\s*({NUMBER})\s*\)", expr)
    if match:
        return "radians", float(match.group(1))
    match = re.fullmatch(NUMBER, expr)
    if match:
        return "number", float(expr)
    return None


def source_start(source):
    values = {}
    for key in ("START_X", "START_Y", "START_HEADING"):
        match = re.search(rf"\b{key}\s*=\s*([^;]+);", source)
        if not match:
            break
        value = field_value(match.group(1))
        if value is None:
            break
        values[key] = value
    if len(values) != 3:
        return None
    x = values["START_X"][1]
    y = values["START_Y"][1]
    kind, heading = values["START_HEADING"]
    if kind == "angle":
        degrees = heading
    elif kind == "radians":
        degrees = math.degrees(heading)
    else:
        degrees = math.degrees(heading) if abs(heading) <= 2 * math.pi + 0.01 else heading
    return {"x": x, "y": y, "headingDeg": degrees}


def start_map(sources):
    routes = {}
    for name, source in sources.items():
        simple = Path(name).stem
        match = re.search(
            rf"super\(\s*POSES\.of\(\s*({NUMBER})\s*,\s*({NUMBER})\s*,\s*({NUMBER})\s*\)",
            source,
        )
        if match:
            routes[simple] = {"x": float(match.group(1)), "y": float(match.group(2)),
                              "headingDeg": float(match.group(3))}
    by_class = {Path(name).stem: (name, source) for name, source in sources.items()}
    starts = {}
    for name, source in sources.items():
        simple = Path(name).stem
        if not re.search(r"@\s*(?:[\w.]+\.)?Autonomous\b", source) or not re.search(
            rf"\bclass\s+{re.escape(simple)}\b", source
        ):
            continue
        start = source_start(source)
        if start is None:
            for route in re.findall(rf"new\s+(\w+)\s*\(\s*\)", source):
                if route in routes:
                    start = routes[route]
                    break
        if start is None:
            parent = re.search(r"\bclass\s+" + re.escape(simple) + r"\s+extends\s+(\w+)", source)
            seen = set()
            while parent and start is None and parent.group(1) not in seen:
                seen.add(parent.group(1))
                parent_source = by_class.get(parent.group(1))
                if parent_source is None:
                    break
                start = source_start(parent_source[1])
                if start is None:
                    route_match = re.search(
                        rf"super\(\s*POSES\.of\(\s*({NUMBER})\s*,\s*({NUMBER})\s*,\s*({NUMBER})\s*\)",
                        parent_source[1],
                    )
                    if route_match:
                        start = {"x": float(route_match.group(1)), "y": float(route_match.group(2)),
                                 "headingDeg": float(route_match.group(3))}
                parent = re.search(r"\bclass\s+" + re.escape(parent.group(1)) + r"\s+extends\s+(\w+)",
                                   parent_source[1])
        if start is None and "extends TwoFlowerAuto" in source:
            # TwoFlowerAuto starts square against the end wall, centered on its CELL.
            blue = re.search(r"isBlue\s*\(\s*\)\s*\{\s*return\s+(true|false)", source)
            if blue:
                start = ({"x": 83.0, "y": 135.0, "headingDeg": 270.0}
                         if blue.group(1) == "true"
                         else {"x": 57.0, "y": 9.0, "headingDeg": 90.0})
        if start is not None:
            package = re.search(r"(?m)^\s*package\s+([\w.]+)\s*;", source)
            key = f"{package[1]}.{simple}" if package else simple
            starts[key] = start
    return starts


def team_starts(team):
    sources = {str(file.relative_to(team)): file.read_text(encoding="utf-8")
               for file in sorted(team.rglob("*.java"))}
    return start_map(sources)


def readable_java_errors(errors, work, import_roots, team):
    for root in import_roots:
        errors = errors.replace(str(root) + os.sep, "")
    errors = errors.replace(str(team) + os.sep, "TeamCode/")
    return errors.replace(str(work) + os.sep, "").strip()


def run_auto(request, team, artifacts=()):
    settings = request["settings"]
    names = settings["names"]
    if len(names) != 9 or len(set(names)) != 9 or any(
        not isinstance(name, str) or not re.fullmatch(r"[\w .-]{1,64}", name) for name in names
    ):
        raise ValueError("Enter nine distinct hardware names with no commas.")
    alliance = settings["alliance"]
    if alliance not in {"red", "blue"}:
        raise ValueError("Choose a valid alliance.")
    polarity = settings.get("polarity")
    if polarity is not None and (not isinstance(polarity, str)
                                 or not re.fullmatch(r"[+-]{4}", polarity)):
        raise ValueError("Invalid wheel mounting directions.")
    intake_polarity = settings.get("intakePolarity", 1)
    if type(intake_polarity) is not int or intake_polarity not in {-1, 1}:
        raise ValueError("Invalid intake mounting direction.")
    orientations = settings.get("orientations")
    if orientations is None:
        if polarity is None:
            raise ValueError("Invalid wheel mounting directions.")
        orientations = polarity + "++" + ("-" if intake_polarity < 0 else "+") + "++"
    elif not isinstance(orientations, str) or not re.fullmatch(r"[+-]{9}", orientations):
        raise ValueError("Invalid device mounting directions.")
    polarity = orientations[:4]
    intake_polarity = -1 if orientations[6] == "-" else 1
    feeder_opens_low = settings.get("feederOpensLow", False)
    pollen_portrait = settings.get("pollenPortrait", False)
    if not isinstance(feeder_opens_low, bool) or not isinstance(pollen_portrait, bool):
        raise ValueError("Invalid feeder or camera configuration.")
    motor_types = normalize_motor_types(settings.get("motorTypes"))
    wheel_layout = settings.get("wheelLayout", "x")
    if wheel_layout not in WHEEL_LAYOUTS:
        raise ValueError("Choose a valid drive wheel layout.")
    geometry = []
    for key, minimum, maximum in (
        ("x", 0, 144), ("y", 0, 144), ("heading", -360, 360),
        ("width", 8, 24), ("length", 8, 24),
    ):
        value = float(settings[key])
        if not math.isfinite(value) or not minimum <= value <= maximum:
            raise ValueError(f"{key} must be between {minimum} and {maximum}.")
        geometry.append(str(value))

    selected = request["className"]
    with tempfile.TemporaryDirectory(prefix="biobuzz-") as temp:
        work = Path(temp)
        compiled = work / "classes"
        compiled.mkdir()
        uploads = request.get("files") or []
        if not isinstance(uploads, list):
            raise ValueError("Imports must be Java source files.")
        expected_start = None
        import_roots = []
        if uploads:
            if len(uploads) > 100:
                raise ValueError("Select up to 100 Java files.")
            candidates = set()
            target = None
            uploaded_sources = {}
            for index, upload in enumerate(uploads):
                if not isinstance(upload, dict):
                    raise ValueError("Imports must be Java source files.")
                filename = upload.get("name")
                source = upload.get("source")
                if not isinstance(filename, str) or not isinstance(source, str):
                    raise ValueError("Imports must be Java source files.")
                if not re.fullmatch(r"[A-Za-z_$][\w$]*\.java", filename):
                    raise ValueError("Imports must be Java source files.")
                # Compile only the chosen OpMode and the sources it uses, so extra
                # imported files cannot break the run. Each import gets its own
                # source root in package layout, ahead of TeamCode in the sourcepath.
                package = re.search(r"(?m)^\s*package\s+([\w.]+)\s*;", source)
                root = work / "imports" / str(index)
                relative = Path(*package[1].split(".")) / filename if package else Path(filename)
                destination = root / relative
                destination.parent.mkdir(parents=True, exist_ok=True)
                destination.write_text(source, encoding="utf-8")
                import_roots.append(root)
                uploaded_sources[f"{index}/{filename}"] = source
                name = auto_class(source, filename)
                if name:
                    candidates.add(name)
                    if name == selected:
                        target = destination
            if selected not in candidates or target is None:
                raise ValueError("Choose a class marked @Autonomous.")
            targets = [target]
            expected_start = start_map(uploaded_sources).get(selected)
            if expected_start is None:
                expected_start = team_starts(team).get(selected)
        else:
            target = team_autos(team).get(selected)
            if target is None:
                raise ValueError("Select or import an autonomous OpMode.")
            targets = [target]
            expected_start = team_starts(team).get(selected)

        classpath = simulation_classpath(compiled, work, artifacts)
        # Simulator adapters come first so Android-only TeamCode helpers keep their
        # desktop replacements, then imported sources, then the rest of TeamCode.
        sourcepath = os.pathsep.join(map(str, (ADAPTERS, *import_roots, team)))
        compilation = subprocess.run(
            ["javac", "--release", "17", "-encoding", "UTF-8", "-proc:none", "-d", str(compiled),
             "-classpath", classpath, "-Xprefer:source", "-sourcepath", sourcepath,
             *map(str, sorted(SDK.rglob("*.java"))),
             *map(str, RUNTIME.rglob("*.java")), *map(str, targets)],
            cwd=work, capture_output=True, text=True, timeout=40,
        )
        if compilation.returncode:
            errors = readable_java_errors(compilation.stderr, work, import_roots, team)
            raise ValueError(errors[:12000] or "Java compilation failed.")
        realtime = bool(artifacts)
        expected_args = ["", "", ""]
        if expected_start is not None:
            expected_args = [str(expected_start["x"]), str(expected_start["y"]),
                             str(expected_start["headingDeg"])]
        process = subprocess.run(
            ["java", "-Xmx128m", "-cp", classpath, "sim.Runtime",
             selected, alliance, ",".join(names), *geometry, polarity, str(realtime).lower(),
             str(intake_polarity), str(feeder_opens_low).lower(), str(pollen_portrait).lower(),
             *expected_args, ",".join(motor_types), orientations, wheel_layout],
            cwd=work, capture_output=True, text=True, timeout=90 if realtime else 20,
        )
        if process.returncode:
            raise ValueError(process.stderr[-12000:] or "Java simulation failed.")
        result = json.loads(process.stdout)
        if process.stderr:
            result["console"] = process.stderr[-12000:]
        return result


class Handler(BaseHTTPRequestHandler):
    def reply(self, status, content, mime):
        self.send_response(status)
        self.send_header("Content-Type", mime)
        self.send_header("Content-Length", str(len(content)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Content-Security-Policy",
                         "default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; base-uri 'none'")
        self.end_headers()
        self.wfile.write(content)

    def reply_json(self, status, value):
        self.reply(status, json.dumps(value).encode(), "application/json")

    def allowed_host(self):
        port = self.server.server_port
        host = self.headers.get("Host", "")
        if host in self.server.allowed_hosts:
            return True
        host = host.lower()
        if host in {f"127.0.0.1:{port}", f"localhost:{port}", f"[::1]:{port}",
                    "127.0.0.1", "localhost", "[::1]"}:
            return True
        hostname = host.split(":", 1)[0]
        if any(hostname.endswith(suffix) for suffix in ALLOWED_HOST_SUFFIXES):
            return True
        try:
            address = ipaddress.ip_address(hostname)
        except ValueError:
            return False
        return address.is_private or address.is_loopback

    def allowed_origin(self):
        origin = self.headers.get("Origin", "")
        host = self.headers.get("Host", "")
        if origin in {f"http://{host}", f"https://{host}"} or origin in self.server.allowed_origins:
            return True
        if not origin:
            return False
        try:
            parsed = urlsplit(origin)
        except ValueError:
            return False
        if parsed.scheme not in {"http", "https"} or not parsed.hostname:
            return False
        if parsed.netloc.lower() == host.lower():
            return True
        return any(parsed.hostname.lower().endswith(suffix)
                   for suffix in ALLOWED_HOST_SUFFIXES)

    def do_GET(self):
        if not self.allowed_host():
            self.reply_json(403, {"error": "Open the simulator at its localhost address."})
            return
        route = urlsplit(self.path).path
        if route == "/api/session":
            self.reply_json(200, {
                "token": SESSION,
                "classes": sorted(team_autos(self.server.team)),
                "starts": team_starts(self.server.team),
                "realtime": bool(self.server.artifacts),
            })
        elif route == "/healthz":
            self.reply_json(200, {"ok": True})
        elif route in STATIC:
            file, mime = STATIC[route]
            try:
                content = (WEB / file).read_bytes()
            except FileNotFoundError:
                self.reply_json(404, {"error": "The requested asset is unavailable."})
            else:
                self.reply(200, content, mime)
        else:
            self.reply_json(404, {"error": "Page not found."})

    def do_POST(self):
        if self.path != "/api/run":
            self.reply_json(404, {"error": "Page not found."})
            return
        if (not self.allowed_host() or not self.allowed_origin()
                or not secrets.compare_digest(self.headers.get("X-Simulator-Session", ""), SESSION)):
            self.reply_json(403, {"error": "Open the simulator from its local page."})
            return
        try:
            size = int(self.headers.get("Content-Length", "0"))
            if not 0 < size <= MAX_REQUEST:
                raise ValueError("Java imports must total less than 3 MB.")
            payload = json.loads(self.rfile.read(size))
            self.reply_json(200, run_auto(payload, self.server.team, self.server.artifacts))
        except subprocess.TimeoutExpired:
            self.reply_json(422, {"error": "The Java run timed out. Check for a loop that "
                                 "never yields or a wait on unavailable hardware."})
        except (ValueError, KeyError, TypeError, AttributeError) as error:
            self.reply_json(422, {"error": str(error)})
        except (OSError, subprocess.SubprocessError) as error:
            self.reply_json(500, {"error": str(error)})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--host", default="0.0.0.0",
                        help="address to listen on (default: 0.0.0.0; requests are limited "
                             "to local, private and preview hosts)")
    parser.add_argument("--port", type=int, default=3000)
    parser.add_argument("--allowed-host", action="append", default=[], metavar="NAME",
                        help="extra Host header value to accept, such as 10.0.0.2:3000 behind a "
                             "preview proxy; repeatable")
    parser.add_argument("--allowed-origin", action="append", default=[], metavar="URL",
                        help="extra Origin URL to accept for /api/run, such as a preview page "
                             "URL; repeatable")
    parser.add_argument("--jdk", type=Path, help="path to a JDK installation")
    parser.add_argument("--team-project", type=Path, default=DEFAULT_TEAM_PROJECT,
                        help="project root containing TeamCode/src/main/java "
                             "(default: bundled TeamCode or parent directory)")
    parser.add_argument("--gradle-user-home", type=Path,
                        default=os.environ.get("GRADLE_USER_HOME") or Path.home() / ".gradle",
                        help="Gradle user directory to check before the bundled libraries")
    args = parser.parse_args()
    project = args.team_project.expanduser().resolve()
    team = project / TEAM_SOURCE
    if not team.is_dir():
        parser.error(f"TeamCode Java source directory does not exist: {team}")
    try:
        artifacts = desktop_artifacts(project, args.gradle_user_home.expanduser().resolve())
    except (OSError, ValueError) as error:
        parser.error(str(error))
    java_home = args.jdk or os.environ.get("JAVA_HOME")
    if java_home:
        os.environ["PATH"] = str((Path(java_home).expanduser() / "bin").resolve()) + os.pathsep + os.environ.get("PATH", "")
    if not all(shutil.which(command) for command in ("java", "javac")):
        parser.exit(1, "Set JAVA_HOME or use --jdk with a JDK 17+ installation.\n")
    with ThreadingHTTPServer((args.host, args.port), Handler) as server:
        server.team = team
        server.artifacts = artifacts
        server.allowed_hosts = frozenset(args.allowed_host)
        server.allowed_origins = frozenset(args.allowed_origin)
        print(f"BIOBUZZ simulator: http://{args.host}:{server.server_port}", flush=True)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass


if __name__ == "__main__":
    main()
