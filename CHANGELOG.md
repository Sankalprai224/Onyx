# Changelog

All notable changes to Onyx. Versions follow [Semantic Versioning](https://semver.org/).

## [1.5.0]
- Analog pedals: slide up on the Gas or Brake ring for more throttle or brake (Racing, switch in the menu).
- Couch co-op: the PC window shows four player slots and announces joins; a friend's phone takes the first free player on its own (set Player to Auto), and *Add player* lets them join with one tap.
- Live racing dashboard and telemetry haptics: a game's Data Out (Forza 5300, F1 20777, OutGauge/BeamNG 4444) feeds shift lights, speed and gear on the phone, and the phone buzzes over kerbs, under wheelspin and at the rev limiter.

## [1.4.1]
- Tilt steering: lower latency (sensor on its own thread, no smoothing, a small look-ahead).
- Fix Windows Defender flagging `Onyx.exe` as a trojan (a false positive from the first-run driver installer, which is removed): first run now only starts Onyx with Windows and opens the firewall; the driver is installed from the button in the window.

## [1.4.0]
- Zero-touch setup: one-tap pairing (no code to type), first run starts with Windows and opens the firewall.
- Key transparency slider in the menu (Comfort), 0 to 70 %.
- Racing: a floating steering wheel (slide a thumb on the left half) is now the default; pedals, nitro and e-brake stay as keys. Arrows and tilt remain.
- Renamed to **Onyx** (formerly Padlink).
- New look: nine themes, solid keycaps with a key transparency slider, a minimal Racing layout (floating steering wheel, Gas and Brake rings, Nitro and E-Brake), compact PC window.
- Rumble: ignore faint constant game rumble (engine idle) instead of buzzing the phone nonstop; imitate
  strength on motors without amplitude control.

## [1.3.2]
- Fix the old icon still showing on Windows (shortcut and app window caches).

## [1.3.1]
- New flat controller icon (coral pad on navy), scaled to fit the launcher's safe area.

## [1.3.0]
- Button-diamond icon, background picture on the home screen, readable controls over pictures.

## [1.2.0]
- Redesigned PC window.

## [1.1.0]
- Game rumble forwarded to the phone, custom background picture, real haptics.

## [1.0.0]
- PC app with discovery, tilt racing layout, layout editor.
