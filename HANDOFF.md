# BIOBUZZ Simulator Handoff

## Goal

Build a local browser simulator for Elliot's FTC 2026-2027 BioBuzz robot. Elliot can import robot CAD and TeamCode, run an autonomous OpMode through a full 158-second match estimate (30 s AUTO, 8 s transition, 2 min TELEOP), and inspect the replay, telemetry, and estimated score.

The robot has no CAD wiring, so the simulator assumes which parts are fixed, motors, or servos. The current simulated robot is:

- Mecanum drive with four independent wheel motors
- Front rubber-band intake with transfer rollers
- Under-shooter on a 180° turret
- Position-servo feed blocker
- Limelight above the intake, fixed to the chassis, not to the turret
- A hood / size mechanism that selects pollen or nectar size
- Approximate BioBuzz field, pollen, hive, and scoring model

## Current State

The simulator works and was last verified on December 17, 2026.

- `serve.py` listens on port 3000 by default (`http://127.0.0.1:3000/`) and accepts local, private and preview `Host` headers.
- `/api/session` reports the autonomous classes from the bundled TeamCode snapshot (or the selected external project).
- `/assets/main-robot.glb` matches `assets/main-robot.glb` (11,390,896 bytes, 909,906 triangles across 15 named parts).
- The default robot preview, overhead field marker, and 3D field robot use the revised CAD converted from `Main Robot (1).step`.
- The field replay opens in a 3D height view with orbit, zoom, reset, an Overhead toggle, 3D CAD robot rendering, gabled pentagon CELL openings (about 20 × 14 in, tilted about 29° from vertical, 57.3 in center) with a height ruler, ball drop lines and heights, shot paths, and IN / OVER / UNDER / MISS outcome badges. At a HIVE tip, the replay animates the 60-degree seesaw swing and the active opening moves to the paired CELL on the opposite side. The WebGL robot pass uses the HIVE CELL faces, hive frame legs and flower strokes as depth-only occluders, so nearer scene objects cover the robot mesh when the camera orbits behind them; the CPU fallback masks the same triangles over its robot layer. `/api/run` includes per-shot 3D tracks, outcomes, `opening` geometry, and `cellPollen` / `cellNectar` frame counts.
- `/api/session` returns `starts` metadata extracted from TeamCode (`START_X`, `START_Y`, `START_HEADING`, and route constructors in `BlueAlliancePaths` / `RedAlliancePaths`). The UI prefers `PedroPollenShootAndPark`, shows its `startingPose()`, selects the **OpMode start** preset by default, and shows a clear warning when the field pose differs. The run log repeats the mismatch warning, and `GoBildaPinpointDriver.setPosition()` adds a Pinpoint start-mismatch warning. TeamCode is unchanged.
- The simulator now models the full match: 30 s AUTO (`AUTO_TICKS = 1500`), 8 s transition (`TRANSITION_TICKS = 400`), and 120 s TELEOP (`TELEOP_TICKS = 6000`), for 158 s total / 7,900 ticks. The timeline and results show MATCH SCORE, AUTO, TELEOP, HIVE TIPS, LEAVE, PARK, FLOWER, GARDEN, CELL and a breakdown. Scoring follows manual 10.5.1–10.5.5: AUTO LEAVE 3 (the configured starting footprint must touch a wall) and AUTO PARK 5 at end AUTO; TELEOP PARK 5 at end match; HIVE TIP 20 (tips before TELEOP start count as AUTO); FLOWER 2 per qualifying piece for the top-NECTAR owner plus 5 bottom-NECTAR bonus; GARDEN 1 per piece in the active alliance garden; CELL 2 per piece left in the upward-facing CELL at match end. NECTAR is unlockable in FLOWERS only in the last 60 s (G410 warning logged if early); five human NECTAR enter through the active LOADING ZONE, one per own HIVE tip and all remaining at 98.00 s match time (G426/G427).
- Robot movement is blocked against flower tube cylinders (radius 4.2 in), projected 2D HIVE CELL convex hulls, and hive support braces, with log lines for G415/G417/G418 contacts. The flower intake can remove only bottom-most POLLEN from a flower stack; bottom NECTAR and ground NECTAR inside a flower are refused with a G418 log.
- The public repository includes the TeamCode snapshot at `TeamCode/src/main/java` (upstream `a1e0d9a`), the two Gradle files `serve.py` reads, and the Java libraries in `vendor/java-libs/`. A fresh clone runs with `python3 serve.py` without Android Studio or a Gradle cache. On the laptop, pass `--team-project ~/StudioProjects/FtcRobotController2026-2027` to use the working TeamCode tree.
- **Imported CAD configuration:** Imported CAD files use the same **Motors & servos** section as Main Robot. Each CAD part has a grouped role list (Drive motors, Mechanism motors, Servos, Other) whose labels show the current Driver Station device name, motor or servo type and direction. Any number of parts can share a device; **Auto-assign parts** resets the guesses. The **Driver Station config** panel (renamed from Hardware configuration) lists the assigned CAD part or parts in each device row, and its link in **Motors & servos** opens it. Part assignments and model units are saved per CAD file name in `localStorage` under `biobuzz.cad-roles.v1` (up to 12 model entries and 300 parts per file). Model units are auto-detected (STEP/IGES/BREP: mm; GLB: m; OBJ/STL: size heuristic) and can be changed under **Model units**; the envelope in inches, the overhead CAD image and the 3D field robot use the chosen unit. Name guesses split camelCase and separators and keep parts with mount, housing, bracket, plate, rail, panel, cover or base words fixed. Imported parts mapped to shooter or hood follow the part mapped to turret; wheels, intake, shooter, hood and feeder turn about the lateral axis (shooter, hood and feeder opposite to intake), and the turret turns about vertical. Imported CAD now also renders in the overhead field (`robotTop`) and at its own height in the 3D field. Checked on the deployed static preview on December 20, 2026 with a 14-part named OBJ test model (10 parts on motors/servos, restored after reload, part labels updated from the Driver Station config), a 17-part camelCase OBJ test model (11 parts on motors/servos, static mount/housing/base parts fixed), `cube.step` (auto 0.4 in as mm, 10.0 in when set to inches), a draw test of turret-follow and part axes on the deployed `cad.js`, and a full `PedroPollenShootAndPark` run with the imported CAD (REPLAY READY, score 10, AUTO 0, TELEOP 10, 557 frames).
- **Hosted static site:** `python3 static_build.py --jdk ../.jdk/jdk-17` builds `site/` (about 22 MB, gitignored) with precompiled, version-named `sim/v_<hash>/sim.jar` and vendor libraries (the built `browser-runner.js` uses that folder so browser caches do not mix JARs across deploys), TeamCode/adapter sources, OCCT WebAssembly and `/session.json`. In the browser, CheerpJ 5.0 (loaded from `https://cjrtnc.leaningtech.com/5.0/loader.js`) compiles imported `.java` files with `javac` and runs the selected OpMode in a Java 17 VM. `web/browser-runner.js` writes uploads to flat `/str/` files plus a manifest; `java/browser/sim/BrowserCompile.java` copies them to `/files/biobuzz/<nonce>/src/` and compiles only the selected target; `BrowserRunner` runs `Runtime.main` and returns `result.json`, `console.txt` and `status.json`. `static/worker.js` with `deploy.json` serves the site on Freebuff Sites and adds HTTP Range (206) responses for JAR and WebAssembly requests. Static mode hides **Refresh TeamCode** and loads `/session.json`. The Freebuff site **BIOBUZZ Simulator** (ID in `biobuzz-site-id.txt` in the chat workspace) has its preview environment deployed and published at <https://biobuzz-simulator-5afgfg-preview.freebuff.site/>; production is not published. On that preview, the final versioned build ended the default OpMode at REPLAY READY with score 10 and 556 frames in 36.5 s, ran an imported two-file OpMode in 12.9 s with score 13 and AUTO 3, ran imported OpModes in two tabs at the same time (score 13 in both), showed the javac error for a broken import, and imported `cube.step` as 1 part and 12 triangles. Work folders are scoped per browser tab (`/files/biobuzz/<tabId>/<nonce>`) and compile and run status use separate files (`compile-status.json`, `run-status.json`).

