package com.capy.launcher

import android.content.Context
import android.graphics.BitmapFactory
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

private const val SHARED = "https://api.github.com/repos/krtlx15/CapyLauncher/contents/yourmods"

private class Shared(val name: String, val size: Long, val url: String) {
    val folder = when {
        name.endsWith(".jar", true) -> "mods"
        name.contains("shader", true) -> "shaderpacks"
        else -> "resourcepacks"
    }
}

/** Depodaki yourmods klasorundeki dosyalar. Internet yoksa son alinan liste kullanilir. */
private fun sharedFiles(context: Context): List<Shared>? {
    val saved = File(context.filesDir, "yourmods.json")
    val text = runCatching {
        val c = URL(SHARED).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        try {
            c.inputStream.bufferedReader().readText().also { saved.writeText(it) }
        } finally {
            c.disconnect()
        }
    }.getOrNull() ?: runCatching { saved.readText() }.getOrNull() ?: return null
    return runCatching {
        val list = JSONArray(text)
        List(list.length()) { list.getJSONObject(it) }
            .filter { it.getString("name").let { n -> n.endsWith(".jar", true) || n.endsWith(".zip", true) } }
            .map { Shared(it.getString("name"), it.getLong("size"), it.getString("download_url")) }
    }.getOrNull()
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
    LaunchedEffect(Unit) {
        files = withContext(Dispatchers.IO) { sharedFiles(ctx) }
        loading = false
    }
    Text("krtlx_15 paylaşımları", color = C.gold2, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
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
