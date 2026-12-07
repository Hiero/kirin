# Kirin: notes for Claude

niri-like shell for the AYN Thor (Kotlin, package hiero.kirin, Android 13 only). Prototype stage: window engine,
app launcher, bars with plugins, keyboard/touchpad panel, home screen with a dock and a Start/Stop screen.

## Build and test
- `JAVA_HOME=~/Android/jdk-21 PATH=~/Android/jdk-21/bin:$PATH ./gradlew testDebugUnitTest assembleDebug`
- `tools/dev.sh install|run|cmd state|cmd <ACTION>|cmd stop|restore|kill|log|shot <prefix>` drives the engine over adb
  (no root). The app's Start button runs the same thing as root through PServerBinder (`Root.kt`).
- The Thor must be awake. `dev.sh cmd state` can look right while the screen is wrong: always check screenshots.
- Combos without hands: `sendevent /dev/input/event9 1 <code> 1|0` + `0 0 0` (codes in `Buttons.kt`).
  Android reports the printed labels: A 304, B 305, X 307, Y 308.

## How it works
- `engine/Main` runs in its own `app_process`, started by `assets/kirind.sh`. `Engine` is a TaskOrganizer: the newest
  one takes every task on both screens from SystemUI, so it must show all of them (`passThrough`).
- Tiled apps use windowing mode 6 (multi-window): no title bar, no clamping at the screen edge, no settings changes.
- An app is tiled when it becomes visible on either screen, unless `FullscreenApps` lists it or it declares itself a game.
  More packages: one per line in /data/local/tmp/kirin/fullscreen.txt, read at start.
