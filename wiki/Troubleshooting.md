# Troubleshooting

**Anything looks wrong.** Hold **L3 + R3 for 2 seconds** to stop Kirin, then start it again. If that doesn't help, restart the Thor.

**Kirin doesn't start.** It needs the AYN Thor's root service. "Root service not found" means that this device or firmware doesn't have it.

**"Kirin lost control of the windows".** Android's system interface restarted too many times. **Restart Kirin** in the message brings the columns back.

**"System UI keeps stopping".** Close that message first. Kirin recovers after it.

**A game opens as a column.** Add it to the [apps that stay fullscreen](Configuration#apps-that-stay-fullscreen).

**An app won't become a column.** Some apps refuse to be resized, such as the Calendar. They stay fullscreen.

**Pressing Back twice stopped working.** Force-stopping Kirin makes Android turn the accessibility service off. Choose another option under **Buttons → Recents**, then choose it again.

**The app in front reacts to Select.** The presses that turn on window mode also reach the app. Try **Hold Select** if it bothers you.

**A column disappeared when a game started.** Android closed the app to free memory.

## Reporting a problem

[Open an issue](https://github.com/Hiero/kirin/issues) with your Thor's firmware version, what you did and what happened. The log helps, and it contains the package names of your open apps: `adb shell cat /data/local/tmp/kirin/engine.log`
