package ru.wonderwords.game

import kotlin.random.Random

data class W(val text: String, val row: Int, val col: Int, val horizontal: Boolean)
data class Level(val number: Int, val base: String, val letters: String, val words: List<W>)

object Levels {

    const val TOTAL = 999

    private val bases = linkedMapOf(
        "РОМАН" to listOf("НОРА", "РАНО", "НОРМА", "РОМ", "МОР"),
        "МОСТЫ" to listOf("МОСТ", "МЫСО", "СОМ", "ТОМ", "МОТ"),
        "СПОРТ" to listOf("ПОРТ", "ТОРС", "РОСТ", "СТОП", "СПОР", "СОР", "ТОП", "РОТ"),
        "ВОЛНА" to listOf("ОВАЛ", "НОВА", "ВОЛ", "ЛОВ"),
        "ПТИЦА" to listOf("ПИЦА", "ТИП"),
        "МАСЛО" to listOf("САЛО", "МАЛО", "ЛОМ", "ОСА", "САМ"),
        "РАДИО" to listOf("ДАР", "ОДА", "РОД", "АИД", "РАД"),
        "АРБУЗ" to listOf("ЗУБ", "РАБ", "БАР", "УРА", "РУБ", "БУР"),
        "ДИВАН" to listOf("ВИНА", "ДИВА", "ИВА"),
        "СТЕНА" to listOf("СЕНА", "НАС", "СЕТ", "ТЕС"),
        "РУЧКА" to listOf("КРУЧА", "КУЧА", "РУКА", "РАК", "УРА", "КУР"),
        "УСПЕХ" to listOf("СПЕХ", "СУП", "ПУХ"),
        "ГЕРОЙ" to listOf("ГОРЕ", "РОГ", "ЕГО"),
        "КРЫША" to listOf("ШАР", "ШАРЫ", "РАК", "АКР", "РЫК"),
        "ДРАКОН" to listOf("НАРОД", "КРАН", "НОРА", "РОК", "ДАР", "ДОК", "КОН", "КОД"),
        "СТЕКЛО" to listOf("СТОЛ", "ОСЕЛ", "ЛЕТО", "СТОК", "ТОЛК", "ЛЕС", "СОК", "КОЛ", "ТОК"),
        "СОЛНЦЕ" to listOf("СЛОН", "СЕЛО", "ОСЕЛ", "НОС", "СОН", "ЛЕС"),
        "КАРТОН" to listOf("КОРТ", "ТРОН", "КРАН", "НОРА", "КРОТ", "РОТ", "РАК", "ТОК"),
        "ЧУДЕСА" to listOf("ДУША", "ЕДА", "САД", "ЧАС", "СУД"),
        "ФУТБОЛ" to listOf("БОЛТ", "ТУФ", "БОТ", "ЛОТ"),
        "МЕЛОДИЯ" to listOf("ДОЛЯ", "ДЕЛО", "ИДОЛ"),
        "ПОДУШКА" to listOf("ПУШКА", "ДУШ", "ДУША", "ПОД"),
        "ЗЕРКАЛО" to listOf("ЛАЗЕР", "РОЗА", "ЗАРОК", "КРЕОЛ", "РОК"),
        "РАКЕТА" to listOf("КАРЕТА", "КАТЕР", "ТАРА", "КАРТА", "РАК", "АКТ"),
        "ЛОЖКА" to listOf("ЖАЛО", "ЛАК", "КОЛ"),
        "ТОПОР" to listOf("ПОРТ", "ТОП", "РОТ", "ОРТ"),
        "ГРОЗА" to listOf("ГОРА", "РОЗА", "РОГ", "ГАЗ"),
        "ПАРОМ" to listOf("ОМАР", "ПАР", "РОМ", "МОР"),
        "ВЕСНА" to listOf("НАВЕС", "ВЕНА", "ВЕС", "СЕВ"),
        "ЛИМОН" to listOf("ЛОМ", "МИЛ", "ОНИ", "НИЛ"),
        "КОРМА" to listOf("КОРМ", "КОМА", "КОРА", "МРАК", "РАК"),
        "СЛОВО" to listOf("ВОЛОС", "СОЛО", "ВОЛ", "ЛОВ"),
        "МЕТРО" to listOf("МОРЕ", "МЕТ", "ОРТ", "МОР", "РОМ", "ТОМ"),
        "РЕЧКА" to listOf("РЕКА", "ЧЕК", "РАК", "АКР"),
        "МЫШКА" to listOf("КАМЫШ", "МАК", "МЫШ"),
        "РЫБА" to listOf("РАБЫ", "БАР", "РАБ"),
        "БУКВА" to listOf("БУКА", "КУБ", "БАК"),
        "ПИРОГ" to listOf("ПИР", "РОГ", "ИГО"),
        "ПОЛК" to listOf("ПОЛ", "КОЛ"),
        "ТОРТ" to listOf("РОТ", "ТОТ", "ТОР", "ОРТ"),
        "СНЕГ" to listOf("ГЕН"),
        "ЛИСТОК" to listOf("ЛИСТ", "ЛИК", "ТОК", "СТОК", "СОК", "КОЛ"),
        "ДОСКА" to listOf("СОКА", "ОСА", "СОК", "КОД", "ДОК"),
        "ЯКОРЬ" to listOf("ЯРКО", "РОК", "КОРЬ"),
        "ПЕНАЛ" to listOf("ПЛЕН", "ПЕНА", "НАЛЕП"),
        "ВЕНОК" to listOf("ВЕКО", "КОН", "ОВЕН", "НОК"),
        "СЛАВА" to listOf("ЛАВА", "САЛ", "ВАЛ"),
        "МАШИНА" to listOf("ШИНА", "МИНА", "НАША"),
        "МЕБЕЛЬ" to listOf("ЕЛЬ", "МЕЛЬ"),
        "КАМЕНЬ" to listOf("НАМЕК", "МЕНА"),
        "КАПИТАН" to listOf("КАНАТ", "ПИКА", "КИТ", "ТИК", "КАП"),
        "ПРИЗРАК" to listOf("КАПРИЗ", "ПРИЗ", "ПАРИК", "ИКРА", "РАЗ", "КРАП"),
        "ТЕЛЕФОН" to listOf("ФЕНОЛ", "ЛЕТО", "ЛОТ", "НОТ", "ТОН", "ФОН"),
        "ЗДАНИЕ" to listOf("ИЕНА", "ДЕЗА", "ЕДА"),
        "СКАЛА" to listOf("ЛАСКА", "ЛАК", "САК", "КАЛ"),
        "ПЛОЩАДЬ" to listOf("ОПАЛ", "ПОЛ", "ДАЛЬ", "ПАЛ"),
        "ОРКЕСТР" to listOf("СЕКТОР", "КОРТ", "ТОРС", "РОСТ", "КРОТ", "СТОК", "РОК", "ТОР", "СЕТ"),
        "ПЛАНЕТА" to listOf("ЛАПТА", "ПЛАН", "ПЛЕН", "НАЛЕП"),
        "КОРАБЛЬ" to listOf("БРАК", "БАРК", "КРАБ", "КОРЬ", "РАБ"),
        "ПОМИДОР" to listOf("ПРИМО", "РОД", "ДОМ", "ДИМ", "МОР"),
        "ГРАНИТ" to listOf("ТИРАН", "ТИГР", "ИГРА", "РАНТ", "ГРАН"),
        "ВОКЗАЛ" to listOf("ВОЛК", "КОЗА", "ЗАЛ", "ВОЛ", "КОЛ"),
        "ПУГАЛО" to listOf("ГАЛОП", "УГОЛ", "ЛУГА", "ЛУПА", "ГОЛ", "ПОЛ"),
        "ЗВЕЗДА" to listOf("ЗАЕЗД", "ДЕЗА", "ЕДА"),
        "ПЕРСОНА" to listOf("ОПЕРА", "ПОРА", "ПЕРО", "СПОР", "СЕНО", "ПЕС"),
        "ЛЕТО" to listOf("ТЕЛО", "ЛОТ", "ТОЛ", "ЛЕТ"),
        "СТОЛИЦА" to listOf("СТОЛ", "ЛИСТ", "ЛИСА", "САЛО", "СИЛА", "ОСА"),
        "КАРТИНА" to listOf("КАРТА", "ТИРАН", "ИКРА", "КАНТ", "НИТКА", "РАК", "КИТ", "АКТ", "ТАРА"),
        "ПИРАМИДА" to listOf("АМПИР", "РАМПА", "МИРА", "ДАРИМ", "ПАРА", "ДАР"),
        "КОЛЕСО" to listOf("СЕЛО", "ОСЕЛ", "ЛЕС", "СОК", "КОЛ", "ОКО"),
        "КОРЗИНА" to listOf("КРОНА", "ЗОНА", "НОРА", "РОЗА", "ИРА", "РАК"),
        "ВЕРТОЛЕТ" to listOf("ВЕРТОЛ", "ВЕТЕР", "РЕЛЕ", "ЛЕТО", "ЛОТ", "ТОТ", "РОТ", "ВОР"),
        "ЗАМОК" to listOf("МАЗОК", "КОЗА", "МАК"),
        "КОФТА" to listOf("ФАКТ", "КОТ", "ТОК", "ТАК"),
        "ПОРТРЕТ" to listOf("ПОРТ", "РОТ", "ТОП", "ПОЕТ", "ТРОП"),
        "КОРОВА" to listOf("КОРА", "ВОРА", "ВОР", "РОВ"),
        "ОБЛАКО" to listOf("КОЛБА", "ОКО", "ЛОБ", "БОК", "БАК"),
        "ВАЛЕНОК" to listOf("ВОЛК", "ВЕНОК", "ОВЕН", "КОЛ", "НАЛ"),
        "ЗАРЯДКА" to listOf("ЗАРЯ", "КАДР", "РАЗ", "ДАР", "РАК"),
        "РАДИУС" to listOf("УРА", "ДАР", "САД", "ИРА", "РАД"),
        "МАГНИТ" to listOf("МИНА", "МАГИ", "ГАМ"),
        "МАРКА" to listOf("КАРА", "МАК", "КРАМ"),
        "ЛАМПА" to listOf("ЛАМА", "ЛАПА", "МАЛ", "ПАЛ"),
        "ФАРТУК" to listOf("ФАКТ", "ТУФ", "ФАРТ"),
        "КАРАВАН" to listOf("ВАРАН", "КАРА", "КРАН", "ВАТА", "РАК", "АРА"),
        "ПАРУС" to listOf("СУП", "ПАРУ", "УРА"),
        "БУРЯ" to listOf("РУБ", "БАР", "УРА"),
        "ВЕТКА" to listOf("КЕТА", "АКТ", "ТАК"),
        "ЯБЛОКО" to listOf("ЛОБ", "КОЛ", "БОК"),
        "КИНО" to listOf("ОНИ", "КОН"),
        "ПИЛА" to listOf("ЛИПА", "ЛАПА", "ПАЛ"),
        "КОРАЛЛ" to listOf("КОРА", "ЛАК")
    )

