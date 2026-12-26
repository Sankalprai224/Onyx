<div align="center">

<img src="branding/padlink-256.png" width="120" alt="Onyx icon">

# Onyx

**Use your Android phone as a game controller for your PC.**

[![Release](https://img.shields.io/github/v/release/Sankalprai224/Onyx?color=ff5c6c)](../../releases/latest)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)
![Platform](https://img.shields.io/badge/PC-Windows%2010%2F11-0078d4)
![Android](https://img.shields.io/badge/Android-10%2B-3ddc84)
[![CI](https://github.com/Sankalprai224/Onyx/actions/workflows/ci.yml/badge.svg)](https://github.com/Sankalprai224/Onyx/actions/workflows/ci.yml)

[Download](../../releases/latest) · [Quick start](#quick-start) · [Features](#features) · [Troubleshooting](#troubleshooting) · [Protocol](PROTOCOL.md)

<img src="docs/images/hero.png" alt="Onyx on Windows and Android" width="760">

</div>

Open the app on the PC, open the app on the phone, play. Onyx turns touch input into a virtual Xbox 360
controller, so any game that supports a gamepad just works.

```
 Phone (Android)  ── signed UDP ──▶  Onyx (Windows)  ──▶  virtual Xbox 360 pad (ViGEmBus)  ──▶  game
                  ◀── rumble ─────
```

## Features

| | |
|---|---|
| **Zero-config pairing** | The phone finds your PC on Wi-Fi by name. Enter the pairing code once; it reconnects by itself after that. |
| **Low latency** | 4–10 ms round trip on home Wi-Fi. Each change is resent shortly after, so a lost packet never leaves a button stuck. |
| **No VPN needed** | Same Wi-Fi is enough. It also works over any routed network (VPN, LAN-to-LAN) by entering the PC's address once. |
| **Ready-made layouts** | Football, Fighting, Racing, Action and a full Classic pad. Racing steers with a floating wheel under your thumb, arrow pads or tilt. |
| **Game rumble** | When the game rumbles, your phone vibrates. Buttons give a light tick. |
| **Make it yours** | Drag and resize every button, set your own background picture, pick a theme, go left-handed, show latency. |
| **Tiny** | Phone app ≈ 70 KB, no libraries. PC app is a single Go binary, no DLLs. |

## Layouts

<table>
  <tr>
    <td align="center"><img src="docs/images/racing.png" width="380"><br><b>Racing</b> · arrow steering</td>
    <td align="center"><img src="docs/images/racing-tilt.png" width="380"><br><b>Racing</b> · tilt steering, pedal zones</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/football.png" width="380"><br><b>Football</b></td>
    <td align="center"><img src="docs/images/fighting.png" width="380"><br><b>Fighting</b></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/action.png" width="380"><br><b>Action</b></td>
    <td align="center"><img src="docs/images/classic.png" width="380"><br><b>Classic</b> · full pad</td>
  </tr>
</table>

Every button can be moved and resized, and you can put your own picture behind the controls.

## Themes

Nine themes, from matte black to pure white. Keys are solid and press down like hardware.

<p align="center"><img src="docs/images/themes.png" alt="Onyx, Black & Gold, Black & Red, White & Red, Studio, White, Console, Glass and High contrast themes" width="760"></p>

## Quick start

1. **Download** `Onyx.exe` and `onyx.apk` from the [latest release](../../releases/latest).
2. **PC:** run `Onyx.exe`. On the first run it sets itself up: it starts with Windows, and one Windows prompt
   opens the firewall and installs the controller driver ([ViGEmBus](https://github.com/nefarius/ViGEmBus)).
3. **Phone:** install `onyx.apk` and open it. Your PC appears under *On this Wi-Fi*. **Tap it.** You're connected.

That's all. For the first 15 minutes after the first run, Onyx lets a phone on your Wi-Fi pair with that single tap,
with no code to type. To pair another phone later, press **Pair new device** in the PC window, which opens a
3-minute window. Without that window, a phone needs the pairing code shown on the PC.

If something can't be done automatically, the PC window shows one alert with a button (*Get driver* or *Allow*).

> **SmartScreen warning?** The app is not code-signed. Choose *More info → Run anyway*, or verify the file
> against `SHA256SUMS` first, or [build it yourself](#build-from-source).

## Using the app

| Action | How |
|--------|-----|
| Switch layout or theme, open settings | Tap the **menu pill** at the top |
| Move or resize buttons | Menu → *Edit buttons*. Drag to move, tap a button then − / + to resize, *Reset* to undo. Saved per layout. |
| Tilt steering (Racing) | Menu → *Tilt steering*. Left half of the screen brakes, right half is gas. Tap **CENTRE** while holding the phone the way you drive. |
| Game rumble | Menu → *Game rumble* and *Rumble strength* |
| Background picture | Menu → *Background* → *Choose picture*. A scaled copy is kept in the app. *Dim picture* keeps buttons readable. |
| Several players | Each phone can be player 1–4, so several phones can share one PC. |

**About rumble.** Phone motors can't match a console pad. Faint game rumble, such as an engine idling, is
ignored on purpose, so only real hits vibrate. On phones whose motor has no strength control (many Samsungs),
strength is imitated by pulsing the motor.

## Security

While pairing is open the PC includes its pairing code in its answer to phones on the local network, so a one-tap pairing
means anyone on that network can pair during those minutes. It closes as soon as a phone connects. Every controller packet carries a truncated HMAC-SHA256 derived from the pairing code, so a stranger on your
network cannot press your buttons. Packets are **signed, not encrypted**: someone watching the network could see
what you press. If a phone goes quiet for a second, the PC releases every button. The PC window listens only on
`127.0.0.1`. See [PROTOCOL.md](PROTOCOL.md) and [SECURITY.md](SECURITY.md).

## Troubleshooting

<details>
<summary><b>The PC isn't listed on the phone</b></summary>

Check both are on the same Wi-Fi (not a guest network that isolates devices) and that the PC checklist shows
both ticks. Otherwise enter the PC's address by hand.
</details>

<details>
<summary><b>"No reply from the PC"</b></summary>

The code is wrong, or Windows Firewall is blocking. Press *Allow* in the PC window. Windows treating your
network as "public" is fine; *Allow* covers all network types.
</details>

<details>
<summary><b>Games don't see a controller</b></summary>

Install the driver from the checklist. Some games need a restart to notice a new controller.
</details>

<details>
<summary><b>No vibration</b></summary>

Check *Game rumble* is on and that the game rumbles with a controller. Some games only do so when they detect
an Xbox pad. Android's "Media vibration" setting can also switch it off.
</details>

<details>
<summary><b>A button does nothing in a game</b></summary>

Games map buttons differently. Look at the game's controls menu to see which button does what, and use
*Edit buttons* to rearrange the layout.
</details>

## Build from source

You need **Go 1.22+** for the PC app, and a **JDK 17+** with the Android SDK (platform 35, build-tools 35.0.0)
for the phone app. No Gradle.

```sh
receiver/build.sh                                  # tests, then dist/Onyx.exe and dist/onyx-linux
ANDROID_HOME=... JAVA_HOME=... android/build.sh    # android/build/onyx.apk
```

`Onyx -dry` prints input instead of creating a controller, handy for testing without the driver (on Linux
it is the only mode). The APK is signed with a key created on first build in `~/.android/`; set
`PADLINK_KEYSTORE` to use your own.

## Project layout

```
receiver/    PC app (Go): UDP receiver, discovery, ViGEmBus client, status window
android/     phone app (Java, no libraries): controller UI, themes, link, discovery
branding/    icon source: make_icon.py draws it and writes the Android, Windows and web versions
PROTOCOL.md  wire format, discovery and safety rules
```

## Roadmap

- [ ] System tray icon on the PC
- [ ] Code signing for the Windows app
- [ ] More phones and games tested. [Reports welcome](../../issues/new/choose)

See the [changelog](CHANGELOG.md) for what changed in each release, and [CONTRIBUTING.md](CONTRIBUTING.md) if
you'd like to help.

## License

[MIT](LICENSE). ViGEmBus is a separate project with its own license and is not included.
