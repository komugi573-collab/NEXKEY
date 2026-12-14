package com.nexkey.keyboard.core

/** Единица измерения: переводится через базовую единицу группы. */
class UnitDef(val symbol: String, val title: String, val toBase: (Double) -> Double, val fromBase: (Double) -> Double) {
    constructor(symbol: String, title: String, factor: Double) : this(symbol, title, { it * factor }, { it / factor })
}

class UnitGroup(val id: String, val title: String, val units: List<UnitDef>)

object Units {
    val groups: List<UnitGroup> = listOf(
        UnitGroup("length", "Длина", listOf(
            UnitDef("мм", "миллиметр", .001), UnitDef("см", "сантиметр", .01), UnitDef("м", "метр", 1.0),
            UnitDef("км", "километр", 1000.0), UnitDef("дюйм", "дюйм", .0254), UnitDef("фут", "фут", .3048),
            UnitDef("ярд", "ярд", .9144), UnitDef("миля", "миля", 1609.344), UnitDef("мор. миля", "морская миля", 1852.0))),
        UnitGroup("mass", "Масса", listOf(
            UnitDef("мг", "миллиграмм", 1e-6), UnitDef("г", "грамм", .001), UnitDef("кг", "килограмм", 1.0),
            UnitDef("т", "тонна", 1000.0), UnitDef("унция", "унция", .028349523125), UnitDef("фунт", "фунт", .45359237),
            UnitDef("пуд", "пуд", 16.3804964), UnitDef("карат", "карат", .0002))),
        UnitGroup("temperature", "Температура", listOf(
            UnitDef("°C", "градус Цельсия", { it }, { it }),
            UnitDef("°F", "градус Фаренгейта", { (it - 32) * 5 / 9 }, { it * 9 / 5 + 32 }),
            UnitDef("K", "кельвин", { it - 273.15 }, { it + 273.15 }))),
        UnitGroup("volume", "Объём", listOf(
            UnitDef("мл", "миллилитр", .001), UnitDef("л", "литр", 1.0), UnitDef("м³", "кубометр", 1000.0),
            UnitDef("галлон", "галлон США", 3.785411784), UnitDef("пинта", "пинта США", .473176473),
            UnitDef("чашка", "чашка США", .2365882365), UnitDef("ст. л.", "столовая ложка США", .01478676478))),
        UnitGroup("area", "Площадь", listOf(
            UnitDef("см²", "кв. сантиметр", .0001), UnitDef("м²", "кв. метр", 1.0), UnitDef("сотка", "сотка", 100.0),
            UnitDef("га", "гектар", 10000.0), UnitDef("км²", "кв. километр", 1e6), UnitDef("фут²", "кв. фут", .09290304),
            UnitDef("акр", "акр", 4046.8564224))),
        UnitGroup("speed", "Скорость", listOf(
            UnitDef("м/с", "метр в секунду", 1.0), UnitDef("км/ч", "километр в час", 1 / 3.6),
            UnitDef("миль/ч", "миля в час", .44704), UnitDef("узел", "узел", .5144444444444445))),
        UnitGroup("time", "Время", listOf(
            UnitDef("мс", "миллисекунда", .001), UnitDef("с", "секунда", 1.0), UnitDef("мин", "минута", 60.0),
            UnitDef("ч", "час", 3600.0), UnitDef("сутки", "сутки", 86400.0), UnitDef("нед.", "неделя", 604800.0))),
        UnitGroup("data", "Данные", listOf(
            UnitDef("Б", "байт", 1.0), UnitDef("КБ", "килобайт (1024)", 1024.0), UnitDef("МБ", "мегабайт", 1048576.0),
            UnitDef("ГБ", "гигабайт", 1073741824.0), UnitDef("ТБ", "терабайт", 1099511627776.0)))
    )

    fun convert(value: Double, from: UnitDef, to: UnitDef): Double = to.fromBase(from.toBase(value))
}
