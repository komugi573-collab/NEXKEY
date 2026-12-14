package com.nexkey.keyboard.core

enum class Effect(val title: String) {
    LIQUID_RIPPLE("Жидкая волна"), NEON_GLOW("Неоновое свечение"), GLASS_PULSE("Стеклянный импульс"),
    PARTICLES("Частицы"), ELECTRIC("Вспышки-молнии"), RGB_WAVE("Цветная волна"), WATER_DROP("Капля"),
    FIRE_SPARKS("Искры"), SNOW("Снежинки"), GALAXY("Звёзды"), SHOCKWAVE("Круговая волна"),
    PIXEL_BURST("Пиксели"), SOFT_PULSE("Мягкий импульс"), RAINBOW("Радуга"), MINIMAL("Минимальный"),
    DISABLED("Отключён");

    companion object {
        fun of(name: String): Effect? = values().firstOrNull { it.name == name }
    }
}

/** Все настройки приложения. */
object S {
    private val effectChoices = Effect.values().map { it.name to it.title }
    private val groupChoices = listOf("" to "Как основной") + effectChoices

    // Эффекты
    val effect = Pick("effect", "Эффект нажатия", "", listOf("" to "Из темы") + effectChoices)
    val effect2 = Pick("effect2", "Второй эффект (сочетание)", "", listOf("" to "Нет") + effectChoices.filter { it.first != "DISABLED" })
    val effectDigits = Pick("effectDigits", "Эффект для цифр", "", groupChoices)
    val effectSpace = Pick("effectSpace", "Эффект для пробела", "", groupChoices)
    val effectSymbols = Pick("effectSymbols", "Эффект для символов", "", groupChoices)
    val effectFunc = Pick("effectFunc", "Эффект служебных клавиш", "", groupChoices)
    val fxColor = Tint("fxColor", "Цвет эффекта")
    val fxRandom = Toggle("fxRandom", "Случайные цвета", false)
    val fxBrightness = Range("fxBrightness", "Яркость", 100, 20, 100, "%")
    val fxIntensity = Range("fxIntensity", "Интенсивность", 120, 20, 200, "%")
    val fxAlpha = Range("fxAlpha", "Непрозрачность", 95, 10, 100, "%")
    val fxDuration = Range("fxDuration", "Длительность", 520, 120, 1200, " мс")
    val fxSpeed = Range("fxSpeed", "Скорость", 100, 40, 250, "%")
    val fxParticles = Range("fxParticles", "Количество частиц", 18, 2, 40)
    val fxRadius = Range("fxRadius", "Радиус", 115, 40, 250, "%")
    val fxSize = Range("fxSize", "Размер частиц", 100, 40, 250, "%")
    val fxGlow = Range("fxGlow", "Сила свечения", 70, 0, 100, "%")
    val fxNeighbors = Toggle("fxNeighbors", "Реакция соседних клавиш", true)
    val fxVariety = Toggle("fxVariety", "Оттенки эффекта слегка меняются", true)
    val effectOptions: List<Opt<*>> = listOf(
        effect, effect2, effectDigits, effectSpace, effectSymbols, effectFunc, fxColor, fxRandom, fxBrightness,
        fxIntensity, fxAlpha, fxDuration, fxSpeed, fxParticles, fxRadius, fxSize, fxGlow, fxNeighbors, fxVariety
    )

    // Вид клавиатуры
    val theme = Str("theme", "purple_neon")
    val height = Range("height", "Высота клавиатуры", 100, 60, 220, "%")
    val kbWidth = Range("kbWidth", "Ширина клавиатуры", 100, 60, 100, "%")
    val keyGap = Range("keyGap", "Промежутки", 5, 1, 12, " dp")
    val fontSize = Range("fontSize", "Размер шрифта", 100, 50, 200, "%")
    val fontBold = Toggle("fontBold", "Жирный шрифт", false)
    val numberRow = Toggle("numberRow", "Ряд цифр", true)
    val hints = Toggle("hints", "Дополнительные символы на клавишах", true)
    val popup = Toggle("popup", "Увеличенная буква при нажатии", true)
    val bgImage = Str("bgImage", "")
    val bgDim = Range("bgDim", "Затемнение фона", 35, 0, 90, "%")
    val bgBlur = Range("bgBlur", "Размытие фона", 0, 0, 100, "%")
    val glassMotion = Toggle("glassMotion", "Динамические блики", true)
    val quality = Pick("quality", "Качество графики", "auto",
        listOf("auto" to "Авто", "low" to "Низкое", "medium" to "Среднее", "high" to "Высокое", "ultra" to "Ультра"))
    val lookOptions: List<Opt<*>> = listOf(height, kbWidth, keyGap, fontSize, fontBold, numberRow, hints, popup, bgDim, bgBlur, glassMotion, quality)

