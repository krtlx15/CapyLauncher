package com.capy.launcher

import com.jakewharton.processphoenix.ProcessPhoenix
import kotlin.math.min
import kotlin.math.max
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.BiasAlignment
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.path.PathManager
import com.movtery.zalithlauncher.setting.ControlSettings
import com.movtery.zalithlauncher.setting.GameUiSettings
import com.movtery.zalithlauncher.setting.RendererSettings
import com.movtery.zalithlauncher.setting.enums.MouseControlMode
import kotlinx.coroutines.delay
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import java.io.File
import kotlin.math.roundToInt

fun snapResolution(v: Int): Int = ((v / 5f).roundToInt() * 5).coerceIn(50, 150)

/** Fare tusunun hemen solundaki kucuk ayar dugmesi. */
@Composable
fun CapyMenuButton(modifier: Modifier, onClick: () -> Unit) {
    val opacity by GameUiSettings.controlsOpacity.flow.collectAsState()
    val shape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)
    Box(
        modifier.focusProperties { canFocus = false }
            .alpha(opacity.coerceIn(0, 100) / 100f).width(72.dp).height(26.dp).clip(shape)
            .background(Color(0x8C000000)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text("⚙", color = Color.White, fontSize = 16.sp)
    }
}

private enum class MenuPage { MAIN, SETTINGS }

@Composable
private fun MenuItem(label: String, color: Color = C.cream, onClick: () -> Unit) {
    Text(
        label, color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0x12FFFFFF))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp)
    )
}

/** Oyun icindeki Capy menusu (sagdan acilir). */
@Composable
fun CapyGameMenu(
    visible: Boolean,
    currentLayout: File?,
    onClose: () -> Unit,
    onLog: () -> Unit,
    onForceClose: () -> Unit,
    onResolution: () -> Unit,
    onLayout: (File) -> Unit,
    onEditKeys: () -> Unit
) {
    if (!visible) return
    var page by remember { mutableStateOf(MenuPage.MAIN) }
    val layouts = remember {
        (PathManager.DIR_CONTROL_LAYOUTS.listFiles() ?: emptyArray())
            .filter { it.isFile && it.name.endsWith(".json") }.sortedBy { it.name }
    }
    // ayarlarda arka plan kararmaz: cozunurluk degisikligi hemen gorulsun
    val dim = if (page == MenuPage.SETTINGS) Color.Transparent else Color(0x66000000)
    Box(Modifier.fillMaxSize().background(dim).blockTouches(onClose)) {
        // menu biraz kucultulur ve ustten sarkar
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density * 0.85f, base.fontScale)) {
        Column(
            Modifier.align(Alignment.TopEnd).padding(end = 8.dp, bottom = 24.dp)
                .width(if (page == MenuPage.MAIN) 210.dp else 320.dp)
                .clip(RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp))
                .background(Color(0xF21C130C)).blockTouches().verticalScroll(rememberScrollState()).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (page != MenuPage.MAIN) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Oyun ayarları",
                        color = C.gold2, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f)
                    )
                    CapyBtn("Geri", fontSize = 13) { page = MenuPage.MAIN }
                }
            }
            when (page) {
                MenuPage.MAIN -> {
                    MenuItem("Oyuna dön", C.gold2, onClose)
                    MenuItem("Oyun ayarları") { page = MenuPage.SETTINGS }
                    MenuItem("Tuşları düzenle") { onClose(); onEditKeys() }
                    MenuItem("Oyun günlüğü") { onClose(); onLog() }
                    MenuItem("Oyunu zorla kapat", C.bad) { onClose(); onForceClose() }
                }
                MenuPage.SETTINGS -> {
                    SliderRow("Çözünürlük", "", snapResolution(RendererSettings.resolutionRatio.getValue()), 50, 150, "%", step = 5) {
                        RendererSettings.resolutionRatio.save(it)
                        onResolution()
                    }
                    SliderRow("Tuş görünürlüğü", "0 yaparsan tuşlar görünmez ama çalışır.", GameUiSettings.controlsOpacity.getValue(), 0, 100, "%", step = 5) { GameUiSettings.controlsOpacity.save(it) }
                    SliderRow("Kamera hızı", "", ControlSettings.mouseCaptureSensitivity.getValue(), 25, 300, "%", step = 5) { ControlSettings.mouseCaptureSensitivity.save(it) }
                    SliderRow("İmleç hızı", "", ControlSettings.cursorSensitivity.getValue(), 25, 300, "%", step = 5) { ControlSettings.cursorSensitivity.save(it) }
                    SliderRow("İmleç boyutu", "", ControlSettings.mouseSize.getValue(), 10, 50, "") { ControlSettings.mouseSize.save(it) }
                    SwitchRow("İmleci kaydırarak kullan", "Menülerde parmağını kaydırınca imleç hareket eder.", ControlSettings.mouseControlMode.getValue() == MouseControlMode.SLIDE) {
                        ControlSettings.mouseControlMode.save(if (it) MouseControlMode.SLIDE else MouseControlMode.CLICK)
                    }
                    SwitchRow("Dokunma hareketleri", "Ekrana dokun: koy. Basılı tut: kır.", ControlSettings.gestureControl.getValue()) { ControlSettings.gestureControl.save(it) }
                    SliderRow("Uzun basma süresi", "", ControlSettings.gestureLongPressDelay.getValue(), 100, 1000, "ms", step = 50) {
                        ControlSettings.gestureLongPressDelay.save(it)
                        ControlSettings.mouseLongPressDelay.save(it)
                    }
                    SwitchRow("Jiroskop", "Cihazı çevirerek bak.", ControlSettings.gyroscopeControl.getValue()) { ControlSettings.gyroscopeControl.save(it) }
                    SliderRow("Jiroskop hızı", "", ControlSettings.gyroscopeSensitivity.getValue(), 25, 300, "%", step = 5) { ControlSettings.gyroscopeSensitivity.save(it) }
                    if (layouts.size > 1) {
                        PickRow("Kontrol düzeni", "", layouts.map { it.name to it.nameWithoutExtension.removePrefix("capy_") }, currentLayout?.name.orEmpty()) { name ->
                            layouts.firstOrNull { it.name == name }?.let(onLayout)
                        }
                    }
                    CapyBtn("Tamam", Modifier.fillMaxWidth(), primary = true, onClick = onClose)
                }
            }
        }
        }
    }
}