- `Strip` is the pure column layout (unit tested). `stubs/` holds hidden API signatures, compile only.
- Window mode (user's design): Select twice within 0.3 s toggles it (option: hold 0.5 s). `Pad` is the pure logic (unit tested). In the mode
  `Buttons` grabs the controller (EVIOCGRAB), so apps get nothing; grab and release only happen with nothing pressed, or a
  button would stick in the app. Home, Back and volume share that device and are injected back. Home leaves the mode.
  It can't start over a game and ends by itself when the columns are no longer in front. `Ring` draws the border.
- No flashes: apps are tiled as they appear, hidden (alpha 0) while changing screens, and take their window shape BEFORE
  moving up. kirind.sh sets transition_animation_scale to 0 while running (Android's animation covers the columns).
- Each screen has its own `Strip` (`Engine.Screen`). Columns start half width on top and full width on the bottom (half is
  only about 300 dp there). Window mode acts on the `active` screen: A switches it, D-pad down / up moves the focused app
  between screens, Y twice within 2 s closes it (red border after the first press, like Thor Screens' Y Y).
- A fullscreen app in front on top blocks window mode; on the bottom it only does while it has the controller.
- Launcher: Start in window mode opens `LauncherActivity` on the active screen and ends the mode, so it gets the controller
  like any app. See-through, never tiled, closes itself when another window takes focus. `Apps.kt` holds the category guess
  (`KnownApps` lists, then what the app declares, then its game engine) and the user's favorites and moves (prefs "launcher").
  `KnownApps` also feeds the never-tiled list.
- AYN's "Focus Mode" (system setting screen_focus_lock: 0 follows focus, 1 top, 2 bottom) pins the
  controller to a screen whatever Android's focus says. `FocusLock` sets 0 over columns and the launcher, the user's value
  over a fullscreen app on top.
- Apps that open in Android's split screen (Files > New window) are moved out of it and tiled.
- Hidden apps: X in the launcher hides one, "Show hidden apps" in the same menu brings them back. Empty categories are not shown.
- Bars (`Bar.kt`, `BarConfig.kt`, user docs in wiki/Configuration.md and wiki/Plugins.md): windows of the engine's own process, type 2041, which sits above the
  status bar and below the shade and lock screen. Being opaque they just cover the stock status bar, no system setting is changed.
  Own threads: if the bar crashes it disappears and the engine goes on ("bar failed" in the log). The process isn't an app, so
  anything in the View system that reads settings throws: see `Hidden.loadFonts`, `ignoreSettingObservers`, `NoAutofill`, and
  touches handled in `dispatchTouchEvent`. MATCH_PARENT measures the bottom bar 1920 wide, so widths are explicit.
  Both bars hide while a fullscreen app is in front on top (its second-screen picture is not a task, so it can't be detected).
- The bar also covers Android's microphone / camera indicator, so `Privacy.kt` draws its own from app-ops. It is always on both
  bars, outside bar.conf, and shows "mic / camera ?" if the system can't be asked. Keep it that way.
  Test: `cmd appops start|stop com.android.shell RECORD_AUDIO` (or CAMERA); apps without the permission are ignored.
- Apps that refuse resizing (`supportsMultiWindow` false, such as Calendar) stay fullscreen.
- Task info can keep the old screen after a move: `Hidden.setDisplay` / `actualDisplay` correct it. A task that only changes screens
  (opened from the other screen's dock) isn't reported to the organizer at all: `Engine.moves` (TaskStackListener) catches it.
- Keyboard and touchpad (`Panel.kt` draws; `Keyboard.kt` and `Touchpad.kt` are pure logic, unit tested): B in window mode, the
  bar's keyboard icon or `cmd KEYBOARD`. Covers the bottom screen under the bar, never focusable, controls the top screen, stays
  open when a game starts. The mouse is a /dev/uhid device (`Uhid.kt`). Keys are injected with the top screen's id over
  columns; emulators ignore injected keys, so over a fullscreen app on top they come from a uhid keyboard. That one changes the
  device configuration (apps can reload), which is why it isn't used everywhere.
- Picture-in-picture: video apps enter it when something opens over them. SystemUI, which the engine replaces, normally finishes
  that switch; until then Android lays out none of the app's windows. So `unpin` finishes it (`Hidden.setActivityMode`) and makes
  the app a column again. The launcher opens with FLAG_ACTIVITY_NO_USER_ACTION so it doesn't trigger it. Test: play a YouTube
  video in a column, open the launcher, then `am start` RetroArch over it, close it and change the width: the window frame in
  `dumpsys window windows` must match the column. An app stuck by an older build needs a restart.
- Home screen (`HomeActivity`, user's design: only wallpaper, bars and an optional dock). The bottom one is `SecondHomeActivity`,
  because Android wants a home there that isn't singleTask. The user chooses the home app in Settings; after switching, the
  bottom screen changes at the next Home press there. Works without the engine and then offers to start it (Y), noticing starts and
  ends through transition_animation_scale. Recents and gestures stay with the stock launcher3, which must remain installed.
  Dock: prefs "dock" (order) and "dockScreens", filled with X in the launcher, empty = not shown. The home stays visible and resumed
  behind columns, so the engine tells it when to hide the dock (`Hidden.tellHome` -> `HomeState`).
  Test: `cmd package set-home-activity hiero.kirin/.HomeActivity`; back: `com.android.launcher3/.uioverrides.QuickstepLauncher`.
- Recents (`Overview.kt` pure cursor, unit tested; `Recents.kt` draws; state in `Engine`): both screens' apps as previews, on the
  screen that has the controller, also over games. `Buttons` grabs the controller while it is open. Its window takes the focus on
  purpose: Android then cancels the held Back that opened it, so the app doesn't go back.
- Button options (`ButtonOptions`, /data/local/tmp/kirin/buttons.conf, written by the app, `cmd options` rereads): Select twice or hold,
  Back hold (default), twice or off. Twice needs `BackService` (accessibility, key filter) to keep the first Back from the app: it waits
  0.3 s and sends a single Back on. `EngineControl` turns it on and off with the option and leaves the user's other services alone.
  It passes Back through when the engine isn't running. Force-stopping Kirin makes Android switch the service off.
- Gesture line (option in the app): a fabricated overlay `com.android.shell:KirinNoPill` sets SystemUI's `navigation_handle_radius` to 0.
  SystemUI only reads it when it builds the strip, so `EngineControl` restarts SystemUI. Don't nudge the font scale instead: the stock
  launcher's RecentsActivity crashes when it is relaunched. The overlay is gone after a reboot (seen 2026-12-07): the choice is in prefs "line" and `EngineControl.start` applies it again before the engine.
  Undo by hand: `cmd overlay disable --user 0 com.android.shell:KirinNoPill`, then restart the Thor.
- A restarted SystemUI takes all tasks from a running engine. `known` becoming empty means exactly that (the home screens are always in it):
  2.5 s later the engine registers again and restores the strips as they were before the burst of "vanished" (`takeBack`). After
  5 times in a minute, or if that fails, `Notice.kt` shows a message on both screens: Restart (tries again at once) or Stop. Stopping without
  the tasks exits with 1 on purpose, so kirind.sh's "restore" makes the apps fullscreen. See the message: `cmd test-lost`, then one crash
  (don't crash SystemUI many times in a row, Android has its own emergency measures). Test: `am crash com.android.systemui` (the second one in a row waits behind Android's "keeps stopping" message).
- The dock uses the strip at the bottom edge when the gesture line is hidden (`HomeActivity.lineHidden` asks SystemUI's resources).
- Test with the Thor awake: Home sent while it sleeps, right after an install, gives a false "Kirin isn't responding".
- Colors (`engine/Colors.kt`, pure and unit tested): border, bars, highlight; null = from the wallpaper. The app keeps them in prefs "colors" and
  writes /data/local/tmp/kirin/colors.conf; `cmd colors` rereads it and `Bar.recolor` builds new bars before removing the old ones. Open
  Recents / keyboard windows keep their colors until opened again. Text on a chosen color is black or white by contrast; the "press again
  to close" border is white when the border is nearly red. Bar text is in pixels: the font scale reaches the process late.
- App screen (`MainActivity`, `Widgets.kt`): tabs (L1 / R1) in the launcher's look, plain views built again on each change, scroll and focus
  kept by tag. A view that rebuilds the page from its own touch gets ACTION_CANCEL while being removed: finish a touch only once.
- Releases are signed with the key in KIRIN_KEYSTORE / KIRIN_KEYSTORE_PASSWORD (`app/build.gradle.kts`). A Thor with a release needs
  `assembleRelease` with that key and `BUILD=release tools/dev.sh install`: a debug build has another signature.
- Icon: our own silhouette (generated with Qwen Image from a description of the mythical kirin, then traced).

## Safety rules (keep them)
- Before unregistering, make every tiled app fullscreen, or it stays invisible under SystemUI.
- If the engine dies, kirind.sh runs `restore`. L3 + R3 held 2 s stops it, from a thread that works if the engine hangs.
- No start on boot: a reboot always gives the stock Thor. The user's transition_animation_scale and screen_focus_lock are saved in
  /data/local/tmp/kirin and put back on stop, on crash, and by `BootReceiver` (not tested with a real reboot).

## Verified 2026-12-07
Tiling, focus, move, width, send down / bring up, Home and back, sleep and wake, clean stop, kill -9 recovery, emergency
hold, start as root from the app, Firefox with the keyboard (the firmware shows it on the bottom screen, same without
Kirin), RetroArch menu fullscreen, 13 Sentinels in Eden Duo to the title (same picture on both screens without Kirin).

User by hand, same day: glide is smooth, all actions work (with the old Select + button combos, replaced by window mode).
Window mode by hand: hold time and border are fine. Two-screen tiling and closing: tested with simulated presses only.
Launcher (simulated presses, both screens): categories, options, favorite, moving an app, search, opening an app, an app already
open on the other screen (it moves over), RetroArch (focus lock back to 1), settings back after stop and after kill -9.
Bars (simulated touches, as root and as shell): column tap, Apps button, pull-down, window mode label, own plugin, hidden over
RetroArch, gone after kill -9. About 1% of one core. Hiding apps and empty categories: same day, simulated presses.
Keyboard and touchpad (simulated touches): cursor, click, right button, typing with Shift once / locked, Ctrl+A, key repeat, the
three ways to close, RetroArch menu, kill -9. Two-finger gestures and drag: unit tests only (`input` has one finger).
Home screen (simulated presses): both screens, dock by controller and touch, dock position, Files opened from it, Home over columns
and RetroArch, kill -9 and start again with Y, Recents from home and over columns (picking a column), swipe up. By the user: sleep and wake with the lid.
Recents (simulated presses): both ways to open it, both screens, over RetroArch, open / send / close / close all on one screen, Home button,
bar button, kill -9 while open, 2x Back with a single Back still working, with and without the engine. Home swipe while open: not tested.
To check for flashes, use `screenrecord --display-id 4630946441858561667` and look at every frame; screenshots miss them.

## Known gaps
- Stock Recents still opens with the swipe; its "Clear all" closes the apps of both screens. No event fires when it opens, only
  getAllRootTaskInfos shows its root task (activity type 3) visible, so replacing it there would mean asking repeatedly.
- Recents shows running tasks only, not apps the system already removed.
- Starting by itself after a reboot is planned (off by default, not again after a crash soon after boot), not built: the home offers Start.
- Recents once showed only a shrunken home for a moment, the first time it was opened; not reproduced.
- The panel can't be opened while a game is already in front (window mode is off there): open it first. US layout, no accents.
- The bar covers Android's notification icons (the `notifications` plugin shows a count).
- Not checked with the bar: lock screen, sleep and wake, two-screen games.
- The Select press that turns the mode on still reaches the app in front (it opens the menu in Files). Outside the mode the
  app also gets L3 / R3.
- Starting a game can kill tiled apps for memory (Settings was); their columns disappear.
- One grey frame remains when an app opens from the stock launcher. SystemUI's splash screens are skipped.
- Not tested: split screen from Recents, a reboot with Kirin as home app; portrait-only apps; hours of use;
  Thor Screens' swap and switcher together with Kirin.
- Test hook trap: Thor Shelf relaunches the game when it restarts with `--es launch`; force-stop Thor Shelf first.
