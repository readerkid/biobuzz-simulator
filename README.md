# BIOBUZZ autonomous simulator

This repository contains the simulator server, browser interface, simulated
Java FTC SDK, the team's TeamCode sources, and the Java libraries needed to
compile and run the autonomous OpModes. A fresh clone runs without Android
Studio, Gradle, or an FTC project. A static build in `site/` also compiles
and runs Java in the browser with CheerpJ 5.0, for hosts such as Freebuff
Sites (see **Hosted static site**).

## Requirements and start

- Python 3.8 or newer.
- JDK 17 or newer, with `java` and `javac` on `PATH`. You can also set
  `JAVA_HOME` or pass `--jdk /path/to/jdk`.
- On Debian or Ubuntu: `sudo apt-get update && sudo apt-get install -y python3 openjdk-17-jdk-headless`.

Clone and start the simulator:

```sh
git clone https://github.com/readerkid/biobuzz-simulator.git
cd biobuzz-simulator
python3 serve.py
```

Open [the local simulator](http://127.0.0.1:3000/). Stop the server with
Ctrl+C. `serve.py` listens on port 3000 on all network interfaces by default.
It answers only when the `Host` header is localhost, a private IP address, or a
cloud preview host (`*.agent37.app`, `*.freebuff.site`, `*.style.dev`), and
`/api/run` also checks the `Origin` header and the page session token. For a
local-only server, start it with `python3 serve.py --host 127.0.0.1 --port 8765`.
Extra `Host` or `Origin` values can be added with `--allowed-host` and
`--allowed-origin`. To use it on a remote Linux machine, forward the port from
your computer:

```sh
ssh -L 3000:127.0.0.1:3000 user@your-server
```

Then open <http://127.0.0.1:3000/> in the browser on your computer.

The repository includes:

- `TeamCode/src/main/java`: the team's TeamCode snapshot at commit `a1e0d9a`.
  It includes `BlueHiveGardenAuto` and `RedHiveGardenAuto`. This is source for
  the simulator, not a full Android Studio project.
- `build.dependencies.gradle` and `TeamCode/build.gradle`: the build files
  `serve.py` reads to check the library versions.
- `vendor/java-libs/`: Pedro Rev Hub 3.0.1, Pedro core 3.0.1, Ivy core 1.1.1,
  Ivy Pedro 1.1.1, JetBrains annotations 13.0, and Kotlin standard library
  2.4.10. `serve.py` uses these when the Gradle cache does not have a library.

To use a different FTC project or Gradle cache, pass `--team-project` or
`--gradle-user-home`:

```sh
python3 serve.py --team-project /path/to/FtcRobotController2026-2027
```

The default OpMode is **PedroPollenShootAndPark** when it is present.
The available OpMode list includes every TeamCode `@Autonomous` class,
including **Blue Hive Garden Auto** and **Red Hive Garden Auto**.
`/api/session` reads `START_X`, `START_Y` and `START_HEADING` from each
OpMode (and route starts from `BlueAlliancePaths` / `RedAlliancePaths`).
Selecting a known OpMode shows its `startingPose()` and selects the
**OpMode start** preset by default. For Pedro this is (132.4, 9.8) in at
90°, with the wheel names and directions from Pedro's `Constants`, plus
the intake, blocker and portrait Limelight settings. The default 18 × 18
in collision footprint matches `RobotConfig`. The field clamps the robot
center as needed to keep that rotated footprint inside the walls.
If the field pose differs from the OpMode start pose, the setup panel
shows a clear warning, and the run log also warns at 0.00 s. `startingPose()`
is never edited in TeamCode. `GoBildaPinpointDriver.setPosition()` also
records a Pinpoint start-mismatch warning in the run log.
Pedro Rev Hub 3.0.1 and Ivy 1.1.1 run from the bundled Java libraries, or
from a Gradle cache when present, with simulated Pinpoint odometry, color
sensing and Limelight detections.
The replay becomes available after the 30-second run because the
libraries use wall-clock timers. FTC Panels telemetry goes to the
run log and the simulated camera reports detections without a video feed.

## Run your autonomous

1. Put your team's Java `@Autonomous` OpMode in TeamCode and
   select it after pressing **Refresh TeamCode**, or use **Import
   Java** to select the OpMode and its Java source helpers together.
   Only the selected OpMode and the sources it uses are compiled, so
   unrelated files in an import do not stop the run. On the hosted
   static site, the browser compiles and runs the selected OpMode with
   CheerpJ (see **Hosted static site**).
2. Choose an alliance and starting pose. Coordinates are inches from
   the lower-left corner on screen. Heading 0° faces right and +90°
   faces up. A known OpMode selects **OpMode start** and fills its own
   `startingPose()`; editing X, Y or heading changes the preset to
   Custom and shows the start warning if the pose no longer matches.
   The Side wall and End wall presets put the robot center half its
   configured length in from the wall, facing into the field. Side wall
   is at Y = 72 in. A practice-start log line warns when the configured
   pose is off the wall, outside its alliance half, touches a flower or
   hive structure, or overlaps a loading zone. Each run begins with
   four pollen carried.
3. Expand **Driver Station config** and match the names in the table
   to your `hardwareMap` calls. Pick each motor type, choose **Reversed (−)**
   for a motor or servo that your OpMode reverses with `setDirection`, and
   choose the wheel layout. The panel header shows a live drive summary.
   Each device row also lists the CAD part that moves with it. **Run
   autonomous** checks the names and custom motor values first.
4. Click **Run autonomous** and inspect the replay, field events,
   telemetry and estimated score. The replay covers the full match:
   30 s AUTO, 8 s transition, and 2 min TELEOP (158 s total). The
   results show match score, AUTO score, TELEOP score, LEAVE, total
   PARK, HIVE TIPS, FLOWER, GARDEN and CELL, with a detailed breakdown
   line. The timeline can be scrubbed.

## Hosted static site

`static_build.py` builds a static copy of the simulator in `site/`. It
compiles the simulated FTC SDK, the runtime, the bundled TeamCode
OpModes and the browser Java helpers ahead of time. The page then loads
CheerpJ 5.0 from the CheerpJ CDN, compiles imported Java sources with
the Java 17 compiler in the browser, and runs the selected OpMode in a
Java 17 virtual machine in the browser. The host serves files only; it
needs no Python, JDK or Java server.

```sh
python3 static_build.py --jdk ../.jdk/jdk-17
```

The build writes `site/` (about 22 MB, gitignored). The simulator JARs
go into a version-named folder `sim/v_<hash>/`, and the built
`browser-runner.js` uses that folder, so a browser cache does not mix
JARs from an older deploy with a newer page. Serve `site/` with a
static server that supports HTTP `Range` requests, or use the Freebuff
Sites worker in `static/worker.js` with the manifest `deploy.json`.
`static/worker.js` serves the files from `env.ASSETS`, adds `Range` and
`206 Partial Content` responses for `.jar` files (CheerpJ reads JARs with
range requests), and sets correct MIME types. Other static hosts need
range support for JAR and WebAssembly files. If you set a Content
Security Policy there, allow `https://cjrtnc.leaningtech.com` for
scripts, fetches, styles and workers, and allow WebAssembly compilation
(`'wasm-unsafe-eval'`, and `'unsafe-eval'` if the CheerpJ runtime asks
for it) for CheerpJ and the OCCT module.

In static mode the page loads `/session.json`; **Refresh TeamCode** is
hidden because the TeamCode list is fixed at build time. On the first
run the page shows **LOADING JAVA** while it downloads the Java runtime
from the CheerpJ CDN, then **RUNNING JAVA** and finally **REPLAY READY**.
The run is real time, so a 30 s autonomous still takes at least 30 s.
Later runs reuse the cached runtime and start faster. The browser needs
an internet connection on the first run to fetch the CheerpJ runtime.

Imported Java works the same way as on the local server: select the
OpMode and helper `.java` files together. The page writes the sources
into the browser file system and `BrowserCompile` runs `javac` through
CheerpJ; only the selected OpMode and the sources it uses are compiled.
Compile errors show the javac diagnostic in the run log. Imports are
limited to 100 files and 2.5 MB per upload and must use the simulator's
FTC SDK stubs and the bundled Pedro 3.0.1, Ivy 1.1.1, annotations and
Kotlin libraries; other Android or FTC libraries fail to compile.

CheerpJ is a third-party product of Leaning Technologies. This project
uses the free CheerpJ Community licence for personal, educational,
hobby and non-commercial open-source projects, with the "Built with
CheerpJ" credit in the page footer, and loads CheerpJ from the official
CDN. Review the
[CheerpJ licence](https://cheerpj.com/docs/licensing) before
commercial use or self-hosting the runtime. `static_build.py` also needs
JDK 17 at build time only.

Checked here on December 19, 2026:

- Local static build (an earlier audit build before tab-scoped work
  folders and versioned JAR paths, `site/` on port 3000 with Range
  support, in the cloud browser): the default `PedroPollenShootAndPark`
  run showed LOADING JAVA, RUNNING JAVA and REPLAY READY; score 10,
  556 frames, AUTO 0, TELEOP 10. The first run took about 70 s (Java
  runtime download, compile and the 30 s real-time autonomous).
- Imported Java: a two-file package (`OtherTeamDrive.java` with helper
  `Drive.java`) compiled in the browser (COMPILING & RUNNING, then
  RUNNING JAVA) and ended REPLAY READY with score 13, AUTO 3, telemetry
  `team: Other Team` and `drive: done`. A broken `Broken.java` ended
  RUN FAILED with `otherteam/auto/Broken.java:10: error: cannot find
  symbol` in the run log. A broken unreferenced file in the same upload
  did not stop the selected OpMode.
- CAD: `cube.step` gave 1 part and 12 triangles, `cube.iges` gave 1 part
  (`Solid1`) and 12 triangles, and the 140 KB CAx-IF `as1_pe_203.stp`
  sample gave 18 parts and 3,848 triangles.
- Freebuff Sites preview
  <https://biobuzz-simulator-5afgfg-preview.freebuff.site/> (final
  versioned build deployed from `deploy.json` with `static/worker.js`):
  the worker returned `206 Partial Content` with correct byte slices for
  JAR and WASM range requests (also checked locally with `wrangler dev`
  and Node); the default OpMode showed RUNNING JAVA and ended REPLAY
  READY with score 10 and 556 frames in 36.5 s with a warm CheerpJ
  runtime cache; the imported two-file OpMode showed COMPILING &
  RUNNING, RUNNING JAVA and ended REPLAY READY with score 13 and AUTO 3
  in 12.9 s; two browser tabs ran imported OpModes at the same time and
  both ended REPLAY READY with score 13 (tab-scoped work folders);
  `Broken.java` showed `otherteam/auto/Broken.java:10: error: cannot
  find symbol`; and `cube.step` imported as 1 part and 12 triangles.
  Production is not published yet. The site ID for this workspace is in
  `biobuzz-site-id.txt` in the chat workspace, not in this repository.

## 3D field replay

The field opens in **3D height view**. Drag to orbit, right-drag to pan
to different areas, scroll to zoom, and double-click (or press **Reset
view**) to restore the default view.
Use **Overhead** to switch to the flat field map and **3D height view**
to return. The robot in 3D is the current robot model (Main Robot by
default, or your imported CAD), drawn with the WebGL CAD renderer in the
field camera with robot yaw and mechanism poses. It is not a flat
top-view image. In the overhead view, the robot uses a top view of the
same model.

Each HIVE shows two CELLS with gabled pentagon openings from the
official BIOBUZZ field CAD: about 20 in wide, 14 in tall, and 11 in
deep. The CAD opening centers of each HIVE are about 42 in apart
because the two CELLS face opposite directions and are about 11 in
deep each; their back faces are about 20 in apart, close to the
manual's approximate 18.8 in spacing. The opening plane tilts about
29° from vertical and faces the
outboard side: the blue upward CELL faces the scoring side and the red
upward CELL faces the audience side. The active opening center is at
57.3 in with a height ruler. At a HIVE tip, the seesaw visibly swings
60 degrees about its pivot and the paired CELL rotates up on the
opposite side, so the active opening moves to that end. The active CELL
shows its tracked pollen and nectar counts; the other upward CELL shows
its three staged nectar. The hives draw a closed outer shell, shaded inner
tunnel, honeycomb panels, layered support frames, feet and ground shadows,
with count pills above the openings.

In 3D, each air ball shows a vertical drop line and height in inches.
Every shot gets a path and an **IN**, **OVER**, **UNDER**, **MISS**, or
**FLOWER** badge once it resolves. IN means the ball crossed the tilted
opening plane inside the pentagon profile. FLOWER means it entered a
flower top opening. OVER and UNDER mean it crossed the plane above the
peak or below the bottom within the opening width; MISS means it crossed
outside the opening width or never reached the plane. Badges include the
crossing or closest height, and the HUD totals the outcomes seen so far.
The run JSON includes a `shots` array with each shot’s time-stamped 3D
track, launch speed, launch elevation, first opening-plane crossing height,
closest distance and height, outcome, and the `opening` geometry.
Frames include `phase` (AUTO, TRANSITION, TELEOP), ground/air `pieces`,
and `flowerPieces` with stack heights. The 3D scene is projected onto a
2D canvas, with the robot CAD mesh drawn by the WebGL renderer; it is
not a separate physics model. The WebGL depth buffer also receives the
nearer HIVE CELL faces, hive frame legs and flower tube strokes, so
nearer scene objects hide the robot mesh when you orbit behind them.
The CPU fallback renderer masks the same occluder triangles over the
robot layer.

The Java process runs locally with your account permissions. Import
and run Java you trust. The runner compiles against a limited simulated
FTC SDK with common motor, encoder, servo, gamepad, yaw IMU, timer,
telemetry, Pinpoint odometry, Limelight and Android `Log` APIs. It
compiles only the selected OpMode and the sources it uses, so extra
files in an import do not stop the run. Other Android APIs and external
robot libraries such as Road Runner require separate simulator
integration.
FTC `sleep`, `idle` and active-loop checks advance the simulated clock.
Use those calls in routines that wait for time or hardware to change.
The clock follows simulation steps, so Java wall-clock APIs give real
elapsed time. Iterative OpModes receive `init`, one `init_loop`,
`start`, a 50 Hz `loop`, and `stop`. The setup assumes immediate START.

## Default robot and hardware

| Role | Hardware name | Simulator behavior |
| --- | --- | --- |
| Mecanum drive | `frontLeft`, `frontRight`, `backLeft`, `backRight` | Four motors, an 18 × 18 in footprint, a nominal 60 in/s forward speed |
| Front rubber-band intake | `intake` | Positive power collects into a four-piece FIFO at the CAD roller mouth, negative power ejects in front of the roller |
| Under-shooter | `shooter` | Actual encoder ticks/s (capped at 2300) sets exit speed: 410 in/s at full speed, 60° pollen / 57° nectar; fires from the top gap between the CAD flywheel and hood when the feeder is open and the intake feeds |
| Feed gate | `feeder` | Assumed servo: with Low selected, physical position below 0.1 feeds while held open; with High selected, above 0.55 feeds. TeamCode defaults are open 0.0 and closed 0.50. |
| Turret | `turret` | Servo positions 0, 0.5 and 1 correspond to −90°, forward and +90° |
| Hood | `hood` | Physical servo positions below 0.5 select pollen and positions at or above 0.5 select nectar |
| Limelight | Any name requested as `Limelight3A` | Fixed above intake, aimed along chassis heading, with a representative alliance-hive tag |
| IMU | Any name requested as `IMU` | Robot yaw and reset support |

The table lists generic names. **Team defaults** uses this team's names from
Pedro's `RobotConfig`: `frontLeftMotor`, `frontRightMotor`, `backLeftMotor`,
`backRightMotor`, `turret`, `shooterSize`, `intake`, `shooter` and `blocker`.
It also reverses the left wheels and intake, sets the feed servo to open low,
selects the pollen-in-portrait Limelight pipeline and uses an 18 × 18 in
footprint. TeamCode OpModes apply these team defaults until you edit or save
hardware settings in the browser.

## Motors, mounting and wheel layouts

Open **Motors, servos, names & directions** under **Driver Station
config**. It is the robot configuration, like on the Driver Station: nine
devices (seven motors and two servos), each with a name, and each motor
with a type and each device with a direction. The drive motor type and
wheel layout controls update the summary line (`4× goBILDA 312 RPM ·
~60 in/s drive · Mecanum X` by default). Valid settings are saved in
browser local storage, so they survive a page reload; invalid values are
not saved, and **Run autonomous** checks them before sending a run.

- **Device names:** Map each role to the name in your `hardwareMap` calls.
  Names must be 1–64 characters from letters, digits, spaces, `.`, `_` or `-`,
  and all nine names must be different. The seven motors are assigned in this
  order: front left, front right, back left, back right, turret, intake,
  shooter (hood and feed are servos).
- **Orientation:** **Normal (+)** keeps the code direction unchanged.
  **Reversed (−)** flips motor power or mirrors a servo position. Choose
  Reversed when the OpMode calls `setDirection(REVERSE)` on that device, so a
  positive forward command in the OpMode still moves the robot or mechanism
  forward. For the hood and feed servos, Reversed maps position `p` to `1 - p`.
- **Drive motor type:** Sets all four wheel motors at once. Changing one wheel
  shows **Mixed (per wheel)** so each wheel can use its own motor.
- **Drive wheel layout:** **Mecanum X** is the standard roller pattern.
  **Mecanum O** flips the strafe direction while keeping forward and turn the
  same. **Tank / no strafing** ignores strafe commands on a four-wheel mecanum
  base.
- **Feed servo opens at** and **Limelight target:** Match the servo position
  that opens the feed gate and the Limelight pipeline you use. Width and
  length set the collision footprint for field checks and the start preset.
- **Team defaults** restores the team configuration above. **Generic
  defaults** uses generic names, goBILDA 312 RPM motors, all Normal (+)
  orientations, Mecanum X, feed opens high and hive tags.

| Motor type ID | Motor | Free speed (RPM) | Encoder ticks per rev |
| --- | --- | ---: | ---: |
| `gobilda312` | goBILDA 312 RPM (default) | 312 | 537.7 |
| `gobilda435` | goBILDA 435 RPM | 435 | 384.5 |
| `gobilda223` | goBILDA 223 RPM | 223 | 751.8 |
| `gobilda117` | goBILDA 117 RPM | 117 | 1425.1 |
| `gobilda60` | goBILDA 60 RPM | 60 | 2786.2 |
| `gobilda1150` | goBILDA 1150 RPM | 1150 | 145.1 |
| `gobilda1620` | goBILDA 1620 RPM | 1620 | 103.8 |
| `revhd20` | REV HD Hex 20:1 | 300 | 560 |
| `revhd40` | REV HD Hex 40:1 | 150 | 1120 |
| `revcorehex` | REV Core Hex | 125 | 288 |
| `neverest20` | NeveRest Orbital 20 | 344 | 537.6 |
| `custom:<rpm>:<ticks>` | Custom motor | up to 12000 | up to 100000 |

Custom motor RPM × ticks per revolution must give at most 1,000,000 ticks/s
(for example, 400 RPM × 1000 ticks/rev is 6,667 ticks/s). The UI, server and
Java runtime enforce the same RPM, ticks and ticks/s limits. Both custom
values must be greater than 0; the custom input boxes ask for at least
0.1 RPM and 1 tick per revolution.

A motor type sets the free speed and encoder counts per output revolution.
Drive speed scales from the 312 RPM reference (60 in/s nominal), the encoder
reports ticks based on the selected motor, `getMotorType()` reports the motor
metadata, wheel and intake animation speeds follow the motor's free speed,
and flywheel spin uses the motor's actual shaft speed (the default goBILDA
312 RPM motor keeps the original capped flywheel animation). Turret feedback
scales its ticks per 90° from the selected motor encoder. Shooter exit speed
still maps actual shooter encoder ticks/s to the TeamCode saturation of 2300
ticks/s, so a slower motor with fewer ticks per rev can reach the same launch
speed at a different fraction of full power. Servo roles (hood and feed) have
no motor type. Non-default motors, wheel layout or mounting signs log one
`Hardware setup:` line with the drive summary, wheel layout and each role's
mounting sign.

