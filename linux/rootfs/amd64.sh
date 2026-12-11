#!/bin/bash
# Turns amd64 packages (run with box64) on or off for this Ubuntu, as setup.sh reports progress. Usage: amd64.sh on|off
set -eo pipefail
umask 022
export DEBIAN_FRONTEND=noninteractive LANG=C.UTF-8
exec 3>&1 > /var/log/winlinux-amd64.log 2>&1
SOURCES=/etc/apt/sources.list.d/ubuntu-amd64.sources

step() {
    echo "@ $1 $2" >&3
}

if [ "$1" = on ]; then
    step 5 "Adding amd64 packages"
    # amd64 packages are not on the ports mirror
    cat > $SOURCES << EOF
Types: deb
URIs: http://archive.ubuntu.com/ubuntu/
Suites: resolute resolute-updates resolute-backports
Components: main universe restricted multiverse
Architectures: amd64
Signed-By: /usr/share/keyrings/ubuntu-archive-keyring.gpg

Types: deb
URIs: http://security.ubuntu.com/ubuntu/
Suites: resolute-security
Components: main universe restricted multiverse
Architectures: amd64
Signed-By: /usr/share/keyrings/ubuntu-archive-keyring.gpg
EOF
    dpkg --add-architecture amd64
else
    step 5 "Removing amd64 packages"
    # dpkg drops an architecture only once none of its packages are installed
    PACKAGES=$(dpkg-query -W -f '${binary:Package} ${Architecture}\n' | awk '$2 == "amd64" { print $1 }')
    # some of them (libc6, libgcc-s1) are essential in their own architecture
    [ -z "$PACKAGES" ] || apt-get purge -y --allow-remove-essential $PACKAGES
    dpkg --remove-architecture amd64
    rm -f $SOURCES
fi
step 50 "Updating the package lists"
apt-get update
step 100 "Done"
