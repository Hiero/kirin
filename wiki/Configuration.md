# Configuration

## In the app

- **Buttons:** turn on window mode by pressing Select twice or holding it. Open Recents by holding Back, by pressing it twice, or only from the bar. With **Press Back twice**, every single Back waits 0.3 seconds, and Kirin turns on an accessibility service that only looks at the Back button.
- **Colors:** the border, the bars and the highlights. Each can follow the wallpaper, use a preset or be mixed by hand, and each has its own reset.
- **Hide the line at the bottom edge:** the swipes keep working. The screens reload for a few seconds when you change it. After a reboot the line is back until you start Kirin, which hides it again.

## What the bars show

Create `/data/local/tmp/kirin/bar.conf` from a PC with adb. Rows that are not in the file keep their default:

```
top.left = launcher recents columns
top.center = clock
top.right = notifications cpu memory wifi battery
bottom.left = launcher recents columns
bottom.center =
bottom.right = keyboard clock
```

- **Built in:** `launcher`, `recents`, `columns`, `clock`, `wifi`, `battery`, `keyboard`
- **Plugins that come with the app:** `cpu`, `memory`, `notifications`
- **Any other name** is a plugin you added. See [Plugins](Plugins).

For example, this moves the clock on the top bar to the right and leaves the center empty:

```sh
adb shell 'printf "top.center =\ntop.right = wifi battery clock\n" > /data/local/tmp/kirin/bar.conf'
```

Stop and start Kirin to see the change. Delete the file to go back to the default.

## Apps that stay fullscreen

Kirin recognizes most games and emulators. For one it misses, add its package name to `/data/local/tmp/kirin/fullscreen.txt`, one per line, then stop and start Kirin:

```sh
adb shell 'echo com.example.game >> /data/local/tmp/kirin/fullscreen.txt'
```
