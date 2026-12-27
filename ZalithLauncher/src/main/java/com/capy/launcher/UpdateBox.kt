package com.capy.launcher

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

/** Launcher bildirim kutusu: yeni surum varsa dokununca indirir. */
@Composable
fun UpdateBox(modifier: Modifier) {
    val ctx = LocalContext.current
    var checked by remember { mutableStateOf(false) }
    var tag by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        tag = latestTag()
        checked = true
    }
    val number = tag?.removePrefix("apk-")?.toIntOrNull()
    val newer = number != null && BuildConfig.CAPY_BUILD > 0 && number > BuildConfig.CAPY_BUILD
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.width(250.dp).clip(shape).background(Color(0xE61C130C))
            .border(1.5.dp, if (newer) C.gold else C.line, shape)
            .clickable(enabled = newer) { openUrl(ctx, "$DOWNLOAD$tag/CapyLauncher.apk") }
            .padding(12.dp)
    ) {
        Text("🔔 Bildirimler", color = C.mute, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text(
            when {
                newer -> "Güncel sürüm geldi!"
                !checked -> "Kontrol ediliyor…"
                tag == null -> "Şu an kontrol edilemedi"
                else -> "Launcher güncel ✓"
            },
            color = if (newer) C.gold2 else C.cream, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold
        )
        if (newer) Text("Güncellemek için dokun", color = C.cream, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
