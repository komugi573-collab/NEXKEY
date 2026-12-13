package com.nexkey.keyboard.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.View
import com.nexkey.keyboard.core.Effect
import com.nexkey.keyboard.core.S
import com.nexkey.keyboard.core.Theme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val REQUEST_EXPORT = 11
const val REQUEST_IMPORT = 12
const val REQUEST_IMAGE = 13

private fun newThemeId() = "custom_" + java.util.UUID.randomUUID().toString().take(12)

private fun MainActivity.themeCard(t: Theme): View {
    val selected = nexkey.settings.current[S.theme] == t.id
    val view = chip((if (selected) "✓ " else "") + t.name) { navigate("theme_preview:${t.id}") }
    view.setTextColor(t.text)
    view.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(t.bg1 or OPAQUE, t.key or OPAQUE, t.bg2 or OPAQUE)).apply {
        cornerRadius = dp(16).toFloat()
        setStroke(dp(if (selected) 3 else 1), t.glow)
    }
    return view
}

private const val OPAQUE = 0xFF000000.toInt()

fun MainActivity.themesScreen(): View = screen("Темы") {
    add(chip("Импортировать тему из файла") {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQUEST_IMPORT)
    }, margin = 4)
    fun grid(list: List<Theme>) = list.chunked(2).forEach { pair ->
        val line = row()
        pair.forEach { line.add(themeCard(it), 0, dp(72), 1f, 4) }
        if (pair.size == 1) line.add(View(context), 0, 1, 1f, 4)
        add(line)
    }
    val custom = nexkey.repository.customThemes
    if (custom.isNotEmpty()) {
        add(label("Мои темы", 13f, Ui.MUTED))
        grid(custom)
    }
    add(label("Коллекция", 13f, Ui.MUTED))
    grid(Theme.presets)
}

fun MainActivity.themePreviewScreen(id: String): View {
    val theme = nexkey.repository.theme(id)
    return screen(theme.name) {
        add(PreviewKeyboard(this@themePreviewScreen, theme))
        add(chip("Применить тему", true) {
            nexkey.settings.set(S.theme, theme.id)
            toast("Тема «${theme.name}» применена")
            back()
        }, margin = 4)
        add(chip(if (theme.id.startsWith("custom_")) "Изменить" else "Создать свою на основе этой") { navigate("theme_edit:${theme.id}") }, margin = 4)
        add(chip("Экспортировать в файл") { exportTheme(theme) }, margin = 4)
    }
}

/** Черновик редактируемой темы переживает системные диалоги выбора цвета. */
private var draft: Theme? = null
private var draftSource = ""

