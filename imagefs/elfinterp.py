#!/usr/bin/env python3
"""Zmiana interpretera ELF "w miejscu" – bez przesuwania segmentów.

patchelf przy dłuższej ścieżce dokłada nowy segment PT_LOAD. To psuje programy
ładowane przez własny loader, np. wine-preloader ("ELF load command address/offset
not properly aligned"). Tu nowa ścieżka trafia tam, gdzie stara (.interp),
a brakujące miejsce zajmują sąsiednie notatki (.note.gnu.build-id, .note.ABI-tag),
zbędne w czasie działania – leżące za .interp (GCC) albo przed nim (Debian trixie). Ich nagłówki PT_NOTE / PT_GNU_PROPERTY dostają typ PT_NULL.

Ten sam algorytm jest w aplikacji (ElfInterpreter.kt) – dla pobieranych wersji Wine.

Użycie: elfinterp.py <nowy-interpreter> <plik>...   (kod 2 = za mało miejsca)
"""
import struct
import sys

PT_INTERP, PT_NOTE, PT_GNU_PROPERTY, PT_NULL = 3, 4, 0x6474E553, 0


def rewrite(path, interp):
    data = bytearray(open(path, "rb").read())
    if data[:4] != b"\x7fELF" or data[4] != 2 or data[5] != 1:
        return "nie-elf64"
    phoff = struct.unpack_from("<Q", data, 32)[0]
    phentsize, phnum = struct.unpack_from("<HH", data, 54)
    ph = [(i, *struct.unpack_from("<IIQQQQQQ", data, phoff + i * phentsize)) for i in range(phnum)]
    # (indeks, typ, flagi, offset, vaddr, paddr, filesz, memsz, align)
    it = next((p for p in ph if p[1] == PT_INTERP), None)
    if it is None:
        return "bez-interpretera"
    start = it[3]
    end = start + it[6]
    consumed = []
    grew = True
    # notatki tuż za .interp (GCC/ld) albo tuż przed nim (nowsze binutils w Debianie trixie)
    while grew:
        grew = False
        for p in ph:
            if p[1] not in (PT_NOTE, PT_GNU_PROPERTY) or p in consumed:
                continue
            p_end = p[3] + p[6]
            if end <= p[3] <= end + 8:
                end = max(end, p_end)
            elif start - 8 <= p_end <= start:
                start = min(start, p[3])
            else:
                continue
            consumed.append(p)
            grew = True
    new = interp.encode() + b"\0"
    if len(new) > end - start:
        return "za-malo-miejsca"
    data[start:end] = new + b"\0" * (end - start - len(new))
    base = phoff + it[0] * phentsize
    shift = it[3] - start  # o ile przesunął się początek .interp
    struct.pack_into("<QQQ", data, base + 8, start, it[4] - shift, it[5] - shift)  # p_offset, p_vaddr, p_paddr
    struct.pack_into("<QQ", data, base + 32, len(new), len(new))  # p_filesz, p_memsz
    for p in consumed:
        struct.pack_into("<I", data, phoff + p[0] * phentsize, PT_NULL)
    # PT_GNU_PROPERTY wskazujący na nadpisany obszar też jest unieważniany
    for p in ph:
        if p[1] == PT_GNU_PROPERTY and start <= p[3] < end:
            struct.pack_into("<I", data, phoff + p[0] * phentsize, PT_NULL)
    open(path, "wb").write(data)
    return "ok"


if __name__ == "__main__":
    interp, files = sys.argv[1], sys.argv[2:]
    worst = 0
    for f in files:
        r = rewrite(f, interp)
        print(f"{r}\t{f}")
        if r == "za-malo-miejsca":
            worst = 2
    sys.exit(worst)
