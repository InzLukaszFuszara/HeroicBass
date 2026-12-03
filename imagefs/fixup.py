#!/usr/bin/env python3
"""Przystosowuje rootfs Debiana do pracy z katalogu aplikacji na Androidzie.

1. Dowiązania bezwzględne (/usr/lib/...) zamienia na względne – na Androidzie
   "/" to system, nie imagefs, a instalator aplikacji pomija dowiązania bezwzględne.
2. W każdym pliku ELF z interpreterem ustawia interpreter na <prefiks>/lib64/ld-linux-x86-64.so.2
   (patchelf), bo /lib64 nie istnieje na Androidzie.
3. Pliki ICD Vulkana i dostawców EGL wskazują biblioteki pełną ścieżką w prefiksie.

Użycie: fixup.py <rootfs> <prefiks-na-urządzeniu>
"""
import json
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import elfinterp  # noqa: E402

ROOT, PREFIX = sys.argv[1], sys.argv[2].rstrip("/")
INTERP = PREFIX + "/lib64/ld-linux-x86-64.so.2"


def relink():
    n = 0
    for d, dirs, files in os.walk(ROOT):
        for name in dirs + files:
            p = os.path.join(d, name)
            if not os.path.islink(p):
                continue
            target = os.readlink(p)
            if not target.startswith("/"):
                continue
            rel = os.path.relpath(os.path.join(ROOT, target.lstrip("/")), os.path.dirname(p))
            os.unlink(p)
            os.symlink(rel, p)
            n += 1
    print(f"   dowiązań przepisanych: {n}")


def has_interp(path):
    """ELF64 x86_64 z segmentem PT_INTERP (program, nie biblioteka)."""
    try:
        with open(path, "rb") as f:
            h = f.read(64)
            if len(h) < 64 or h[:4] != b"\x7fELF" or h[4] != 2 or h[5] != 1:
                return False
            phoff = int.from_bytes(h[32:40], "little")
            phentsize = int.from_bytes(h[54:56], "little")
            phnum = int.from_bytes(h[56:58], "little")
            f.seek(phoff)
            for _ in range(phnum):
                ph = f.read(phentsize)
                if int.from_bytes(ph[0:4], "little") == 3:  # PT_INTERP
                    return True
    except OSError:
        pass
    return False


def is_shared_lib(name):
    return ".so." in name or name.endswith(".so")


def patch():
    """Najpierw zmiana w miejscu (bez ruszania segmentów – wymaga tego wine-preloader),
    a gdy brakuje miejsca – patchelf."""
    inplace = fallback = failed = libs = 0
    for d, _, files in os.walk(ROOT):
        for name in files:
            p = os.path.join(d, name)
            if os.path.islink(p) or not os.path.isfile(p) or not has_interp(p):
                continue
            if elfinterp.rewrite(p, INTERP) == "ok":
                inplace += 1
                continue
            if is_shared_lib(name):
                # libc.so.6 itp.: interpreter działa tylko przy uruchomieniu biblioteki wprost,
                # a patchelf przebudowałby segmenty biblioteki ładowanej przez ld.so – zostawiamy
                libs += 1
                continue
            r = subprocess.run(["patchelf", "--set-interpreter", INTERP, p], capture_output=True)
            if r.returncode == 0:
                fallback += 1
                print(f"   patchelf: {os.path.relpath(p, ROOT)}")
            else:
                failed += 1
                print(f"   BŁĄD {os.path.relpath(p, ROOT)}: {r.stderr.decode().strip()[:120]}")
    print(f"   interpreter zmieniony w miejscu: {inplace}, przez patchelf: {fallback}, "
          f"biblioteki pominięte: {libs}, błędy: {failed}")
    if failed:
        sys.exit(1)


def drivers():
    n = 0
    for sub in ("usr/share/vulkan/icd.d", "usr/share/glvnd/egl_vendor.d"):
        d = os.path.join(ROOT, sub)
        if not os.path.isdir(d):
            continue
        for name in os.listdir(d):
            p = os.path.join(d, name)
            if not name.endswith(".json") or os.path.islink(p):
                continue
            data = json.load(open(p))
            section = data.get("ICD")
            if section and section.get("library_path", "").startswith("/"):
                section["library_path"] = PREFIX + section["library_path"]
                n += 1
            json.dump(data, open(p, "w"), indent=2)
    print(f"   plików ICD/EGL z pełną ścieżką: {n}")


relink()
patch()
drivers()
