#!/usr/bin/env python3
"""Build the static, browser-run BIOBUZZ simulator into site/.

The output folder works on any static host that supports HTTP Range requests.
deploy.json points Freebuff Sites at site/ and at the Range-capable worker in
static/worker.js.
"""

import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

import serve


ROOT = Path(__file__).resolve().parent
SITE = ROOT / "site"
LIB_NAMES = (
    "pedro-core.jar", "pedro-revhub.jar", "ivy-core.jar",
    "ivy-pedro.jar", "annotations.jar", "kotlin-stdlib.jar",
)
WEB_FILES = ("app.js", "browser-runner.js", "cad.js", "replay3d.js", "style.css")
OCCT_FILES = (
    "occt-import-js.js", "occt-import-js.wasm",
    "license.occt-import-js.txt", "license.occt.txt",
)
STATIC_MARKER = "<script>window.BIOBUZZ_STATIC = true;</script>"


def run(command, what):
    result = subprocess.run([str(part) for part in command], capture_output=True, text=True)
    if result.returncode:
        raise SystemExit(f"{what} failed:\n{result.stderr or result.stdout}")
    return result


def copy_tree_sources(source, destination, suffix=".java"):
    for file in sorted(source.rglob(f"*{suffix}")):
        target = destination / file.relative_to(source)
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(file, target)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", type=Path,
                        help="JDK 17+ folder (default: JAVA_HOME, ../.jdk/jdk-17, or PATH)")
    parser.add_argument("--gradle-user-home", type=Path,
                        default=os.environ.get("GRADLE_USER_HOME") or Path.home() / ".gradle",
                        help="Gradle user directory to check before the bundled libraries")
    args = parser.parse_args()

    java_home = args.jdk or (Path(os.environ["JAVA_HOME"]) if os.environ.get("JAVA_HOME") else None)
    if java_home is None and (ROOT.parent / ".jdk" / "jdk-17").is_dir():
        java_home = ROOT.parent / ".jdk" / "jdk-17"
    if java_home:
        bin_dir = str(java_home.expanduser().resolve() / "bin")
        javac = shutil.which("javac", path=bin_dir)
        jar = shutil.which("jar", path=bin_dir)
    else:
        javac, jar = shutil.which("javac"), shutil.which("jar")
    if not javac or not jar:
        parser.error("Use --jdk or set JAVA_HOME to a JDK 17+ installation.")

    team = ROOT / "TeamCode" / "src" / "main" / "java"
    sdk = ROOT / "java" / "sdk"
    runtime = ROOT / "java" / "runtime"
    adapters = ROOT / "java" / "adapters"
    browser = ROOT / "java" / "browser"
    occt = ROOT / "vendor" / "occt-import-js"
    if not team.is_dir():
        parser.error(f"TeamCode source directory is missing: {team}")
    for name in OCCT_FILES:
        if not (occt / name).is_file():
            parser.error(f"Missing vendor/occt-import-js/{name}.")
    try:
        artifacts = serve.desktop_artifacts(ROOT, args.gradle_user_home.expanduser().resolve())
    except (OSError, ValueError) as error:
        parser.error(str(error))
    if len(artifacts) != len(LIB_NAMES):
        parser.error("Unexpected Java library list.")
    autos = serve.team_autos(team)
    if not autos:
        parser.error("No @Autonomous classes found in TeamCode.")

    if SITE.exists():
        shutil.rmtree(SITE)
    (SITE / "sim" / "lib").mkdir(parents=True)
    (SITE / "assets").mkdir()
    (SITE / "vendor" / "occt").mkdir(parents=True)
    (SITE / "team").mkdir()
    (SITE / "adapters").mkdir()

    for name in WEB_FILES:
        if name != "browser-runner.js":
            shutil.copy2(ROOT / "web" / name, SITE / name)
    html = (ROOT / "web" / "index.html").read_text(encoding="utf-8")
    if STATIC_MARKER not in html:
        html = html.replace("</head>", "  " + STATIC_MARKER + "\n</head>", 1)
    (SITE / "index.html").write_text(html, encoding="utf-8")
    shutil.copy2(ROOT / "assets" / "main-robot.glb", SITE / "assets" / "main-robot.glb")
    for name in OCCT_FILES:
        shutil.copy2(occt / name, SITE / "vendor" / "occt" / name)
    copy_tree_sources(team, SITE / "team")
    copy_tree_sources(adapters, SITE / "adapters")

    with tempfile.TemporaryDirectory(prefix="biobuzz-static-") as temp:
        work = Path(temp)
        lib_paths = []
        for artifact, name in zip(artifacts, LIB_NAMES):
            target = SITE / "sim" / "lib" / name
            if artifact.suffix == ".jar":
                shutil.copy2(artifact, target)
            else:
                with serve.ZipFile(artifact) as archive, archive.open("classes.jar") as source:
                    with target.open("wb") as destination:
                        shutil.copyfileobj(source, destination)
            lib_paths.append(target)
        classes = work / "classes"
        classes.mkdir()
        library_path = os.pathsep.join(map(str, lib_paths))
        base_sources = (sorted(sdk.rglob("*.java")) + sorted(runtime.rglob("*.java"))
                        + sorted(adapters.rglob("*.java")))
        run([javac, "--release", "17", "-encoding", "UTF-8", "-proc:none", "-d", classes,
             "-classpath", library_path, *base_sources], "SDK compile")
        compile_path = os.pathsep.join([str(classes), library_path])
        source_path = os.pathsep.join(map(str, (adapters, team)))
        for name, target in sorted(autos.items()):
            run([javac, "--release", "17", "-encoding", "UTF-8", "-proc:none", "-d", classes,
                 "-classpath", compile_path, "-Xprefer:source", "-sourcepath", source_path, target],
                f"TeamCode compile ({name})")
        browser_sources = sorted(browser.rglob("*.java"))
        run([javac, "--release", "17", "-encoding", "UTF-8", "-proc:none", "-d", classes,
             "-classpath", compile_path, *browser_sources], "Browser runner compile")
        run([jar, "--create", "--file", SITE / "sim" / "sim.jar", "-C", classes, "."],
            "sim.jar packaging")

    # Put the JARs in a version-named folder so browser caches never mix a new
    # page with JARs from an older deploy.
    digest = hashlib.sha256()
    for path in [SITE / "sim" / "sim.jar", *(SITE / "sim" / "lib" / name for name in LIB_NAMES)]:
        digest.update(path.read_bytes())
    version = "v_" + digest.hexdigest()[:12]
    version_dir = SITE / "sim" / version
    version_dir.mkdir()
    shutil.move(str(SITE / "sim" / "sim.jar"), str(version_dir / "sim.jar"))
    shutil.move(str(SITE / "sim" / "lib"), str(version_dir / "lib"))
    runner = (ROOT / "web" / "browser-runner.js").read_text(encoding="utf-8")
    if "__SIM_VERSION__" not in runner:
        raise SystemExit("web/browser-runner.js is missing the __SIM_VERSION__ placeholder.")
    (SITE / "browser-runner.js").write_text(
        runner.replace("__SIM_VERSION__", version), encoding="utf-8")

    session = {
        "classes": sorted(autos),
        "starts": serve.team_starts(team),
        "realtime": True,
        "static": True,
        "simVersion": version,
    }
    (SITE / "session.json").write_text(json.dumps(session, indent=2) + "\n", encoding="utf-8")
    total = sum(file.stat().st_size for file in SITE.rglob("*") if file.is_file())
    files = sum(1 for file in SITE.rglob("*") if file.is_file())
    print(f"Static simulator built in {SITE} ({files} files, {total / 1e6:.1f} MB)")
    print(f"Java classes: {len(autos)} TeamCode autonomous OpModes")
    print(f"Simulator build: {version}")


if __name__ == "__main__":
    main()
