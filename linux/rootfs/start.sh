#!/bin/sh
# Starts a Linux container's services and desktop. Usage: start.sh <app X socket> <user> <app sound socket> [wine]
umask 022
mkdir -p /tmp/.X11-unix /dev/shm
chmod 1777 /dev/shm
ln -sfn "$1" /tmp/.X11-unix/X0
# the service manager, its tools, box64 and Gladio's libGL as this version of the app brings them
for f in systemctl journalctl localectl box64; do ln -sfn /usr/lib/winlinux/$f /usr/bin/$f; done
[ -e /usr/lib/winlinux/diverted/libGL.so.1.7.0 ] && ln -sfn /usr/lib/winlinux/libGL.so.1 /usr/lib/aarch64-linux-gnu/libGL.so.1.7.0
# as in a container, SDL finds the app's game controllers in /dev/input itself instead of through udev
mkdir -p /run/host
echo winlinux > /run/host/container-manager
# Windows programs open with the app's Wine, when the container runs them
ln -sfn /usr/lib/winlinux/wine.desktop /usr/share/applications/winlinux-wine.desktop
mkdir -p /usr/local/bin
ln -sfn /usr/lib/winlinux/wine /usr/local/bin/wine
if [ "$4" = wine ]; then
    ln -sfn /usr/lib/winlinux/wine-file-manager.desktop /usr/share/applications/winlinux-wine-file-manager.desktop
    # the menu entries Wine makes for installed programs, from the home of the app's Wine user next to its X socket
    su - "$2" -c "setsid /usr/lib/winlinux/wine-menus '${1%/tmp/.X11-unix/*}/home/xuser' > /dev/null 2>&1 < /dev/null &"
else
    rm -f /usr/share/applications/winlinux-wine-file-manager.desktop
    su - "$2" -c "/usr/lib/winlinux/wine-menus --clear"
fi
setsid /usr/lib/winlinux/winlinux-init > /var/log/winlinux-init.log 2>&1 < /dev/null &
exec /usr/lib/winlinux/winlinux-desktop "$2" "$3"