    // Режимы
    val mode = Pick("mode", "Режим клавиатуры", "standard", listOf(
        "standard" to "Стандартный", "compact" to "Компактный", "left" to "Одной левой рукой",
        "right" to "Одной правой рукой", "float" to "Приподнятый узкий", "split" to "Разделённый (планшет)"))
    val gameMode = Toggle("gameMode", "Игровой режим (без подсказок и жестов)", false)
    val powerSave = Toggle("powerSave", "Энергосбережение (простая графика)", false)
    val incognito = Toggle("incognito", "Инкогнито (без истории и обучения)", false)

    // Звуки и вибрация
    val sound = Pick("sound", "Звук клавиш", "none", listOf(
        "none" to "Без звука", "mech" to "Механический", "soft" to "Мягкий", "glass" to "Стеклянный",
        "type" to "Печатная машинка", "electro" to "Электронный", "game" to "Игровой",
        "water" to "Капли воды", "minimal" to "Минималистичный"))
    val volume = Range("volume", "Громкость", 50, 0, 100, "%")
    val soundSpecial = Toggle("soundSpecial", "Отдельные звуки пробела, Enter и удаления", true)
    val soundPitch = Toggle("soundPitch", "Вариация высоты звука", true)
    val vibration = Pick("vibration", "Вибрация", "light",
        listOf("off" to "Отключена", "light" to "Слабая", "medium" to "Средняя", "strong" to "Сильная", "custom" to "Своя"))
    val vibMs = Range("vibMs", "Своя длительность", 20, 5, 80, " мс")
    val vibAmp = Range("vibAmp", "Своя интенсивность", 120, 1, 255)
    val soundOptions: List<Opt<*>> = listOf(sound, volume, soundSpecial, soundPitch, vibration, vibMs, vibAmp)

    // Языки и жесты
    val langRu = Toggle("langRu", "Русский (ЙЦУКЕН)", true)
    val langEn = Toggle("langEn", "English (QWERTY)", true)
    val langUk = Toggle("langUk", Languages.of("uk").settingTitle, false)
    val langBe = Toggle("langBe", Languages.of("be").settingTitle, false)
    val langKk = Toggle("langKk", Languages.of("kk").settingTitle, false)
    val langDe = Toggle("langDe", Languages.of("de").settingTitle, false)
    val langTr = Toggle("langTr", Languages.of("tr").settingTitle, false)
    val langToggles: Map<String, Toggle> = mapOf(
        "ru" to langRu, "en" to langEn, "uk" to langUk, "be" to langBe, "kk" to langKk, "de" to langDe, "tr" to langTr)
    val lang = Str("lang", "ru")
    val spaceSwipe = Pick("spaceSwipe", "Свайп по пробелу", "cursor",
        listOf("cursor" to "Перемещает курсор", "lang" to "Меняет язык", "off" to "Отключён"))
    val deleteSwipe = Toggle("deleteSwipe", "Свайп по удалению выделяет слова", true)
    val longPress = Toggle("longPress", "Долгое нажатие", true)
    val longPressMs = Range("longPressMs", "Задержка долгого нажатия", 350, 200, 800, " мс")
    val repeatDelete = Toggle("repeatDelete", "Повтор удаления при удержании", true)
    val languageOptions: List<Opt<*>> = listOf(langRu, langEn, langUk, langBe, langKk, langDe, langTr, spaceSwipe, deleteSwipe, longPress, longPressMs, repeatDelete)

