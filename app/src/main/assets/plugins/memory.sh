# every: 20
# Memory in use.
while read -r name value unit; do
  case "$name" in MemTotal:) total=$value ;; MemAvailable:) free=$value; break ;; esac
done < /proc/meminfo
echo "RAM $(((total - free) * 100 / total))%"
