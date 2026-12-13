package com.nexkey.keyboard.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.Toast
import com.nexkey.keyboard.NexKeyApp
import com.nexkey.keyboard.core.Opt
import com.nexkey.keyboard.core.Pick
import com.nexkey.keyboard.core.Range
import com.nexkey.keyboard.core.Str
import com.nexkey.keyboard.core.Theme
import com.nexkey.keyboard.core.Tint
import com.nexkey.keyboard.core.Toggle

val Activity.nexkey: NexKeyApp get() = application as NexKeyApp

fun Context.toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

/** Фактическое состояние клавиатуры берётся из системы, а не из настроек приложения. */
fun Context.imeEnabled(): Boolean =
    (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).enabledInputMethodList.any { it.packageName == packageName }

fun Context.imeSelected(): Boolean {
    if (Build.VERSION.SDK_INT >= 34) {
        val current = (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).currentInputMethodInfo
        return current?.packageName == packageName
    }
    return Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/") == true
}

fun Context.card(vararg views: View) = column(10).apply {
    background = Ui.gradient(context, 0xFF251B47.toInt(), 0xFF171030.toInt(), 18, 0x44A855F7)
    views.forEach { add(it) }
}

fun Context.input(hint: String, value: String = "", lines: Int = 1): EditText = EditText(this).apply {
    this.hint = hint
    contentDescription = hint
    setText(value)
    setTextColor(Ui.TEXT)
    setHintTextColor(Ui.MUTED)
    if (lines > 1) {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        minLines = lines
        maxLines = lines + 6
    } else {
        inputType = InputType.TYPE_CLASS_TEXT
    }
}

fun EditText.onChange(action: (String) -> Unit) = addTextChangedListener(object : TextWatcher {
    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
    override fun afterTextChanged(s: Editable?) = action(s?.toString() ?: "")
})

fun Context.slider(title: String, value: Int, min: Int, max: Int, unit: String = "", changed: (Int) -> Unit): View {
    val box = column()
    val caption = label("$title: $value$unit", 14f)
    box.add(caption)
    box.add(SeekBar(this).apply {
        this.max = max - min
        progress = value - min
        contentDescription = title
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, p: Int, fromUser: Boolean) {
                if (!fromUser) return
                caption.text = "$title: ${p + min}$unit"
                changed(p + min)
            }
            override fun onStartTrackingTouch(bar: SeekBar) {}
            override fun onStopTrackingTouch(bar: SeekBar) {}
        })
    })
    return box
}

fun Context.chooser(title: String, names: List<String>, selected: Int, picked: (Int) -> Unit) {
    AlertDialog.Builder(this).setTitle(title)
        .setSingleChoiceItems(names.toTypedArray(), selected) { dialog, which -> picked(which); dialog.dismiss() }
        .setNegativeButton("Отмена", null).show()
}

fun Context.confirm(message: String, action: () -> Unit) {
    AlertDialog.Builder(this).setMessage(message)
        .setPositiveButton("Да") { _, _ -> action() }
        .setNegativeButton("Отмена", null).show()
}

fun Context.colorDialog(title: String, initial: Int, picked: (Int) -> Unit) {
    val hsv = FloatArray(3)
    Color.colorToHSV(initial, hsv)
    var color = initial or 0xFF000000.toInt()
    val box = column(16)
    val sample = View(this)
    val hex = input("#RRGGBB", Theme.hex(color).removeRange(1, 3))
    sample.setBackgroundColor(color)
    box.add(sample, Ui.MATCH, dp(48))
    fun fromSliders() {
        color = Color.HSVToColor(hsv)
        sample.setBackgroundColor(color)
        hex.setText(Theme.hex(color).removeRange(1, 3))
    }
    box.add(slider("Оттенок", hsv[0].toInt(), 0, 360, "°") { hsv[0] = it.toFloat(); fromSliders() })
    box.add(slider("Насыщенность", (hsv[1] * 100).toInt(), 0, 100, "%") { hsv[1] = it / 100f; fromSliders() })
    box.add(slider("Яркость", (hsv[2] * 100).toInt(), 0, 100, "%") { hsv[2] = it / 100f; fromSliders() })
    box.add(hex)
    hex.onChange { s -> Theme.parseColor(s)?.let { color = it or 0xFF000000.toInt(); sample.setBackgroundColor(color) } }
    AlertDialog.Builder(this).setTitle(title).setView(ScrollView(this).apply { addView(box) })
        .setPositiveButton("Выбрать") { _, _ -> picked(color) }
        .setNegativeButton("Отмена", null).show()
}

/** Строит элементы управления по описаниям настроек. */
fun Activity.optionViews(options: List<Opt<*>>): List<View> = options.mapNotNull { optionView(it) }

private fun Activity.optionView(opt: Opt<*>): View? {
    val settings = nexkey.settings
    return when (opt) {
        is Toggle -> Switch(this).apply {
            text = opt.label
            textSize = 15f
            setTextColor(Ui.TEXT)
            minHeight = dp(48)
            isChecked = settings.current[opt]
            setOnCheckedChangeListener { _, checked -> settings.set(opt, checked) }
        }
        is Range -> slider(opt.label, settings.current[opt], opt.min, opt.max, opt.unit) { settings.set(opt, it) }
        is Pick -> {
            fun name() = opt.choices.first { it.first == settings.current[opt] }.second
            val view = chip("${opt.label}: ${name()}") {}
            view.setOnClickListener {
                chooser(opt.label, opt.choices.map { it.second }, opt.choices.indexOfFirst { it.first == settings.current[opt] }) {
                    settings.set(opt, opt.choices[it].first)
                    view.text = "${opt.label}: ${name()}"
                }
            }
            view
        }
        is Tint -> {
            fun caption() = opt.label + ": " + if (settings.current[opt] == 0) "из темы" else Theme.hex(settings.current[opt])
            val view = chip(caption()) {}
            view.setOnClickListener {
                chooser(opt.label, listOf("Из темы", "Выбрать цвет"), if (settings.current[opt] == 0) 0 else 1) { choice ->
                    if (choice == 0) {
                        settings.set(opt, 0)
                        view.text = caption()
                    } else {
                        colorDialog(opt.label, settings.current[opt].takeIf { it != 0 } ?: Ui.ACCENT) {
                            settings.set(opt, it)
                            view.text = caption()
                        }
                    }
                }
            }
            view
        }
        is Str -> null
    }
}
