#!/bin/bash
# Builds app/src/main/assets/linux/winlinux.tzst, the files of Linux containers' Ubuntu. Usage: linux/build.sh
set -e

# the glibc of the Ubuntu release the app installs, so that its exported symbols match the distribution's
GLIBC_VERSION=2.43-2ubuntu2.7
GLIBC_POOL=http://archive.ubuntu.com/ubuntu/pool/main/g/glibc
SYSTEMCTL_URL=https://raw.githubusercontent.com/gdraheim/docker-systemctl-replacement
SYSTEMCTL_COMMIT=15a2509551306789afbba32a47360365355a9bc4
# the Ubuntu the app installs, to build plugins of its packages in, and the ksystemstats of that release
UBUNTU_BASE_URL=https://cdimage.ubuntu.com/ubuntu-base/releases/26.04.1/release/ubuntu-base-26.04.1-base-arm64.tar.gz
UBUNTU_BASE_SHA256=5a1906794ced63a71a8119c3f211ef5f0bbe0a243001b4bbd41fdf80c5b219fd
KSYSTEMSTATS_REPO=https://invent.kde.org/plasma/ksystemstats.git
KSYSTEMSTATS_COMMIT=b665512c091dcf660446bc091197dd3729c4eb64
PLUGIN_DEPS="g++ make cmake extra-cmake-modules qt6-base-dev libkf6coreaddons-dev libkf6i18n-dev libksysguard-dev libudev-dev libsensors-dev"
# box64 v0.4.5-2, for amd64 programs
BOX64_REPO=https://github.com/ptitSeb/box64.git
BOX64_COMMIT=76a690cf67ccdfd45900751873d972954001b12c
# raised whenever these files change, so that the app sets up existing Linux containers again
VERSION=1
DEPS="gcc-aarch64-linux-gnu g++-aarch64-linux-gnu make cmake gawk bison quilt python3 curl git xz-utils zstd qemu-user-static, as root"

HERE=$(cd "$(dirname "$0")" && pwd)
SELF=$HERE/$(basename "$0")
OUT=$HERE/../app/src/main/assets/linux/winlinux.tzst
WORK=${WORK:-$HERE/build}
if ! command -v aarch64-linux-gnu-gcc >/dev/null || ! command -v quilt >/dev/null || ! command -v zstd >/dev/null \
   || ! command -v cmake >/dev/null \
   || [ ! -e /proc/sys/fs/binfmt_misc/qemu-aarch64 ] || [ "$(id -u)" != 0 ]; then
    echo "Needs an x86_64 Debian/Ubuntu host with: $DEPS"
    exit 1
fi
mkdir -p "$WORK"
cd "$WORK"

# the slow parts are built again only when this script, their own sources or the compiler changed
part_key() {
    { cat "$SELF" "$@"; aarch64-linux-gnu-gcc --version | head -1; } | sha256sum | cut -d' ' -f1
}

DSC=glibc_$GLIBC_VERSION.dsc
[ -f $DSC ] || curl -sSfLO $GLIBC_POOL/$DSC
for f in $(awk '/^Checksums-Sha256:/ {on = 1; next} /^[^ ]/ {on = 0} on {print $3}' $DSC); do
    [ -f $f ] || curl -sSfLO $GLIBC_POOL/$f
done
awk '/^Checksums-Sha256:/ {on = 1; next} /^[^ ]/ {on = 0} on {print $1 "  " $3}' $DSC | sha256sum -c --quiet