    private val baseList = bases.keys.toList()

    // Запасной пазл: раскладка зависит от номера уровня, соседние не выглядят одинаково.
    private const val FALLBACK_BASE = "КРУПА"
    private val FALLBACK_SUBS = listOf("УРА", "ПАУК", "РАК", "КУРА", "РУКА", "ПАР")

    private val FALLBACK_STATIC = Level(
        -1, FALLBACK_BASE, FALLBACK_BASE, listOf(
            W("КРУПА", 1, 0, true),
            W("УРА", 0, 1, false),
            W("ПАУК", 1, 3, false),
            W("РАК", 4, 1, true)
        )
    )

    private val cache = HashMap<Int, Level>(128)

    fun baseName(index: Int): String = baseList[index % baseList.size]

    fun generate(index: Int): Level {
        cache[index]?.let { return it }
        val level = build(index) ?: fallbackFor(index)
        cache[index] = level
        return level
    }

    // Смещение 50 гарантирует положительные координаты в ключе:
    // слово может начаться на колонке -2, и декодирование должно совпадать с кодированием.
    private const val OFF = 50

    private fun cellKey(r: Int, c: Int): Int = (r + OFF) * 1000 + (c + OFF)
    private fun keyRow(k: Int): Int = k / 1000 - OFF
    private fun keyCol(k: Int): Int = k % 1000 - OFF

