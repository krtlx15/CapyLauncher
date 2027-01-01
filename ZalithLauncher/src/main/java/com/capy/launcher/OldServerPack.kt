package com.capy.launcher

import java.io.File

/** Eski surumlerin kurdugu capy-server kaynak paketini siler. */
object OldServerPack {
    private const val PACK = "capy-server.zip"
    private const val ENTRY = "\"file/$PACK\""

    fun remove(gameDir: File) {
        try {
            File(gameDir, "resourcepacks/$PACK").delete()
            val options = File(gameDir, "options.txt")
            if (!options.isFile) return
            val text = options.readText()
            if (ENTRY !in text) return
            options.writeText(text.replace(",$ENTRY", "").replace("$ENTRY,", "").replace(ENTRY, ""))
        } catch (e: Exception) {
        }
    }
}
