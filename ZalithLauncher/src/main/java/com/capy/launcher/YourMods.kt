package com.capy.launcher

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Base64OutputStream
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.graphics.Color
import org.json.JSONObject
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

const val YOUR_MODS_TAB = "Sizin Modlarınız"

private class Pack(val file: String, val title: String, val info: String)

private val PACKS = listOf(
    Pack("Yusuf_mace_2D.zip", "Yusuf Mace 2D", "Doku paketi · krtlx_15"),
    Pack("Yusuf_mace_3D.zip", "Yusuf Mace 3D", "Doku paketi · krtlx_15"),
    Pack("Small_3D_Mace.zip", "Small 3D Mace", "Doku paketi · krtlx_15")
)

private fun icon(context: Context, pack: Pack) = try {
    ZipInputStream(context.assets.open("yourmods/" + pack.file)).use { zip ->
        generateSequence { zip.nextEntry }.firstOrNull { it.name == "pack.png" }
            ?.let { BitmapFactory.decodeStream(zip)?.asImageBitmap() }
    }
} catch (e: Exception) {
    null
}

private const val OLD_LIST = "https://api.github.com/repos/krtlx15/CapyLauncher/contents/yourmods"
private const val MODS_LIST = "https://api.github.com/repos/krtlx15/CapyMods/contents"
private const val MAX_UPLOAD = 25L * 1024 * 1024

private class Shared(val name: String, val size: Long, val url: String) {
    val folder = when {
        name.endsWith(".jar", true) -> "mods"
        name.contains("shader", true) -> "shaderpacks"
        else -> "resourcepacks"
    }
}

/** Yukleme anahtari yalnizca sahibinin cihazinda, yedege girmeyen klasorde durur. */
private fun tokenFile(context: Context) = File(context.noBackupFilesDir, "capy_upload")

private fun savedToken(context: Context) = runCatching { tokenFile(context).readText().trim() }.getOrDefault("")

private fun github(url: String, token: String): HttpURLConnection {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 10_000
    c.readTimeout = 30_000
    c.useCaches = false
    c.setRequestProperty("Accept", "application/vnd.github+json")
    if (token.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer $token")
    return c
}

/** Klasor listesi; depo bos veya yoksa bos liste, baglanti yoksa son alinan liste. */
private fun listing(context: Context, url: String, cache: String, token: String): JSONArray? {
    val saved = File(context.filesDir, cache)
    val text = runCatching {
        val c = github(url, token)
        try {
            if (c.responseCode == 404) "[]"
            else c.inputStream.bufferedReader().readText().also { saved.writeText(it) }
        } finally {
            c.disconnect()
        }
    }.getOrNull() ?: runCatching { saved.readText() }.getOrNull() ?: return null
    return runCatching { JSONArray(text) }.getOrNull()
}

private fun sharedFiles(context: Context): List<Shared>? {
    val token = savedToken(context)
    val lists = listOfNotNull(
        listing(context, MODS_LIST, "capymods.json", token),
        listing(context, OLD_LIST, "yourmods.json", "")
    )
    if (lists.isEmpty()) return null
    return lists.flatMap { list -> List(list.length()) { list.getJSONObject(it) } }
        .filter { it.getString("name").let { n -> n.endsWith(".jar", true) || n.endsWith(".zip", true) } }
        .map { Shared(it.getString("name"), it.getLong("size"), it.getString("download_url")) }
        .distinctBy { it.name }
}

private fun displayName(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: throw RuntimeException("dosya adı okunamadı")

/** Secilen dosyayi CapyMods deposuna ekler; ayni adli dosya varsa uzerine yazar. */
private fun upload(context: Context, uri: Uri): String {
    val token = savedToken(context)
    val name = displayName(context, uri).replace(Regex("[^A-Za-z0-9._+()\\[\\] -]"), "_")
    if (!name.endsWith(".jar", true) && !name.endsWith(".zip", true)) throw RuntimeException("yalnızca .jar veya .zip")
    val body = File(context.cacheDir, "upload.json")
    val url = "$MODS_LIST/" + Uri.encode(name)
    try {
        val old = github(url, token).run {
            try {
                if (responseCode == 200) JSONObject(inputStream.bufferedReader().readText()).getString("sha") else null
            } finally {
                disconnect()
            }
        }
        body.outputStream().use { out ->
            val head = JSONObject().put("message", "Add $name")
            if (old != null) head.put("sha", old)
            out.write((head.toString().dropLast(1) + ",\"content\":\"").toByteArray())
            val encoded = Base64OutputStream(out, Base64.NO_WRAP or Base64.NO_CLOSE)
            var total = 0L
            (context.contentResolver.openInputStream(uri) ?: throw RuntimeException("dosya açılamadı")).use { input ->
                val buffer = ByteArray(65536)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > MAX_UPLOAD) throw RuntimeException("dosya 25 MB'den büyük")
                    encoded.write(buffer, 0, n)
                }
            }
            encoded.close()
            out.write("\"}".toByteArray())
        }
        val c = github(url, token)
        try {
            c.requestMethod = "PUT"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setFixedLengthStreamingMode(body.length())
            c.outputStream.use { out -> body.inputStream().use { it.copyTo(out) } }
            when (c.responseCode) {
                200, 201 -> Unit
                401, 403, 404 -> throw RuntimeException("anahtar geçersiz veya CapyMods deposuna izni yok")
                else -> throw RuntimeException("GitHub hatası " + c.responseCode)
            }
        } finally {
            c.disconnect()
        }
    } finally {
        body.delete()
    }
    return name
}

