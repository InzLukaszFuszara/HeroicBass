# imagefs – środowisko Wine dla Bass OS

Aplikacja nie zawiera Wine w APK. Pobiera archiwum `imagefs.tar.xz` z adresu podanego
w **Ustawieniach** i rozpakowuje je do:

```
/data/data/pl.heroicbass.launcher/files/imagefs
```

## Dlaczego własny rootfs

Android używa biblioteki C *bionic*, a Wine i sterowniki Mesa wymagają *glibc*.
Dlatego, podobnie jak Winlator, wozimy własny minimalny rootfs z glibc.
Na Bass OS (x86_64) **nie potrzeba Box64 ani FEX**, bo procesor sam wykonuje kod x86_64.

## Wymagana zawartość

| Ścieżka w imagefs            | Zawartość                                                    |
|------------------------------|--------------------------------------------------------------|
| `usr/lib`, `usr/lib/x86_64-linux-gnu` | glibc, libX11, libvulkan, libGL itd.               |
| `usr/share/vulkan/icd.d/`    | `intel_icd.x86_64.json`, `radeon_icd.x86_64.json`, `lvp_icd` |
| `opt/wine/bin/wine`          | Wine-GE albo Proton-GE (x86_64, WoW64)                       |
| `opt/wine/lib/wine/dxvk`     | DXVK (d3d9–11), VKD3D-Proton (d3d12) – kopiowane do prefiksu |
| `home/xuser`                 | katalog domowy                                               |
| `tmp`                        | pliki tymczasowe, gniazdo X11 dla Termux:X11                 |

## Prefiks kompilacji (ważne)

Interpreter ELF (`ld-linux-x86-64.so.2`) i ścieżki bibliotek są wkompilowane w pliki.
Glibc i Wine trzeba zbudować z prefiksem równym katalogowi `imagefs` aplikacji
(albo poprawić pliki narzędziem `patchelf --set-interpreter`).

## Szkic budowania (na Linuksie x86_64)

```bash
# 1. bazowy rootfs
debootstrap --variant=minbase --arch=amd64 bookworm rootfs http://deb.debian.org/debian
chroot rootfs apt install -y libvulkan1 mesa-vulkan-drivers libgl1-mesa-dri libx11-6 libfreetype6 \
    bash cabextract unzip p7zip-full curl   # winetricks
# 2. Wine-GE / Proton-GE rozpakowany do rootfs/opt/wine
# 3. poprawka interpretera
find rootfs/opt/wine rootfs/usr/bin -type f -exec \
  patchelf --set-interpreter /data/data/pl.heroicbass.launcher/files/imagefs/lib64/ld-linux-x86-64.so.2 {} \; 2>/dev/null
# 4. archiwum
tar -C rootfs -cJf imagefs.tar.xz .
sha256sum imagefs.tar.xz
```

Archiwum hostuj przez HTTPS i podaj w aplikacji adres oraz sumę SHA-256.
