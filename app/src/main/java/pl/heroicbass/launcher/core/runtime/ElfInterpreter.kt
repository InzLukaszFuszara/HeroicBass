package pl.heroicbass.launcher.core.runtime

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Zmiana interpretera ELF „w miejscu” – ten sam algorytm co imagefs/elfinterp.py.
 *
 * Android nie ma /lib64/ld-linux-x86-64.so.2, a aplikacja nie może go dodać. Pobrane
 * wersje Wine (GE-Proton, Kron4ek…) dostają więc ścieżkę do loadera z imagefs.
 * patchelf dokładałby nowy segment PT_LOAD, czego nie znosi wine-preloader – tu nowa
 * ścieżka zajmuje miejsce starej (.interp) i sąsiednich notatek (build-id, ABI-tag),
 * zbędnych w czasie działania (za .interp w GCC, przed nim w Debianie trixie). Ich nagłówki dostają typ PT_NULL.
 */
object ElfInterpreter {
    const val PT_NULL = 0
    const val PT_INTERP = 3
    const val PT_NOTE = 4
    const val PT_GNU_PROPERTY = 0x6474E553

    enum class Result { OK, ALREADY, NOT_ELF64, NO_INTERPRETER, NO_ROOM }

    private data class Ph(val index: Int, val type: Int, val offset: Long, val vaddr: Long, val paddr: Long, val filesz: Long)

    /** Odczyt interpretera (null, gdy plik nie jest ELF64 z PT_INTERP). */
    fun read(file: File): String? = RandomAccessFile(file, "r").use { f ->
        val phs = header(f)?.third ?: return null
        val it = phs.firstOrNull { p -> p.type == PT_INTERP } ?: return null
        val b = ByteArray(it.filesz.toInt().coerceIn(0, 4096))
        f.seek(it.offset); f.readFully(b)
        b.takeWhile { c -> c != 0.toByte() }.toByteArray().toString(Charsets.UTF_8)
    }

    fun rewrite(file: File, interpreter: String): Result = RandomAccessFile(file, "rw").use { f ->
        val (phoff, entsize, phs) = header(f) ?: return Result.NOT_ELF64
        val interp = phs.firstOrNull { it.type == PT_INTERP } ?: return Result.NO_INTERPRETER
        var start = interp.offset
        var end = start + interp.filesz
        val current = ByteArray(interp.filesz.toInt().coerceIn(0, 4096)).also { f.seek(start); f.readFully(it) }
        if (current.takeWhile { it != 0.toByte() }.toByteArray().toString(Charsets.UTF_8) == interpreter) return Result.ALREADY

        // notatki tuż za .interp (GCC/ld) albo tuż przed nim (nowsze binutils, Debian trixie),
        // z wyrównaniem do 8 bajtów, dokładamy do miejsca
        val consumed = mutableSetOf<Ph>()
        var grew = true
        while (grew) {
            grew = false
            for (p in phs) {
                if ((p.type != PT_NOTE && p.type != PT_GNU_PROPERTY) || p in consumed) continue
                val pEnd = p.offset + p.filesz
                when {
                    p.offset in end..end + 8 -> end = maxOf(end, pEnd)
                    pEnd in start - 8..start -> start = minOf(start, p.offset)
                    else -> continue
                }
                consumed += p
                grew = true
            }
        }
        val bytes = interpreter.toByteArray(Charsets.UTF_8) + 0
        if (bytes.size > end - start) return Result.NO_ROOM

        f.seek(start)
        f.write(bytes + ByteArray((end - start - bytes.size).toInt()))
        // p_offset, p_vaddr, p_paddr (gdy notatki były przed .interp, początek się przesuwa)
        val shift = interp.offset - start
        val addrs = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).putLong(start).putLong(interp.vaddr - shift).putLong(interp.paddr - shift).array()
        f.seek(phoff + interp.index * entsize + 8); f.write(addrs)
        // p_filesz i p_memsz nagłówka PT_INTERP
        val sizes = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).putLong(bytes.size.toLong()).putLong(bytes.size.toLong()).array()
        f.seek(phoff + interp.index * entsize + 32); f.write(sizes)
        val nullType = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(PT_NULL).array()
        val invalidate = consumed + phs.filter { it.type == PT_GNU_PROPERTY && it.offset >= start && it.offset < end }
        for (p in invalidate) { f.seek(phoff + p.index * entsize); f.write(nullType) }
        Result.OK
    }

    data class TreeReport(val patched: List<String>, val noRoom: List<String>, val alreadyOk: Int)

    /**
     * Przechodzi katalog wersji Wine i zmienia interpreter we wszystkich programach,
     * które wskazują loader systemowy (lub inny niż [interpreter]).
     */
    fun patchTree(root: File, interpreter: String): TreeReport {
        val patched = mutableListOf<String>(); val noRoom = mutableListOf<String>(); var ok = 0
        root.walkTopDown().filter { it.isFile && !java.nio.file.Files.isSymbolicLink(it.toPath()) && looksLikeElf(it) }.forEach { f ->
            when (rewrite(f, interpreter)) {
                Result.OK -> patched += f.relativeTo(root).path
                // biblioteki (np. libc.so.6) mają interpreter tylko na wypadek uruchomienia wprost
                Result.NO_ROOM -> if (!isSharedLibrary(f.name)) noRoom += f.relativeTo(root).path
                Result.ALREADY -> ok++
                else -> Unit
            }
        }
        return TreeReport(patched, noRoom, ok)
    }

    fun isSharedLibrary(name: String) = name.endsWith(".so") || name.contains(".so.")

    private fun looksLikeElf(f: File): Boolean = f.length() >= 64 && f.inputStream().use { s ->
        val m = ByteArray(4); s.read(m) == 4 && m[0] == 0x7f.toByte() && m[1] == 'E'.code.toByte() && m[2] == 'L'.code.toByte() && m[3] == 'F'.code.toByte()
    }

    private fun header(f: RandomAccessFile): Triple<Long, Long, List<Ph>>? {
        if (f.length() < 64) return null
        val eh = ByteArray(64).also { f.seek(0); f.readFully(it) }
        if (eh[0] != 0x7f.toByte() || eh[1] != 'E'.code.toByte() || eh[2] != 'L'.code.toByte() || eh[3] != 'F'.code.toByte()) return null
        if (eh[4].toInt() != 2 || eh[5].toInt() != 1) return null // tylko ELF64 little-endian
        val b = ByteBuffer.wrap(eh).order(ByteOrder.LITTLE_ENDIAN)
        val phoff = b.getLong(32)
        val entsize = (b.getShort(54).toInt() and 0xffff).toLong()
        val phnum = b.getShort(56).toInt() and 0xffff
        if (entsize < 56 || phoff + entsize * phnum > f.length()) return null
        val raw = ByteArray((entsize * phnum).toInt()).also { f.seek(phoff); f.readFully(it) }
        val pb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val phs = (0 until phnum).map { i ->
            val base = (i * entsize).toInt()
            Ph(i, pb.getInt(base), pb.getLong(base + 8), pb.getLong(base + 16), pb.getLong(base + 24), pb.getLong(base + 32))
        }
        return Triple(phoff, entsize, phs)
    }
}
