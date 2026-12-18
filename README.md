# AR Gaming

An Android AR game. The camera looks at a table, you place a virtual set on it, roll a real ball across the
table, and the set breaks when the ball reaches it. The set stays anchored to the table as you move and tilt
the phone.

Built with Kotlin, Jetpack Compose and ARCore. Landscape only.

## Current state

This is the project skeleton plus the game's core modules. The AR view and the screens are not built yet, so
the app currently opens to a blank screen. What exists and is tested:

- Android Studio project that builds a debug APK (Kotlin 1.9, AGP 8.5, compileSdk 34, minSdk 24).
- `core/GameSet.kt` sets and their rack layouts: tumblers, bowling pins, cans, bottles.
- `core/Physics.kt` ball against target collision, topple animation, aim prediction.
- `core/BallMath.kt` turning the ball's pixel blob into a table position (apparent radius to distance, ray
  unprojection through the camera intrinsics, smoothing).
- `core/MeshBuilder.kt` procedural geometry, so the APK carries no model files and a set's shape always
  matches its physics radius.
- Unit tests for all four.

## Build

Requirements: JDK 17, Android SDK platform 34 with build tools 34.0.0.

With Android Studio: open the project folder, let it sync, then Run.

From the command line:

```
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/app-debug.apk`.

`local.properties` holds the SDK path for the machine that built it and is not tracked.

## Running on a phone

The phone needs Google Play Services for AR (ARCore). Most recent Android phones have it, or it installs from
the Play Store as "Google Play Services for AR". Without it the app cannot start the camera session.

Sideload instructions come with the first playable build.

## Device support

- Android 7.0 (API 24) or newer, with ARCore support.
- A camera the phone can hand to ARCore, and a table the plane detector can see.
- A small bright orange ball. The ball is tracked by colour, so keep orange objects off the table.
