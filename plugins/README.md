# Plugins

Small scripts that show a line of text on Kirin's bars.

| File | Shows |
|---|---|
| [`template.sh`](template.sh) | A starting point for your own, with the rules |
| [`uptime.sh`](uptime.sh) | Time since the Thor was started |
| [`storage.sh`](storage.sh) | Free space on the internal storage |
| [`battery-temp.sh`](battery-temp.sh) | Battery temperature, only when it is warm |

Three more come with the app: [`cpu`, `memory` and `notifications`](../app/src/main/assets/plugins).

> [!WARNING]
> **Plugins run as root.** A bad one can read your passwords, delete your files or break your Thor. Read every script before you
> install it, and don't install one you don't understand.
>
> The Kirin project does not check, endorse or support third-party plugins and is not responsible for them or for any damage they
> cause. You install them at your own risk.

How to install and write one: [Plugins in the wiki](https://github.com/Hiero/kirin/wiki/Plugins).
