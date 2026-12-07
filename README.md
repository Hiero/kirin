<p align="center"><img src="site/media/icon.svg" width="128" alt=""></p>

# Kirin

A tiling shell for the **AYN Thor**, inspired by the [niri](https://github.com/YaLTeR/niri) desktop. Your apps sit side by side in a strip of columns on each screen, and you move between them with the controller.

![Two apps side by side on the top screen, with Kirin's bar above them](site/media/columns-top.webp)

**Full documentation is in the [wiki](../../wiki).** There is also a [website](https://hiero.github.io/kirin/) with more pictures.

## What it does

- **Tiles apps on both screens** in columns you can move, resize and send to the other screen. Games and emulators stay fullscreen.
- **Works from the controller:** a window mode, an app launcher and its own Recents
- **Adds a bar to each screen** with your open apps, the clock, the battery and [plugins](../../wiki/Plugins)
- **Turns the bottom screen into a keyboard and touchpad** for the top one
- **Can be your home screen:** just the wallpaper, the bars and an optional dock
- **Takes your colors** for the border, the bars and the highlights, or follows your wallpaper

## Before you install it

- **It is only for the AYN Thor**, with its Android 13 firmware. It was tested on one Thor, with firmware 1.0.0.377. It won't work on other devices.
- **It runs as root**, through a service AYN ships with the Thor, and it replaces the part of Android that places windows. If it stops, your apps go back to fullscreen. See [Safety and Privacy](../../wiki/Safety-and-Privacy).
- **It is an early version.** Expect rough edges, and save your game before you experiment.
- **Emergency stop, at any time:** hold L3 + R3 for 2 seconds.

## Quick start

1. Download the APK from the [latest release](../../releases/latest) and install it on the Thor.
2. Open Kirin and choose **Start Kirin**.
3. Press **Select twice** for window mode, then **Start** for the app launcher.

Kirin doesn't start by itself after a reboot. See [Installation](../../wiki/Installation) and [Usage](../../wiki/Usage).

## Plugins

A plugin is a small shell script that shows a line of text on the bar. There are examples and a template in [`plugins/`](plugins), and [a guide in the wiki](../../wiki/Plugins).

> [!WARNING]
> **Plugins run as root.** A bad plugin can read your passwords, delete your files or break your Thor. Read every script before you
> install it, and do not install one you do not understand.
>
> **The Kirin project is not responsible for third-party plugins.** We do not check, endorse or support them, and we are not
> responsible for what they do or for any damage or loss they cause. You install them at your own risk.

## Made with AI

Kirin was developed with the help of AI coding assistants and tested on a real Thor. The icon was also made with AI: generated with a local image model (Qwen Image), then traced.

## License

Kirin is free software under the [GNU General Public License v3.0](LICENSE) or any later version, and comes without any warranty. You may use, change and share it, and anyone who shares a changed version must share its source under the same license.

Kirin is not affiliated with AYN or with the niri project.
