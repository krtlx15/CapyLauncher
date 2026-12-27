package com.capy.launcher

import android.content.Context
import com.movtery.zalithlauncher.game.version.installed.Version
import java.io.File
import java.io.FileOutputStream

/** Launcher'a gomulu Spear ozelligi: mod gerektirmez, Vanilla'da da calisir (26.x). */
object Spear {
    private const val ASSET = "capy_agent.jar"

    @Volatile
    private var trigger: File? = null

    /** Oyun baslamadan cagrilir; desteklenen surumde JVM secenegini dondurur. */
    fun jvmArgument(context: Context, version: Version): String? {
        trigger = null
        return try {
            // eski denemede instance'a konan mod temizlenir
            File(version.getGameDir(), "mods/capy-spear.jar").delete()
            val mc = version.getVersionInfo()?.minecraftVersion ?: return null
            // oyun ici isimler yalnizca 26.x ve sonrasinda acik
            if ((mc.substringBefore('.').toIntOrNull() ?: 0) < 26) return null
            val agent = File(context.filesDir, ASSET)
            context.assets.open(ASSET).use { input -> agent.outputStream().use { input.copyTo(it) } }
            val file = File(context.filesDir, "capy_spear.trigger")
            file.writeText("")
            trigger = file
            "-javaagent:${agent.absolutePath}=${file.absolutePath}"
        } catch (e: Exception) {
            null
        }
    }

    fun press() {
        val file = trigger ?: return
        try {
            FileOutputStream(file, true).use { it.write(1) }
        } catch (e: Exception) {
        }
    }
}
