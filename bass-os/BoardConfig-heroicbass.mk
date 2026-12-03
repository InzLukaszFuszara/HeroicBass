# SZKIC – dołącz do BoardConfig urządzenia w Bass Toolkit:
#   include vendor/bass/addons/heroicbass/BoardConfig-heroicbass.mk
#
# Zwykłe buildy Wine/Proton dla Linuksa (GE-Proton, Proton-CachyOS, Kron4ek, Lutris)
# mają w nagłówku ELF interpreter /lib64/ld-linux-x86-64.so.2. Na Androidzie nie ma
# katalogu /lib64, więc nie da się ich uruchomić. Dowiązanie w katalogu głównym
# obrazu wskazuje na glibc z imagefs aplikacji – wtedy buildy z Menedżera Wine
# działają bez przerabiania (patchelf).
#
# BOARD_ROOT_EXTRA_SYMLINKS: lista "cel:dowiązanie", tworzona w rootfs przy budowie obrazu.
BOARD_ROOT_EXTRA_SYMLINKS += /data/data/pl.heroicbass.launcher/files/imagefs/lib64:/lib64

# SELinux: domena aplikacji musi móc czytać dowiązanie w rootfs i wykonywać
# pliki z app_data_file (patrz sepolicy/heroicbass.te).
