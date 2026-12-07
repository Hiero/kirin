# every: 20
# Apps with a notification, leaving out the system's own. Nothing is shown when there are none.
n=$(cmd notification list | cut -d'|' -f2 | grep -vxE 'android|com\.android\..*|com\.odin.*|hiero\.kirin' | sort -u | grep -c .)
[ "$n" -gt 0 ] && echo "● $n"