## Start the Simulator

Run from the repository root:

```sh
git clone https://github.com/readerkid/biobuzz-simulator.git
cd biobuzz-simulator
python3 serve.py
```

Then open <http://127.0.0.1:3000/>. The server needs Python 3.8+ and JDK 17+ (`java` and `javac`). Use `--jdk /path/to/jdk`, `--team-project /path/to/FtcRobotController2026-2027`, `--gradle-user-home /path/to/.gradle`, `--host`, or `--port` when needed. On the laptop, start the working TeamCode tree with `python3 serve.py --team-project ~/StudioProjects/FtcRobotController2026-2027` from the repository root.

To use the simulator on a remote Linux machine, keep the server local with `--host 127.0.0.1` and forward the port with `ssh -L 3000:127.0.0.1:3000 user@your-server`. Check the server with:

```sh
curl http://127.0.0.1:3000/api/session
```

## Run an Autonomous OpMode

1. Open the simulator. It selects `PedroPollenShootAndPark` by default when that class exists.
2. Selecting that OpMode fills the editable setup from TeamCode:
   - Hardware names: `frontLeftMotor`, `frontRightMotor`, `backLeftMotor`, `backRightMotor`, `turret`, `shooterSize`, `intake`, `shooter`, `blocker`
   - Wheel mounting signs: `-`, `+`, `-`, `+` for front-left, front-right, back-left, back-right
   - Intake mounting sign: `-1`
   - Feed servo opens at: low position
   - Limelight target: pollen in portrait, pipeline 0
   - Alliance: blue
   - Start preset: **OpMode start** at X = 132.4 in, Y = 9.8 in, heading = 90° (from `startingPose()`)
