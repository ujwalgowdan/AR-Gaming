# Working notes (internal, remove before handover)

State as of 2026-12-18 evening.

## Toolchain in this sandbox
- JDK 17: /home/sandbox/toolchain/jdk17
- Gradle 8.7: /home/sandbox/toolchain/gradle-8.7/bin/gradle
- Android SDK: /home/sandbox/toolchain/android-sdk (platform 34, build tools 34.0.0)
- Build: JAVA_HOME=/home/sandbox/toolchain/jdk17 ANDROID_HOME=/home/sandbox/toolchain/android-sdk \
  /home/sandbox/toolchain/gradle-8.7/bin/gradle :app:assembleDebug -Dorg.gradle.java.home=/home/sandbox/toolchain/jdk17
- Unit tests: same command with :app:testDebugUnitTest (green).

## Done
- Android Studio project skeleton, landscape lock (sensorLandscape), launcher icons, debug APK builds (8.8 MB).
- Core modules with tests: GameSet (tumblers, pins, cans, bottles), Physics (ball vs target, topple animation),
  BallMath (pixel radius to distance, ray unprojection, smoothing), MeshBuilder (lathe, cylinder, sphere, quad).

## Blocked
- Push to ujwalgowdan/AR-Gaming: token in vault authenticates but push returns 403 (needs Contents read and write).
  Token file: /home/sandbox/.vault/github-ar-gaming-token-62aca1/password (delete when the push is done).
  Local commit aee6ba2 on main, no remote configured (workspace git policy blocks adding remotes; push by URL).

## Next
- Landscape visual direction pending the user's pick (A photographic, B neon, C clean light).
- Then: ARCore session + GLES renderer (camera background, table plane, anchored set, ball overlay, shatter,
  topple, contact shadows), Compose screens per the chosen direction, 0.5x replay, round over, saved tables.
- Wireframes and art boards: /workspace/wireframes/gen.py (portrait), gen_land.py (landscape), gen_visual.py (directions).