GLIBC_KEY=$(part_key "$HERE"/glibc/*)
if [ "$(cat glibc.key 2>/dev/null)" != "$GLIBC_KEY" ] || [ ! -e install ]; then
    rm -f glibc.key
    rm -rf src
    mkdir src
    tar -xJf glibc_${GLIBC_VERSION%%-*}.orig.tar.xz -C src --strip-components=1
    tar -xJf glibc_$GLIBC_VERSION.debian.tar.xz -C src
    (cd src && QUILT_PATCHES=debian/patches quilt push -a -q > /dev/null)
    python3 "$HERE/glibc/apply_winlinux.py" src

    rm -rf build-glibc install
    mkdir build-glibc
    cd build-glibc
    cat > configparms << EOF
bindir = /usr/bin
datadir = /usr/share
complocaledir = /usr/lib/locale
sysconfdir = /etc
libexecdir = /usr/libexec
rootsbindir = /usr/sbin
includedir = /usr/include
sbindir = /usr/sbin
libdir = /usr/lib/aarch64-linux-gnu
slibdir = /usr/lib/aarch64-linux-gnu
rtlddir = /lib
install_root = $WORK/install
EOF
    CC="aarch64-linux-gnu-gcc -U_FILE_OFFSET_BITS -U_TIME_BITS" CXX="aarch64-linux-gnu-g++ -U_FILE_OFFSET_BITS -U_TIME_BITS" \
    CFLAGS="-O2 -g -mbranch-protection=standard" AUTOCONF=false MAKEINFO=: \
    ../src/configure --host=aarch64-linux-gnu --build=x86_64-linux-gnu --prefix=/usr --without-selinux --disable-crypt \
        --enable-bind-now --enable-fortify-source --enable-stackguard-randomization \
        --with-pkgversion="Ubuntu GLIBC $GLIBC_VERSION" --with-default-link=no \
        --with-bugurl="https://bugs.launchpad.net/ubuntu/+source/glibc/+bugs" \
        --enable-multi-arch --enable-memory-tagging --enable-kernel=3.2 --enable-stack-protector=strong \
        --disable-werror > ../configure.log 2>&1
    make -j"$(nproc)" > ../make.log 2>&1 || { tail -20 ../make.log; exit 1; }
    make install > ../install.log 2>&1 || { tail -20 ../install.log; exit 1; }
    cd ..
    echo "$GLIBC_KEY" > glibc.key
fi

STAGE="$WORK/stage"
rm -rf "$STAGE"
mkdir -p "$STAGE/usr/lib/aarch64-linux-gnu" "$STAGE/usr/sbin" "$STAGE/usr/lib/winlinux"
cp install/lib/ld-linux-aarch64.so.1 "$STAGE/usr/lib/aarch64-linux-gnu/"
for f in install/usr/lib/aarch64-linux-gnu/*.so.*; do cp "$f" "$STAGE/usr/lib/aarch64-linux-gnu/"; done
cp install/usr/sbin/ldconfig "$STAGE/usr/sbin/"
aarch64-linux-gnu-strip --strip-debug "$STAGE"/usr/lib/aarch64-linux-gnu/* "$STAGE/usr/sbin/ldconfig"

curl -sSfL -o systemctl3.py $SYSTEMCTL_URL/$SYSTEMCTL_COMMIT/files/docker/systemctl3.py
curl -sSfL -o journalctl3.py $SYSTEMCTL_URL/$SYSTEMCTL_COMMIT/files/docker/journalctl3.py
python3 "$HERE/systemctl/patch_systemctl.py" systemctl3.py "$STAGE/usr/lib/winlinux/systemctl"
# packages update the journal's message catalog, which does not exist here
sed -e 's|^systemctl = os.path.join(path, systemctl_py)$|systemctl = "/usr/bin/systemctl"|' \
    -e "s|type=str, required=True, help='Systemd unit to display')|type=str, help='Systemd unit to display')|" \
    -e "s|^args = parser.parse_args()\$|parser.add_argument('--update-catalog', default=False, action='store_true')\nargs = parser.parse_args()\nif args.update_catalog: sys.exit(0)\nif not args.unit: parser.error('the following arguments are required: -u/--unit')|" \
    journalctl3.py > "$STAGE/usr/lib/winlinux/journalctl"
cp "$HERE"/rootfs/* "$STAGE/usr/lib/winlinux/"

GLADIO_REPO=$(sed -n 's/^GLADIO_REPO=//p' "$HERE/../gladio/build.sh")
GLADIO_COMMIT=$(sed -n 's/^GLADIO_COMMIT=//p' "$HERE/../gladio/build.sh")
if [ ! -d gladio/.git ]; then
    git init -q gladio
    git -C gladio remote add origin "$GLADIO_REPO"
fi
git -C gladio fetch -q --depth 1 origin "$GLADIO_COMMIT"
git -C gladio checkout -q FETCH_HEAD
aarch64-linux-gnu-gcc -O2 -fPIC -shared -Igladio/include -DGL_GLEXT_PROTOTYPES -Wall -Wno-discarded-qualifiers \
    -Wno-unused-function -Wl,-soname,libGL.so.1 gladio/src/*.c -o "$STAGE/usr/lib/winlinux/libGL.so.1"

# ksystemstats' GPU plugin with the Adreno GPU, built natively in that Ubuntu through qemu
ARM=$WORK/arm64-ubuntu
if [ ! -f "$ARM/.ready" ]; then
    rm -rf "$ARM"
    mkdir -p "$ARM"
    [ -f ubuntu-base.tar.gz ] || curl -sSfL -o ubuntu-base.tar.gz $UBUNTU_BASE_URL
    echo "$UBUNTU_BASE_SHA256  ubuntu-base.tar.gz" | sha256sum -c --quiet
    tar -xzf ubuntu-base.tar.gz -C "$ARM"
    cp /etc/resolv.conf "$ARM/etc/resolv.conf"
    # package scripts (systemd's) need these
    mkdir -p "$ARM/dev/pts"
    mount -t proc proc "$ARM/proc"
    mount -t sysfs sysfs "$ARM/sys"
    mount -t devpts devpts "$ARM/dev/pts"
    status=0
    chroot "$ARM" sh -c "apt-get update -q && DEBIAN_FRONTEND=noninteractive apt-get install -y -q --no-install-recommends $PLUGIN_DEPS" > /dev/null || status=$?
    umount "$ARM/dev/pts" "$ARM/sys" "$ARM/proc"
    [ $status = 0 ]
    touch "$ARM/.ready"
fi
KSYSTEMSTATS_KEY=$(part_key "$HERE"/ksystemstats/*)
if [ "$(cat ksystemstats.key 2>/dev/null)" != "$KSYSTEMSTATS_KEY" ] || [ ! -e "$ARM/src/plugin/build/ksystemstats_plugin_gpu.so" ]; then
    rm -f ksystemstats.key
    rm -rf "$ARM/src"
    mkdir -p "$ARM/src/plugin"
    git init -q "$ARM/src/ksystemstats"
    git -C "$ARM/src/ksystemstats" fetch -q --depth 1 $KSYSTEMSTATS_REPO $KSYSTEMSTATS_COMMIT
    git -C "$ARM/src/ksystemstats" checkout -q FETCH_HEAD
    python3 "$HERE/ksystemstats/patch_backend.py" "$ARM/src/ksystemstats/plugins/gpu/LinuxBackend.cpp"
    cp "$HERE"/ksystemstats/{CMakeLists.txt,LinuxAdrenoGpu.h,LinuxAdrenoGpu.cpp} "$ARM/src/plugin/"
    chroot "$ARM" sh -c "cd /src/plugin && cmake -B build -DCMAKE_BUILD_TYPE=Release -DCMAKE_INSTALL_PREFIX=/usr \
        -DKSYSTEMSTATS_SOURCE=/src/ksystemstats > /dev/null && cmake --build build -j$(nproc) > /dev/null"
    echo "$KSYSTEMSTATS_KEY" > ksystemstats.key
fi
cp "$ARM/src/plugin/build/ksystemstats_plugin_gpu.so" "$STAGE/usr/lib/winlinux/"

# box64 that also wraps the libc functions of the release's glibc, which its x86_64 libraries use
BOX64_KEY=$(part_key "$HERE"/box64/*)
if [ "$(cat box64.key 2>/dev/null)" != "$BOX64_KEY" ] || [ ! -e box64/build/box64 ]; then
    rm -f box64.key
    if [ ! -d box64/.git ]; then
        git init -q box64
        git -C box64 remote add origin $BOX64_REPO
    fi
    git -C box64 fetch -q --depth 1 origin $BOX64_COMMIT
    git -C box64 checkout -q -f FETCH_HEAD
    python3 "$HERE/box64/patch_box64.py" box64
    rm -rf box64/build
    mkdir box64/build
    (cd box64/build && cmake .. -DCMAKE_C_COMPILER=aarch64-linux-gnu-gcc -DCMAKE_ASM_COMPILER=aarch64-linux-gnu-gcc \
        -DARM_DYNAREC=ON -DARM64=1 -DCMAKE_BUILD_TYPE=RelWithDebInfo -DCMAKE_C_FLAGS="-ffile-prefix-map=$WORK/box64=box64" \
        > /dev/null && SOURCE_DATE_EPOCH=$(git log -1 --format=%ct) make -j$(nproc) > /dev/null)
    echo "$BOX64_KEY" > box64.key
fi
aarch64-linux-gnu-strip -o "$STAGE/usr/lib/winlinux/box64" box64/build/box64

echo $VERSION > "$STAGE/usr/lib/winlinux/VERSION"
chmod 755 "$STAGE"/usr/lib/winlinux/{systemctl,journalctl,localectl,setup.sh,amd64.sh,start.sh,winlinux-init,winlinux-desktop,winlinux-run,wine,wine-menus,udisksd,box64}

mkdir -p "$(dirname "$OUT")"
# files only, apart from the one new directory: the rootfs' own directories keep their modes when it is unpacked
(cd "$STAGE" && { echo usr/lib/winlinux; find usr -type f | sort; } | \
    tar --owner=0 --group=0 --numeric-owner --mtime=@0 --no-recursion -T - -cf -) | zstd -19 -q -f -o "$OUT"
ls -la "$OUT"
