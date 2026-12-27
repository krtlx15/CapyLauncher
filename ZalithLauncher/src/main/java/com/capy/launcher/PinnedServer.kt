package com.capy.launcher

import android.content.Context
import com.github.steveice10.opennbt.NBTIO
import com.github.steveice10.opennbt.tag.builtin.CompoundTag
import com.github.steveice10.opennbt.tag.builtin.ListTag
import com.github.steveice10.opennbt.tag.builtin.StringTag
import com.github.steveice10.opennbt.tag.builtin.Tag
import java.io.File
import kotlin.concurrent.thread

/** Cok oyunculu listesinin en ustunde her zaman duran sunucu. */
object PinnedServer {
    /** Minecraft renk kodlari: altin + sari, kalin. */
    const val NAME = "§6§lCapyCara§e§lNetwork"
    const val ADDRESS = "play.capycara.net"

    @Volatile
    private var title = NAME

    val enabled: Boolean get() = ADDRESS.isNotBlank()

    /** Sunucuyu servers.dat dosyasinin basinda tutar. */
    fun keep(context: Context, gameDir: File, mc: String) {
        if (!enabled) return
        title = if (ServerBanner.install(context, gameDir, mc)) ServerBanner.GLYPHS + NAME else NAME
        val file = File(gameDir, "servers.dat")
        pin(file)
        // oyunda silinir veya yeri degisirse liste yeniden acildiginda yine en ustte olur
        thread(isDaemon = true) {
            var last = file.lastModified()
            while (true) {
                Thread.sleep(500)
                val now = file.lastModified()
                if (now != last) {
                    pin(file)
                    last = file.lastModified()
                }
            }
        }
    }

    private fun pin(file: File) {
        try {
            // okunamayan dosyanin ustune yazilmaz: oyuncunun listesi silinmesin
            val old: CompoundTag? = if (file.exists()) (NBTIO.readFile(file, false, false) ?: return) else null
            val entries = (old?.get<Tag>("servers") as? ListTag)?.toList().orEmpty()
            val found = entries.filterIsInstance<CompoundTag>().filter { isMine(it) }
            val top = entries.firstOrNull() as? CompoundTag
            if (found.size == 1 && top === found[0] && (top.get<Tag>("name") as? StringTag)?.value == title) return
            val mine = found.firstOrNull() ?: CompoundTag("")
            mine.put<StringTag>(StringTag("name", title))
            mine.put<StringTag>(StringTag("ip", ADDRESS))
            val list = ListTag("servers")
            list.add(mine)
            for (e in entries) if (!(e is CompoundTag && isMine(e))) list.add(e)
            val root = CompoundTag("")
            root.put<ListTag>(list)
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "servers.capy.tmp")
            NBTIO.writeFile(root, tmp, false, false)
            tmp.renameTo(file)
        } catch (e: Exception) {
        }
    }

    private fun isMine(tag: CompoundTag) = (tag.get<Tag>("ip") as? StringTag)?.value.equals(ADDRESS, ignoreCase = true)
}
