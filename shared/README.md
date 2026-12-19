# Pip’s island simulation

The Android app compiles `src/commonMain/kotlin` directly. The standalone Kotlin Multiplatform build compiles the same sources for the JVM. Run it from the repository root with JDK 21.

```sh
./gradlew -p shared desktopTest
```

The test host simulates navigation, quests, companion interactions, races and hatching without Android, a GPU, a network service or a wallet. The first build may download Gradle dependencies. Use `--offline` with a warm cache.

## Integration

- A single game loop owns `IslandWalk`. Pass normalized pointer coordinates to `tap` and a unit vector to `drag`. Call `release` on pointer up, `stop` on suspend and `tick` with elapsed seconds while active.
- Render `frame()` in an orthographic view using `Isles.pitch` and the frame’s world width. Render `hud()` separately. Send achievements to the host via the reward, podium and bond callbacks. Keep time, audio and persistence in the host.
- Navigation, the small games, world reactions and progress rules are portable. The Android host still owns the Compose UI, OpenGL ES renderer, sound pool, preferences, widget, permissions, scanning and wallet handoff.

## Other hosts

The desktop target runs the simulation tests. It has no desktop window or packaged installer. The optional iOS targets are declared for a future Apple host. On a Mac with the full Apple toolchain, run `./gradlew -p shared -PwithIos compileKotlinIosSimulatorArm64 compileKotlinIosArm64` to check the Kotlin targets. This does not build an iPhone app.

A port still needs a presentation layer, a 3D backend, input, pause/resume, audio, local storage and platform integrations. Start with one scene and verify touch projection, animation cadence and camera parity before moving other screens. The app assets include the companions in GLB and the islands in packed mesh format with WebP textures. Pip uses the procedural geometry and rig in the Android renderer.