/** Tus editoru, oyunun uzerinde. */
@Composable
fun CapyInGameEditor(currentLayout: File?, onDone: (File?) -> Unit) {
    val context = LocalContext.current
    val st = remember {
        AppState(context, inGame = true).also { s ->
            val name = currentLayout?.name.orEmpty()
            if (name.startsWith("capy_")) s.loadLayout(name.removePrefix("capy_").removeSuffix(".json"))
        }
    }
    // kaydedilmeden cikildiysa dosya olmayabilir: o zaman eski duzen kalir
    val done = { onDone(st.gameLayoutFile().takeIf { it.exists() } ?: currentLayout) }
    val nav = remember { Nav({ done() }, { done() }, { done() }, { done() }) }
    Box(Modifier.fillMaxSize().blockTouches()) { ControlScreen(st, nav) }
}

/** Cozunurluk secenekleri: beser beser. */
val RESOLUTIONS: List<Pair<String, String>> = (50..150 step 5).map { it.toString() to "%$it" }

/** Dokunuslar arkadaki oyuna gecmesin. */
@Composable
private fun Modifier.blockTouches(onClick: () -> Unit = {}): Modifier =
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)

/** Oyun ilk kareyi cizene kadar gorunen Capy ekrani. */
@Composable
fun CapyGameLoading(version: String, ready: Boolean, onDone: () -> Unit) {
    var percent by remember { mutableStateOf(0f) }
    val done by rememberUpdatedState(onDone)
    val context = LocalContext.current
    // acilmayan oyun beklenmeden ana menuye donulur
    LaunchedEffect(ready) {
        if (ready) return@LaunchedEffect
        val log = CapyCrash.logFile(context) ?: return@LaunchedEffect
        val begin = System.currentTimeMillis()
        while (true) {
            delay(5_000)
            val now = System.currentTimeMillis()
            val elapsed = now - begin
            val silent = elapsed > 90_000 && now - log.lastModified() > 180_000
            if (!silent && elapsed < 480_000) continue
            if ("Sound engine started" in CapyCrash.tail(log)) {
                done()
            } else {
                CapyCrash.record(context, log, "Oyun çok uzun süre açılmadı.")
                ProcessPhoenix.triggerRebirth(context)
            }
            break
        }
    }
    LaunchedEffect(ready) {
        while (percent < 100f) {
            percent = if (ready) min(100f, percent + 8f)
            else if (percent < 90f) percent + max(0.4f, (92f - percent) * 0.05f)
            else min(99f, percent + 0.05f)
            delay(if (ready) 25L else 80L)
        }
        delay(150)
        done()
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF140D08)).blockTouches()) {
        CapyLoadingVideo(Modifier.fillMaxSize())
        Column(
            Modifier.align(BiasAlignment(0f, 0.35f)),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xB3140D08)).padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Oyun açılıyor  %" + percent.toInt(), color = C.cream, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                LinearProgressIndicator(
                    progress = { percent / 100f },
                    modifier = Modifier.width(360.dp).height(10.dp),
                    color = C.gold, trackColor = Color(0xFF3A2A1B)
                )
                Text(version, color = C.mute, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
