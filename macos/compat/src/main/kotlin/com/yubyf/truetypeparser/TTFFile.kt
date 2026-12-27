package com.yubyf.truetypeparser

import org.jetbrains.skia.Data
import org.jetbrains.skia.FontMgr
import java.io.InputStream

/** The names in a font file. */
class TTFFile private constructor(val families: Map<String, String>) {
    companion object {
        fun open(stream: InputStream): TTFFile {
            val typeface = FontMgr.default.makeFromData(Data.makeFromBytes(stream.readBytes()))
                ?: throw IllegalArgumentException("Not a font")
            return typeface.use { TTFFile(mapOf("en" to it.familyName)) }
        }
    }
}
