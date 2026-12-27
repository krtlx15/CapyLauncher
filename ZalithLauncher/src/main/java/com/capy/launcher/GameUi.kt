package com.capy.launcher

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.BoxWithConstraints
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
private fun MenuItem(label: String, modifier: Modifier, color: Color = C.cream, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier.height(64.dp).clip(shape).background(Color(0xFF3A2A1B)).border(1.5.dp, C.line, shape)
            .clickable(onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = color, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
    }
}

/** Oyun icindeki Capy menusu (sagdan kayarak gelir). */
@OptIn(ExperimentalAnimationApi::class)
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
    val shown = remember { MutableTransitionState(false) }
    shown.targetState = visible
    if (!shown.currentState && !shown.targetState) return
    var page by remember { mutableStateOf(MenuPage.MAIN) }
    val layouts = remember {
        (PathManager.DIR_CONTROL_LAYOUTS.listFiles() ?: emptyArray())
            .filter { it.isFile && it.name.endsWith(".json") }.sortedBy { it.name }
    }
    // ayarlarda arka plan kararmaz: cozunurluk degisikligi hemen gorulsun
    val dim = if (page == MenuPage.SETTINGS) Color.Transparent else Color(0x66000000)
    AnimatedVisibility(visibleState = shown, enter = fadeIn(tween(180)), exit = fadeOut(tween(220))) {
    val motion = this
    BoxWithConstraints(Modifier.fillMaxSize().background(dim).blockTouches(onClose)) {
        // ana uygulamadaki gibi 1000dp genislige gore olceklenir
        val base = LocalDensity.current
        val scale = (maxWidth.value / 1000f).coerceIn(0.7f, 2.5f)
        CompositionLocalProvider(LocalDensity provides Density(base.density * scale, base.fontScale)) {
        val shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
        val slide = with(motion) {
            Modifier.animateEnterExit(
                enter = slideInHorizontally(spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)) { it },
                exit = slideOutHorizontally(tween(200)) { it }
            )
        }
        Column(
            slide.align(Alignment.CenterEnd)
                .width(if (page == MenuPage.MAIN) 340.dp else 440.dp)
                .fillMaxHeight()
                .clip(shape)
                .background(Color(0xF21C130C)).border(2.dp, C.gold, shape)
                .blockTouches().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                    Text("Capy Menü", color = C.gold2, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                    MenuItem("▶  Oyuna dön", Modifier.fillMaxWidth(), C.gold2, onClose)
                    MenuItem("Oyun ayarları", Modifier.fillMaxWidth()) { page = MenuPage.SETTINGS }
                    MenuItem("Tuşları düzenle", Modifier.fillMaxWidth()) { onClose(); onEditKeys() }
                    MenuItem("Oyun günlüğü", Modifier.fillMaxWidth()) { onClose(); onLog() }
                    MenuItem("Oyunu zorla kapat", Modifier.fillMaxWidth(), C.bad) { onClose(); onForceClose() }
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
