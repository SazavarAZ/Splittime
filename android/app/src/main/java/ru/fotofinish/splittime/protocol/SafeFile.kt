package ru.fotofinish.splittime.protocol

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Запись целиком или никак, как `.atomic` на iPhone: новый текст пишется рядом и только потом встаёт
 * на место прежнего. Обрыв посреди записи оставляет прежний файл целым.
 */
object SafeFile {
    fun write(file: File, text: String) {
        val temp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(temp).use {
            it.write(text.toByteArray(Charsets.UTF_8))
            it.flush()
            it.fd.sync()
        }
        if (!temp.renameTo(file)) throw IOException("не удалось заменить ${file.name}")
    }

    /** Нечитаемый файл остаётся рядом под другим именем, последние [keep] копии: первое же сохранение его бы стёрло. */
    fun setAside(file: File, stamp: String, keep: Int = 3): File? {
        val prefix = file.nameWithoutExtension + "-damaged-"
        val copy = File(file.parentFile, "$prefix$stamp.${file.extension}")
        if (runCatching { file.copyTo(copy, overwrite = true) }.isFailure) return null
        file.parentFile?.listFiles { f -> f.name.startsWith(prefix) }?.sortedBy { it.name }?.dropLast(keep)?.forEach { it.delete() }
        return copy
    }
}
