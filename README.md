# Zecagotchi · Pip’s Island

![Zecagotchi. Pip waves to the player.](docs/screens/cover.jpg)

**Raise Pip, hatch three companions and learn to check a Zcash request before opening a wallet.**

Follow the bridges across six islands. Bring oranges to Mango, follow Lumi’s melody and relight Puff’s lighthouse. Cross the water to meet Boba at Coral Keys, Mochi in Moon Grove and Tobi on Snowcap.

In the daily case, a single missing zero can turn a request for 0.0012 test coins into one for 0.012. Spot the change to unlock Pip’s Midnight coat. Then [check the demo QR](#try-the-demo-qr) with the same parser the game uses.

[Android APK](https://github.com/Rrollan/zecagotchi/releases/download/v1.6.2/Zecagotchi-1.6.2.apk) · [Mac, Windows and checksums](https://github.com/Rrollan/zecagotchi/releases/tag/v1.6.2) · [Full HD demo](https://github.com/Rrollan/zecagotchi/releases/download/v1.6.2/Zecagotchi-BuildZ.mp4) · [Demo guide](#demo-guide)

[How to play](#5-running-the-project) · [Run a testnet checkout](docs/TESTNET.md) · [See the widgets](docs/screens/widgets.png)

<p align="center">
  <img src="docs/screens/home.png" width="23%" alt="Pip and Lumi on the beach">
  <img src="docs/screens/crossing.png" width="23%" alt="Pip crossing between islands in the 3D world">
  <img src="docs/screens/trail.png" width="23%" alt="Pip gathering oranges for Mango on Shell Beach">
  <img src="docs/screens/case.png" width="23%" alt="Check the amount and memo on a training ticket">
</p>

## Desktop

The [desktop edition](desktop/README.md) includes the pet, six islands, arcade, hatchlings, wardrobe, quests, daily album, stories and testnet QR tools. It has a separate local save. The Android APK also includes system widgets, camera scanning and haptics.

## 1. Team

**Rrollan** · Zcash adaptation, product, Android, art direction and testnet integration. Primary category at Zcash Build Weekend 2026 — **V · Games & Entertainment**. Additional entry — **Overpay Challenge · Open for Business** using the [Studio testnet lab](docs/TESTNET.md).

This is a fork of [Solagotchi](https://github.com/Rrollan/solagotchi-seeker/tree/98f364b613100fe81f04de233dac29535c3123a6). The original project included contributions from Ruslan. Pip’s animation, the pet, two arcade games, wardrobe, packs, widget system and parts of the Android shell predate this event.

Built for this event — Zcash requests, ticket game, branching stories, local story checkout, testnet receipt verification, six connected 3D islands, island games, three hatchable companions, three more island friends, Zcash art and the new Android and desktop flows. Rrollan set the game direction, chose the design and defined the user flows. Codex generated substantial portions of the Kotlin adaptation, Python checkout, asset tooling and tests. Generated references and Dreamina models provided the terrain. The new companions are original articulated models built with the [asset scripts](docs/ISLAND.md). The 3D medal is part of Pip’s moving mesh. The [Nunito license](docs/Nunito-OFL.txt) is included.

## 2. Project Description

Zecagotchi is for people learning to use payment QR codes. The daily case gives players a chance to make mistakes before using an external wallet.

A QR hides important details until someone reads it. A player can practise with Pip, inspect a real testnet request on the same phone and see exactly what a payment memo reveals. The daily exercise uses the same Kotlin parser as the QR reader. The practice screen never sends coins.

A first win in each zone awards 15 XP plus 5 XP per star. Replays award XP only for newly earned stars. The first island win of the day adds 10 XP and completes the daily island quest for 20 XP. A perfect run wins three stars. One or two misses earn two stars. A clear always earns at least one. Eggs never expire. On Android, open **Home → … → Island friends** to pick who joins Pip at home.

The storybook has three free stories and twelve endings. Complete one story for DJ headphones and all three for Sakura. Feed Pip, play Star Catch or run through the arcade, then open a free daily pack after three quests. [See the Android game screens](docs/SCREENS.md). The two Android launcher widgets show Pip’s mood or growth.

<img src="docs/screens/editions.png" width="640" alt="The six collectible illustrations">

## 3. Zcash Integration

- [ZecRequest.kt](app/src/main/java/com/solagotchi/ZecRequest.kt) implements a narrow [ZIP 321](https://zips.z.cash/zip-0321) request format. One testnet address, a positive decimal amount in TAZ and an optional UTF-8 memo. Amounts are processed as integer zatoshis. The app checks the prefix, length and checksum, rejects duplicate fields and unsupported parameters, and leaves full receiver validation and signing to an external wallet.
- **Island → Map → Zcash** accepts a scanned QR, a photo or pasted text. Create produces a QR for a testnet wallet. Gift prepares a TAZ transfer with a greeting from a companion. Check the recipient, memo and amount before handing off to a compatible external testnet wallet. No in-game creature is transferred. A public fixture is used for the practice ticket. Use your own receiver for actual tests.
- **Studio** has an optional bonus chapter. A local Python service issues a fresh testnet address and random memo reference. The receiving zecd wallet checks a matching mined incoming note. Read the [testnet guide](docs/TESTNET.md) for exact checks, data retention and Overpay status.
- Inspecting requests happens on the phone. Anyone who sees the screen, QR, clipboard or payment link can read the amount, receiver and memo. They are not secret just because a shielded wallet is used. Only share test details. The app never requests a seed phrase or spending key.
- The device stores progress, friends and stories locally. The game never fetches market prices. Optional approximate location helps choose day or night. Visual previews, the camera and notifications do not require an account.

### Try the demo QR

This is the public **training request** from the demo. Use it only in Zecagotchi. Anyone who sees the QR can read all three fields. Never send funds to it.

<p>
  <a href="docs/screens/practice-304.png"><img src="docs/screens/practice-304.png" width="300" alt="Practice QR for Zecagotchi, testnet only"></a>
  <img src="docs/screens/android-check-304.png" width="202" alt="Android reading the same 0.0012 TAZ request and PIP-304 memo">
</p>

| Device | How to reproduce |
| --- | --- |
| Android | Go to **Home → … → Check Zcash QR**. Scan the code above, or download [the PNG](docs/screens/practice-304.png) and tap **Photo**. |
| Desktop | Download the PNG. Open **Home → … → Zcash → Check** and drag the file into the window. |

Both readers should show **0.0012 TAZ**, **PIP-304** and the same testnet recipient. The wallet button stays hidden. The built-in practice buttons use different example memos, and the game shuffles each puzzle.

The standard build lets players inspect and prepare requests offline. It does not track a balance, sign payments or verify settlement. The separate [Studio test](docs/TESTNET.md) shows a different request for **0.001 TAZ** and the resulting bonus chapter.

## 4. Installation

Android 8.0+ (API 26). The 3D island games require OpenGL ES 3. For a source build use JDK 21, Android SDK 37, Platform Tools and the included Gradle wrapper. The first build needs network access for dependencies. Set ANDROID_HOME or create local.properties with the SDK path.

```sh
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.zecagotchi/com.solagotchi.MainActivity
```

The normal game needs no key, server, funds or wallet. If using the packaged files, install **Zecagotchi-1.6.2.apk** directly. **Zecagotchi-Studio-1.1.apk** is a separate testnet lab that requires a developer server for bonus chapters. The two builds have separate progress. Debug and release signatures differ. Use separate emulator profiles to avoid losing data.

## 5. Running the Project

1. Open **Island**. Drag anywhere on the water to steer, or tap a spot to run there. Tap the palm, grab three oranges and take them to Mango. Tap **Hatch** and crack the egg with three taps. Walk onto the bridge or tap **Cross**.
2. In Echo Cave, follow Lumi to the glowing crystals in order. On Beacon Hill, tap a floating spark to jump for it, or stand underneath and press **Jump**. Return to the lighthouse.
3. After completing a trail and hatching its friend, tap **Race**. Run through eight gold rings in two laps. Tap **Dash** on a straight stretch. Your best winning time stays on this device. **Again** repeats the local errand.
4. Tap **Play** for the original shell, melody and flight games. **Map** opens the overview. Select a destination and tap **Run** to travel there. Meet all three friends to unlock **Reef**.
5. Choose **Island → Map → Case**. Compare the amount and memo with Pip’s ticket to unlock Midnight. Try **Island → Map → Zcash → Check → Load a practice QR**. Training requests never open a wallet.
6. In **Island → Map → Stories**, choose The lost island. Follow the tide and copy the dance. Replay to find another ending. In **Quests**, finish three tasks and open a daily pack.

### Play together

Tap the ball by the parasol and reach Mango’s landing rings before the ball lands. At Echo Cave tap the mushrooms, then play the three colored crystals in any order. Lumi echoes your tune. At Beacon Hill tap the tree and catch Puff’s seeds. The flowers remain when you return.

Press and hold a friend, jump beside them, or tap the water near the front of the island to call the fish. These activities can be skipped. The first win with each friend each day gives 10 XP.

## Demo guide

The [English captions](docs/Zecagotchi.en.srt) follow the 2m 39.5s demo. Gameplay uses the game renderer and a test save. The bonus story uses the separate Studio edition for Android. The payment confirmation comes from the original test run.

| Time | What you can check |
| --- | --- |
| 0:00 | Compare the three tickets and unlock the Midnight coat. |
| 0:35 | Create a Zcash testnet request on Mac. Check the same QR on Mac and Android. |
| 1:03 | Prepare a gift memo, complete a beach quest and hatch Mango. |
| 1:26 | Cross the bridges, meet the island friends and try the arcade, cards and stories. |
| 1:56 | See Android gameplay and widget designs. |
| 2:02 | Review the recorded Studio test and its manual recovery, then replay the saved chapter offline. |

## 6. Testing

For this release, 187 Android module JVM tests, 25 shared simulation tests and 13 Python service tests passed. The Mac graphics check exercised the six islands, navigation, rewards and QR round trip. The signed APK read the demo QR on an Android emulator. Windows hardware and a complete automatic rerun of the metered Overpay order remain unverified.

See [the portable island simulation](shared/README.md) for the standalone JVM checks.

```sh
./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest
python3 -m unittest discover -s adventures
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class com.solagotchi.IslandStageTest,com.solagotchi.ZecDeviceTest,com.solagotchi.WidgetSurfaceTest,com.solagotchi.DeviceTest#oldQuotesCannotDriveTheIsland,com.solagotchi.DeviceTest#eggAndCompanionSurviveReopening com.zecagotchi.test/androidx.test.runner.AndroidJUnitRunner
```

Expected results include exact amount round trips, one correct ticket, no duplicate grant after retries, QR decode on Android and widget rendering. Some inherited JVM tests exercise old, inactive code. The five Android tests include a smoke test that loads all six 3D assets and renders them offscreen. Legacy Solana navigation tests do not describe this build.

## 7. Project Limitations

This prototype only supports testnet requests. All island games and all free stories work offline. A shielded payment is optional and needs a compatible test wallet. Checkout is a local developer service, with a single-user SQLite database. Studio delivered both a handwritten chapter and [an Overpay-generated story](docs/TESTNET.md#optional-overpay-integration) after separate testnet payments. The first live AI run needed manual order recovery. The corrected creation and recovery paths have offline tests. Replay works after the server stops. No public server or mainnet checkout is configured. Some legacy Solana sources and the Kotlin namespace remain for shared code and regression tests. They are outside the Zcash game flow.