3. If you change X, Y, or heading away from the OpMode start, the setup panel shows a **Start warning**. Choose **OpMode start** to restore the real pose. `Side wall`, `End wall` and `Custom` remain available for deliberate tests. TeamCode is not edited.
4. Click **Run autonomous**.
5. Wait about 30 seconds for the real-time Pedro/Ivy AUTO run; the transition and TELEOP ticks then finish immediately. The timeline covers 158 s and shows AUTO / TRANSITION / TELEOP.
6. Inspect the 3D replay (drag to orbit, right-drag to pan, scroll to zoom, double-click or **Reset view** to reset, **Overhead** for the flat map), timeline, ball heights and outcome badges, robot model motion, telemetry log, and full-match result cards: MATCH SCORE, AUTO, TELEOP, HIVE TIPS, LEAVE, PARK, FLOWER, GARDEN, CELL, and the breakdown line. The log includes AUTO/transition/TELEOP events, G410 warnings, human NECTAR entries and contact warnings.

Use **Import Java** to run other Java sources. Use **Refresh TeamCode** after changing TeamCode.

## Robot Configuration and Hardware Map

The actual TeamCode constants are in `TeamCode/src/main/java/org/firstinspires/ftc/teamcode/RobotConfig.java`, the Pedro wheel names and directions are in `pedro/Constants.java`, and the recovered robot configuration is in `TeamCode/robot-config/Main.xml`.

| Function | TeamCode / hardware name | Simulator behavior |
| --- | --- | --- |
| Front-left drive | `frontLeftMotor` | Independent mecanum wheel motor |
| Front-right drive | `frontRightMotor` | Independent mecanum wheel motor |
| Back-left drive | `backLeftMotor` | Independent mecanum wheel motor |
| Back-right drive | `backRightMotor` | Independent mecanum wheel motor |
| Intake and transfer | `intake` | Positive/negative power collects/ejects at the CAD front roller mouth; transfer rollers share this control |
| Shooter | `shooter` | Actual encoder ticks/s (capped at 2300) sets exit speed; 410 in/s full speed, 60° pollen / 57° nectar; fires from the top gap between the CAD flywheel and hood when intake feeds |
| Turret | `turret` | Motor encoder position maps to -90° to +90° in the model |
| Feed blocker | `blocker` | Positional servo; default blocked = 0.195, open = 0.0; opens low in the Pedro preset |
| Size / hood servo | `shooterSize` (preset) or `hood` (generic slot) | Positional servo model; physical slider position below 0.5 = pollen, at or above 0.5 = nectar |
| Limelight | `limelight` | Simulated camera data only; fixed above the intake and aimed with the chassis |
| Transfer color sensor | `transferColor` | Simulated raw RGB and yellow detection |
| IMU | `imu` | Simulated yaw and reset |
| Pinpoint odometry | `pinpoint` | Simulated field pose used by Pedro |

Notes:

- The 9 editable hardware-name fields map to the 4 drive motors, turret, size/hood servo, intake, shooter, and feed servo.
- `Main.xml` currently lists the wheels, `intake`, `shooter`, `turret`, `blocker`, `transferColor`, `imu`, `pinpoint`, and `limelight`. It does not list a `shooterSize` or `hood` servo, so that device's real port/type still needs confirmation on the robot.
- `RobotConfig` defines `HOOD = "hood"` and `SHOOTER_SIZE_SERVO = "shooterSize"`. The Pedro preset uses `shooterSize` in the simulator's size-servo slot.
- `PanelsTunables.SHOOTER_SIZE_POLLEN_POSITION` and `SHOOTER_SIZE_NECTAR_POSITION` are both `0.0`, so the size mechanism does not change in the current replay.
- The collision footprint is set separately in **Driver Station config**; it defaults to 18 × 18 in from `RobotConfig`. The current CAD envelope is about 18.9 × 17.8 × 14.8 in (length × width × height including turret); the overhead outline is 18.9 × 17.8 in.
- Changing X, Y, or heading in the browser does not change Pedro's `startingPose()` in TeamCode. The default preset is aligned; any mismatch shows the setup warning and run-log warning. `Side wall` is Y = 72 in, which is a deliberate test preset and does not match Pedro's `startingPose()`.

## CAD Import and Motor Assignment

### Default CAD

`assets/main-robot.glb` is the default **Main Robot** model. It was converted locally from the Onshape STEP export `Main Robot (1).step`. The older modeling box and three loose game pieces were removed before the revised export. The heavily simplified 158,942-triangle early export was replaced with a 909,906-triangle build (from the 2,734,907-triangle full tessellation) so plate holes and mechanism details remain visible. The default Main Robot stays the converted GLB so the page loads quickly. User-imported STEP, IGES and BREP files are converted in the browser with occt-import-js (see Importing a new CAD file). No STEP conversion script is stored in this folder; to update the bundled default from a new STEP, convert it to GLB outside the simulator or rebuild the conversion workflow.

The GLB contains 15 named mesh parts. It uses these optional node metadata fields, which `web/cad.js` reads:

- `extras.simPivot`: rotation pivot point
- `extras.simAxis`: rotation axis
- `extras.simParent`: parent part whose rotation also moves this part

### Automatic role assignments

`web/app.js` assigns roles by exact part name when loading Main Robot, or by keyword when importing a new GLB, OBJ, STL, STEP, IGES or BREP file. The role selects under **Motors & servos** show the configured Driver Station name, type and direction for each device, and each Driver Station config row lists the CAD part or parts assigned to it.

| CAD part name | Simulator role | Control / motion |
| --- | --- | --- |
| `Front Left Wheel` | `frontLeft` | Follows the front-left drive motor |
| `Front Right Wheel` | `frontRight` | Follows the front-right drive motor |
| `Back Left Wheel` | `backLeft` | Follows the back-left drive motor |
| `Back Right Wheel` | `backRight` | Follows the back-right drive motor |
| `Intake Roller`, `Transfer Roller Lower`, `Transfer Roller Middle`, `Transfer Roller Upper` | `intake` | All share the intake motor animation |
| `Shooter Flywheel` | `shooter` | Follows shooter motor power; follows `Turret Stage` through `simParent` |
| `Turret Stage` | `turret` | Rotates with turret encoder position |
| `Size Rack` | fixed, parented to `Turret Stage` | Follows turret rotation; keeps exported size position |
| `Feed Blocker` | `feeder` | Follows the feed/blocker servo open state |
| `Feed Servo Housing` | fixed | Mount |
| `Shooter & Mounting` | fixed | Mounting structure |
| `Transfer, Intake & Chassis` | fixed | Main chassis / transfer mount |
| Any part named like `Shooter Hood` | `hood` | Hood servo animation, if a matching part exists |
| Any part named like `Limelight` | `vision` | Limelight marker, if a matching part exists |

Every part also has a dropdown under **Motors & servos**, so a role can be changed without editing code. **Auto-assign parts** restores the name-based guesses. **Use generic robot** switches back to the simple built-in mecanum model; **Use Main Robot** restores the converted CAD.

### Importing a new CAD file

