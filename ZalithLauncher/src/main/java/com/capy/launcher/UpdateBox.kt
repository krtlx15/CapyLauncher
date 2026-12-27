package com.capy.launcher

import java.io.IOException
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import androidx.core.content.FileProvider
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import android.content.Intent
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.movtery.zalithlauncher.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

private const val RELEASES = "https://api.github.com/repos/krtlx15/Capy-Core/releases/latest"
private const val DOWNLOAD = "https://github.com/krtlx15/Capy-Core/releases/download/"

/** Yayindaki son surumun etiketi ("apk-19"), alinamazsa null. */
private suspend fun latestTag(): String? = withContext(Dispatchers.IO) {
    try {
        val c = URL(RELEASES).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        try {
            JSONObject(c.inputStream.bufferedReader().readText()).getString("tag_name")
        } finally {
            c.disconnect()
        }
    } catch (e: Exception) {
        null
    }
}

private const val ALL_RELEASES = "https://api.github.com/repos/krtlx15/Capy-Core/releases?per_page=100&page="

/** Tum surumlerin toplam indirilme sayisi, alinamazsa null. */
private suspend fun downloadCount(): Long? = withContext(Dispatchers.IO) {
    try {
        var total = 0L
        for (page in 1..10) {
            val c = URL(ALL_RELEASES + page).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            val list = try {
                JSONArray(c.inputStream.bufferedReader().readText())
            } finally {
                c.disconnect()
            }
            for (i in 0 until list.length()) {
                val assets = list.getJSONObject(i).getJSONArray("assets")
                for (j in 0 until assets.length()) total += assets.getJSONObject(j).getLong("download_count")
            }
            if (list.length() < 100) break
        }
        total
    } catch (e: Exception) {
        null
    }
}

/** Ana menu kosesindeki indirme sayaci. */
@Composable
fun DownloadCounter(modifier: Modifier) {
    var count by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) { count = downloadCount() }
    val n = count ?: return
    Text(
        "⬇ CapyLauncher $n kez indirildi",
        color = C.gold2, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
        modifier = modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xE61C130C)).padding(horizontal = 10.dp, vertical = 6.dp)
    )
}

private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
private var percent by mutableStateOf<Int?>(null)
private var failed by mutableStateOf(false)

/** Yeni APK'yi uygulamanin icinde indirir ve Android kurulum ekranini acar. */
private fun downloadAndInstall(ctx: Context, tag: String) {
    if (percent != null) return
    percent = 0
    failed = false
    scope.launch {
        try {
            val dir = File(ctx.cacheDir, "update").apply { mkdirs() }
            val apk = File(dir, "CapyLauncher-$tag.apk")
            if (!apk.exists()) {
                dir.listFiles()?.forEach { it.delete() }
                val part = File(dir, "indiriliyor.tmp")
                val c = URL("$DOWNLOAD$tag/CapyLauncher.apk").openConnection() as HttpURLConnection
                c.connectTimeout = 15_000
                c.readTimeout = 30_000
                try {
                    val total = c.contentLengthLong
                    var got = 0L
                    c.inputStream.use { input ->
                        part.outputStream().use { out ->
                            val buf = ByteArray(1 shl 16)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                got += n
                                if (total > 0) percent = (got * 100 / total).toInt()
                            }
                        }
                    }
                    if (total > 0 && got != total) throw IOException("eksik dosya")
                } finally {
                    c.disconnect()
                }
                if (!part.renameTo(apk)) throw IOException("kaydedilemedi")
            }
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".provider", apk)
            withContext(Dispatchers.Main) {
                ctx.startActivity(
                    Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        } catch (e: Exception) {
            failed = true
        } finally {
            percent = null
        }
    }
}

/** Launcher bildirim kutusu: yeni surum varsa dikkat cekici gorunur, dokununca kurar. */
@Composable
fun UpdateBox(modifier: Modifier) {
    val ctx = LocalContext.current.applicationContext
    var checked by remember { mutableStateOf(false) }
    var tag by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        tag = latestTag()
        checked = true
    }
    val number = tag?.removePrefix("apk-")?.toIntOrNull()
    val newer = number != null && BuildConfig.CAPY_BUILD > 0 && number > BuildConfig.CAPY_BUILD
    val red = Color(0xFFFF3B30)
    val shape = RoundedCornerShape(16.dp)
    val mine = if (BuildConfig.CAPY_BUILD > 0) "apk-" + BuildConfig.CAPY_BUILD else "bilinmiyor"
    val latest = tag ?: if (checked) "alınamadı" else "…"
    Column(
        modifier.width(if (newer) 300.dp else 250.dp).clip(shape)
            .background(if (newer) Color(0xFA3A0D0A) else Color(0xE61C130C))
            .border(if (newer) 3.dp else 1.5.dp, if (newer) red else C.line, shape)
            .clickable(enabled = newer) { downloadAndInstall(ctx, tag!!) }
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (newer) {
            Text("❗❗❗", fontSize = 26.sp)
            Text("YENİ GÜNCELLEME VAR!", color = red, fontSize = 18.sp, fontWeight = FontWeight.Black)
        } else {
            Text(
                if (!checked) "Kontrol ediliyor…" else if (tag == null) "Şu an kontrol edilemedi" else "Launcher güncel ✓",
                color = C.cream, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold
            )
        }
        Text("Senin launcher sürümün: $mine", color = C.cream, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text("En son launcher sürümü: $latest", color = if (newer) C.gold2 else C.cream, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        if (newer) {
            val p = percent
            Text(
                if (p != null) "İndiriliyor %$p" else if (failed) "İndirilemedi, tekrar dokun" else "❗ GÜNCELLEMEK İÇİN DOKUN ❗",
                color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(top = 5.dp).clip(RoundedCornerShape(10.dp)).background(red).padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}
