package com.capy.launcher

import android.content.Context
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Sunucu satirinin arkasina resim koyar: resim, kaynak paketiyle bir yazi karakteri olarak tanimlanir
 * ve sunucu adinin basina eklenir. Mod gerektirmez. Paket bicimi 26.x icindir.
 */
object ServerBanner {
    private const val PACK = "capy-server.zip"
    private const val ENTRY = "\"file/$PACK\""

    /** Sunucu adinin basina eklenecek karakterler; resim kullanilamiyorsa bos. */
    const val GLYPHS = "§f\uF803\uE002\uF801\uE000\uF801\uE001\uF802"

    private const val FONT = """{"providers":[
{"type":"bitmap","file":"capy:font/server_0.png","height":32,"ascent":8,"chars":["\uE002"]},
{"type":"bitmap","file":"capy:font/server_1.png","height":32,"ascent":8,"chars":["\uE000"]},
{"type":"bitmap","file":"capy:font/server_2.png","height":32,"ascent":8,"chars":["\uE001"]},
{"type":"space","advances":{"\uF801":-1,"\uF802":-271,"\uF803":-35}}
]}"""

    private const val META = """{"pack":{"description":"CapyCaraNetwork","min_format":65,"max_format":1000}}"""

    fun install(context: Context, gameDir: File, mc: String): Boolean = try {
        val options = File(gameDir, "options.txt")
        if ((mc.substringBefore('.').toIntOrNull() ?: 0) < 26 || !options.isFile) false
        else {
            write(context, File(gameDir, "resourcepacks/$PACK"))
            enable(options)
            true
        }
    } catch (e: Exception) {
        false
    }

    private fun write(context: Context, file: File) {
        file.parentFile?.mkdirs()
        ZipOutputStream(file.outputStream()).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            put("pack.mcmeta", META.toByteArray())
            put("assets/minecraft/font/default.json", FONT.toByteArray())
            for (i in 0..2) {
                put("assets/capy/textures/font/server_$i.png", context.assets.open("server_$i.png").use { it.readBytes() })
            }
        }
    }

    /** options.txt icinde paketi acar; listeler tek satirlik JSON dizisidir. */
    private fun enable(options: File) {
        val lines = options.readLines().toMutableList()
        fun add(key: String) {
            val at = lines.indexOfFirst { it.startsWith("$key:") }
            val old = if (at >= 0) lines[at].substringAfter(':') else "[]"
            if (ENTRY in old) return
            val inner = old.removePrefix("[").removeSuffix("]")
            val start = if (inner.isBlank() && key == "resourcePacks") "\"vanilla\"" else inner
            val line = "$key:[" + (if (start.isBlank()) ENTRY else "$start,$ENTRY") + "]"
            if (at >= 0) lines[at] = line else lines.add(line)
        }
        add("resourcePacks")
        add("incompatibleResourcePacks")
        options.writeText(lines.joinToString("\n") + "\n")
    }
}
