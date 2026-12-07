# every: 300
# Free space on the internal storage.
free=$(df -k /data | tail -n 1 | awk '{ print int($4 / 1048576) }')
[ -n "$free" ] && echo "$free GB free"
