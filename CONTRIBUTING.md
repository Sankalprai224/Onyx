# Contributing

Bug reports, phone/game compatibility reports and pull requests are welcome.

## Reporting a problem
Open an [issue](../../issues/new/choose) and include your phone model, Android version, Windows version, the
Onyx version (shown in the PC window and phone menu) and what you expected to happen.

## Development
- **PC app:** `receiver/build.sh` runs `go vet`, the tests, then builds. On Linux use `-dry` to test without a driver.
- **Phone app:** `android/build.sh` (needs a JDK and the Android SDK, see the README). No Gradle.
- Keep the phone app free of third-party libraries and the PC app free of cgo/DLLs.
- Changes to the wire format must update `PROTOCOL.md` and `receiver/proto_test.go`.

## Pull requests
Keep them focused, run the tests, and describe how you tried the change on a real phone if it touches input.
