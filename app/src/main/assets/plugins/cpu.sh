# every: 10
# Hottest CPU sensor.
max=0
for z in /sys/class/thermal/thermal_zone*; do
  read -r type < $z/type
  case "$type" in cpuss-*) read -r t < $z/temp && [ "$t" -gt $max ] && max=$t ;; esac
done 2>/dev/null
[ $max -gt 0 ] && echo "CPU $((max / 1000))°"