- Click **Import CAD** in the **Robot model** panel.
- Supported browser formats: uncompressed, embedded GLB; named OBJ; STL; STEP/STP; IGES/IGS; and BREP. A binary STL imports as one mesh.
- STEP/IGES/BREP files are converted in the browser with occt-import-js 0.0.23, lazy-loaded from `/vendor/occt/occt-import-js.js` and its 7.6 MB `.wasm` module (LGPL-2.1; license files in `vendor/occt-import-js/`). The first exchange import downloads the WASM module; the browser caches it afterwards. `serve.py` allows `'wasm-unsafe-eval'` in its CSP for the module.
- Named parts are needed to assign separate motors and servos. The parsers preserve mesh/node names from GLB, object/group names from OBJ, and solid names from STEP/IGES where OCCT provides them.
- The viewer assumes Y-up for GLB and Z-up for OBJ/STL and STEP/IGES/BREP, then converts for display.
- After import, check every part's role under **Motors & servos**. Automatic keyword matching is only a starting guess. The guesses cover directional wheel names (`front left`, `FL wheel`), `wheel`/`mecanum`, `intake`/`roller`/`transfer`, `shooter`/`flywheel`/`launcher`, `turret`, `hood`, `feed blocker`/`feeder`, and `limelight`/`camera`/`vision`. `hood` is checked before `shooter`, and a directional wheel is checked before the shared `wheel` rule.
- Check the detected **Model units** against the CAD envelope and choose another unit if it is wrong. STEP/IGES/BREP convert to millimeters in OCCT; GLB uses meters; OBJ and STL keep their file units. The unit choice is saved with the part assignments.
- Imported CAD drives the robot preview, 3D field robot and overhead marker, including part motion from the assigned motors and servos. The simulator still uses the generic mass, physics, turret, camera, and actuator assumptions for the run. A file with one mesh (for example a binary STL) can follow only one motor, servo or role.

## Known Gaps and Unfinished Work

