package com.capy.launcher

import android.content.Context
import com.movtery.zalithlauncher.game.version.installed.Version
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Spear tusunun calistirdigi Yusuf Spear modu: uygun instance'a oyun acilmadan once konur. */
object SpearMod {
    private const val ASSET = "capy_spear.jar"
    private const val FILE = "capy-spear.jar"

    suspend fun install(context: Context, version: Version): Unit = withContext(Dispatchers.IO) {
        try {
            val info = version.getVersionInfo() ?: return@withContext
            if (info.loaderInfos?.any { it.loader.displayName == "Fabric" } != true) return@withContext
            val mods = File(version.getGameDir(), "mods")
            var jars = jarsIn(mods)
            val target = File(mods, FILE)
            if (!hasSpears(info.minecraftVersion)) {
                target.delete()
                return@withContext
            }
            if (jars.none { modId(it) == "fabric-api" }) {
                downloadFabricApi(mods, info.minecraftVersion)
                jars = jarsIn(mods)
            }
            // Fabric API yoksa mod oyunu actirmaz: o zaman konmaz
            if (jars.none { modId(it) == "fabric-api" }) {
                target.delete()
                return@withContext
            }
            jars.filter { it.name != FILE && modId(it) == "yusuf_spear" }.forEach { it.delete() }
            context.assets.open(ASSET).use { input -> target.outputStream().use { input.copyTo(it) } }
        } catch (e: Exception) {
        }
    }

    private fun jarsIn(mods: File) = mods.listFiles()?.filter { it.isFile && it.name.endsWith(".jar") }.orEmpty()

    /** Spear modunun ihtiyaci. Oyuncu kapattiysa (.disabled) dokunulmaz. */
    private fun downloadFabricApi(mods: File, mc: String) {
        val off = mods.listFiles()?.any { it.name.startsWith("fabric-api") && it.name.endsWith(".disabled") } == true
        if (off) return
        try {
            val file = Modrinth.versions("fabric-api", mc, "fabric").firstOrNull() ?: return
            if (file.url.isBlank()) return
            mods.mkdirs()
            val part = File(mods, "fabric-api.tmp")
            Modrinth.fetchTo(file.url, part)
            if (!part.renameTo(File(mods, file.filename))) part.delete()
        } catch (e: Exception) {
            File(mods, "fabric-api.tmp").delete()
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