The UI sends `motorTypes` (nine strings, empty for servos), `orientations`
(nine characters in role order FL, FR, BL, BR, turret, hood, intake, shooter,
feed) and `wheelLayout` (`x`, `o` or `tank`) as optional `/api/run` settings.
Older payloads with only `polarity` and `intakePolarity` and no new fields
still work and keep the original defaults.

## Import your CAD

The default preview, overhead field marker and 3D field robot use Main
Robot, converted locally from the revised Onshape STEP export,
`Main Robot (1).step`. The bundled GLB keeps 909,906 triangles (from the
2,734,907-triangle STEP export) across 15 named parts, so plate holes,
wheels, rollers, and shooter details stay sharp. It measures about
18.9 × 17.8 × 14.8 in including the turret; the overhead envelope is
18.9 × 17.8 in. The outlined field rectangle shows the separate
collision footprint configured for the run. The robot view animates
each wheel from its own drive motor. The front roller and transfer
rollers share the `intake` control. The flywheel follows `shooter`,
the rotating stage follows `turret`, and the feed blocker follows
the feed servo (`blocker` in the Pedro preset). The visual blocker
opening angle and direction are estimates. The size rack follows
the turret; TeamCode sets `shooterSize` to 0.38 for pollen and 0.68 for nectar.
**Use generic robot** restores the
generic preview and field marker, and **Use Main Robot** brings the
team model back.

