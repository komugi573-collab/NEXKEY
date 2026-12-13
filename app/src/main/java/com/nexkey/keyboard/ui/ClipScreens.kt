package com.nexkey.keyboard.ui

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.HorizontalScrollView
import android.widget.ListView
import android.widget.ScrollView
import com.nexkey.keyboard.core.Clip
import com.nexkey.keyboard.core.ClipRules
import com.nexkey.keyboard.core.ClipSort
import com.nexkey.keyboard.core.S
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

fun MainActivity.clipboardScreen(): View = screen("Буфер обмена") {
    val prefs = nexkey.settings.current
    add(card(label(if (prefs[S.clipHistory]) "История включена" else "История выключена", 16f),
        label("Новые копии сохраняются, только пока NEXKEY — выбранная клавиатура: так разрешает Android. " +
            "Приватные поля, режим инкогнито и записи с пометкой «конфиденциально» пропускаются. " +
            "Пароль, скопированный из обычного поля без такой пометки, распознать невозможно — удалите его вручную.", 13f, Ui.MUTED)), margin = 4)
    add(chip(if (prefs[S.clipHistory]) "Выключить историю" else "Включить историю", !prefs[S.clipHistory]) {
        if (prefs[S.clipHistory]) {
            nexkey.settings.set(S.clipHistory, false)
            render()
        } else {
            confirm("Разрешить NEXKEY сохранять то, что вы копируете? Записи хранятся только на этом устройстве в зашифрованном виде.") {
                nexkey.settings.set(S.clipHistory, true)
                render()
            }
        }
    }, margin = 4)
    add(chip("Открыть записи", true) { navigate("clips") }, margin = 4)
    optionViews(listOf(S.clipLimit, S.clipDays, S.clipSkipCards)).forEach { add(it) }
    add(label("Автоочистка не трогает избранные и закреплённые записи. Удалённое лежит в корзине ${ClipRules.TRASH_DAYS} дней.", 13f, Ui.MUTED))
    add(chip("Применить лимит и срок сейчас") {
        nexkey.scope.launch {
            nexkey.repository.cleanup(nexkey.settings.current)
            toast("Очистка выполнена")
        }
    }, margin = 4)
}

private class ClipFilter {
    var query = ""
    var sort = ClipSort.DATE_NEW
    var favorites = false
    var trash = false
    var folder: String? = null
    var category: String? = null
}

private fun MainActivity.copyText(text: String) {
    (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("NEXKEY", text))
    toast("Скопировано")
}

