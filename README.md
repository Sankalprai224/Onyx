<div align="center">

<img src="branding/padlink-256.png" width="96" alt="Onyx">

# Onyx

**Use your Android phone as a game controller for your PC.**

[![Release](https://img.shields.io/github/v/release/Sankalprai224/Onyx?color=ff5a3c)](../../releases/latest)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)
![Windows 10/11](https://img.shields.io/badge/PC-Windows%2010%2F11-0078d4)
![Android 10+](https://img.shields.io/badge/Android-10%2B-3ddc84)

<img src="docs/images/hero.png" alt="Onyx PC window and phone controller" width="760">

</div>

Onyx turns touch input into a virtual Xbox 360 controller ([ViGEmBus](https://github.com/nefarius/ViGEmBus)), so any
game with gamepad support works. Typical round trip on home Wi-Fi is 4–10 ms.

```
Phone  ── signed UDP ──▶  Onyx (Windows)  ──▶  virtual Xbox 360 pad  ──▶  game
       ◀── rumble ─────
```

## Features

- **Near zero setup.** The phone finds the PC on Wi-Fi and pairs with one tap.
- **Layouts.** Football, Fighting, Action, Classic, and Racing with a floating steering wheel, arrows or tilt.
- **Customisable.** Move and resize any button, set a background picture, pick from nine themes, and adjust key transparency.
- **Couch co-op.** Up to four phones, each taking the next free player automatically.
- **Racing dashboard.** Speed, gear and shift lights on the phone, plus buzzes over kerbs and wheelspin, from the game's telemetry (Forza, F1, BeamNG).
- **Analog pedals.** Slide up on Gas or Brake for more.
- **Game rumble** is forwarded to the phone.
- **Small.** The phone app is under 100 KB with no libraries. The PC app is a single Go binary.
- **Works without a VPN.** The same Wi-Fi is enough; any routed network works with the PC's address.

## Install

1. Download `Onyx.exe` and `onyx.apk` from the [latest release](../../releases/latest).
2. Run `Onyx.exe` on the PC. On first run it starts with Windows and asks once to open the firewall.
   If the controller driver is missing, press **Get driver** in its window.
3. Install `onyx.apk` on the phone, open it, and tap your PC under **On this Wi-Fi**.

Pairing is open for 15 minutes after the first run. Later, press **Pair new device** in the PC window to open it for
3 minutes. Otherwise a phone needs the pairing code shown on the PC.

> The app is not code-signed, so Windows SmartScreen or Defender may warn about it. Check the file against
> `SHA256SUMS`, or [build it yourself](#build).

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/images/racing.png" width="380"><br>Racing · wheel</td>
    <td align="center"><img src="docs/images/racing-tilt.png" width="380"><br>Racing · tilt</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/football.png" width="380"><br>Football</td>
    <td align="center"><img src="docs/images/fighting.png" width="380"><br>Fighting</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/action.png" width="380"><br>Action</td>
    <td align="center"><img src="docs/images/classic.png" width="380"><br>Classic</td>
  </tr>
</table>

## Security

Controller packets carry an HMAC-SHA256 derived from the pairing code, so only phones that know the code can press
buttons. They are signed, not encrypted: someone watching the network could see what you press.

While pairing is open, the PC includes its code in its answer to any device on the local network, so one-tap pairing
trusts that network for those minutes. If you suspect someone saw it, press **New code**. Details are in
[PROTOCOL.md](PROTOCOL.md) and [SECURITY.md](SECURITY.md).

## Troubleshooting

- **PC not listed:** both devices need the same Wi-Fi, not a guest network that isolates devices. Otherwise enter the
  PC's address by hand.
- **"No reply from the PC":** the code is wrong, or the firewall is blocking. Press **Allow** in the PC window.
- **Game sees no controller:** install the driver (**Get driver**) and restart the game.
- **No vibration:** check **Game rumble** is on. Faint constant rumble, such as an idling engine, is ignored on purpose.

## Build

Requires Go 1.22+ for the PC app, and a JDK 17+ with the Android SDK (platform 35, build-tools 35.0.0) for the phone
app. No Gradle.

```sh
receiver/build.sh                                  # tests, then dist/Onyx.exe and dist/onyx-linux
ANDROID_HOME=... JAVA_HOME=... android/build.sh    # android/build/onyx.apk
```

`Onyx -dry` prints input instead of creating a controller, for testing without the driver. See
[CONTRIBUTING.md](CONTRIBUTING.md) and the [changelog](CHANGELOG.md).

## License

[MIT](LICENSE). ViGEmBus is a separate project with its own license and is not included.
