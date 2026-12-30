package com.capy.launcher

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Locale

// ---------------- MODLAR: arama, proje sayfasi, kurulu dosyalar ----------------

private enum class Kind(val label: String, val api: String, val folder: String) {
    MOD("Modlar", "mod", "mods"),
    PACK("Kaynak Paketleri", "resourcepack", "resourcepacks"),
    SHADER("Shader'lar", "shader", "shaderpacks")
}

private const val INSTALLED_TAB = "Kurulu"

private val SORTS = listOf(
    "relevance" to "İlgili", "downloads" to "En çok indirilen", "follows" to "En çok takip edilen",
    "newest" to "Yeni", "updated" to "Güncellenen"
)

private val CATEGORIES = mapOf(
    Kind.MOD to listOf(
        "optimization" to "Performans", "utility" to "Araçlar", "adventure" to "Macera", "decoration" to "Dekorasyon",
        "equipment" to "Ekipman", "food" to "Yemek", "library" to "Kütüphane", "magic" to "Büyü", "mobs" to "Yaratıklar",
        "storage" to "Depolama", "technology" to "Teknoloji", "worldgen" to "Dünya üretimi"
    ),
    Kind.PACK to listOf(
        "16x" to "16x", "32x" to "32x", "64x" to "64x", "combat" to "Savaş", "simplistic" to "Sade",
        "realistic" to "Gerçekçi", "vanilla-like" to "Vanilla tarzı", "gui" to "Arayüz"
    ),
    Kind.SHADER to listOf(
        "potato" to "Patates cihaz", "low" to "Düşük", "medium" to "Orta", "high" to "Yüksek",
        "cartoon" to "Çizgi film", "realistic" to "Gerçekçi", "vanilla-like" to "Vanilla tarzı"
    )
)

/** Indirmeler ekran kapansa da surer. Deger: dugmede gorunen yazi. */
private val jobs = mutableStateMapOf<String, String>()
private var installTick by mutableStateOf(0)
private val installScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** Hangi projenin hangi dosyayla kuruldugu (tekrar kurulunca eski dosya silinsin diye). */
private object Installed {
    private fun index(inst: File) = File(inst, "capy_mods.json")

    @Synchronized
    private fun read(inst: File): JSONObject = runCatching { JSONObject(index(inst).readText()) }.getOrElse { JSONObject() }

    fun has(inst: File, id: String, folder: String): Boolean {
        val name = read(inst).optString(folder + "/" + id, "")
        return name.isNotBlank() && (File(inst, "$folder/$name").isFile || File(inst, "$folder/$name.disabled").isFile)
    }

    @Synchronized
    fun put(inst: File, id: String, folder: String, name: String) {
        val json = read(inst)
        val old = json.optString("$folder/$id", "")
        if (old.isNotBlank() && old != name) {
            File(inst, "$folder/$old").delete()
            File(inst, "$folder/$old.disabled").delete()
        }
        File(inst, "$folder/$name.disabled").delete()
        index(inst).writeText(json.put("$folder/$id", name).toString())
    }
}

/** Secili surume uyan en yeni kararli dosya, yoksa en yeni dosya. */
private fun best(list: List<Modrinth.Ver>) = list.firstOrNull { it.type == "release" } ?: list.firstOrNull()

private fun fetchInto(cache: File, inst: File, folder: String, id: String, v: Modrinth.Ver, progress: (Int) -> Unit) {
    if (v.url.isBlank()) throw RuntimeException("Bu dosya dışarıdan indirmeye kapalı")
    val tmp = File(cache, v.filename)
    try {
        Modrinth.fetchTo(v.url, tmp, progress)
        val dir = File(inst, folder).apply { mkdirs() }
        tmp.copyTo(File(dir, v.filename), true)
        Installed.put(inst, id, folder, v.filename)
    } finally {
        tmp.delete()
    }
}

