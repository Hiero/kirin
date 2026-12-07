# Installation

## What you need

- An **AYN Thor** with its Android 13 firmware. Kirin was tested with firmware 1.0.0.377.
- Nothing to unlock or flash. Kirin gets root through a service that AYN ships with the Thor.

It won't work on other devices: the screens, the controller and the root service are the Thor's own.

## Install

1. Download the APK from the [latest release](https://github.com/Hiero/kirin/releases/latest).
2. Open it on the Thor and allow the installation if Android asks.
3. Open **Kirin** and choose **Start Kirin**. The bars appear on both screens.

Kirin does not start by itself. After a reboot, open it and start it again. If it is your home screen, it still shows the wallpaper and the dock, without the bars and columns.

## Make it your home screen (optional)

In Kirin, **Choose the home screen** opens Android's setting. Pick Kirin there, then press Home once on each screen. Keep the stock launcher installed: Android still uses it for the swipe gestures.

With Kirin as the home screen, press **Y** there to start it after a reboot.

## Update

Stop Kirin, install the new APK over the old one, and start it again. Your settings stay.

## Remove

1. Show the line at the bottom edge again, if you hid it: **Kirin → Hide the line at the bottom edge**.
2. Under **Buttons → Recents**, choose something other than **Press Back twice**.
3. Choose another home screen, if Kirin is yours.
4. Stop Kirin and uninstall it.
5. Kirin's settings folder is left over. From a PC: `adb shell rm -r /data/local/tmp/kirin`
