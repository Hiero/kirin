# Plugins

A plugin is a shell script. Kirin runs it every few seconds and shows the first line it prints on the bar.

> ⚠️ **Warning**
>
> **Plugins run as root.** A bad plugin can read your passwords, delete your files or break your Thor. Read every script before you
> install it, and do not install one you do not understand.
>
> **The Kirin project is not responsible for third-party plugins.** We do not check, endorse or support them, and we are not
> responsible for what they do or for any damage or loss they cause. You install them at your own risk.

## Before you install one

- **Read the whole script.** Plugins are short. One that is long, scrambled, or hard to follow is a reason to stop.
- **Be suspicious of** anything that downloads something, sends data somewhere, deletes or changes files, changes settings, or installs apps. A plugin only has to read a value and print it.
- **Read it again when you update it.**
- If you are not sure, don't install it.

## Install one

You need a PC with adb, and Kirin must have been started at least once. With [`uptime.sh`](https://github.com/Hiero/kirin/blob/main/plugins/uptime.sh) as the example:

1. Copy it to the Thor:
   ```sh
   adb push uptime.sh /data/local/tmp/kirin/plugins/
   ```
2. Add its name, without `.sh`, to a row of `bar.conf`. This command replaces the file if you already have one:
   ```sh
   adb shell 'echo "top.right = notifications cpu memory uptime wifi battery" > /data/local/tmp/kirin/bar.conf'
   ```
3. Stop Kirin and start it again.

To remove it, take its name out of `bar.conf`, delete the script and restart Kirin. [Configuration](Configuration) explains the rows.

## Write your own

Start from [`template.sh`](https://github.com/Hiero/kirin/blob/main/plugins/template.sh). A complete plugin can be this short:

```sh
# every: 60
echo "Up $(($(cut -d. -f1 /proc/uptime) / 3600))h"
```

| Rule | |
|---|---|
| Name | Letters, numbers, `-` and `_`, ending in `.sh`. Not the name of a built-in item |
| Output | The first line, up to 40 characters. Print nothing to show nothing |
| How often | `# every: 60` is the number of seconds between runs. 30 without it, 2 at least |
| Time limit | 5 seconds. Plugins run one after another, so a slow one delays the others and the clock |
| When | Only while the Thor is awake and a bar can be seen |
| Shell | Android's `sh` with its toybox tools, not bash |
| Same name as `cpu`, `memory` or `notifications` | Yours replaces the one that comes with the app |

**Test it first** without Kirin. This runs it as the adb user, not as root, so some files may not be readable:

```sh
adb push my-plugin.sh /data/local/tmp/
adb shell sh /data/local/tmp/my-plugin.sh
```

**If it doesn't appear,** look in the log: `adb shell cat /data/local/tmp/kirin/engine.log`. It lists the plugins that were loaded, and says when one took too long or wasn't found.

## Share yours

Keep it short and readable, say at the top what it shows, and only read things. Examples for the [`plugins/`](https://github.com/Hiero/kirin/tree/main/plugins) folder are welcome as a pull request. Being in that folder is not a guarantee either: read it before you use it.