/** Projeyi ve zorunlu kutuphanelerini kurar. [chosen] verilmezse uygun en yeni dosya secilir. */
private fun install(ctx: Context, inst: File, folder: String, hit: Hit, mc: String, loader: String?, chosen: Modrinth.Ver?) {
    val key = inst.path + "|" + hit.id
    if (jobs.containsKey(key)) return
    jobs[key] = "Bakılıyor…"
    val app = ctx.applicationContext
    installScope.launch {
        var message: String
        try {
            val v = chosen ?: best(Modrinth.versions(hit.id, mc, loader)) ?: throw RuntimeException("Bu sürüme uygun dosya yok")
            fetchInto(app.cacheDir, inst, folder, hit.id, v) { jobs[key] = "İniyor %$it" }
            val seen = hashSetOf(hit.id)
            val queue = ArrayDeque(v.deps)
            var extra = 0
            var missing = 0
            while (queue.isNotEmpty()) {
                val id = queue.removeFirst()
                if (!seen.add(id) || Installed.has(inst, id, folder)) continue
                jobs[key] = "Kütüphane…"
                try {
                    val dep = best(Modrinth.versions(id, mc, loader))
                    if (dep == null) missing++ else {
                        fetchInto(app.cacheDir, inst, folder, id, dep) {}
                        queue.addAll(dep.deps)
                        extra++
                    }
                } catch (e: Exception) {
                    missing++
                }
            }
            message = hit.title + " kuruldu" + (if (extra > 0) " (+$extra kütüphane)" else "") +
                (if (missing > 0) ". $missing kütüphane indirilemedi!" else "")
        } catch (e: Exception) {
            message = "Kurulamadı: " + e.message
        }
        jobs.remove(key)
        installTick++
        withContext(Dispatchers.Main) { toast(app, message) }
    }
}

private fun short(n: Long): String = when {
    n >= 1_000_000 -> String.format(Locale.US, "%.1fM", n / 1_000_000.0)
    n >= 1_000 -> String.format(Locale.US, "%.1fB", n / 1_000.0)
    else -> n.toString()
}

private fun day(iso: String): String = iso.take(10).split("-").reversed().joinToString(".")

@Composable
private fun Pill(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text, color = if (on) Color(0xFF2A1A08) else C.cream, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) C.gold else Color(0xFF2D2016))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

@Composable
private fun Tag(text: String) {
    Text(
        text, color = C.mute, fontSize = 10.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x22FFFFFF)).padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

@Composable
private fun SideRow(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text, color = if (on) C.gold2 else C.cream, fontSize = 13.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(if (on) C.gold.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 7.dp)
    )
}

@Composable
private fun Drop(text: String, options: List<Pair<String, String>>, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        CapyBtn("$text  ▾", Modifier.fillMaxWidth(), fontSize = 13) { open = true }
        DropdownMenu(open, { open = false }, Modifier.background(C.cardTop).heightIn(max = 320.dp)) {
            for ((value, label) in options) {
                DropdownMenuItem(
                    text = { Text(label, color = C.cream, fontWeight = FontWeight.Bold) },
                    onClick = { open = false; onPick(value) }
                )
            }
        }
    }
}

/** Kur dugmesi: indiriliyorsa ilerleme, kuruluysa isaret gosterir. */
@Composable
private fun InstallBtn(inst: File, id: String, folder: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val busy = jobs[inst.path + "|" + id]
    val tick = installTick
    val has = remember(tick, inst, id) { Installed.has(inst, id, folder) }
    CapyBtn(
        busy ?: if (has) "✓ Kurulu" else "⬇ Kur", modifier,
        primary = !has && busy == null, enabled = enabled && !has && busy == null, fontSize = 13, onClick = onClick
    )
}