1. **Size servo / hood:** TeamCode `ShooterSize` now sets pollen to `0.38` and nectar to `0.68`; its blocker uses open `0.0` and closed `0.50`. The CAD `Size Rack` only follows the turret and has no independent servo motion, and the simulator still treats the size servo as the hood input. Confirm the real actuator type, port, calibrated positions and CAD role/motion on the robot.
2. **Feed blocker visual:** The blocker's opening angle and direction are estimates, not measured from CAD. Its servo positions and mechanical direction need checking on the real robot.
3. **CAD update workflow:** Only the converted `main-robot.glb` is kept. There is no saved STEP-to-GLB converter in the simulator folder. A future CAD update needs an external conversion step.
4. **Java SDK coverage:** The runner compiles against a limited simulated FTC SDK. It supports the team's current Pedro Rev Hub 3.0.1 and Ivy 1.1.1 libraries from the bundled libraries or a Gradle cache, plus `HardwareMap.tryGet`, `Gamepad.copy`, Pinpoint pose/status queries, Limelight `FiducialResult.getTargetArea()` and a silent `android.util.Log` stub; it does not support Road Runner or arbitrary Android APIs. All 13 current TeamCode autonomous classes compile and run in the simulator, including `BlueHiveGardenAuto` and `RedHiveGardenAuto`. The hosted static build compiles imported Java in the browser through CheerpJ with the same SDK stubs and bundled libraries (up to 100 files and 2.5 MB per import); the first run downloads the Java runtime from the CheerpJ CDN and CheerpJ Community licence terms apply (see `README.md`).
5. **Real-time run:** Pedro and Ivy use wall-clock timers, so a run takes about 30 seconds and the replay appears only at the end. FTC Panels telemetry goes to the run log. The Limelight gives simulated detections without a camera video feed.
6. **Approximate physics and scoring:** Mecanum traction, turret motion, shooter trajectory, shot size/hood effects, collisions, Limelight view, Pinpoint odometry, hive tipping, and scoring are approximations. Shooter exit speed uses actual encoder velocity capped at the TeamCode 2300 ticks/s saturation; see `README.md` for the 410 in/s full-speed calibration, CAD-derived intake/turret launch geometry, feed-flow rules, fixed hood angles, and known limits. The field model is not an official game simulation. The 3D field view projects the scene onto a 2D canvas and draws the robot CAD mesh with the WebGL renderer. Shot outcomes use the tilted opening plane and pentagon profile from the official field CAD, not a full triangle-mesh collision check. A HIVE tip
is applied when the upward CELL reaches 8 pollen, or 3 pollen plus 3 nectar, using at least those counts; the replay animates the 60-degree swing about the pivot while damper contact is not simulated. The active alliance CELL starts with 3 nectar and resets to empty after a tip and the paired CELL rotates up; the opponent CELL is shown with 3 static nectar. A tip spills every piece then in the cell with the correct kind, using deterministic radial scatter spots on the tipped CELL's own side around its lowered base that stay in the field and avoid overlaps, the robot, flower tubes, HIVE hulls and braces. Spilled pieces land directly on the ground and do not roll. Drive wheels use a 60 ms first-order response, and floor intake can collect adjacent pieces during a fast sweep.
7. **Full-match gaps:** The 8 s transition and 2 min TELEOP run, with scoring rules 10.5.1–10.5.5, the 60 s NECTAR unlock (G426), loading-zone human NECTAR entry (G427), G410 early-nectar logging and end-of-match CELL/garden/flower scoring. However, TELEOP has no gamepad driver-input model: the robot is stationary after AUTO, so teleop driving, collection, shooting and genuine G404 motion checks are not tested. The robot can still earn TELEOP PARK if it ended AUTO in its loading zone. Only one robot and the active alliance's score are modeled; opponent robots, opponent NECTAR/G408, robot-robot rules G419–G421 and opponent score are absent. Foul points/cards are not applied (G410 is only logged/counted; G415/G417/G418 are blocked and logged). The official FLOWER scoring volume is approximated from manual dimensions (top opening 21.5 in, middle ring about 4.0–5.35 in, vertical cylinder z = 5.35–20.35 in plus piece radius) because the CAD scoring-volume page is JavaScript-only. Flower shots use a top-opening radius approximation; piece stacking and misses are simplified. G304 setup checks remain approximate, and the default (132.4, 9.8, 90°) pose can still show the practice-start warning because an 18 × 18 in footprint does not touch a wall in this model. Missed shots that leave the field are removed and cannot score in a GARDEN; G405 penalties are not applied. The run log keeps simulator, rule and contact events separate from telemetry so a telemetry flood cannot drop phase or scoring logs. See `README.md` for the full rule/limit table.
8. **Contact approximations:** G415/G417/G418 enforce top-down collisions against flower tube cylinders (4.2 in radius), projected 2D HIVE CELL convex hulls and hive support braces. Real CELLS are elevated, so the projected cell hull blocks the robot conservatively. G418 bottom retrieval allows only bottom-most POLLEN; bottom NECTAR and NECTAR on the ground inside a flower are refused. No grabbing/attaching or 3D contact shape is simulated.
9. **Starting pose metadata:** The simulator reads `START_X/START_Y/START_HEADING` and route constructor starts from TeamCode (or imported Java) and warns on mismatch. If TeamCode moves its start without a recognized constant/route pattern, the UI cannot know the new pose and falls back to no start metadata. `startingPose()` in TeamCode is not modified.
10. **Collision footprint:** The 18 × 18 in collision footprint is separate from the CAD outline (about 18.9 × 17.8 in overhead, 14.8 in tall including turret). Update **Driver Station config** if the measured robot footprint changes.
11. **Project path:** The public repository bundles the clean TeamCode snapshot at upstream `a1e0d9a` in `TeamCode/src/main/java`, plus `build.dependencies.gradle` and `TeamCode/build.gradle`. The default `--team-project` is the repository root when that path exists and the parent directory otherwise. Use `--team-project` to run a different FTC tree, such as `~/StudioProjects/FtcRobotController2026-2027` on the laptop.

12. **Pulled TeamCode (Dec 17):** The local TeamCode tree is clean at upstream `a1e0d9a`; local Panels config changes were discarded. The pull adds the shared pollen shot speed and the new `BlueHiveGardenAuto` and `RedHiveGardenAuto` autonomous classes. A copy of this tree is committed in the public simulator repository. The simulator SDK now implements Limelight `FiducialResult.getTargetArea()`, so all 13 current TeamCode autos compile and run and both Hive Garden autos appear in the available OpMode list. The shooter exit speed is calibrated to the TeamCode 56% autonomous pollen target, so both Hive Garden autos and both Shoot Leave Park autos score 4/4 through the opening; `PedroPollenShootAndPark` still misses sideways because its turret stays straight.

## Suggested Next Step

The highest-value next step is a TELEOP input model (or scripted TeleOp OpMode runner with gamepad values) so the 2-minute TELEOP period can be driven and tested instead of holding the AUTO end pose. After that, verify the exact official FLOWER scoring volume from the field CAD, add foul/card score accounting, calibrate the pollen/nectar size mechanism, and check specific autonomous behavior against the simulated field.
