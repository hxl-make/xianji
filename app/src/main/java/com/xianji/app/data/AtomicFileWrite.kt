package com.xianji.app.data

import java.io.File
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** 写完后才发布新文件，失败时保留旧文件，也不让半张照片被当成已收到。 */
internal fun writeFileAtomically(target: File, write: (OutputStream) -> Unit) {
    val destination = target.absoluteFile
    val temporary = File.createTempFile(".photo-", ".tmp", destination.parentFile)
    try {
        temporary.outputStream().use {
            write(it)
            it.fd.sync()
        }
        Files.move(temporary.toPath(), destination.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    } finally {
        temporary.delete()
    }
}
