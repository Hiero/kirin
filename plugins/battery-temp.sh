# every: 30
# Battery temperature, shown only when it is warm (40 degrees or more).
read -r tenths < /sys/class/power_supply/battery/temp
[ "$tenths" -ge 400 ] && echo "Battery $((tenths / 10))°"
