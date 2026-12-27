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
import java.io.File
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

/** Launcher'la birlikte gelen paketler; dokununca secili instance'a kurulur. */
@Composable
fun YourModsList(st: AppState, modifier: Modifier) {
    val ctx = LocalContext.current
    val cur = st.cur()
    var tick by remember { mutableStateOf(0) }
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