fun MainActivity.themeEditScreen(id: String): View {
    if (draftSource != id || draft == null) {
        val source = nexkey.repository.theme(id)
        draft = if (id.startsWith("custom_")) source else source.copy(id = newThemeId(), name = "${source.name} (моя)")
        draftSource = id
    }
    var theme = draft!!
    val preview = PreviewKeyboard(this, theme)
    fun change(next: Theme) {
        theme = next
        draft = next
        preview.preview(next)
    }
    val controls = column(4)
    val name = input("Название темы", theme.name)
    name.onChange { change(theme.copy(name = it.take(40))) }
    controls.add(name)

    fun colorRow(title: String, current: () -> Int, apply: (Int) -> Unit) {
        val view = chip("$title: ${Theme.hex(current())}") {}
        view.setOnClickListener {
            colorDialog(title, current()) {
                apply(it)
                view.text = "$title: ${Theme.hex(current())}"
            }
        }
        controls.add(view, margin = 3)
    }
    colorRow("Фон, верх", { theme.bg1 }) { change(theme.copy(bg1 = it)) }
    colorRow("Фон, низ", { theme.bg2 }) { change(theme.copy(bg2 = it)) }
    colorRow("Клавиши", { theme.key }) { change(theme.copy(key = it)) }
    colorRow("Буквы", { theme.text }) { change(theme.copy(text = it)) }
    colorRow("Цифры", { theme.digit }) { change(theme.copy(digit = it)) }
    colorRow("Пробел", { theme.space }) { change(theme.copy(space = it)) }
    colorRow("Функциональные клавиши", { theme.func }) { change(theme.copy(func = it)) }
    colorRow("Свечение и контуры", { theme.glow }) { change(theme.copy(glow = it)) }
    controls.add(slider("Непрозрачность клавиш", theme.keyAlpha, 0, 100, "%") { change(theme.copy(keyAlpha = it)) })
    controls.add(slider("Скругление", theme.radius, 0, 30) { change(theme.copy(radius = it)) })
    controls.add(slider("Глянец (0 — матовое стекло)", theme.gloss, 0, 100, "%") { change(theme.copy(gloss = it)) })
    controls.add(slider("Контуры", theme.border, 0, 100, "%") { change(theme.copy(border = it)) })
    controls.add(slider("Тени", theme.shadow, 0, 100, "%") { change(theme.copy(shadow = it)) })
    controls.add(slider("Объём клавиш", theme.keyGradient, 0, 100, "%") { change(theme.copy(keyGradient = it)) })
    val outline = chip("Контур: ${Theme.OUTLINES.first { it.first == theme.outline }.second}") {}
    outline.setOnClickListener {
        chooser("Контур клавиш", Theme.OUTLINES.map { it.second }, Theme.OUTLINES.indexOfFirst { it.first == theme.outline }) {
            change(theme.copy(outline = Theme.OUTLINES[it].first))
            outline.text = "Контур: ${Theme.OUTLINES[it].second}"
        }
    }
    controls.add(outline, margin = 3)
    val effect = chip("Эффект темы: ${theme.effect.title}") {}
    effect.setOnClickListener {
        chooser("Эффект темы", Effect.values().map { it.title }, theme.effect.ordinal) {
            change(theme.copy(effect = Effect.values()[it]))
            effect.text = "Эффект темы: ${theme.effect.title}"
        }
    }
    controls.add(effect, margin = 3)
    val pattern = chip("Узор фона: ${Theme.PATTERNS.first { it.first == theme.pattern }.second}") {}
    pattern.setOnClickListener {
        chooser("Узор фона", Theme.PATTERNS.map { it.second }, Theme.PATTERNS.indexOfFirst { it.first == theme.pattern }) {
            change(theme.copy(pattern = Theme.PATTERNS[it].first))
            pattern.text = "Узор фона: ${Theme.PATTERNS[it].second}"
        }
    }
    controls.add(pattern, margin = 3)

    fun save(value: Theme) {
        val named = value.copy(name = value.name.trim().ifEmpty { "Моя тема" })
        nexkey.scope.launch {
            nexkey.repository.saveTheme(named)
            nexkey.settings.set(S.theme, named.id)
            draft = null
            toast("Тема «${named.name}» сохранена и применена")
            back()
        }
    }
    controls.add(chip("Сохранить и применить", true) { save(theme) }, margin = 4)
    if (nexkey.repository.customThemes.any { it.id == theme.id }) {
        controls.add(chip("Сохранить как копию") { save(theme.copy(id = newThemeId(), name = "${theme.name} — копия".take(40))) }, margin = 4)
        controls.add(chip("Удалить тему") {
            confirm("Удалить тему «${theme.name}»?") {
                nexkey.scope.launch {
                    nexkey.repository.deleteTheme(theme.id)
                    if (nexkey.settings.current[S.theme] == theme.id) nexkey.settings.set(S.theme, S.theme.def)
                    draft = null
                    // Предпросмотр удалённой темы тоже закрывается.
                    back()
                    back()
                }
            }
        }, margin = 4)
    }
    return previewScreen("Редактор темы", preview, controls)
}

private var pendingExport: Theme? = null

