#!/bin/bash
# Sets up a Linux container's Ubuntu, also after an interruption. Usage: setup.sh <user> <time zone> <locale (ll_CC)>
set -eo pipefail
umask 022
USER_NAME=$1
TIME_ZONE=$2
LOCALE_NAME=$3
W=/usr/lib/winlinux
L=/usr/lib/aarch64-linux-gnu
export DEBIAN_FRONTEND=noninteractive LANG=C.UTF-8
exec 3>&1 > /var/log/winlinux-setup.log 2>&1

# progress for the app
step() {
    echo "@ $1 $2" >&3
}

# apt progress (dlstatus/pmstatus lines on fd 4) scaled into FROM..TO
apt_install() {
    local from=$1 to=$2 text=$3
    shift 3
    apt-get install -y --no-install-recommends -o APT::Status-Fd=4 "$@" 4>&1 >&2 | \
        while IFS=: read -r kind pkg pct desc; do
            pct=${pct%%.*}
            case $kind in
                dlstatus) step $((from + (to - from) * ${pct:-0} / 200)) "$text" ;;
                pmstatus) step $((from + (to - from) / 2 + (to - from) * ${pct:-0} / 200)) "$text" ;;
            esac
        done
}

step 1 "Configuring the system"
# Ubuntu's own versions of the files replaced here are kept out of the library path
mkdir -p $W/diverted
for f in $L/ld-linux-aarch64.so.1 $L/libBrokenLocale.so.1 $L/libanl.so.1 $L/libc.so.6 $L/libc_malloc_debug.so.0 \
         $L/libdl.so.2 $L/libm.so.6 $L/libmvec.so.1 $L/libnsl.so.1 $L/libnss_compat.so.2 $L/libnss_dns.so.2 \
         $L/libnss_files.so.2 $L/libnss_hesiod.so.2 $L/libpthread.so.0 $L/libresolv.so.2 $L/librt.so.1 \
         $L/libthread_db.so.1 $L/libutil.so.1 /usr/sbin/ldconfig; do
    dpkg-divert --package winlinux --no-rename --divert $W/diverted/${f##*/} --add $f
done
# GL goes to the app's GPU through Gladio
for f in libGL.so.1.7.0 libGLX.so.0.0.0 libOpenGL.so.0.0.0; do
    dpkg-divert --package winlinux --rename --divert $W/diverted/$f --add $L/$f
done
ln -sfn $W/libGL.so.1 $L/libGL.so.1.7.0
ln -sfn libGL.so.1.7.0 $L/libGLX.so.0.0.0
ln -sfn libGL.so.1.7.0 $L/libOpenGL.so.0.0.0
# the system monitor also sees the Adreno GPU, which has no DRM device
P=$L/qt6/plugins/ksystemstats/ksystemstats_plugin_gpu.so
dpkg-divert --package winlinux --rename --divert $W/diverted/ksystemstats_plugin_gpu.so --add $P
install -D -m 644 $W/ksystemstats_plugin_gpu.so $P
cat > /etc/apt/sources.list.d/ubuntu.sources << EOF
Types: deb
URIs: http://ports.ubuntu.com/ubuntu-ports/
Suites: resolute resolute-updates resolute-backports resolute-security
Components: main universe restricted multiverse
Architectures: arm64
Signed-By: /usr/share/keyrings/ubuntu-archive-keyring.gpg
EOF
rm -f /etc/apt/sources.list
# the minimal image leaves out all translations: keep those of the phone's language
if [ -n "$LOCALE_NAME" ]; then
    cat > /etc/dpkg/dpkg.cfg.d/winlinux-locale << EOF
path-include=/usr/share/locale/$LOCALE_NAME/*
path-include=/usr/share/locale/${LOCALE_NAME%%_*}/*
EOF
fi
# an interrupted setup runs again, so dpkg need not sync each file; manual pages are indexed at the end
echo force-unsafe-io > /etc/dpkg/dpkg.cfg.d/winlinux-setup
echo "man-db man-db/auto-update boolean false" | debconf-set-selections
# downloads need no separate _apt user here, and installed packages need not stay cached on the phone
cat > /etc/apt/apt.conf.d/99winlinux << EOF
APT::Sandbox::User "root";
APT::Keep-Downloaded-Packages "false";
EOF

step 3 "Updating the package lists"
apt-get update

apt_install 5 15 "Installing the base system" python3 python3-gi sudo tzdata ca-certificates

step 15 "Installing the service manager"
for f in systemctl journalctl localectl; do
    dpkg-divert --package winlinux --rename --divert /usr/bin/$f.real --add /usr/bin/$f
    ln -sfn $W/$f /usr/bin/$f
done
# apps see no block devices, so UDisks2 reports the storage the root is on
dpkg-divert --package winlinux --rename --divert /usr/libexec/udisks2/udisksd.real --add /usr/libexec/udisks2/udisksd
install -D -m 755 $W/udisksd /usr/libexec/udisks2/udisksd
# amd64 programs: the x86_64 libraries of this release call libc functions the packaged box64 does not wrap
dpkg-divert --package winlinux --rename --divert $W/diverted/box64 --add /usr/bin/box64
ln -sfn $W/box64 /usr/bin/box64
install -D -m 644 $W/99-winlinux.preset /etc/systemd/system-preset/99-winlinux.preset
install -D -m 644 $W/dbus-winlinux.conf /etc/systemd/system/dbus.service.d/winlinux.conf

case $LOCALE_NAME in
    zh_TW|zh_HK|zh_MO) LANGUAGE_PACK=language-pack-zh-hant ;;
    zh_*) LANGUAGE_PACK=language-pack-zh-hans ;;
    en_*|"") LANGUAGE_PACK= ;;
    *) LANGUAGE_PACK=language-pack-${LOCALE_NAME%%_*} ;;
esac
if [ -n "$LANGUAGE_PACK" ] && ! apt-cache show $LANGUAGE_PACK > /dev/null 2>&1; then
    LANGUAGE_PACK=
fi

apt_install 16 90 "Installing the Plasma desktop" \
    dbus dbus-user-session dbus-x11 x11-utils less nano curl box64 locales $LANGUAGE_PACK \
    plasma-desktop plasma-workspace plasma-session-x11 plasma-pa plasma-discover plasma-systemmonitor kwin-x11 konsole dolphin systemsettings libasound2-plugins \
    breeze breeze-icon-theme breeze-gtk-theme kde-config-gtk-style fonts-noto-core fonts-noto-cjk

step 91 "Installing Firefox"
# Ubuntu's firefox package only installs the snap, which cannot run here: Mozilla's own packages instead
cat > /etc/apt/sources.list.d/mozilla.sources << EOF
Types: deb
URIs: https://packages.mozilla.org/apt
Suites: mozilla
Components: main
Signed-By: $W/packages.mozilla.org.asc
EOF
cat > /etc/apt/preferences.d/mozilla << EOF
Package: *
Pin: origin packages.mozilla.org
Pin-Priority: 1000
EOF
# also fetches the AppStream catalog Discover lists software from, now that appstream is installed
apt-get update
FIREFOX_L10N=
for p in firefox-l10n-$(echo "$LOCALE_NAME" | tr 'A-Z_' 'a-z-') firefox-l10n-${LOCALE_NAME%%_*}; do
    if [ -n "$LOCALE_NAME" ] && apt-cache show $p > /dev/null 2>&1; then
        FIREFOX_L10N=$p
        break
    fi
done
apt_install 92 97 "Installing Firefox" firefox $FIREFOX_L10N
# its content sandbox sees the real paths of this root and the owner attributes the files carry here; Firefox takes
# these as user values only, so they come from an autoconfig file applied at every start
ROOT=$(sed -n 's#^.* \(/.*\)/usr/lib/aarch64-linux-gnu/libc.so.6$#\1#p' /proc/self/maps | head -1)
cat > /usr/lib/firefox/defaults/pref/winlinux-autoconfig.js << EOF
pref("general.config.filename", "winlinux.cfg");
pref("general.config.obscure_value", 0);
EOF
cat > /usr/lib/firefox/winlinux.cfg << EOF
// set up by the Linux container
pref("security.sandbox.content.read_path_whitelist", "$ROOT/");
pref("security.sandbox.content.syscall_whitelist", "8,9,10");
EOF

step 98 "Setting up the desktop"
if [ -n "$TIME_ZONE" ] && [ -f /usr/share/zoneinfo/$TIME_ZONE ]; then
    ln -sfn /usr/share/zoneinfo/$TIME_ZONE /etc/localtime
    echo "$TIME_ZONE" > /etc/timezone
fi
# the phone's language, and English
SYSTEM_LOCALE=en_US.UTF-8
if [ -n "$LOCALE_NAME" ] && grep -q "^$LOCALE_NAME.UTF-8 UTF-8" /usr/share/i18n/SUPPORTED; then
    SYSTEM_LOCALE=$LOCALE_NAME.UTF-8
fi
locale-gen en_US.UTF-8 $SYSTEM_LOCALE
update-locale LANG=$SYSTEM_LOCALE
# ALSA programs play through the app's PulseAudio server, as pipewire-alsa routes them on stock Ubuntu
cp /etc/alsa/conf.d/99-pulseaudio-default.conf.example /etc/alsa/conf.d/99-pulseaudio-default.conf
id "$USER_NAME" > /dev/null 2>&1 || useradd -m -s /bin/bash -G sudo "$USER_NAME"
# the phone has its own lock screen: no password, and Plasma's locker stays off (an empty password unlocks it)
passwd -d "$USER_NAME"
su "$USER_NAME" -c "kwriteconfig6 --file kscreenlockerrc --group Daemon --key Autolock false"
su "$USER_NAME" -c "kwriteconfig6 --file kscreenlockerrc --group Daemon --key LockOnResume false"
# there are no passwords to type here
echo "$USER_NAME ALL=(ALL) NOPASSWD:ALL" > /etc/sudoers.d/winlinux
chmod 0440 /etc/sudoers.d/winlinux
# no logind or user systemd: Plasma starts its parts itself; windows are drawn by the app, so no compositing
su "$USER_NAME" -c "kwriteconfig6 --file startkderc --group General --key systemdBoot false"
su "$USER_NAME" -c "kwriteconfig6 --file kwinrc --group Compositing --key Enabled false"

rm -f /etc/dpkg/dpkg.cfg.d/winlinux-setup
echo "man-db man-db/auto-update boolean true" | debconf-set-selections
# what man-db's own configuration does when automatic updates are on
touch /var/lib/man-db/auto-update
mandb -q
sync
mkdir -p /var/lib/winlinux
cp $W/VERSION /var/lib/winlinux/setup-done
step 100 "Done"
