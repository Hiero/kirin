#!/usr/bin/env bash
# Drive the Kirin engine from the PC (as the adb shell user). With several devices connected, set THOR to the Thor's serial.
# BUILD=release installs the release build. Usage:
#   dev.sh install | run | cmd <state|stop|ACTION> | restore | kill | log | shot <prefix>
S="adb ${THOR:+-s $THOR}"; D=/data/local/tmp/kirin; M=hiero.kirin.engine.Main
here=$(cd "$(dirname "$0")/.." && pwd)
apk() { $S shell pm path hiero.kirin | tr -d '\r' | sed 's/package://'; }
case "$1" in
  install) $S install -r "$here/app/build/outputs/apk/${BUILD:-debug}/app-${BUILD:-debug}.apk" ;;
  run) $S shell mkdir -p $D; $S push -q "$here/app/src/main/assets/kirind.sh" $D/kirind.sh
       $S shell "setsid sh $D/kirind.sh $(apk) </dev/null >/dev/null 2>&1 &" ;;
  cmd) shift; $S shell "CLASSPATH=$(apk) app_process / $M cmd $*" ;;
  restore) $S shell "CLASSPATH=$(apk) app_process / $M restore" ;;
  kill) $S shell "pkill -9 -f '[e]ngine.Main run'" ;;
  log) $S shell cat $D/engine.log ;;
  shot) $S exec-out screencap -p -d 4630946441858561667 > "$2-top.png"; $S exec-out screencap -p -d 4630946482288158084 > "$2-bottom.png" ;;
esac
