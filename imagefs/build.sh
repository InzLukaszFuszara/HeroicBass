#!/usr/bin/env bash
# Buduje imagefs – minimalny rootfs z glibc, Mesa (RADV dla AMD), PulseAudio,
# narzędziami winetricks i Wine – gotowy do uruchomienia z katalogu aplikacji
# na Androidzie (Bass OS 14, x86_64).
#
# Użycie (root, Linux x86_64 z debootstrap i patchelf):
#   sudo imagefs/build.sh <katalog-wyjściowy> [wersja]
# Zmienne:
#   SUITE        – wydanie Debiana (domyślnie trixie)
#   MIRROR       – mirror Debiana
#   WINE_VERSION – wersja Wine Kron4ek WoW64 (domyślnie 11.0 – stabilna; 11.20 ma regresję z segfaultem)
#   WINE_URL     – inne archiwum Wine (tar.xz) do /opt/wine
#   WINE_TARBALL – lokalne archiwum Wine zamiast pobierania
#   APP_ID       – identyfikator aplikacji (domyślnie pl.heroicbass.launcher)
set -euo pipefail

OUT=${1:?Podaj katalog wyjściowy}
VERSION=${2:-dev}
SUITE=${SUITE:-trixie}
MIRROR=${MIRROR:-http://deb.debian.org/debian}
APP_ID=${APP_ID:-pl.heroicbass.launcher}
PREFIX=/data/data/$APP_ID/files/imagefs
INTERP=$PREFIX/lib64/ld-linux-x86-64.so.2
HERE=$(cd "$(dirname "$0")" && pwd)

ROOT=$(mktemp -d /tmp/imagefs.XXXXXX)/rootfs
# KEEP_ROOTFS=1 zostawia rozpakowany rootfs do sprawdzenia (ścieżka na końcu logu)
[ -n "${KEEP_ROOTFS:-}" ] || trap 'rm -rf "$(dirname "$ROOT")"' EXIT
mkdir -p "$OUT"

echo "==> debootstrap $SUITE"
debootstrap --variant=minbase --arch=amd64 "$SUITE" "$ROOT" "$MIRROR"

PACKAGES=(
  # grafika: Vulkan (RADV dla AMD, ANV dla Intela, lavapipe programowo), OpenGL, X11
  libvulkan1 mesa-vulkan-drivers libgl1-mesa-dri libgl1 libegl1 libgbm1
  libx11-6 libx11-xcb1 libxext6 libxrandr2 libxi6 libxcursor1 libxinerama1
  libxcomposite1 libxrender1 libxfixes3 libxxf86vm1 libxkbcommon0
  # dźwięk: serwer PulseAudio z pipe-sink (most do AudioTrack w aplikacji)
  pulseaudio-utils pulseaudio libpulse0 libasound2t64
  # biblioteki, których używa Wine
  libfreetype6 libfontconfig1 fonts-liberation libgnutls30t64 libsdl2-2.0-0 libusb-1.0-0
  libdbus-1-3 libcups2t64 libpcap0.8t64 libv4l-0t64 libgstreamer-plugins-base1.0-0
  # winetricks i narzędzia aplikacji
  bash cabextract unzip 7zip curl wget ca-certificates xz-utils zstd patchelf procps
  # diagnostyka Vulkana na urządzeniu (vulkaninfo --summary)
  vulkan-tools
)
echo "==> pakiety (${#PACKAGES[@]})"
chroot "$ROOT" /bin/sh -c "apt-get update -qq && DEBIAN_FRONTEND=noninteractive apt-get install -y -qq --no-install-recommends ${PACKAGES[*]}"

echo "==> Wine do /opt/wine"
mkdir -p "$ROOT/opt/wine"
if [ -n "${WINE_TARBALL:-}" ]; then
  tarball=$WINE_TARBALL
else
  WINE_VERSION=${WINE_VERSION:-11.0}
  WINE_URL=${WINE_URL:-https://github.com/Kron4ek/Wine-Builds/releases/download/$WINE_VERSION/wine-$WINE_VERSION-amd64-wow64.tar.xz}
  tarball=$(dirname "$ROOT")/wine.tar.xz
  curl -fL --retry 3 -o "$tarball" "$WINE_URL"
fi
tar -xJf "$tarball" -C "$ROOT/opt/wine" --strip-components=1
WINE_NAME=$(basename "${WINE_URL:-$tarball}" .tar.xz)

# wersję Mesa odczytujemy, póki programy w chroot jeszcze działają (przed podmianą interpretera)
MESA=$(chroot "$ROOT" dpkg-query -W -f='${Version}' mesa-vulkan-drivers)

echo "==> porządki"
chroot "$ROOT" apt-get clean
rm -rf "$ROOT"/var/lib/apt/lists/* "$ROOT"/var/cache/* "$ROOT"/usr/share/doc/* "$ROOT"/usr/share/man/* \
       "$ROOT"/usr/share/info/* "$ROOT"/usr/share/lintian "$ROOT"/var/log/* "$ROOT"/tmp/*
find "$ROOT/usr/share/locale" -mindepth 1 -maxdepth 1 ! -name 'pl*' ! -name 'en*' -exec rm -rf {} + 2>/dev/null || true
mkdir -p "$ROOT/tmp" "$ROOT/home/xuser"

echo "==> dowiązania bezwzględne -> względne, interpreter ELF -> $INTERP, ścieżki sterowników"
python3 "$HERE/fixup.py" "$ROOT" "$PREFIX"

echo "==> manifest"
cat > "$ROOT/heroicbass-imagefs.json" <<EOF
{"version": "$VERSION", "debian": "$SUITE", "mesa": "$MESA", "wine": "$WINE_NAME",
 "prefix": "$PREFIX", "built": "$(date -u +%Y-%m-%dT%H:%M:%SZ)"}
EOF
cat "$ROOT/heroicbass-imagefs.json"

echo "==> archiwum"
NAME=imagefs-$VERSION-x86_64.tar.xz
tar --numeric-owner --owner=0 --group=0 -C "$ROOT" -cf - . | xz -T0 -6 > "$OUT/$NAME"
(cd "$OUT" && sha256sum "$NAME" > "$NAME.sha256" && cat "$NAME.sha256")
du -h "$OUT/$NAME"
[ -z "${KEEP_ROOTFS:-}" ] || echo "rootfs: $ROOT"
