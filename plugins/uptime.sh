# every: 60
# Time since the Thor was last started.
minutes=$(($(cut -d. -f1 /proc/uptime) / 60))
if [ $minutes -ge 1440 ]; then echo "Up $((minutes / 1440))d $((minutes / 60 % 24))h"
else echo "Up $((minutes / 60))h $((minutes % 60))m"; fi