Export a GLB with embedded, uncompressed geometry, a named OBJ
assembly, an STL, or a STEP, IGES or BREP exchange file. GLB, OBJ and
STEP/IGES assemblies keep named parts where the file provides names,
which the simulator uses to suggest motors and servos. A binary STL
imports as one mesh. The preview uses approximate pivots based on part
geometry.

Imported CAD can do the same jobs as Main Robot: it appears in the
preview, the 3D field and the overhead field, and its parts move with the
simulated motors and servos. Use **Motors & servos** under **Robot
model** to select the parts and set the config like on the Driver Station:

- **Select the motors and servos:** each CAD part has a role list with
  **Drive motors**, **Mechanism motors**, **Servos** and **Other**
  groups. The labels show the Driver Station config that drives the
  part, for example `Front left drive — frontLeftMotor (goBILDA 312 RPM,
  reversed)` or `Hood servo — shooterSize (servo, reversed)`. Assign two
  or more parts to the same device when a mechanism uses several meshes
  (for example two intake rollers). Parts assigned to the **Shooter
  motor** or **Hood servo** follow the part assigned to the **Turret
  motor** around the turret pivot, as on the real robot. Each moving
  part turns about its mechanism axis: lateral for wheels, rollers,
  flywheel, hood and feed blocker; vertical for the turret. **All wheels
  (shared)** spins all wheel parts together, **Limelight** marks the
  camera, and **Fixed** keeps a part still.
