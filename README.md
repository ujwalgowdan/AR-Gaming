# AR Gaming

An Android game where you place a virtual set on a real surface, roll a real ball, and watch the set break.
The ball is tracked from the camera by colour, so nothing has to be attached to it.

Landscape only. Kotlin, Jetpack Compose, CameraX, ARCore.

## Two modes, and why

**AR mode** needs Google Play Services for AR (ARCore) on the phone. The camera finds a horizontal surface,
a tap puts the set on it, and the set stays anchored to that surface as you move and tilt the phone.

**Camera mode** needs nothing but a camera. It is used automatically when ARCore is not available or does not
deliver a usable camera frame within a few seconds. The preview fills the screen, a tap places the set where
you tapped, and the ball is tracked the same way. The set stays in screen space, so it does not stick to the
surface when the phone moves. The app says so on screen.

## What the game does

- Four sets: tumblers, bowling pins, cans, bottles. Each has its own silhouette and physics size.
- Ball calibration: hold your ball in the ring and the app learns its colour, so it does not have to be orange.
  It refuses a ball it cannot separate from the surface behind it, and says why.
- The tracked ball is drawn over the real one. When it reaches a piece, the piece breaks: shards, a recorded
  glass break, score up.
- Score, rolls, 0.5x replay of the last hit, round over, and arenas saved on the device.
- Sound: a recorded glass break (CC BY 4.0, credited in SOUNDS.md) plus a generated roll loop.

## Build

Requirements: JDK 17, Android SDK platform 34, build tools 34.0.0.

```
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/app-debug.apk`. Or open the folder in Android Studio and Run.

## Install on a phone

1. Copy the APK to the phone and open it. If the file has no `.apk` extension, rename it first.
2. Allow installs from the app you opened it with when the phone asks.
3. If Play Protect warns about an unknown developer, continue anyway; this is a debug build, not a Play release.
4. For AR mode, install "Google Play Services for AR" from the Play Store. Without it the app runs in camera mode.

## Tests

`./gradlew :app:testDebugUnitTest` runs the unit tests: set layouts and surface fit, ball to target collision,
ball pixel to table position, the colour model and its rejection cases, the blob detector, the tracker states,
and the procedural meshes.

## Tuning

`CameraGameEngine.HORIZONTAL_FOV_RAD` (1.10 radians, about 63 degrees) is the assumed horizontal field of
view of the phone camera. It is used only to turn a rotation of the phone into a shift of the placed set. If
the set moves too far for a given turn, raise it; if it barely moves, lower it.

The ball colour model is learned per device at the calibration step and stored in the app's preferences, so a
different ball needs no code change.

## Honest status

The logic is unit tested. The camera, the AR session, the placement, the ball tracking on a real table and the
rendering have not been verified on a physical phone from this build environment, so treat the first run as a
test and expect to tune the ball colour thresholds and the set scale for your device and lighting.