    private class Cells {
        val h = HashMap<Int, Char>()
        val v = HashMap<Int, Char>()
        fun has(r: Int, c: Int): Boolean {
            val k = cellKey(r, c)
            return h.containsKey(k) || v.containsKey(k)
        }
    }

    private fun canPlace(word: String, row: Int, col: Int, horizontal: Boolean, cells: Cells): Boolean {
        val n = word.length
        for (i in 0 until n) {
            val r = if (horizontal) row else row + i
            val c = if (horizontal) col + i else col
            val k = cellKey(r, c)
            val inH = cells.h.containsKey(k)
            val inV = cells.v.containsKey(k)
            if (horizontal) {
                if (inH) return false
                if (inV && cells.v[k] != word[i]) return false
                if (!inH && !inV) {
                    if (cells.has(r - 1, c) || cells.has(r + 1, c)) return false
                }
            } else {
                if (inV) return false
                if (inH && cells.h[k] != word[i]) return false
                if (!inH && !inV) {
                    if (cells.has(r, c - 1) || cells.has(r, c + 1)) return false
                }
            }
        }
        return if (horizontal) {
            !(cells.has(row, col - 1) || cells.has(row, col + n))
        } else {
            !(cells.has(row - 1, col) || cells.has(row + n, col))
        }
    }