- **Driver Station config:** the **Driver Station config** panel sets
  each device name, motor type (preset or custom RPM and encoder ticks)
  and direction, like on the Driver Station. The same settings drive the
  OpMode and the imported CAD. Each device row lists the CAD part or
  parts assigned to it. The link in **Motors & servos** opens the panel.
- **Saved assignments:** part assignments and the unit choice are saved
  in this browser for each CAD file name, so importing the same file
  again restores them. **Auto-assign parts** resets the part roles to the
  name-based guesses.
- **Model units:** imported STEP, IGES and BREP files are converted to
  millimeters, and GLB files use meters. For OBJ and STL files the
  simulator picks the unit (m, cm, mm or in) that gives a robot-scale
  size. Choose another unit under **Model units** if the detected size
  is wrong. The CAD envelope in inches is shown above it.
- **Automatic guesses:** names such as `Front Left Wheel` or
  `FrontLeftWheel`, `Intake Roller`, `Shooter Flywheel`, `Shooter Hood`,
  `Turret Stage`, `Feed Blocker` and `Limelight` get the matching role.
  Parts named as mounts, housings, brackets, plates, rails, panels,
  covers or bases stay **Fixed**, like other unmatched parts. Review the
  assignments after import. A file with one mesh can follow only one
  motor, servo or role.

