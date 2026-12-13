package com.nexkey.keyboard.core

data class EmojiItem(val group: String, val emoji: String, val toneBase: String, val keywords: String) {
    /** tone: 0 — без оттенка, 1..5 — оттенки Unicode. */
    fun withTone(tone: Int): String =
        if (tone !in 1..5 || toneBase.isEmpty()) emoji
        else toneBase.replace("🏻", String(Character.toChars(0x1F3FA + tone)))
}

object EmojiCatalog {
    val groups = listOf(
        "faces" to "😀", "people" to "👋", "animals" to "🐻", "nature" to "🌿", "food" to "🍔",
        "sport" to "⚽", "transport" to "🚗", "objects" to "💡", "symbols" to "❤️", "flags" to "🏁"
    )

    fun parse(lines: List<String>): List<EmojiItem> = lines.mapNotNull {
        val p = it.split('\t')
        if (p.size == 4) EmojiItem(p[0], p[1], p[2], p[3]) else null
    }

    fun search(items: List<EmojiItem>, query: String, limit: Int = 60): List<EmojiItem> {
        val q = query.trim().lowercase().replace('ё', 'е')
        if (q.isEmpty()) return emptyList()
        return items.mapNotNull { item ->
            val k = item.keywords.replace('ё', 'е')
            val words = k.split('|').map { it.trim() }
            val score = when {
                q in words -> 0
                words.any { it.startsWith(q) } -> 1
                k.contains(q) -> 2
                else -> return@mapNotNull null
            }
            score to item
        }.sortedBy { it.first }.take(limit).map { it.second }
    }
}

object SymbolCatalog {
    private fun w(s: String) = s.split(' ')
    private fun c(s: String): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < s.length) {
            val n = Character.charCount(s.codePointAt(i))
            out.add(s.substring(i, i + n))
            i += n
        }
        return out
    }

    private val base: List<Pair<String, List<String>>> = listOf(
        "Математика" to c("+−±×÷=≠≈≡∞√∛∑∏∫∂∆∇∈∉∅∩∪⊂⊃⊆⊇∧∨¬∀∃∝∠⊥∥°′″‰‱"),
        "Дроби" to c("½⅓⅔¼¾⅕⅖⅗⅘⅙⅚⅐⅛⅜⅝⅞⅑⅒"),
        "Стрелки" to c("←↑→↓↔↕↖↗↘↙⇐⇑⇒⇓⇔⇕↩↪↺↻➜➤➔⟵⟶⟷↦⇄⇆"),
        "Валюты" to c("₽\$€£¥₴₸₩₹₺₼₾¢₿₫₱₪₦"),
        "Фигуры" to c("■□▪▫▲△▼▽◆◇○●◎◉◐◑★☆⬟⬢⬡▰▱◢◣◤◥"),
        "Греческие" to c("αβγδεζηθικλμνξοπρστυφχψωΓΔΘΛΞΠΣΦΨΩ"),
        "Сравнения" to c("<>≤≥≦≧≪≫≮≯≰≱≺≻∼≃≅≉≢"),
        "Звёзды и сердца" to c("★☆✦✧✩✪✫✬✭✮✯✰⋆✴✵✶✷✸♥♡❤❥❣❦❧"),
        "Типографика" to c("«»„“”‘’—–‒…·•§¶©®™℠№†‡‖¦¡¿‽⁂※"),
        "Декор" to c("✓✔✗✘✕✚✜✢✣✤✥❀❁❂❃❇❈❉❊❋☀☁☂☃☘☯☮♪♫♬♠♣♦⚡⚔⚙⚑"),
        "Надстрочные" to c("⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾ⁿⁱ"),
        "Подстрочные" to c("₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎ₐₑₒₓ")
    )

    private val kaomoji: Pair<String, List<String>> =
        "Каомодзи" to listOf(
            "(＾▽＾)", "(◕‿◕)", "(≧◡≦)", "(｡♥‿♥｡)", "(╯°□°)╯︵ ┻━┻", "┬─┬ノ( º _ ºノ)", "¯\\_(ツ)_/¯", "(╥﹏╥)", "(⊙_⊙)",
            "(¬‿¬)", "(•_•)", "( •_•)>⌐■-■", "(⌐■_■)", "ʕ•ᴥ•ʔ", "(=^･ω･^=)", "(づ｡◕‿‿◕｡)づ", "(ง'̀-'́)ง", "(￣ω￣)", "( ˘ ³˘)♥",
            "(－_－) zzZ", "ヽ(・∀・)ﾉ", "(；一_一)", "(＠_＠)", "٩(◕‿◕｡)۶")

    /** «Каомодзи» всегда последняя: поиск по символам её пропускает. */
    val categories: List<Pair<String, List<String>>> =
        base + SymbolData.extra.map { (title, chars) -> title to c(chars) } + kaomoji

    private val aliases: Map<String, String> = buildMap {
        listOf(
            "₽" to "рубль", "\$" to "доллар", "€" to "евро", "£" to "фунт", "¥" to "иена юань", "₴" to "гривна",
            "₸" to "тенге", "₿" to "биткоин", "№" to "номер", "°" to "градус", "√" to "корень", "∞" to "бесконечность",
            "∑" to "сумма", "∫" to "интеграл", "≈" to "примерно", "≠" to "не равно", "©" to "копирайт",
            "α" to "альфа", "β" to "бета", "γ" to "гамма", "δ" to "дельта", "π" to "пи", "λ" to "лямбда", "μ" to "мю",
            "σ" to "сигма", "ω" to "омега", "✓" to "галочка да", "✗" to "крестик нет", "♪" to "нота музыка"
        ).forEach { put(it.first, it.second) }
    }

    fun search(query: String, limit: Int = 60): List<String> {
        val q = query.trim().lowercase().replace('ё', 'е')
        if (q.isEmpty()) return emptyList()
        return categories.dropLast(1).flatMap { (title, list) ->
            val categoryHit = title.lowercase().replace('ё', 'е').startsWith(q) ||
                (q.length >= 3 && SymbolData.keywords[title]?.replace('ё', 'е')?.split(' ')?.any { it.startsWith(q) } == true)
            list.filter {
                categoryHit || it == q || aliases[it]?.contains(q) == true ||
                    (q.length >= 3 && Character.getName(it.codePointAt(0))?.lowercase()?.contains(q) == true)
            }
        }.distinct().take(limit)
    }
}
