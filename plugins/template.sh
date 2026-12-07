# every: 30
# What this plugin shows, in one line.
#
# - The first line of output appears on the bar, up to 40 characters. Print nothing to show nothing.
# - "# every:" is the number of seconds between runs: 30 without it, 2 at least.
# - It has 5 seconds to finish. Plugins run one after another, so keep it quick.
# - It runs as root with Android's own shell and tools (toybox). Only read things, and change nothing.

value=$(cat /proc/loadavg | cut -d' ' -f1)
[ -n "$value" ] && echo "Load $value"
