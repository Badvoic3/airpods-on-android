# Pods — AirPods on Android

A lightweight companion app that makes AirPods (built for AirPods Pro 3, works with most AirPods) feel at home on Android.

| Feature | How |
|---|---|
| Battery popup when you open the case or connect | Overlay card, **iPhone style** or **Fast Pair style** (Settings → Popup Style), notification fallback |
| Battery without connecting (while AirPods are on your iPhone/Mac) | Decrypts the AirPods' BLE proximity adverts with the key they hand over on first connect (shown as "Nearby · x min ago") |
| Exact battery, noise control, settings | AAP protocol over Bluetooth L2CAP (PSM 0x1001) |
| Ear detection: pause on removal, resume on re-insert | AAP ear events (BLE fallback) + media keys |
| Conversation Awareness ducking | AirPods speech events (or their switch to Transparency while you talk) → lowers media like an iPhone |
| Switch from iPhone/iPad/Mac without re-pairing | Tap **Connect** (app, popup, widget or notification); it retries until audio moves over |
| Widgets | Battery (2×1/2×2) and Controls (4×1/4×2: battery, noise modes, Connect) |
| Quick Settings tile, Live Update (Android 16+) | Cycle noise mode, battery in the status chip |

Settings on Android: noise control (Off/Transparency/Adaptive/Noise Cancellation), Adaptive Audio strength, Conversation Awareness, noise control with one AirPod, which modes press-and-hold switches between (also used by the tile, widget and notification), press speed, hold duration, volume swipe and its speed, microphone side, rename.

## Unfinished

- **Personalized Volume.** The AirPods accept the setting, but on iPhone it's iOS that adjusts the volume, using data the AirPods don't send to Android. The switch is shown disabled for now. Possible approaches: sample ambient noise with the phone's microphone, or find an AirPods noise-level message.

## Requirements

- Android 12+ (minSdk 31).
- **Full controls need a phone whose Bluetooth stack allows the AAP channel**: Android 17 builds (e.g. Galaxy One UI 9), Pixel on Android 16 QPR3, OxygenOS/ColorOS 16. Elsewhere the app runs in **battery-only mode** (popup, nearby battery, ear detection via BLE). Diagnostics shows which mode you got.
- No root.

## What it can't do

- Join your Apple ID/iCloud. Apple devices won't push the AirPods to Android on their own: tap Connect here to take them, and pick them in Control Center on the iPhone/Mac to take them back.
- The "Moved to Android" banner on iPhone (needs Android to pose as an Apple device — root only).
- Google's own Fast Pair sheet (Play Services only shows it for registered Fast Pair devices) — the Fast Pair-style popup recreates its look.
- Firmware updates, Siri, Find My, heart rate, Live Translation.
- Show AirPods in Samsung's Batteries widget: AirPods don't report battery to non-Apple phones, and only a system app can write it in (possible later via Shizuku, unproven).

## Build & install

```bash
./gradlew :aap:test :app:assembleRelease
```

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

Phone setup for `adb`: Settings → About phone → Software information → tap **Build number** 7×, then Developer options → **Wireless debugging** → Pair device with pairing code, and run `adb pair <ip:port>` then `adb connect <ip:port>`.

The release build is signed with the debug key so it installs directly; use your own key before sharing it.

## Why it's light

- No background loops. The system wakes the app: CompanionDeviceManager presence + ACL broadcasts when your AirPods connect, a PendingIntent BLE scan for adverts.
- BLE scan is hardware-filtered to Apple proximity messages; **balanced** only while the screen is on, **opportunistic** (piggybacks on other scans, no extra radio time) when off.
- The foreground service exists only while the AirPods are connected; one coroutine blocks on the socket.
- Widgets redraw only on change (nearby updates capped at one per 30 s). ~3 MB APK, no analytics, no Firebase.

## Project layout

- `aap/` — pure-Kotlin protocol: packet builders, parser, BLE advert decoder, unit tests (`./gradlew :aap:test`).
- `app/…/bt` — L2CAP socket + AAP session, audio link helpers.
- `app/…/presence` — BLE scanning, nearby battery tracker, CDM/ACL wake-ups.
- `app/…/service` — foreground service and `PodsController` (single entry point for UI/tile/widgets).
- `app/…/media` — ear detection, conversation ducking.
- `app/…/ui` — Compose app, popups, Glance widgets, QS tile.

## Tests

```bash
./gradlew :aap:test :app:testDebugUnitTest
```

- **Protocol** (`aap/src/test`): packet bytes, parser, encrypted advert decoding.
- **App logic** (`app/src/test`): ear detection, Conversation Awareness ducking, battery state, nearby battery and lid popup, the AirPods session, battery rings and bud grouping, noise-mode cycling.
- **Real-world scenarios** (`RealWorldScenariosTest`): `FakeAirPods` answers the app byte for byte the way the firmware does, and each test plays out a day: first connection, morning commute, switching from an iPhone, one bud while the other charges, skipping Adaptive, link loss mid-conversation, restart with cached battery, low battery.

On the phone (AirPods connected; tests that need them are skipped otherwise; anything changed is put back):

```bash
./gradlew :app:connectedDebugAndroidTest
```

They check the app launches, the widgets are registered, both popups render, the control link and exact battery come up, proximity keys are stored, every noise mode and the Conversation Awareness toggle are echoed by the AirPods, and the switch-between set reaches them. What still needs a person (ears, talking, opening the lid) is in **Diagnostics → Run Guided Test**.

## On-device checklist

1. The popup appears within about 1–2 s of opening the case near the phone.
2. Battery matches the iPhone's numbers when connected (exact) and is within 10% when "Nearby".
3. Taking a bud out pauses Spotify / YouTube Music; putting it back resumes.
4. Noise mode changes from the app, tile and widget, and the AirPods' echo keeps the UI in sync.
5. **Connect** takes the AirPods from the iPhone within a few seconds.
6. Idle battery: `adb shell dumpsys batterystats app.pods` shows no wakelocks while disconnected.

Diagnostics (About → Diagnostics) shows whether proximity keys are stored, a 12 s nearby scan, and the AAP packet log. **Run Guided Test** walks through every feature, detects most results automatically and writes a report to `Android/data/app.pods/files/pods-test-report.txt` (also logcat tag `PodsTest`).

## Credits

Protocol knowledge comes from community reverse engineering: [LibrePods](https://github.com/librepods-org/librepods) (AAP), [OpenPods](https://github.com/adolfintel/OpenPods) and [airpods-notify](https://github.com/fischejo/airpods-notify) (proximity adverts), and [CAPod](https://github.com/d4rken-org/capod)'s compatibility tracker. This is an independent implementation; no code was copied. AirPods is a trademark of Apple Inc.; this project isn't affiliated with Apple or Google.

## License

GPL-3.0-or-later. See [LICENSE](LICENSE). Libraries used keep their own licenses (AndroidX and HiddenApiBypass: Apache-2.0).
