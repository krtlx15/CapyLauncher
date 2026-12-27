package com.capy.launcher

import com.github.steveice10.opennbt.NBTIO
import com.github.steveice10.opennbt.tag.builtin.CompoundTag
import com.github.steveice10.opennbt.tag.builtin.ListTag
import com.github.steveice10.opennbt.tag.builtin.StringTag
import com.github.steveice10.opennbt.tag.builtin.Tag
import java.io.File

/** Cok oyunculu listesinin en ustunde her zaman duran sunucu. */
object PinnedServer {
    /** Minecraft renk kodlari: altin + sari, kalin. */
    const val NAME = "§6§lCapyCara§e§lNetwork"
    const val ADDRESS = "play.capycara.net"

    val enabled: Boolean get() = ADDRESS.isNotBlank()

    /** Oyun acilmadan once sunucuyu servers.dat dosyasinin basina yazar. */
    fun pin(gameDir: File) {
        if (!enabled) return
        try {
            val file = File(gameDir, "servers.dat")
            // okunamayan dosyanin ustune yazilmaz: oyuncunun listesi silinmesin
            val old: CompoundTag? = if (file.exists()) (NBTIO.readFile(file, false, false) ?: return) else null
            val entries = (old?.get<Tag>("servers") as? ListTag)?.toList().orEmpty()
            val mine = entries.filterIsInstance<CompoundTag>().firstOrNull { isMine(it) } ?: CompoundTag("")
            mine.put<StringTag>(StringTag("name", NAME))
            mine.put<StringTag>(StringTag("ip", ADDRESS))
            val list = ListTag("servers")
            list.add(mine)
            for (e in entries) if (!(e is CompoundTag && isMine(e))) list.add(e)
            val root = CompoundTag("")
            root.put<ListTag>(list)
            gameDir.mkdirs()
            NBTIO.writeFile(root, file, false, false)
        } catch (e: Exception) {
        }
    }

    private fun isMine(tag: CompoundTag) = (tag.get<Tag>("ip") as? StringTag)?.value.equals(ADDRESS, ignoreCase = true)
}
