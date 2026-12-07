# Safety and Privacy

## Why root

Android doesn't let an app place other apps' windows. Kirin does it from a separate process, the engine, started as root through a service that AYN ships with the Thor. It doesn't unlock or modify the system partition.

Any app on the Thor can use that service, with or without Kirin. Only install apps you trust.

## What it changes

| Change | When it is undone |
|---|---|
| Android's app-switch animation is turned off | When Kirin stops, also after a crash or a reboot |
| AYN's Focus Mode follows the focus while columns are in front | The same |
| The line at the bottom edge is hidden, if you choose that | When you turn the option off, and after a reboot until you start Kirin |
| An accessibility service for the Back button is on, if you choose **Press Back twice** | When you choose another option |

If the engine crashes, a script makes every app fullscreen again. If Android's system interface restarts, Kirin takes the windows back by itself, or shows a message if it can't.

**Emergency stop:** hold **L3 + R3 for 2 seconds**. A reboot also stops it, because Kirin doesn't start by itself. If you made Kirin your home screen, that stays: you see its wallpaper and dock, and an offer to start it. Choose another home screen in Android's settings if you don't want that.

## What it can see

- **No internet.** The app doesn't ask for internet access, and Kirin doesn't send anything anywhere. Plugins you add can.
- **App previews** in Recents are only kept in memory while it is open.
- **The controller:** the engine reads its buttons while Kirin runs. They are not stored.
- **The accessibility service** only looks at the Back button and can't read the screen.

## Third-party plugins

Plugins run as root and can do anything on your Thor. The Kirin project does not check, endorse or support third-party plugins and is not responsible for them or for any damage or loss they cause. See [Plugins](Plugins).

## No warranty

Kirin comes without any warranty, as the [license](https://github.com/Hiero/kirin/blob/main/LICENSE) says. Use it at your own risk and keep backups of your saves.