fun MainActivity.clipListScreen(): View {
    val filter = ClipFilter()
    val selected = LinkedHashSet<Long>()
    var all: List<Clip> = emptyList()
    var shown: List<Clip> = emptyList()
    val date = SimpleDateFormat("d MMM yyyy, HH:mm", Locale("ru"))
    val chips = row()
    val actions = row()
    val counter = label("", 12f, Ui.MUTED)
    val list = ListView(this)
    var refresh: () -> Unit = {}
    var reload: () -> Unit = {}

    fun perform(action: suspend () -> Unit) {
        nexkey.scope.launch {
            action()
            selected.clear()
            reload()
        }
    }

    fun folders() = all.map { it.folder }.filter { it.isNotEmpty() }.distinct().sorted()

    fun askFolder(done: (String) -> Unit) {
        val names = folders()
        val field = input("Новая папка (пусто — без папки)")
        val box = column(16)
        box.add(field)
        var dialog: AlertDialog? = null
        names.forEach { name -> box.add(chip(name) { dialog?.dismiss(); done(name) }, margin = 2) }
        dialog = AlertDialog.Builder(this).setTitle("Папка").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("OK") { _, _ -> done(field.text.toString().trim().take(40)) }
            .setNegativeButton("Отмена", null).show()
    }

    /** Создание новой записи (clip == null) или изменение существующей. */
    fun editor(clip: Clip?) {
        val title = input("Название (необязательно)", clip?.title ?: "")
        val text = input("Текст", clip?.text ?: "", lines = 5)
        val folder = input("Папка (необязательно)", clip?.folder ?: "")
        val box = column(16)
        box.add(title)
        box.add(text)
        box.add(folder)
        AlertDialog.Builder(this).setTitle(if (clip == null) "Новая запись" else "Изменить")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Сохранить") { _, _ ->
                val body = text.text.toString()
                val name = title.text.toString().trim().take(100)
                val dir = folder.text.toString().trim().take(40)
                when {
                    body.isBlank() -> toast("Пустая запись не сохранена")
                    body.length > ClipRules.MAX_CHARS -> toast("Слишком длинный текст")
                    clip == null && all.count { it.deletedAt == 0L && it.isProtected } >= ClipRules.MAX_ENTRIES -> toast("Достигнут предел записей")
                    clip == null -> perform { nexkey.repository.addClip(body, nexkey.settings.current, name, dir) }
                    else -> perform { nexkey.repository.updateClip(clip.copy(text = body, title = name, folder = dir)) }
                }
            }
            .setNegativeButton("Отмена", null).show()
    }

    fun showClip(c: Clip) {
        val box = column(16)
        box.add(label("${date.format(Date(c.created))} · ${c.text.length} символов · ${ClipRules.category(c.text)}" +
            if (c.folder.isNotEmpty()) " · папка «${c.folder}»" else "", 12f, Ui.MUTED))
        box.add(label(c.text, 15f).apply { setTextIsSelectable(true) })
        val builder = AlertDialog.Builder(this).setTitle(c.title.ifEmpty { "Запись" })
            .setView(ScrollView(this).apply { addView(box) })
        if (c.deletedAt != 0L) {
            builder.setPositiveButton("Восстановить") { _, _ -> perform { nexkey.repository.restore(listOf(c.id)) } }
        } else {
            builder.setPositiveButton("Копировать") { _, _ -> copyText(c.text) }
            builder.setNeutralButton("Изменить") { _, _ -> editor(c) }
        }
        builder.setNegativeButton("Закрыть", null).show()
    }

    list.adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = shown[position].id
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val c = shown[position]
            val item = column(8)
            item.background = Ui.shape(this@clipListScreen, if (c.id in selected) Ui.CHIP else Ui.CARD, 12, if (c.id in selected) Ui.ACCENT else 0)
            val marks = (if (c.pinned) "📌 " else "") + (if (c.favorite) "★ " else "")
            item.add(label(marks + c.title.ifEmpty { c.text.take(200).replace('\n', ' ') }, 15f).apply { maxLines = 2 })
            item.add(label("${date.format(Date(c.created))} · ${c.text.length} симв.", 11f, Ui.MUTED))
            return column(3).apply { add(item) }
        }
    }
    list.divider = null
    list.setOnItemClickListener { _, _, position, _ ->
        val c = shown.getOrNull(position) ?: return@setOnItemClickListener
        if (selected.isEmpty()) {
            showClip(c)
        } else {
            if (!selected.remove(c.id)) selected.add(c.id)
            refresh()
        }
    }
    list.setOnItemLongClickListener { _, _, position, _ ->
        shown.getOrNull(position)?.let { c ->
            if (!selected.remove(c.id)) selected.add(c.id)
            refresh()
        }
        true
    }

    refresh = {
        shown = ClipRules.view(all, filter.query, filter.sort, filter.favorites, filter.folder, filter.trash)
            .filter { filter.category == null || ClipRules.category(it.text) == filter.category }
        (list.adapter as BaseAdapter).notifyDataSetChanged()
        counter.text = "Записей: ${shown.size}" + if (selected.isNotEmpty()) " · выбрано: ${selected.size}" else " · долгое нажатие выбирает несколько"

        chips.removeAllViews()
        fun add(name: String, on: Boolean, action: () -> Unit) {
            chips.add(chip(name, on, action), Ui.WRAP, dp(38), margin = 2)
        }
        add("★ Избранное", filter.favorites) { filter.favorites = !filter.favorites; refresh() }
        add("🗑 Корзина", filter.trash) { filter.trash = !filter.trash; selected.clear(); refresh() }
        add(filter.sort.title, false) {
            chooser("Сортировка", ClipSort.values().map { it.title }, filter.sort.ordinal) { filter.sort = ClipSort.values()[it]; refresh() }
        }
        add(filter.folder?.let { "Папка: $it" } ?: "Папки", filter.folder != null) {
            val names = listOf("Все папки") + folders()
            chooser("Папка", names, names.indexOf(filter.folder).coerceAtLeast(0)) { filter.folder = if (it == 0) null else names[it]; refresh() }
        }
        add(filter.category ?: "Категории", filter.category != null) {
            val names = listOf("Все категории", "Текст", "Ссылки", "Почта", "Код", "Заметки")
            chooser("Категория", names, names.indexOf(filter.category).coerceAtLeast(0)) { filter.category = if (it == 0) null else names[it]; refresh() }
        }

        actions.removeAllViews()
        fun act(name: String, action: () -> Unit) {
            actions.add(chip(name, false, action), Ui.WRAP, dp(40), margin = 2)
        }
        val ids = selected.toList()
        val chosen = all.filter { it.id in selected }
        if (ids.isEmpty()) {
            act("＋ Создать") { editor(null) }
            if (filter.trash) {
                act("Восстановить всё") { perform { nexkey.repository.restore(shown.map { it.id }) } }
                act("Очистить корзину") {
                    confirm("Удалить записи из корзины навсегда?") { perform { nexkey.repository.purge(all.filter { it.deletedAt != 0L }.map { it.id }) } }
                }
            } else {
                act("Убрать дубликаты") {
                    val copies = ClipRules.duplicates(all)
                    if (copies.isEmpty()) toast("Дубликатов нет") else perform { nexkey.repository.trash(copies) }
                }
                act("Очистить") {
                    confirm("Переместить в корзину всё, кроме избранного и закреплённого?") {
                        perform { nexkey.repository.trash(all.filter { it.deletedAt == 0L && !it.isProtected }.map { it.id }) }
                    }
                }
            }
        } else {
            act("Отменить выбор") { selected.clear(); refresh() }
            act("Выбрать все") { selected.addAll(shown.map { it.id }); refresh() }
            if (filter.trash) {
                act("Восстановить") { perform { nexkey.repository.restore(ids) } }
                act("Удалить навсегда") { confirm("Удалить навсегда?") { perform { nexkey.repository.purge(ids) } } }
            } else {
                act("★") {
                    val on = !chosen.all { it.favorite }
                    perform { chosen.forEach { nexkey.repository.updateClip(it.copy(favorite = on)) } }
                }
                act("📌") {
                    val on = !chosen.all { it.pinned }
                    perform { chosen.forEach { nexkey.repository.updateClip(it.copy(pinned = on)) } }
                }
                act("В папку") { askFolder { name -> perform { chosen.forEach { nexkey.repository.updateClip(it.copy(folder = name)) } } } }
                act("Копировать") { copyText(chosen.joinToString("\n") { it.text }); selected.clear(); refresh() }
                act("В корзину") { perform { nexkey.repository.trash(ids) } }
            }
        }
    }
    reload = {
        nexkey.scope.launch {
            all = nexkey.repository.clips()
            refresh()
        }
    }

    val search = input("Поиск по записям")
    search.onChange { filter.query = it; refresh() }
    reload()

    return fixedScreen("Записи") {
        add(search)
        add(HorizontalScrollView(context).apply { addView(chips) })
        add(HorizontalScrollView(context).apply { addView(actions) })
        add(counter)
        add(list, Ui.MATCH, 0, 1f)
    }
}