@Composable
fun ModsScreen(st: AppState, nav: Nav) {
    val ctx = LocalContext.current
    val cur = st.cur()
    val inst = st.instanceDir(cur.name)
    val modded = cur.loader in listOf("Fabric", "Quilt", "Forge", "NeoForge")

    var tab by remember { mutableStateOf(Kind.MOD.label) }
    val kind = Kind.values().firstOrNull { it.label == tab }
    var q by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf("relevance") }
    var category by remember { mutableStateOf<String?>(null) }
    var mc by remember(cur.name) { mutableStateOf(cur.version) }
    var loaderSel by remember(cur.name) { mutableStateOf(if (modded) cur.loader.lowercase() else "") }
    var mcList by remember { mutableStateOf(listOf(cur.version)) }
    var project by remember { mutableStateOf<Hit?>(null) }

    val results = remember { mutableStateOf<List<Hit>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var more by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf(0) }
    var retry by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    val loader = if (kind == Kind.MOD) loaderSel.ifBlank { null } else null

    LaunchedEffect(Unit) {
        val release = Regex("^\\d+\\.\\d+(\\.\\d+)?$")
        val live = runCatching { withContext(Dispatchers.IO) { Modrinth.mcVersions() } }.getOrNull()
        if (live != null) st.setS("mcv_cache", live.joinToString(",") { it.first + ":" + it.second })
        val all = live ?: st.getS("mcv_cache", "").split(",").mapNotNull { x ->
            x.split(":").let { if (it.size == 2) it[0] to it[1] else null }
        }
        mcList = (listOf(cur.version) + all.filter { it.second == "release" && release.matches(it.first) }.map { it.first }).distinct()
    }

    LaunchedEffect(kind, q, sort, category, mc, loader, retry) {
        if (kind == null) return@LaunchedEffect
        results.value = emptyList()
        err = null
        loading = true
        page = 0
        if (q.isNotBlank()) delay(450) // yazarken her harfte arama yapilmaz
        try {
            val r = withContext(Dispatchers.IO) { Modrinth.search(q, kind.api, mc, loader, category, sort, 0) }
            results.value = r
            more = r.size == 20
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            err = "Bağlanılamadı. İnternetini kontrol et."
        }
        loading = false
    }

    fun loadMore() {
        if (kind == null || loading) return
        loading = true
        val next = page + 1
        val asked = listOf(kind, q, sort, category, mc, loader)
        scope.launch {
            val r = runCatching { withContext(Dispatchers.IO) { Modrinth.search(q, kind.api, mc, loader, category, sort, next * 20) } }.getOrNull()
            // beklerken filtre degistiyse eski sayfa eklenmez
            if (asked == listOf(Kind.values().firstOrNull { it.label == tab }, q, sort, category, mc, if (kind == Kind.MOD) loaderSel.ifBlank { null } else null)) {
                if (r != null) {
                    results.value = (results.value + r).distinctBy { it.id }
                    page = next
                    more = r.size == 20
                } else toast(ctx, "Devamı yüklenemedi")
                loading = false
            }
        }
    }

    val canInstall = cur.version.isNotBlank() && (kind != Kind.MOD || modded)
    BackHandler(project != null) { project = null }

    Shell("mods", "Modlar", "Modrinth'ten · kurulum yeri: " + cur.name, false, nav, st) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val open = project
            if (open != null && kind != null) {
                ProjectPage(open, kind, inst, mc, loader, canInstall) { project = null }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (t in Kind.values().map { it.label } + INSTALLED_TAB) {
                        Pill(t, t == tab) { tab = t; category = null }
                    }
                }
                if (kind == null) InstalledList(st, inst, nav, Modifier.weight(1f).fillMaxWidth())
                else Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    // SOL: filtreler
                    Column(
                        Modifier.width(190.dp).fillMaxHeight().card(14).verticalScroll(rememberScrollState()).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Label("Oyun sürümü")
                        Drop(mc.ifBlank { "Hepsi" }, listOf("" to "Hepsi") + mcList.filter { it.isNotBlank() }.map { it to it }, Modifier.fillMaxWidth()) { mc = it }
                        if (kind == Kind.MOD) {
                            Spacer(Modifier.height(4.dp))
                            Label("Yükleyici")
                            for (l in listOf("fabric", "forge", "neoforge", "quilt")) {
                                SideRow(loaderName(l), loaderSel == l) { loaderSel = if (loaderSel == l) "" else l }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Label("Kategori")
                        for ((id, name) in CATEGORIES.getValue(kind)) {
                            SideRow(name, category == id) { category = if (category == id) null else id }
                        }
                    }
                    // SAG: arama ve sonuclar
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CapyField(q, { q = it }, kind.label + " içinde ara…", Modifier.weight(1f))
                            Drop(SORTS.first { it.first == sort }.second, SORTS, Modifier.width(200.dp)) { sort = it }
                        }
                        if (!canInstall) Text("Bu sürümde mod çalışmaz. Ana menüden Fabric/Forge sürümü seç.", color = C.bad, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        else if (kind == Kind.MOD && (mc != cur.version || loaderSel != cur.loader.lowercase())) {
                            Text("Dikkat: filtre, seçili sürümden farklı. Kurduğun mod çalışmayabilir.", color = C.bad, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        if (err != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(err ?: "", color = C.bad, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            CapyBtn("Tekrar dene", fontSize = 12) { retry++ }
                        }
                        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (h in results.value) key(h.id) {
                                Row(Modifier.fillMaxWidth().card(14).clickable { project = h }.padding(12.dp)) {
                                    NetIcon(h.icon, 68)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(verticalAlignment = Alignment.Bottom) {
                                            Text(h.title, color = C.cream, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                                            if (h.author.isNotBlank()) Text("  yapan: " + h.author, color = C.mute, fontSize = 11.sp, maxLines = 1)
                                        }
                                        Text(h.desc, color = C.cream, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            for (c in h.categories.take(4)) Tag(CATEGORIES.getValue(kind).firstOrNull { it.first == c }?.second ?: loaderName(c))
                                        }
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.width(120.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("⬇ " + short(h.downloads), color = C.gold2, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                        Text("♥ " + short(h.follows), color = C.mute, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        Text(day(h.updated), color = C.mute, fontSize = 10.sp)
                                        InstallBtn(inst, h.id, kind.folder, canInstall, Modifier.fillMaxWidth()) {
                                            install(ctx, inst, kind.folder, h, cur.version, if (kind == Kind.MOD) cur.loader.lowercase() else null, null)
                                        }
                                    }
                                }
                            }
                            run {
                                if (loading) Text("Yükleniyor…", color = C.mute, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
                                else if (err == null && results.value.isEmpty()) Text("Sonuç yok.", color = C.mute, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
                                else if (more && err == null) CapyBtn("Daha fazla göster", Modifier.fillMaxWidth(), fontSize = 14) { loadMore() }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectPage(hit: Hit, kind: Kind, inst: File, mc: String, loader: String?, canInstall: Boolean, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var section by remember(hit.id) { mutableStateOf("Açıklama") }
    var turkish by remember(hit.id) { mutableStateOf(true) }
    var detail by remember(hit.id) { mutableStateOf<Modrinth.Detail?>(null) }
    var translated by remember(hit.id) { mutableStateOf<String?>(null) }
    var versions by remember(hit.id) { mutableStateOf<List<Modrinth.Ver>?>(null) }
    var failed by remember(hit.id) { mutableStateOf(false) }

    val english = hit.desc + "\n\n" + (detail?.let { Modrinth.stripMd(it.body).take(2500) } ?: "")

    LaunchedEffect(hit.id) {
        try {
            val d = withContext(Dispatchers.IO) { Modrinth.detail(hit.id) }
            detail = d
            val text = hit.desc + "\n\n" + Modrinth.stripMd(d.body).take(2500)
            translated = runCatching { withContext(Dispatchers.IO) { Modrinth.translate(text) } }.getOrNull()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }
    LaunchedEffect(hit.id) {
        versions = runCatching { withContext(Dispatchers.IO) { Modrinth.versions(hit.id, mc, loader) } }.getOrNull()
        if (versions == null) failed = true
    }

    // kurulum her zaman secili surume gore yapilir, filtre farkliysa kullanici uyarilmistir
    fun put(v: Modrinth.Ver?) = install(ctx, inst, kind.folder, hit, mc, loader, v)

    Row(Modifier.fillMaxWidth().card(14).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        CapyBtn("←", fontSize = 18, onClick = onBack)
        Spacer(Modifier.width(10.dp))
        NetIcon(hit.icon, 72)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(hit.title, color = C.cream, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Text(hit.desc, color = C.mute, fontSize = 12.sp, maxLines = 2)
            Text("⬇ " + short(hit.downloads) + "   ♥ " + short(detail?.followers ?: hit.follows), color = C.gold2, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.width(10.dp))
        InstallBtn(inst, hit.id, kind.folder, canInstall && !versions.isNullOrEmpty(), Modifier.width(130.dp)) { put(best(versions.orEmpty())) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (s in listOf("Açıklama", "Sürümler", "Galeri")) Pill(s, s == section) { section = s }
    }
    if (failed) Text("Bağlanılamadı. Geri dönüp tekrar dene.", color = C.bad, fontSize = 13.sp, fontWeight = FontWeight.Bold)

    when (section) {
        "Açıklama" -> Column(Modifier.fillMaxSize().card(14).verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("Türkçe", turkish) { turkish = true }
                Pill("English", !turkish) { turkish = false }
            }
            val tr = translated
            if (turkish && tr == null && !failed) Text("Çevriliyor…", color = C.mute, fontSize = 12.sp)
            Text(if (turkish && tr != null) tr else english, color = C.cream, fontSize = 13.sp)
            val license = detail?.license.orEmpty()
            if (license.isNotBlank()) Text("Lisans: $license", color = C.mute, fontSize = 11.sp)
        }
        "Sürümler" -> {
            val list = versions
            if (list == null) Text(if (failed) "" else "Yükleniyor…", color = C.mute, fontSize = 13.sp)
            else if (list.isEmpty()) Text("Seçili filtreye uygun dosya yok.", color = C.bad, fontSize = 13.sp)
            else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (v in list.take(60)) {
                    Row(Modifier.fillMaxWidth().card(12).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(v.number.ifBlank { v.name } + (if (v.type != "release") "  (" + v.type + ")" else ""), color = C.cream, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                            Text(v.mc.takeLast(4).joinToString(", ") + "  ·  " + v.loaders.joinToString(", ") { loaderName(it) }, color = C.gold2, fontSize = 11.sp, maxLines = 1)
                            Text(day(v.date) + "  ·  ⬇ " + short(v.downloads), color = C.mute, fontSize = 11.sp)
                        }
                        CapyBtn("⬇ Kur", enabled = canInstall && jobs[inst.path + "|" + hit.id] == null, fontSize = 13) { put(v) }
                    }
                }
            }
        }
        else -> {
            val images = detail?.gallery.orEmpty()
            if (images.isEmpty()) Text(if (detail == null) "Yükleniyor…" else "Bu projede resim yok.", color = C.mute, fontSize = 13.sp)
            else LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(images) { url ->
                    val image by produceState<Bitmap?>(null, url) { value = withContext(Dispatchers.IO) { Modrinth.image(url) } }
                    val shown = image
                    if (shown == null) Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).card(12))
                    else Image(
                        shown.asImageBitmap(), null,
                        Modifier.fillMaxWidth().aspectRatio(shown.width.toFloat() / shown.height).clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop
                    )
                }
            }
        }
    }
}

/** Secili surume kurulu dosyalar: ac/kapat ve sil. */
@Composable
private fun InstalledList(st: AppState, inst: File, nav: Nav, modifier: Modifier) {
    val ctx = LocalContext.current
    var kind by remember { mutableStateOf(Kind.MOD) }
    var tick by remember { mutableStateOf(0) }
    var doomed by remember { mutableStateOf<File?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                toast(ctx, "Kuruldu: " + st.importFile(uri, kind.folder))
                tick++
            } catch (e: Exception) {
                toast(ctx, "Kurulamadı: " + e.message)
            }
        }
    }
    val installs = installTick
    val files = remember(tick, installs, kind, inst) {
        File(inst, kind.folder).listFiles()?.filter { it.isFile }?.sortedBy { it.name.lowercase() }.orEmpty()
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (k in Kind.values()) Pill(k.label, k == kind) { kind = k }
            Spacer(Modifier.weight(1f))
            CapyBtn("Dosyadan kur", fontSize = 13) { picker.launch(arrayOf("*/*")) }
            CapyBtn("Dosyalarım", fontSize = 13) { nav.go("files") }
        }
        Text("${files.size} dosya", color = C.mute, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (f in files) key(f.path) {
                val on = !f.name.endsWith(".disabled")
                Row(Modifier.fillMaxWidth().card(12).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(f.name.removeSuffix(".disabled"), color = if (on) C.cream else C.mute, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Switch(on, { want ->
                        val target = File(f.parentFile, if (want) f.name.removeSuffix(".disabled") else f.name + ".disabled")
                        if (!f.renameTo(target)) toast(ctx, "Değiştirilemedi")
                        tick++
                    })
                    Spacer(Modifier.width(8.dp))
                    CapyBtn("Sil", fontSize = 13) { doomed = f }
                }
            }
        }
    }
    val target = doomed
    if (target != null) AlertDialog(
        onDismissRequest = { doomed = null },
        containerColor = C.cardTop,
        title = { Text("Silinsin mi?", color = C.cream, fontWeight = FontWeight.ExtraBold) },
        text = { Text(target.name.removeSuffix(".disabled"), color = C.cream) },
        confirmButton = { CapyBtn("Sil", primary = true) { target.delete(); doomed = null; tick++ } },
        dismissButton = { CapyBtn("Vazgeç") { doomed = null } }
    )
}