private fun downloadShared(file: Shared, target: File) {
    target.parentFile?.mkdirs()
    val part = File(target.path + ".part")
    try {
        Modrinth.fetchTo(file.url, part)
        if (part.length() != file.size) throw RuntimeException("dosya eksik indi")
        target.delete()
        if (!part.renameTo(target)) throw RuntimeException("kaydedilemedi")
    } finally {
        part.delete()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SharedList(st: AppState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cur = st.cur()
    val dir = st.instanceDir(cur.name)
    val modded = cur.loader in listOf("Fabric", "Quilt", "Forge", "NeoForge")
    var files by remember { mutableStateOf<List<Shared>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }
    var token by remember { mutableStateOf(savedToken(ctx)) }
    var askToken by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var uploading by remember { mutableStateOf(false) }
    LaunchedEffect(tick) {
        files = withContext(Dispatchers.IO) { sharedFiles(ctx) }
        loading = false
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            uploading = true
            scope.launch {
                try {
                    val name = withContext(Dispatchers.IO) { upload(ctx, uri) }
                    toast(ctx, "Eklendi: $name")
                } catch (e: Exception) {
                    toast(ctx, "Yüklenemedi: " + e.message)
                }
                uploading = false
                tick++
            }
        }
    }
    Text(
        "krtlx_15 paylaşımları", color = C.gold2, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.combinedClickable(onClick = {}, onLongClick = { typed = ""; askToken = true })
    )
    Text("Doğrulanmış, oyunu iyileştiren modunu burada paylaşmak istersen krtlx_15'e (Instagram) danış.", color = C.cream, fontSize = 13.sp)
    if (token.isNotEmpty()) {
        CapyBtn(if (uploading) "Yükleniyor…" else "+ Mod / paket ekle", Modifier.fillMaxWidth(), primary = true, enabled = !uploading, fontSize = 14) {
            picker.launch(arrayOf("*/*"))
        }
    }
    if (askToken) {
        AlertDialog(
            onDismissRequest = { askToken = false },
            containerColor = Color(0xFF2D2016),
            title = { Text("Yükleme anahtarı", color = C.cream, fontWeight = FontWeight.ExtraBold) },
            text = { CapyField(typed, { typed = it.trim() }, "github_pat_…", Modifier.fillMaxWidth()) },
            confirmButton = {
                CapyBtn("Kaydet", primary = true, enabled = typed.isNotEmpty()) {
                    tokenFile(ctx).writeText(typed)
                    token = typed
                    askToken = false
                }
            },
            dismissButton = {
                CapyBtn(if (token.isEmpty()) "Kapat" else "Anahtarı sil") {
                    tokenFile(ctx).delete()
                    token = ""
                    askToken = false
                }
            }
        )
    }
    Text("Dosya adındaki sürüm seçili sürümüne uymuyorsa oyun açılmayabilir.", color = C.mute, fontSize = 12.sp)
    val list = files
    if (loading) Text("Yükleniyor…", color = C.mute, fontSize = 13.sp)
    else if (list == null) Text("Liste alınamadı. İnternetini kontrol et.", color = C.bad, fontSize = 13.sp)
    else if (list.isEmpty()) Text("Henüz paylaşım yok.", color = C.mute, fontSize = 13.sp)
    for (file in list.orEmpty()) {
        val target = File(dir, file.folder + "/" + file.name)
        val installed = remember(tick, target.path) { target.isFile && target.length() == file.size }
        val usable = file.folder != "mods" || modded
        Row(Modifier.fillMaxWidth().card(14).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(file.name.substringBeforeLast('.'), color = C.cream, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                val type = when (file.folder) { "mods" -> "Mod"; "shaderpacks" -> "Shader"; else -> "Doku paketi" }
                Text(type + " · " + (file.size / 1024) + " KB", color = C.mute, fontSize = 11.sp)
            }
            CapyBtn(
                if (busy == file.name) "İniyor…" else if (installed) "✓ Kurulu" else "İndir",
                primary = !installed, enabled = !installed && busy == null && usable, fontSize = 13
            ) {
                busy = file.name
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { downloadShared(file, target) }
                        toast(ctx, "Kuruldu: " + cur.name)
                    } catch (e: Exception) {
                        toast(ctx, "Kurulamadı: " + e.message)
                    }
                    busy = null
                    tick++
                }
            }
        }
    }
}

/** Launcher'la birlikte gelen paketler; dokununca secili instance'a kurulur. */
@Composable
fun YourModsList(st: AppState, modifier: Modifier) {
    val ctx = LocalContext.current
    val cur = st.cur()
    var tick by remember { mutableStateOf(0) }
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SharedList(st)
        Text("1.21.11 ve üstü için", color = C.gold2, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        Text("Kurduktan sonra oyunda Ayarlar → Kaynak Paketleri'nden aç.", color = C.mute, fontSize = 12.sp)
        for (pack in PACKS) {
            val target = File(st.instanceDir(cur.name), "resourcepacks/" + pack.file)
            val installed = remember(tick, cur.name) { target.isFile }
            val image = remember(pack.file) { icon(ctx, pack) }
            Row(Modifier.fillMaxWidth().card(14).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (image != null) {
                    Image(image, null, Modifier.size(52.dp), filterQuality = FilterQuality.None)
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(pack.title, color = C.cream, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Text(pack.info + " · 1.21.11 ve üstü", color = C.mute, fontSize = 11.sp)
                }
                CapyBtn(if (installed) "✓ Kurulu" else "İndir", primary = !installed, enabled = !installed, fontSize = 13) {
                    try {
                        target.parentFile?.mkdirs()
                        ctx.assets.open("yourmods/" + pack.file).use { input -> target.outputStream().use { input.copyTo(it) } }
                        toast(ctx, pack.title + " kuruldu: " + cur.name)
                        tick++
                    } catch (e: Exception) {
                        toast(ctx, "Kurulamadı: " + e.message)
                    }
                }
            }
        }
    }
}
