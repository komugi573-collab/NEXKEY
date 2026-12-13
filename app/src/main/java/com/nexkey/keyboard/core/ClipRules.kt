package com.nexkey.keyboard.core

data class Clip(
    val id: Long,
    val text: String,
    val title: String = "",
    val folder: String = "",
    val favorite: Boolean = false,
    val pinned: Boolean = false,
    val created: Long = 0,
    val deletedAt: Long = 0
) {
    val isProtected: Boolean get() = favorite || pinned
}

enum class ClipSort(val title: String) { DATE_NEW("Сначала новые"), DATE_OLD("Сначала старые"), NAME("По названию") }

object ClipRules {
    const val MAX_ENTRIES = 1000
    const val MAX_CHARS = 100_000
    const val TRASH_DAYS = 7
    private const val DAY = 86_400_000L

    fun category(text: String): String {
        val t = text.trim()
        return when {
            Regex("(?i)^(https?://|www\\.)\\S+$").matches(t) -> "Ссылки"
            Regex("^\\S+@\\S+\\.\\S+$").matches(t) -> "Почта"
            t.contains('\n') && Regex("[{};]\\s*(\\n|$)|^\\s*(def|fun|class|import|function) ", RegexOption.MULTILINE).containsMatchIn(t) -> "Код"
            t.length > 400 -> "Заметки"
            else -> "Текст"
        }
    }

    /** Идентификаторы записей, которые автоочистка переносит в корзину. Избранные и закреплённые не трогаются. */
    fun expired(clips: List<Clip>, limit: Int, days: Int, now: Long): Set<Long> {
        val live = clips.filter { it.deletedAt == 0L }
        val out = HashSet<Long>()
        if (days > 0) live.filter { !it.isProtected && now - it.created > days * DAY }.forEach { out += it.id }
        val rest = live.filter { it.id !in out }
        var excess = rest.size - limit.coerceIn(1, MAX_ENTRIES)
        if (excess > 0) {
            // Самая новая запись не удаляется лимитом.
            for (c in rest.sortedByDescending { it.created }.drop(1).asReversed()) {
                if (excess == 0) break
                if (!c.isProtected) { out += c.id; excess-- }
            }
        }
        return out
    }

    fun purgeable(clips: List<Clip>, now: Long): Set<Long> =
        clips.filter { it.deletedAt != 0L && now - it.deletedAt > TRASH_DAYS * DAY }.map { it.id }.toSet()

    /** Повторы по тексту: остаётся защищённая или самая новая запись. */
    fun duplicates(clips: List<Clip>): Set<Long> =
        clips.filter { it.deletedAt == 0L }.groupBy { it.text }.values.flatMap { group ->
            val keep = group.sortedWith(compareByDescending<Clip> { it.isProtected }.thenByDescending { it.created }).first()
            group.filter { it.id != keep.id && !it.isProtected }.map { it.id }
        }.toSet()

    fun view(clips: List<Clip>, query: String, sort: ClipSort, favoritesOnly: Boolean = false, folder: String? = null, trash: Boolean = false): List<Clip> {
        val q = query.trim()
        val list = clips.filter {
            (it.deletedAt != 0L) == trash && (!favoritesOnly || it.favorite) && (folder == null || it.folder == folder) &&
                (q.isEmpty() || it.text.contains(q, true) || it.title.contains(q, true))
        }
        val order: Comparator<Clip> = when (sort) {
            ClipSort.DATE_NEW -> compareByDescending { it.created }
            ClipSort.DATE_OLD -> compareBy { it.created }
            ClipSort.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.title.ifEmpty { it.text.take(60) } }
        }
        return list.sortedWith(compareByDescending<Clip> { it.pinned }.then(order))
    }
}
