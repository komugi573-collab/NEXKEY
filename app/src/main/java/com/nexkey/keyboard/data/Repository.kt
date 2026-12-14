package com.nexkey.keyboard.data

import android.content.Context
import androidx.room.Room
import com.nexkey.keyboard.core.Clip
import com.nexkey.keyboard.core.ClipRules
import com.nexkey.keyboard.core.Dictionary
import com.nexkey.keyboard.core.Prefs
import com.nexkey.keyboard.core.S
import com.nexkey.keyboard.core.Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class UserWord(val id: Long, val word: String)

/** Локальное хранилище: буфер, пользовательский словарь, темы и встроенные словари. */
class Repository(private val context: Context) {
    private val db = Room.databaseBuilder(context, NexDatabase::class.java, "nexkey.db").build()
    private val dao = db.dao()
    private val crypto = Crypto(context)
    private val lock = Mutex()
    private val dictionaries = HashMap<String, Dictionary>()

    @Volatile var userWords: Set<String> = emptySet()
        private set
    @Volatile var customThemes: List<Theme> = emptyList()
        private set

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { lock.withLock { block() } }

    suspend fun load() {
        loadWords()
        loadThemes()
    }

    fun theme(id: String): Theme = customThemes.firstOrNull { it.id == id } ?: Theme.preset(id)

    suspend fun dictionary(lang: String): Dictionary = withContext(Dispatchers.Default) {
        synchronized(dictionaries) {
            dictionaries.getOrPut(lang) {
                // У языков без встроенного словаря подсказки строятся только из слов пользователя.
                val words = runCatching { context.assets.open("dict_$lang.txt").bufferedReader().use { it.readLines() } }.getOrDefault(emptyList())
                Dictionary(words, lang)
            }
        }
    }

    // ── Буфер обмена ─────────────────────────────────────────────

    private fun decode(e: ClipEntity): Clip? {
        val text = crypto.decrypt(e.body) ?: return null
        val title = if (e.title.isEmpty()) "" else crypto.decrypt(e.title) ?: ""
        return Clip(e.id, text, title, e.folder, e.favorite, e.pinned, e.created, e.deletedAt)
    }

    private fun encode(c: Clip) = ClipEntity(
        c.id, crypto.encrypt(c.text), if (c.title.isEmpty()) "" else crypto.encrypt(c.title),
        c.folder, c.favorite, c.pinned, c.created, c.deletedAt
    )

    private suspend fun allClips(): List<Clip> = dao.clips().mapNotNull { decode(it) }

    suspend fun clips(): List<Clip> = io { allClips() }

    /** Добавляет запись; повтор уже сохранённого текста поднимается наверх. */
    suspend fun addClip(text: String, prefs: Prefs, title: String = "", folder: String = "") = io {
        if (text.isBlank() || text.length > ClipRules.MAX_CHARS) return@io
        val now = System.currentTimeMillis()
        val same = allClips().firstOrNull { it.text == text }
        if (same != null) {
            dao.updateClip(encode(same.copy(created = now, deletedAt = 0)))
        } else {
            dao.insertClip(encode(Clip(0, text, title, folder, created = now)))
        }
        cleanupLocked(prefs)
    }

    suspend fun updateClip(clip: Clip) = io { dao.updateClip(encode(clip)) }

    private suspend fun cleanupLocked(prefs: Prefs) {
        val now = System.currentTimeMillis()
        val clips = allClips()
        ClipRules.expired(clips, prefs[S.clipLimit], prefs[S.clipDays], now).toList()
            .chunked(500).forEach { dao.setDeleted(it, now) }
        // В корзине остаётся не более 200 самых свежих записей.
        val after = allClips()
        val overflow = after.filter { it.deletedAt != 0L }.sortedByDescending { it.deletedAt }.drop(200).map { it.id }
        (ClipRules.purgeable(after, now) + overflow).toList().chunked(500).forEach { dao.purge(it) }
    }

    suspend fun cleanup(prefs: Prefs) = io { cleanupLocked(prefs) }
    suspend fun trash(ids: Collection<Long>) = io { ids.chunked(500).forEach { dao.setDeleted(it, System.currentTimeMillis()) } }
    suspend fun restore(ids: Collection<Long>) = io { ids.chunked(500).forEach { dao.setDeleted(it, 0) } }
    suspend fun purge(ids: Collection<Long>) = io { ids.chunked(500).forEach { dao.purge(it) } }
    suspend fun clearClips() = io { dao.clearClips() }

    // ── Пользовательский словарь ─────────────────────────────────

    suspend fun words(): List<UserWord> = io {
        dao.words().mapNotNull { e -> crypto.decrypt(e.body)?.let { UserWord(e.id, it) } }.sortedBy { it.word }
    }

    private suspend fun loadWords() {
        userWords = words().map { it.word }.toSet()
    }

    suspend fun addWord(word: String) {
        val w = word.trim().lowercase()
        if (w.length !in 2..40 || w in userWords) return
        io { dao.insertWord(WordEntity(body = crypto.encrypt(w))) }
        userWords = userWords + w
    }

    suspend fun deleteWord(id: Long) {
        io { dao.deleteWord(id) }
        loadWords()
    }

    // ── Пользовательские темы ────────────────────────────────────

    private suspend fun loadThemes() {
        customThemes = io { dao.themes().mapNotNull { runCatching { Theme.fromJson(it.json, it.id) }.getOrNull() } }
    }

    suspend fun saveTheme(theme: Theme) {
        io { dao.saveTheme(ThemeEntity(theme.id, theme.toJson())) }
        loadThemes()
    }

    suspend fun deleteTheme(id: String) {
        io { dao.deleteTheme(id) }
        loadThemes()
    }

    /** Полное удаление пользовательских данных, включая ключи шифрования. */
    suspend fun wipe() {
        io {
            dao.clearClips(); dao.clearWords(); dao.clearThemes()
            context.filesDir.listFiles()?.filter { it.name.startsWith("bg") }?.forEach { it.delete() }
            crypto.destroy()
        }
        userWords = emptySet()
        customThemes = emptyList()
    }
}
