package com.capy.launcher

import android.content.Context
import com.movtery.zalithlauncher.game.version.installed.Version
import java.io.File
import java.util.zip.ZipFile
import org.json.JSONObject

/** Spear tusunun calistirdigi Yusuf Spear modu: uygun instance'a oyun acilmadan once konur. */
object SpearMod {
    private const val ASSET = "capy_spear.jar"
    private const val FILE = "capy-spear.jar"

    fun install(context: Context, version: Version) {
        try {
            val info = version.getVersionInfo() ?: return
            if (info.loaderInfos?.any { it.loader.displayName == "Fabric" } != true) return
            val mods = File(version.getGameDir(), "mods")
            val jars = mods.listFiles()?.filter { it.isFile && it.name.endsWith(".jar") }.orEmpty()
            val target = File(mods, FILE)
            // Fabric API yoksa mod oyunu actirmaz: o zaman konmaz
            if (!hasSpears(info.minecraftVersion) || jars.none { modId(it) == "fabric-api" }) {
                target.delete()
                return
            }
            jars.filter { it.name != FILE && modId(it) == "yusuf_spear" }.forEach { it.delete() }
            context.assets.open(ASSET).use { input -> target.outputStream().use { input.copyTo(it) } }
        } catch (e: Exception) {
        }
    }

    /** Mizrak oyuna 1.21.11 ile geldi. */
    private fun hasSpears(mc: String): Boolean {
        val n = mc.split("-", " ")[0].split(".").map { it.toIntOrNull() ?: 0 }
        val major = n.getOrElse(0) { 0 }
        if (major >= 26) return true
        val minor = n.getOrElse(1) { 0 }
        return major == 1 && (minor > 21 || (minor == 21 && n.getOrElse(2) { 0 } >= 11))
    }

    private fun modId(jar: File): String? = try {
        ZipFile(jar).use { zip ->
            zip.getEntry("fabric.mod.json")?.let { entry ->
                JSONObject(zip.getInputStream(entry).bufferedReader().readText()).optString("id")
            }
        }
    } catch (e: Exception) {
        null
    }
}
