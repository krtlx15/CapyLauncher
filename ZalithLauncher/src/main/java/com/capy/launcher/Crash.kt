package com.capy.launcher

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.movtery.zalithlauncher.setting.GameSettings
import com.movtery.zalithlauncher.utils.file.shareFile
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Acilamayan veya cokmus oyunu ana menude anlatmak icin tutulan kayit. */
object CapyCrash {
    private fun running(context: Context) = File(context.filesDir, "capy_run.txt")
    private fun failed(context: Context) = File(context.filesDir, "capy_crash.txt")

    /** Oyun baslatilirken yazilir, ilk goruntu gelince silinir. */
    fun started(context: Context, log: File, gameDir: File) {
        File(context.filesDir, "capy_dir.txt").writeText(gameDir.absolutePath)
        failed(context).delete()
        running(context).writeText(log.absolutePath)
    }

    fun opened(context: Context) {
        running(context).delete()
        GameSettings.skipGameIntegrityCheck.save(true)
    }

    fun logFile(context: Context): File? =
        running(context).takeIf { it.exists() }?.readText()?.let(::File)

    fun record(context: Context, log: File, reason: String? = null) {
        failed(context).writeText((reason ?: reasonFrom(log)) + "\n" + log.absolutePath)
        running(context).delete()
    }

    /** Gosterilmemis bir sorun varsa (sebep, log) dondurur ve kaydi siler. */
    fun take(context: Context): Pair<String, File>? {
        val problem = find(context) ?: return null
        // acilamayan oyundan sonraki denemede dosyalar kontrol edilip onarilir
        GameSettings.skipGameIntegrityCheck.save(false)
        // internet kesilince olusan cokmeler bir mod hatasi degildir: hicbir mod kapatilmasin
        if (isNetworkIssue(problem.second)) return "İnternet bağlantısı koptuğu için oyun kapandı." to problem.second
        val off = disableBroken(context, problem.second)
        if (off.isEmpty()) return problem
        return ("Hatalı mod kapatıldı: " + off.joinToString(", ") + "\nTekrar oyna. Geri açmak için Modlar → Kurulu.") to problem.second
    }

    private val networkIssues = listOf(
        "UnknownHostException", "ConnectException", "SocketTimeoutException", "NoRouteToHostException",
        "Network is unreachable", "SocketException", "EOFException: Connection"
    )

    private fun isNetworkIssue(log: File): Boolean = networkIssues.any { it in tail(log) }

    private val culprits = listOf(
        Regex("Mod '[^']*' \\(([a-z0-9_-]+)\\) \\S+ (?:requires|is incompatible)"),
        Regex("Mixin apply for mod ([a-z0-9_-]+) failed"),
        Regex("provided by '([a-z0-9_-]+)'")
    )

    /** Logda adi gecen hatali modlarin dosyasini .disabled yapar; kapatilan dosyalari dondurur. */
    private fun disableBroken(context: Context, log: File): List<String> = try {
        val text = tail(log)
        val fatal = listOf(
            "Crash Report", "Exception in thread", "MixinApplyError", "ModResolutionException",
            "Incompatible mod", "Could not execute entrypoint", "Game crashed"
        ).any { it in text }
        val ids = if (!fatal) emptySet() else culprits.flatMap { r -> r.findAll(text).map { it.groupValues[1] }.toList() }
            .filterNot { it == "minecraft" || it == "java" || it.startsWith("fabric") }.toSet()
        val dir = File(File(context.filesDir, "capy_dir.txt").readText(), "mods")
        dir.listFiles().orEmpty()
            .filter { it.name.endsWith(".jar", true) && modId(it) in ids }
            .filter { it.renameTo(File(dir, it.name + ".disabled")) }
            .map { it.name }
    } catch (e: Exception) {
        emptyList()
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

    private fun find(context: Context): Pair<String, File>? {
        val failed = failed(context)
        if (failed.exists()) {
            val lines = failed.readText().split("\n")
            failed.delete()
            running(context).delete()
            return lines[0] to File(lines.getOrElse(1) { "" })
        }
        val log = logFile(context) ?: return null
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        if (manager.runningAppProcesses?.any { it.processName.endsWith(":game") } == true) return null
        running(context).delete()
        return reasonFrom(log) to log
    }

    fun tail(log: File): String = try {
        RandomAccessFile(log, "r").use { file ->
            val size = minOf(file.length(), 200_000L).toInt()
            file.seek(file.length() - size)
            ByteArray(size).also { file.readFully(it) }.toString(Charsets.UTF_8)
        }
    } catch (e: Exception) {
        ""
    }

    /** Logdan sade bir sebep cikarir. */
    private fun reasonFrom(log: File): String {
        val text = tail(log)
        return when {
            "OutOfMemoryError" in text -> "Bellek (RAM) yetmedi."
            "Incompatible mod" in text || "ModResolutionException" in text -> "Modlar bu sürümle veya birbiriyle uyumsuz."
            "Mixin apply" in text || "MixinApplyError" in text -> "Bir mod hata verdi."
            "UnsatisfiedLinkError" in text -> "Oyunun bir kütüphanesi yüklenemedi."
            "UnsupportedClassVersionError" in text -> "Yanlış Java sürümü kullanıldı."
            else -> "Oyun beklenmedik şekilde kapandı."
        }
    }
}

/** Pano buyuk metni kabul etmedigi icin logun son kismi kopyalanir. */
private fun copyLog(context: Context, log: File) {
    val text = CapyCrash.tail(log).takeLast(100_000)
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("log", text))
    toast(context, "Log kopyalandı")
}

@Composable
fun CrashDialog() {
    val ctx = LocalContext.current
    var problem by remember { mutableStateOf<Pair<String, File>?>(null) }
    LaunchedEffect(Unit) { problem = withContext(Dispatchers.IO) { CapyCrash.take(ctx) } }
    val (reason, log) = problem ?: return
    AlertDialog(
        onDismissRequest = { problem = null },
        containerColor = C.cardTop,
        title = { Text("❗ Oyun açılamadı", color = C.cream, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column {
                Text(reason, color = C.cream, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("Logu paylaşıp birinden yardım isteyebilirsin.", color = C.mute, fontSize = 12.sp)
            }
        },
        confirmButton = {
            if (log.isFile) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CapyBtn("Kopyala") { copyLog(ctx, log) }
                CapyBtn("Logu paylaş", primary = true) { shareFile(ctx, log) }
            }
        },
        dismissButton = { CapyBtn("Kapat") { problem = null } }
    )
}