    private fun place(word: String, row: Int, col: Int, horizontal: Boolean, cells: Cells) {
        for (i in word.indices) {
            val r = if (horizontal) row else row + i
            val c = if (horizontal) col + i else col
            val k = cellKey(r, c)
            if (horizontal) cells.h[k] = word[i] else cells.v[k] = word[i]
        }
    }

    // Общий конструктор раскладки: база горизонтально, подслова цепляются к пересечениям.
    private class Layout(val placed: ArrayList<W>, val cells: Cells)

    private fun assemble(rnd: Random, base: String, subs: List<String>, maxSubs: Int): Layout? {
        val take = subs.shuffled(rnd).take(maxSubs)
        if (take.isEmpty()) return null
        val r0 = take.maxOf { it.length }
        val cells = Cells()
        val placed = ArrayList<W>()
        place(base, r0, 2, true, cells)
        placed.add(W(base, r0, 2, true))

        for (s in take) {
            var bestR = 0; var bestC = 0; var bestH = false; var ok = false
            for ((k, ch) in cells.h) {
                val r = keyRow(k); val c = keyCol(k)
                for (i in s.indices) {
                    if (s[i] != ch) continue
                    if (!ok && canPlace(s, r - i, c, false, cells)) {
                        bestR = r - i; bestC = c; bestH = false; ok = true
                    }
                }
            }
            for ((k, ch) in cells.v) {
                val r = keyRow(k); val c = keyCol(k)
                for (i in s.indices) {
                    if (s[i] != ch) continue
                    if (!ok && canPlace(s, r, c - i, true, cells)) {
                        bestR = r; bestC = c - i; bestH = true; ok = true
                    }
                }
            }
            if (ok) {
                place(s, bestR, bestC, bestH, cells)
                placed.add(W(s, bestR, bestC, bestH))
            }
        }
        return if (placed.size >= 3) Layout(placed, cells) else null
    }

    private fun boundsOf(cells: Cells): IntArray {
        var minR = Int.MAX_VALUE; var maxR = Int.MIN_VALUE
        var minC = Int.MAX_VALUE; var maxC = Int.MIN_VALUE
        for (k in cells.h.keys) {
            val r = keyRow(k); val c = keyCol(k)
            if (r < minR) minR = r; if (r > maxR) maxR = r
            if (c < minC) minC = c; if (c > maxC) maxC = c
        }
        for (k in cells.v.keys) {
            val r = keyRow(k); val c = keyCol(k)
            if (r < minR) minR = r; if (r > maxR) maxR = r
            if (c < minC) minC = c; if (c > maxC) maxC = c
        }
        return intArrayOf(minR, maxR, minC, maxC)
    }

    private fun crossingsOf(cells: Cells): Int {
        var crossings = 0
        for (k in cells.h.keys) if (cells.v.containsKey(k)) crossings++
        return crossings
    }

    private fun build(index: Int): Level? {
        val rnd = Random(index.toLong())
        val base = baseList[index % baseList.size]
        val subs = bases[base]!!
        for (attempt in 0 until 80) {
            val layout = assemble(rnd, base, subs, 4 + rnd.nextInt(3)) ?: continue
            if (crossingsOf(layout.cells) < 2) continue
            val b = boundsOf(layout.cells)
            if (b[1] - b[0] + 1 > 9 || b[3] - b[2] + 1 > 9) continue
            val words = layout.placed.map { W(it.text, it.row - b[0], it.col - b[2], it.horizontal) }
            return Level(index, base, base, words)
        }
        return null
    }

    private fun fallbackFor(index: Int): Level {
        val rnd = Random(index.toLong() + 777)
        for (attempt in 0 until 20) {
            val layout = assemble(rnd, FALLBACK_BASE, FALLBACK_SUBS, 3 + rnd.nextInt(2)) ?: continue
            if (crossingsOf(layout.cells) < 1) continue
            val b = boundsOf(layout.cells)
            val words = layout.placed.map { W(it.text, it.row - b[0], it.col - b[2], it.horizontal) }
            return Level(index, FALLBACK_BASE, FALLBACK_BASE, words)
        }
        return FALLBACK_STATIC.copy(number = index)
    }
}