STEP (`.step`, `.stp`), IGES (`.iges`, `.igs`) and BREP (`.brep`) files
are converted in the browser with
[occt-import-js](https://github.com/kovacsv/occt-import-js) 0.0.23
(Open CASCADE, LGPL-2.1; license files in `vendor/occt-import-js/`).
No server is involved and the CAD file does not leave the computer.
The first exchange import loads the 7.6 MB WebAssembly module, which
the browser caches for later imports. Large STEP assemblies can pause
the page while OCCT tessellates them. For GLB, the model assumes Y-up
and converts to Z-up; OBJ, STL and exchange files (STEP, IGES, BREP)
are treated as Z-up in this viewer.

Imported CAD drives the robot preview, the 3D field robot and the
overhead marker. Set the measured footprint in **Driver Station config**
for field collision checks. Mass, turret joint geometry, camera, actuator
wiring and physics are supplied by the generic simulation assumptions,
so an imported CAD file changes the visual robot and its part motion, not
the simulated robot model.

## What the run models

The mechanism model uses the Main Robot CAD (`main-robot.glb`). The front
intake roller is centered 6.62 in forward of the robot center with its
12.3 in CAD roller at 8.07 in forward; its compliant side guides give an
effective capture width of 15.2 in. Running the intake motor also
drives the transfer; a shot feeds only while intake is powered forward,
the shooter is spinning, and the feeder/blocker is open. Collected floor
pieces and aligned flower-bottom pollen enter the four-piece FIFO at that
front roller. The turret pivots at 3.02 in behind the robot center. The
ball origin is at the top gap between the flywheel and hood: above the
flywheel mesh center (1.02 in behind and 11.72 in above robot center) by
the flywheel and piece radii. It follows the turret rotation about that
CAD pivot, and the replay muzzle marker uses the same CAD-derived launch
point.

The field models a nominal 144 in square with tape positions from the
official field CAD: red loading zone x 0–12, y 96–119 in; blue loading
zone x 132–144, y 25–48 in; red garden x 1.9–24.6, y 1.9–3.9 in; blue
garden x 119.4–142.1, y 140.1–142.1 in; and four flowers at (140, 96),
(48, 140), (4, 48), and (96, 4). It models one active robot. Each run
starts with four pollen in the robot cargo (the four-pollen preload),
four pollen stacked in each flower, and four pollen against each garden's
perimeter line. The other three robots and their preloads are not
simulated.

### Full-match timeline

`Runtime` runs 7,900 ticks at 50 Hz (DT = 0.02 s), matching manual 10.4:

| Period | Match time | Ticks | Model |
| --- | --- | --- | --- |
| AUTO | 0–30 s | 1500 | The selected `@Autonomous` OpMode runs in real time |
| Transition | 30–38 s | 400 | Robot outputs are off and the robot stays still (G403-style motionless transition) |
| TELEOP | 38–158 s | 6000 | Robot stays at its AUTO end pose; there is no gamepad driver-input model |

The remaining 6,400 ticks run after the OpMode stops, so a real-time run
still finishes in about 32 seconds. The timeline shows AUTO,
TRANSITION and TELEOP. Frames are captured every 0.1 s in AUTO and every
0.5 s in the rest of the match. A `TELEOP started` event marks 38.00 s.

### Scoring rules followed

| Scoring item | Manual rule | Simulator behavior |
| --- | --- | --- |
| LEAVE (3) | 10.5.4 / Table 10-2 | Assessed at end of AUTO: robot footprint strictly inside all four walls after starting with the footprint touching a wall |
| AUTO PARK (5) | 10.5.4, G304 | Assessed at end of AUTO: robot at least partially overlaps its own LOADING ZONE |
| TELEOP PARK (5) | 10.5.4, G304 | Assessed at end of match: robot at least partially overlaps its own LOADING ZONE |
| HIVE TIP (20) | 10.5.1 | Active CELL tips at 8 pollen, or 3 pollen and 3 nectar; it starts with 3 nectar, resets to empty, swings to the paired CELL, and spills all contents on the tipped CELL's own side around its lowered base. Tips completed before TELEOP starts count as AUTO, later tips as TELEOP |
| FLOWER ownership and pieces (2 each) | 10.5.2 | At end of match, qualifying pieces are those at least partially between the middle and top rings; the top-most qualifying NECTAR color owns the flower and scores 2 for every qualifying piece in it, regardless of color |
| FLOWER Bottom NECTAR Bonus (5) | 10.5.2 | At end of match, the bottom-most qualifying NECTAR color earns the 5-point bonus for that flower |
| GARDEN (1 each) | 10.5.3 | At end of match, each POLLEN or NECTAR at least partially in the active alliance's garden scores 1 for the garden color, regardless of who placed it |
| CELL end state (2 each) | 10.5.4 | At end of match, each pollen or nectar left in the active alliance's upward-facing CELL scores 2 |

Scoring details and approximations:

- Flower geometry uses the manual's approximate 4 in top opening and
  21.5 in top height, with the middle ring at about 4.0–5.35 in from the
  field mitigation guide. The official Onshape scoring-volume page is
  JavaScript-only, so the scoring volume is approximated as a vertical
  cylinder between z = 5.35 in and z = 20.35 in with radius 2.5 in plus
  piece radius. It is not the exact CAD volume.
- Flower contents are a vertical stack. The initial 4 pollen stack has
  the bottom pollen below the scoring volume and the upper 3 qualifying.
  Shots enter a flower only from above, by crossing z = 21.5 in within
  the approximate opening radius. POLLEN may enter at any time. NECTAR
  entering before 98.00 s (60 seconds remaining) still counts at the end
  but logs a `G410 violation` and increments `g410Violations`; penalties
  are not converted to points (G410).
- GARDEN qualification uses circle/rectangle overlap for the piece
  radius, so a piece partly in the zone counts. Flower pieces are not in
  the garden zones. Only the active alliance's garden is scored in its
  result; the other garden's points would go to the opponent.
- LEAVE requires the configured robot footprint to touch a field wall
  at the start (the pose is clamped to the wall if needed) and to be
  strictly inside all four walls at the end of AUTO. The default 18 × 18
  in footprint at (132.4, 9.8) does not touch a wall, so it scores no
  LEAVE unless the pose or footprint is changed to meet the wall.
- A missed shot that lands out of the field is removed and cannot score
  in a GARDEN or other zone. G405 ejection penalties are not applied.
- Human NECTAR (G426/G427): five NECTAR are staged off-field for the
  active alliance. One NECTAR enters the FIELD through the alliance's
  own LOADING ZONE tile after each own HIVE tip, and all remaining NECTAR
  are entered when 60 seconds remain (98.00 s match time). Each entered
  NECTAR spawns touching the tile inside the LOADING ZONE and logs
  `G426/G427`. Because TELEOP has no driver input, the robot does not
  pick up these pieces; they still appear in frames and can affect a
  garden only if a later model moves them.
- `result` reports `leave`, `autoPark`, `teleopPark`, `autoHive`,
  `teleopHive`, `flower`, `flowerOwned`, `flowerBottom`, `garden`,
  `gardenPieces`, `cell`, `cellPieces`, `autoScore`, `teleopScore`,
  `score`, `tips`, `autoTips`, `flowerDetail`, `nectarEntered` and
  `g410Violations`. `park` is the sum of AUTO PARK and TELEOP PARK;
  `hive` is 20 × total tips.

### Contact rules enforced

- **G415 / G417 / G418 flower and hive contact:** the robot footprint is
  blocked from overlapping flower tube cylinders (radius 4.2 in around
  each flower center), the projected 2D convex hull of each CAD HIVE
  CELL (opening profile plus 11 in depth), and the two approximate hive
  support braces. When contact starts, the run log records `Robot
  contacted a FLOWER tube (G415/G418)`, `Robot contacted a HIVE CELL
  (G415/G417)`, or `Robot contacted a hive support`. Motion is rejected
  instead of passing through, so contact cannot grab, attach, move or
  tip a field element.
- **G418 flower interaction:** the intake can remove only the bottom-most
  POLLEN from a flower stack, through the bottom retrieval opening. NECTAR
  at the bottom cannot be removed; the intake refuses it and logs `G418`.
  NECTAR on the ground inside the flower footprint is also refused.
  Shots can only add pieces through the top opening. The tube cylinder
  and bottom access range are approximations.

### Known limits and missing rules

- TELEOP driving is not simulated. The robot holds its AUTO end pose for
  the transition and all 120 s of TELEOP, so TELEOP COLLECTION, shooting,
  driver control and real G404 end-of-TELEOP motion are not tested. A
  model can still earn TELEOP PARK if it ended AUTO inside its loading
  zone.
- Only one robot exists. Robot-robot contact rules (G419–G421), opponent
  robots, opponent preloads, opponent scoring and opponent strategy are
  absent. Only the active alliance's score is reported.
- Fouls are not added to the score. G410 is logged and counted, but MAJOR
  FOUL, MINOR FOUL, YELLOW CARD and RED CARD effects on match score are
  not modeled. G415/G417/G418 violations are blocked and logged, not
  penalized.
- The run log keeps match, rule, contact and warning events separate
  from telemetry. Telemetry is capped at 200 lines and simulator events
  at 600 lines, so a telemetry flood cannot drop phase or scoring logs.
- G415/G417/G418 contact uses a top-down footprint approximation: the
  projected HIVE CELL hull blocks the robot even though the real cells
  are elevated, and the flower is a vertical cylinder. There is no 3D
  contact shape and no robot grabbing behavior.
- G304 starting-setup checks are approximate. The practice-start warning
  checks wall contact, alliance half, flower/hive proximity and loading
  zone, but not every G304 preload and setup condition. The default
  TeamCode start (132.4, 9.8, 90°) can log the practice-start warning
  with an 18 × 18 in footprint because the model does not see that
  footprint touching a wall.
- Shooter launch speed follows the shooter motor's actual encoder
  velocity, capped at the TeamCode measured saturation of 2300 ticks/s
  (`TuningFlywheelControl.FULL_SPEED_TICKS_PER_SECOND`). Full-speed exit
  speed is 410 in/s with fixed 60° pollen and 57° nectar elevation. The
  launch origin is the ball center at the Main Robot CAD top gap between
  the flywheel and hood (above the flywheel mesh center 1.02 in behind,
  0.12 in right and 11.72 in above robot center, by the flywheel and piece
  radii), rotated around the CAD turret pivot. The full-speed value is
  calibrated to the TeamCode autonomous pollen target: 56% of 2300 ticks/s
  gives about 230 in/s and passes through both alliance openings from the
  37.2 in shooting pose. The default `PedroPollenShootAndPark` full-speed
  command is not a calibrated shot and now overshoots. No air drag or hood
  angle calibration is modeled.
- The intake capture volume is the CAD front roller cylinder plus piece
  radius, with a 15.2 in effective mouth that includes the compliant side
  guides; it does not reach past the roller. Flower-bottom retrieval uses
  the same front intake alignment and the
  robot-to-flower contact distance. The transfer, feed blocker and flywheel
  are abstracted as a FIFO: individual transfer timing is not simulated,
  but feeding requires forward intake power, an open blocker and shooter
  speed above the firing threshold.
- Drive traction, shot trajectories, hive tipping, cell spill placement,
  piece stacking and the Limelight view use approximations. Drive wheels
  use a 60 ms first-order speed response, and collector pickup can take
  adjacent pieces without the color-sensor blanking gap blocking a fast
  sweep. A tip is applied at the threshold and the replay animates the
  60 degree swing; damper contact is not simulated. Spilled CELL contents
  scatter directly to separate ground spots on the tipped CELL's own
  side around its lowered base; they avoid each other, the robot,
  flowers, hive structure and walls, but do not roll. Catching a spill (G409) is not
  possible. Missed shots that leave the field are removed instead of
  applying G405 ejection penalties. The four-piece CONTROL
  limit (G407) is enforced by the four-piece cargo cap. No opponent
  NECTAR exists, so G408 is not tested.
- Field-relative Limelight bot poses and full vision processing are
  outside the model. The Java SDK is limited to the simulated FTC APIs.

Field and scoring references: [FIRST arena](https://ftc-resources.firstinspires.org/ftc/game/manual-09),
[FIRST game details](https://ftc-resources.firstinspires.org/ftc/game/manual-10),
[FIRST game rules](https://ftc-resources.firstinspires.org/ftc/game/manual-11),
and the [field mitigation guide](https://ftc-resources.firstinspires.org/ftc/archive/2027/field/field-mitigation-guide).

## Cloud setup note (this workspace)

- JDK 17: Temurin 17.0.21.1 is installed at `.jdk/jdk-17` in the project
  folder (not on PATH). Pass `--jdk ../.jdk/jdk-17` or set `JAVA_HOME`.
- Libraries: no Android Studio or Android SDK build was run. `serve.py` uses
  the bundled `vendor/java-libs` when the Gradle cache does not have a library,
  so the commands below need no Gradle download.
- Preview hosts: the server accepts `*.agent37.app`, `*.freebuff.site`,
  `*.style.dev` and private IP `Host` headers, and the same names as `Origin`.
  `--allowed-host NAME` and `--allowed-origin URL` add more values; both are
  repeatable. The session token check still applies to `/api/run`.
- Because `/api/run` runs Java that the page uploads, keep the server on a
  trusted network or pass `--host 127.0.0.1` when you do not need remote access.

The preview URL is private to the signed-in project owner. Open it from the
Browser panel in Freebuff. Opening that URL in another browser or with curl
shows a 403 page from the preview proxy ("This preview is private...") even
while the server is healthy. That request never reaches `serve.py`.

Run the simulator locally from the `biobuzz-simulator` folder with the
bundled TeamCode and libraries:

```sh
python3 serve.py --jdk ../.jdk/jdk-17
```

Then open <http://127.0.0.1:3000/> in a browser on localhost. To run the team
project clone instead of the bundled TeamCode, add
`--team-project ../FtcRobotController2026-2027`; to run with `--host 0.0.0.0`
behind a preview proxy, add `--allowed-host` for the VM address and
`--allowed-origin` for the preview page URL.

Static preview: the Freebuff site **BIOBUZZ Simulator** (site ID in
`biobuzz-site-id.txt` in the chat workspace) has its preview environment
deployed from `biobuzz-simulator/deploy.json` at
<https://biobuzz-simulator-5afgfg-preview.freebuff.site/>. Production is
not published.

Rechecked on December 19, 2026 after the static-site changes:
`/api/session` still reports the 13 OpModes, `/browser-runner.js` and
`/vendor/occt/*` return 200, the default browser run on `serve.py` ended
REPLAY READY with score 10, and `cube.step` imported as 1 part and
12 triangles.

Rechecked on December 20, 2026 after the imported-CAD config changes:
the static preview deploy (`v_0c9f02ca488b`) loads Main Robot, imports a
14-part named OBJ test model as 10 parts on motors/servos, restores its
part assignments after a page reload and re-import, updates the part
labels after Driver Station config edits, and shows the imported CAD in
the preview, the overhead field and the 3D field. The default
`PedroPollenShootAndPark` run on the static preview ended REPLAY READY in
38 s with score 10 and 557 frames; the robot preview canvas changed across
AUTO frames and the 3D field showed the imported CAD at its
16.0 × 18.0 × 10.5 in size.

Rechecked on December 20, 2026 after the imported-CAD motion fixes: the
static preview deploy (`v_52adbfc3219f`) imports a 17-part camelCase OBJ
test model (`FrontLeftWheel`, `IntakeRoller`, `TurretStage`, ...) as 11
parts on motors/servos, keeps `ShooterMounting`, `FeedServoHousing` and
`GearboxBase` fixed, imports `cube.step` as 0.4 × 0.4 × 0.4 in (auto:
mm; 10.0 in when set to inches), and restores the part roles after a
re-import. A draw test on the deployed `cad.js` shows that shooter and
hood parts follow a turret part, that fixed parts do not follow, and that
intake, shooter, hood, feeder and turret parts turn about the lateral or
vertical axis. The default `PedroPollenShootAndPark` run on the static
preview with the camelCase model ended REPLAY READY with score 10, AUTO
0, TELEOP 10 and 557 frames; the 3D field canvas changed across AUTO
frames 0, 2, 4 and 6 s.

Checked here through the API and the preview page: `/api/session` reports
`realtime: true` with the 13 bundled TeamCode OpModes. All 13 `@Autonomous`
OpModes return HTTP 200 with 557 frames, including the Pinpoint odometry,
`Gamepad.copy`, `android.util.Log`, hive tip animation and spill paths. The
default `PedroPollenShootAndPark` run takes about 32 s in real time, scores
10, and fires 4 shots with no hive tips. Imported Java runs the selected
OpMode; files it does not use are not compiled, so importing the whole
TeamCode source folder also works. Uploaded helpers shadow TeamCode files, and
compile errors in the selected OpMode show a clean path. Motor types,
orientations, wheel layouts and custom motors are checked before a run;
`Hardware setup:` logs one line for non-default hardware. The preview page
loads the Main Robot CAD, the Driver Station config panel and the replay. A run whose page
session token is stale gets a 403 once, refreshes `/api/session` and retries
automatically. A run without the session token returns HTTP 403, and
`Host: evil.example` returns HTTP 403. The Android APK build was not tested
because this environment has no Android SDK or Android Studio.
