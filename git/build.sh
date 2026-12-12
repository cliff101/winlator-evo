#!/bin/bash
# Builds app/src/main/assets/git-2.56.1.2.tzst from the MinGit release of Git for Windows. Usage: git/build.sh
set -e

VERSION=2.56.1.2
URL=https://github.com/git-for-windows/git/releases/download/v2.56.1.windows.2/MinGit-$VERSION-64-bit.zip
SHA256=e9a9cad9be796c049d2bf709aadb728d85615011675b8e0c67548bda66f30d28
DEPS="curl unzip zstd"

HERE=$(cd "$(dirname "$0")" && pwd)
ASSET=$HERE/../app/src/main/assets/git-$VERSION.tzst
WORK=${WORK:-$HERE/build}
if ! command -v curl >/dev/null || ! command -v unzip >/dev/null || ! command -v zstd >/dev/null; then
    echo "Needs a Debian/Ubuntu host with: $DEPS"
    exit 1
fi
mkdir -p "$WORK"

ZIP="$WORK/MinGit-$VERSION-64-bit.zip"
[ -f "$ZIP" ] || curl -sSfL -o "$ZIP" "$URL"
echo "$SHA256  $ZIP" | sha256sum -c --quiet

STAGE="$WORK/stage"
rm -rf "$STAGE"
mkdir -p "$STAGE/opt/git"
unzip -q "$ZIP" -d "$STAGE/opt/git"
# MinGit includes the system config of a Git installed in Program Files, which is where this one goes
sed -i '/^\[include\]/,$d' "$STAGE/opt/git/etc/gitconfig"
chmod -R u=rwX,go=rX "$STAGE"
(cd "$STAGE" && tar --owner=0 --group=0 --sort=name --mtime=@0 -I "zstd -19 -T0" -cf "$ASSET" .)
echo "$ASSET"