    // Умный ввод
    val suggestions = Toggle("suggestions", "Подсказки слов", true)
    val correction = Pick("correction", "Автокоррекция", "2",
        listOf("0" to "Отключена", "1" to "Мягкая", "2" to "Обычная", "3" to "Сильная"))
    val autoCap = Toggle("autoCap", "Заглавная буква в начале предложения", true)
    val doubleSpace = Toggle("doubleSpace", "Точка по двойному пробелу", true)
    val fixLayout = Toggle("fixLayout", "Исправлять неверную раскладку (ghbdtn → привет)", true)
    val fixCaps = Toggle("fixCaps", "Исправлять случайный Caps Lock (пРИВЕТ → Привет)", true)
    val learn = Toggle("learn", "Запоминать новые слова", true)
    val smartOptions: List<Opt<*>> = listOf(suggestions, correction, fixLayout, fixCaps, autoCap, doubleSpace, learn)

    // Буфер
    val clipHistory = Toggle("clipHistory", "Сохранять историю буфера", true)
    val clipLimit = Range("clipLimit", "Лимит записей", 200, 20, 1000)
    val clipDays = Range("clipDays", "Срок хранения, дней (0 — бессрочно)", 30, 0, 365)
    val clipSkipCards = Toggle("clipSkipCards", "Не сохранять номера карт и коды", true)
    val clipOptions: List<Opt<*>> = listOf(clipHistory, clipLimit, clipDays, clipSkipCards)

    // Прочее
    val toolbar = Str("toolbar", "settings,clipboard,emoji,symbols,themes,calc,edit,templates,size")
    val emojiRecent = Str("emojiRecent", "")
    val emojiFav = Str("emojiFav", "")
    val symbolRecent = Str("symbolRecent", "")
    val symbolFav = Str("symbolFav", "")
    val skinTone = Range("skinTone", "Оттенок кожи", 0, 0, 5)
    /** Клавиши нижней строки между «?123» и Enter, слева направо; см. Layouts.BOTTOM_KEYS. */
    val bottomRow = Str("bottomRow", Layouts.BOTTOM_DEFAULT)

    // Тема по расписанию
    val scheduleMode = Pick("scheduleMode", "Тема по расписанию", "off",
        listOf("off" to "Выключена", "time" to "По времени суток", "system" to "Как тёмная тема системы"))
    val dayTheme = Str("dayTheme", "minimal_white")
    val nightTheme = Str("nightTheme", "midnight")
    val nightFrom = Range("nightFrom", "Ночь начинается в", 21, 0, 23, " ч")
    val nightTo = Range("nightTo", "Ночь заканчивается в", 7, 0, 23, " ч")
    val themeFade = Toggle("themeFade", "Плавная смена темы", true)
    val scheduleOptions: List<Opt<*>> = listOf(scheduleMode, nightFrom, nightTo, themeFade)

    // Свои наборы эффектов
    val fxPresets = Str("fxPresets", "[]")
    val fxBindings = Str("fxBindings", "{}")

    val templates = Str("templates", "Здравствуйте!\nСпасибо!\nСейчас занят, отвечу позже.\nУже еду.")
    val onboarded = Toggle("onboarded", "Знакомство пройдено", false)
    val mascotMotion = Toggle("mascotMotion", "Анимации маскота", true)
}

/** Списки в строковых настройках: элементы разделены переводом строки. */
object Lines {
    fun parse(s: String): List<String> = s.split('\n').filter { it.isNotEmpty() }
    fun push(s: String, item: String, max: Int): String = (listOf(item) + parse(s).filter { it != item }).take(max).joinToString("\n")
    fun toggle(s: String, item: String): String {
        val list = parse(s)
        return (if (item in list) list - item else list + item).joinToString("\n")
    }
}

/** Включённые языки ввода в порядке переключения; если ничего не выбрано, остаётся русский. */
fun Prefs.languages(): List<String> =
    Languages.all.map { it.code }.filter { this[S.langToggles.getValue(it)] }.ifEmpty { listOf("ru") }
