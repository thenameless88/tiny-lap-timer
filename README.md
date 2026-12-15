# Tiny Lap Timer

**English** · [Magyar](README.hu.md)

An Android lap timer for FPV drone racing. Plug an ESP32-C5 timer node into the phone with a USB-OTG cable and the
phone does the rest: no laptop, no server, no Wi-Fi and no internet. Made for home and club races with 1–4 pilots.

The node runs [Widscan58](https://github.com/CapnBry/widscan58) firmware, which speaks the
[RotorHazard](https://github.com/RotorHazard/RotorHazard) node protocol. Tiny Lap Timer talks that protocol directly
over USB. It is an independent app, not part of RotorHazard or Widscan58 and not endorsed by their authors; see
[Credits](#credits).

<p>
  <img src="docs/screenshots/setup.png" width="19%" alt="Race setup with live RSSI curves">
  <img src="docs/screenshots/race.png" width="19%" alt="Live race view">
  <img src="docs/screenshots/review.png" width="19%" alt="Race review with the RSSI curve and lap markers">
  <img src="docs/screenshots/results.png" width="19%" alt="Competition standings and race list">
  <img src="docs/screenshots/settings.png" width="19%" alt="Settings">
</p>

## Features

**Racing**
- 1–4 pilots per race, each on a RaceBand channel (R1–R8), with spacing that keeps four pilots apart.
- Race format: time limit, lap limit or both; the first lap counts from the first gate pass (holeshot) or from the
  start signal; minimum lap time; grace period after time's up; random start delay.
- Live view with a big clock, place, last and best lap and lap count for every pilot. The cards fill the screen, so the
  RSSI curves are large enough to follow during a race.

**Sensitivity and filtering**
- Live RSSI curve, current value and recent peak for every pilot, with the EnterAt (orange) and ExitAt (blue) lines.
- EnterAt/ExitAt steppers, plus an **Auto** button that sets both from the last few seconds of the curve after a fly-by.
- After a race, **Review** shows the recorded RSSI curve with every pass marked:
  - tap a marker to delete or restore a lap; long-press the curve to add a missed pass by hand;
  - recalculate the laps from the curve with other EnterAt/ExitAt levels;
  - **Suggest automatically** finds levels between the noise floor and the real peaks, which drops false spikes;
  - laps shorter than the minimum are filtered, and passes before the start or after the finish are marked;
  - adopt the levels you settled on for the next race.

**Pilots, competitions and results**
- A pilot roster with names and colours; the name is what the callouts say.
- Named competitions, each with its own numbered races. Delete a single race, a whole competition, or everything.
- Standings by points (10/6/4/3/2), best lap or best 3 consecutive laps.
- Export a competition as JSON (with the full RSSI recording, so it can be re-scored later) and import it on another
  phone; export results as CSV for a spreadsheet.

**Usability**
- English and Hungarian, switchable in Settings; English is the default.
- Spoken callouts in the app's language (Android text-to-speech): lap times, time left at 60/30/10 s, time's up, who
  finished, the winner.
- Big touch targets, a size slider (70–130 %) for the whole app, and the screen stays on while a timer is connected.
- **Demo mode** with a simulated 8-receiver node, to try everything without hardware.

## Hardware

- An ESP32-C5 board with [Widscan58](https://github.com/CapnBry/widscan58) firmware (tested with Widscan58 c5 0.9.2;
  RotorHazard 4.6 ships the firmware and a flasher for it).
- An Android phone with USB host (OTG) support, Android 8.0 or newer, and a USB-OTG adapter or cable. The phone powers
  the board.

The board's radio sees every direction. For fewer false laps, a shielded enclosure that only opens towards the gate
helps; then set the levels again with the board in place.

## Install

Download the APK from [Releases](../../releases) and open it on the phone (allow installing from this source when
Android asks). The APK is signed with a local development key and is meant for sideloading; it is not on Google Play.

On first use, plug in the board: Android asks whether Tiny Lap Timer may open it. Then:

1. **Settings → Race participants:** the number of pilots, then a pilot and a channel for each slot.
2. **Race tab:** fly past the timer once per pilot and press **Auto**, or set EnterAt/ExitAt by hand: orange below the
   peak, blue above the noise floor.
3. **START**. After the race, **Review** opens on its own.

## Build

JDK 17 and the Android SDK (platform 34, build-tools 34.0.0). Put `sdk.dir=/path/to/sdk` in `local.properties`, then:

```bash
./gradlew testReleaseUnitTest lintRelease assembleRelease
```

The APK is at `app/build/outputs/apk/release/app-release.apk`. Kotlin and Jetpack Compose; the only third-party library
is [usb-serial-for-android](https://github.com/mik3y/usb-serial-for-android).

## Node protocol

`app/src/main/java/hu/fpvkorido/node/UsbNode.kt`: 921600 baud. A read is one command byte; the reply is the data plus
an 8-bit sum checksum. A write is the command, the data and the checksum. Values are big-endian.

| | Write | Read |
|---|---|---|
| Revision (high byte `0x25`, low byte API level) | | `0x22` |
| Receiver count (API ≥ 32) | | `0x39` |
| Firmware version / processor (API ≥ 34 / 35) | | `0x3D` / `0x40` |
| Select receiver | `0x7A` | `0x3A` |
| Frequency (16 bit) | `0x51` | `0x03` |
| EnterAt / ExitAt (8 bit) | `0x71` / `0x72` | `0x31` / `0x32` |
| Lap pass stats + extremums (API ≥ 32) | | `0x0D` + `0x0E` |
| Lap stats (older nodes) | | `0x05` |

The node detects the passes itself. The app takes a new pass from a change of the lap id, dates it with the node's
"ms since lap", and records the RSSI throughout the race so the laps can be recalculated afterwards.

## Credits

- [RotorHazard](https://github.com/RotorHazard/RotorHazard), by Michael Niggel and contributors: the node serial
  protocol this app speaks. RotorHazard is under the MIT NON-AI License; its name and logo belong to Hazard Creative
  and are not used here as branding.
- [Widscan58](https://github.com/CapnBry/widscan58), by CapnBry: the ESP32-C5 firmware that turns the board into a
  RotorHazard-compatible node (GPL-3.0). It is not included here; flash it with its own tools.
- [usb-serial-for-android](https://github.com/mik3y/usb-serial-for-android), by Mike Wakerly and contributors (MIT): the USB
  serial driver, built into the app. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## License

[MIT](LICENSE). Forks and changes are welcome; keep the copyright notice, and please keep the credits above.