fun MainActivity.exportTheme(theme: Theme) {
    pendingExport = theme
    val file = theme.name.filter { it.isLetterOrDigit() || it == ' ' }.trim().ifEmpty { "theme" }
    startActivityForResult(
        Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/json").putExtra(Intent.EXTRA_TITLE, "$file.nexkey.json"),
        REQUEST_EXPORT
    )
}

/** Результаты системного выбора файлов. */
fun MainActivity.handleFile(request: Int, uri: Uri) {
    nexkey.scope.launch {
        try {
            when (request) {
                REQUEST_EXPORT -> {
                    val theme = pendingExport ?: return@launch
                    withContext(Dispatchers.IO) {
                        requireNotNull(contentResolver.openOutputStream(uri)).use { it.write(theme.toJson().toByteArray()) }
                    }
                    toast("Тема сохранена в файл")
                }
                REQUEST_IMPORT -> {
                    val text = withContext(Dispatchers.IO) {
                        requireNotNull(contentResolver.openInputStream(uri)).bufferedReader().use { reader ->
                            val buffer = CharArray(Theme.MAX_IMPORT_CHARS + 1)
                            var size = 0
                            while (size < buffer.size) {
                                val read = reader.read(buffer, size, buffer.size - size)
                                if (read < 0) break
                                size += read
                            }
                            String(buffer, 0, size)
                        }
                    }
                    val theme = Theme.fromJson(text, newThemeId())
                    nexkey.repository.saveTheme(theme)
                    toast("Тема «${theme.name}» добавлена")
                    render()
                }
                REQUEST_IMAGE -> {
                    withContext(Dispatchers.IO) { copyBackground(uri) }
                    nexkey.settings.set(S.bgImage, "bg:${System.currentTimeMillis()}")
                    render()
                }
            }
        } catch (e: IllegalArgumentException) {
            toast(e.message ?: "Неверный файл")
        } catch (e: java.io.IOException) {
            toast("Не удалось открыть файл")
        } catch (e: SecurityException) {
            toast("Нет доступа к файлу")
        }
    }
}

/** Фон копируется в личную папку приложения с уменьшением до разумного размера. */
private fun Activity.copyBackground(uri: Uri) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Это не изображение" }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1280) sample *= 2
    val bitmap = contentResolver.openInputStream(uri).use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    }
    requireNotNull(bitmap) { "Не удалось прочитать изображение" }
    File(filesDir, "bg.jpg").outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
}

fun MainActivity.lookScreen(): View {
    val preview = PreviewKeyboard(this)
    val controls = column(4)
    controls.add(chip("Фон из галереи") {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), REQUEST_IMAGE)
    }, margin = 3)
    if (nexkey.settings.current[S.bgImage].isNotEmpty()) {
        controls.add(chip("Убрать фоновое изображение") {
            File(filesDir, "bg.jpg").delete()
            nexkey.settings.set(S.bgImage, "")
            render()
        }, margin = 3)
    }
    optionViews(S.lookOptions).forEach { controls.add(it) }
    controls.add(label("Цвета, скругление, прозрачность, тени и контуры настраиваются в редакторе темы.", 13f, Ui.MUTED))
    controls.add(chip("Открыть редактор текущей темы") { navigate("theme_edit:${nexkey.settings.current[S.theme]}") }, margin = 3)
    controls.add(chip("Сбросить размеры и вид") {
        nexkey.settings.reset(S.lookOptions)
        render()
    }, margin = 3)
    return previewScreen("Кастомизация", preview, controls)
}

fun MainActivity.effectsScreen(): View {
    val preview = PreviewKeyboard(this)
    val controls = column(4)
    optionViews(S.effectOptions).forEach { controls.add(it, margin = 2) }
    controls.add(chip("Сбросить эффекты") {
        nexkey.settings.reset(S.effectOptions)
        render()
    }, margin = 4)
    return previewScreen("Эффекты", preview, controls)
}
