#!/system/bin/sh
# Runs the Kirin engine and cleans up after it. Usage: kirind.sh <apk path> | kirind.sh settings
# If the engine dies without putting the windows back, "restore" makes every app fullscreen again.
D=/data/local/tmp/kirin

# Settings Kirin changes while it runs. The user's values are kept in $D/<name> until they have been put back
# ("settings" does only that, after a reboot).
# transition_animation_scale: Android's app-switch animation covers the columns with a plain background, so it is off.
# screen_focus_lock: AYN's "Focus Mode" (0 follows focus, 1 top, 2 bottom). The engine lifts it over the columns.
KEYS="global/transition_animation_scale system/screen_focus_lock"
save_settings() {
  for k in $KEYS; do [ -f $D/${k#*/} ] || settings get ${k%/*} ${k#*/} > $D/${k#*/}; done
}
restore_settings() {
  for k in $KEYS; do
    f=$D/${k#*/}
    [ -f $f ] || continue
    v=$(cat $f)
    if [ "$v" = null ] || [ -z "$v" ]; then settings delete ${k%/*} ${k#*/}; else settings put ${k%/*} ${k#*/} "$v"; fi >/dev/null && rm -f $f
  done
}
[ "$1" = settings ] && { restore_settings; exit; }

export CLASSPATH="$1"
MAIN=hiero.kirin.engine.Main
case "$(app_process / $MAIN cmd state)" in strip=*) exit ;; esac # already running

# Scripts in here run as root: only root and the adb shell may write them.
mkdir -p $D/plugins
chmod 755 $D $D/plugins
# Started from the app this runs as root, and the user adds plugins and bar.conf over adb.
[ "$(id -u)" = 0 ] && chown shell:shell $D $D/plugins
save_settings
settings put global transition_animation_scale 0
rm -f $D/engine.log $D/bar.out # may belong to the other user (root or shell)
: > $D/engine.log; chmod 644 $D/engine.log # readable over adb
app_process / $MAIN run >> $D/engine.log 2>&1
rc=$?
echo "engine exit $rc" >> $D/engine.log
[ $rc = 0 ] || app_process / $MAIN restore >> $D/engine.log 2>&1
restore_settings
