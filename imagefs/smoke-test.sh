#!/usr/bin/env bash
# Test dymny imagefs w ścieżce urządzenia – to samo środowisko, które ustawia aplikacja
# (ImageFsEnv.kt). Uruchamiany w GitHub Actions po zbudowaniu archiwum.
#
# Użycie (root): imagefs/smoke-test.sh <imagefs-*.tar.xz>
set -euo pipefail

ARCHIVE=${1:?Podaj archiwum imagefs}
APP_ID=${APP_ID:-pl.heroicbass.launcher}
FILES=/data/data/$APP_ID/files
R=$FILES/imagefs

rm -rf "$R" && mkdir -p "$R"
tar -xJf "$ARCHIVE" -C "$R"
echo "==> manifest"; cat "$R/heroicbass-imagefs.json"; echo

PULSE_MODULES=$(ls -d "$R"/usr/lib/pulse-*/modules | head -n1)
export HOME=$R/home/xuser TMPDIR=$R/tmp XDG_RUNTIME_DIR=$R/tmp
export PATH=$R/opt/wine/bin:$R/usr/bin:$R/bin
export LD_LIBRARY_PATH=$R/lib/x86_64-linux-gnu:$R/usr/lib/x86_64-linux-gnu:$R/usr/lib/x86_64-linux-gnu/pulseaudio:$R/opt/wine/lib
export VK_DRIVER_FILES=$(ls "$R"/usr/share/vulkan/icd.d/*.json | tr '\n' ':' | sed 's/:$//')
export LIBGL_DRIVERS_PATH=$R/usr/lib/x86_64-linux-gnu/dri
export __EGL_VENDOR_LIBRARY_DIRS=$R/usr/share/glvnd/egl_vendor.d
export FONTCONFIG_PATH=$R/etc/fonts FONTCONFIG_FILE=$R/etc/fonts/fonts.conf
export GCONV_PATH=$R/usr/lib/x86_64-linux-gnu/gconv
export PULSE_SERVER=unix:$R/tmp/pulse.sock

step() { echo; echo "==> $*"; }
fail() { echo "BŁĄD: $*" >&2; exit 1; }

step "interpreter ELF"
# file z hosta – bez bibliotek imagefs (inna glibc kończy się „stack smashing detected”)
INFO=$(env -u LD_LIBRARY_PATH -u GCONV_PATH PATH=/usr/bin:/bin file -L "$R/usr/bin/bash")
echo "$INFO"
[[ "$INFO" == *"interpreter $R/lib64/ld-linux-x86-64.so.2"* ]] || fail "bash ma zły interpreter"
"$R/usr/bin/bash" --version | head -n1
"$R/usr/bin/cabextract" --version
"$R/usr/bin/patchelf" --version

step "PulseAudio z pipe-sink (jak w aplikacji)"
FIFO=$R/tmp/audio.fifo; rm -f "$FIFO"; mkfifo "$FIFO"
(timeout 20 cat "$FIFO" > "$R/tmp/audio.raw") &
LD_LIBRARY_PATH=$LD_LIBRARY_PATH:$PULSE_MODULES "$R/usr/bin/pulseaudio" -n --daemonize=no --exit-idle-time=-1 --disable-shm=yes \
  --dl-search-path="$PULSE_MODULES" \
  -L "module-native-protocol-unix socket=$R/tmp/pulse.sock auth-anonymous=1" \
  -L "module-pipe-sink file=$FIFO format=s16le rate=48000 channels=2 sink_name=android" \
  >"$R/tmp/pulse.log" 2>&1 &
# (moduły mają RUNPATH /usr/lib/pulse-*/modules – w imagefs podajemy go w LD_LIBRARY_PATH)
PA=$!
for _ in $(seq 20); do "$R/usr/bin/pactl" info >/dev/null 2>&1 && break; sleep 0.5; done
"$R/usr/bin/pactl" info | grep -E "Server Name|Default Sink" || { cat "$R/tmp/pulse.log"; fail "PulseAudio nie wystartował"; }
head -c 192000 /dev/urandom | "$R/usr/bin/pacat" --format=s16le --rate=48000 --channels=2 || true
sleep 2
BYTES=$(stat -c %s "$R/tmp/audio.raw" 2>/dev/null || echo 0)
echo "bajtów dźwięku w FIFO: $BYTES"
[ "$BYTES" -gt 0 ] || fail "brak danych w pipe-sink"

step "Vulkan (lavapipe na runnerze bez GPU)"
"$R/usr/bin/vulkaninfo" --summary 2>&1 | grep -E "deviceName|driverName" || echo "(vulkaninfo bez urządzeń – dopuszczalne na runnerze)"

step "Wine"
"$R/opt/wine/bin/wine" --version
export WINEPREFIX=$R/../prefixes/smoke WINEDEBUG=-all WINEDLLOVERRIDES="mscoree,mshtml="
mkdir -p "$WINEPREFIX"
timeout 300 "$R/opt/wine/bin/wine" wineboot -i
"$R/opt/wine/bin/wineserver" -w || true
[ -f "$WINEPREFIX/system.reg" ] || fail "wineboot nie utworzył prefiksu"
[ -f "$WINEPREFIX/drive_c/windows/system32/kernel32.dll" ] || fail "brak kernel32.dll w prefiksie"
timeout 60 "$R/opt/wine/bin/wine" cmd /c echo heroicbass-ok | tee "$R/tmp/cmd.out"
grep -q heroicbass-ok "$R/tmp/cmd.out" || fail "wine cmd nie wypisał tekstu"
"$R/opt/wine/bin/wineserver" -k || true

kill $PA 2>/dev/null || true
echo; echo "==> test dymny OK"
