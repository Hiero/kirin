# Development

## Build

You need JDK 21 and the Android SDK (platform 35). Set `ANDROID_HOME` to the SDK, or put `sdk.dir=` in `local.properties`.

```sh
git clone https://github.com/Hiero/kirin
cd kirin
./gradlew testDebugUnitTest assembleDebug
tools/dev.sh install
```

A build of your own has a different signature from the releases, so uninstall the release first.

`tools/dev.sh` drives the engine over adb, without root: `run`, `cmd state`, `cmd stop`, `log`, `kill`, and `shot <prefix>` for a screenshot of both screens. With several devices connected, set `THOR` to the Thor's serial number.

## How it works

- **The engine** (`engine/`) runs in its own `app_process`, started by `assets/kirind.sh`. It is a `TaskOrganizer`, the same interface Android's own system interface uses: the newest one gets every task on both screens, and places their windows.
- **Columns** use Android's multi-window mode. `Strip` is the layout, without any Android code.
- **The controller** is read from its input device. In window mode and Recents the engine takes it for itself, so apps get nothing.
- **Bars, Recents and the keyboard** are windows of the engine's process. The launcher, the home screen and the settings are ordinary activities of the app.
- **The app** talks to root through `Root.kt`, and to the engine through a local socket that only root and the adb user may use.
- **`stubs/`** has the signatures of the hidden Android classes, for compiling only.

`CLAUDE.md` has the detailed notes: why things are the way they are, what was tested and the known gaps. Read its safety rules before changing the engine.

## Contributing

Issues and pull requests are welcome. Say which firmware you tested on. The parts without Android code have unit tests; please keep them passing.
