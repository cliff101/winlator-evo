#!/bin/bash
# Builds app/src/main/assets/powershell-7.7.1.tzst from the PowerShell release. Usage: powershell/build.sh
set -e

VERSION=7.7.1
URL=https://github.com/PowerShell/PowerShell/releases/download/v$VERSION/PowerShell-$VERSION-win-x64.zip
SHA256=8f4c3878c8da9a5a599c23294fd585ab3c4269a4ec140cf18b7904cdca132a48
DEPS="curl unzip zstd"

HERE=$(cd "$(dirname "$0")" && pwd)
ASSET=$HERE/../app/src/main/assets/powershell-$VERSION.tzst
WORK=${WORK:-$HERE/build}
if ! command -v curl >/dev/null || ! command -v unzip >/dev/null || ! command -v zstd >/dev/null; then
    echo "Needs a Debian/Ubuntu host with: $DEPS"
    exit 1
fi
mkdir -p "$WORK"

ZIP="$WORK/PowerShell-$VERSION-win-x64.zip"
[ -f "$ZIP" ] || curl -sSfL -o "$ZIP" "$URL"
echo "$SHA256  $ZIP" | sha256sum -c --quiet

STAGE="$WORK/stage"
rm -rf "$STAGE"
mkdir -p "$STAGE/opt/powershell"
unzip -q "$ZIP" -d "$STAGE/opt/powershell"
chmod -R u=rwX,go=rX "$STAGE"
(cd "$STAGE" && tar --owner=0 --group=0 --sort=name --mtime=@0 -I "zstd -19 -T0" -cf "$ASSET" .)
echo "$ASSET"
