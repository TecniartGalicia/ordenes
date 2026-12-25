package com.argalla.ordenes.nucleo

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** Momento entendido. [hora] es nula si solo se dijo el día; [dias] no está vacío si se repite. */
data class Momento(val fecha: LocalDate, val hora: LocalTime?, val dias: Set<DayOfWeek> = emptySet(), val fechaDicha: Boolean = false) {
    fun fechaHora(porDefecto: LocalTime = LocalTime.of(9, 0)): LocalDateTime = LocalDateTime.of(fecha, hora ?: porDefecto)
}

/** Convierte las palabras del usuario en fechas, horas y duraciones. Código normal: no interviene la IA. */
object Tiempos {
    private val unidades: Map<String, Int> = buildMap {
        "cero un dos tres cuatro cinco seis siete ocho nueve diez once doce trece catorce quince dieciseis diecisiete dieciocho diecinueve veinte veintiun veintidos veintitres veinticuatro veinticinco veintiseis veintisiete veintiocho veintinueve"
            .split(' ').forEachIndexed { i, w -> put(w, i) }
        put("una", 1); put("uno", 1); put("veintiuno", 21); put("veintiuna", 21); put("primero", 1)
        "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty"
            .split(' ').forEachIndexed { i, w -> put(w, i) }
    }
    private val decenas = mapOf(
        "treinta" to 30, "cuarenta" to 40, "cincuenta" to 50, "sesenta" to 60, "noventa" to 90,
        "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "ninety" to 90,
    )
    private val ordinales = mapOf(
        "first" to 1, "second" to 2, "third" to 3, "fourth" to 4, "fifth" to 5, "sixth" to 6, "seventh" to 7, "eighth" to 8, "ninth" to 9,
        "tenth" to 10, "eleventh" to 11, "twelfth" to 12, "thirteenth" to 13, "fourteenth" to 14, "fifteenth" to 15, "sixteenth" to 16,
        "seventeenth" to 17, "eighteenth" to 18, "nineteenth" to 19, "twentieth" to 20, "thirtieth" to 30,
    )
    private val semana = mapOf(
        "lunes" to 1, "martes" to 2, "miercoles" to 3, "jueves" to 4, "viernes" to 5, "sabado" to 6, "sabados" to 6, "domingo" to 7, "domingos" to 7,
        "monday" to 1, "tuesday" to 2, "wednesday" to 3, "thursday" to 4, "friday" to 5, "saturday" to 6, "sunday" to 7,
        "mondays" to 1, "tuesdays" to 2, "wednesdays" to 3, "thursdays" to 4, "fridays" to 5, "saturdays" to 6, "sundays" to 7,
    )
    private val meses: Map<String, Int> = buildMap {
        "enero febrero marzo abril mayo junio julio agosto septiembre octubre noviembre diciembre".split(' ').forEachIndexed { i, m -> put(m, i + 1) }
        "january february march april may june july august september october november december".split(' ').forEachIndexed { i, m -> put(m, i + 1) }
        put("setiembre", 9)
    }

    private fun base(s: String): String {
        var t = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        t = t.replace(Regex("\\b([ap])\\.? ?m\\b\\.?"), "$1m").replace(Regex("(\\d)(am|pm|h)\\b"), "$1 $2")
        t = t.replace(Regex("(\\d{1,2})[.h](\\d{2})\\b"), "$1:$2").replace(Regex("(\\d+)(st|nd|rd|th)\\b"), "$1")
        t = t.replace(Regex("[^a-z0-9: ]"), " ")
        return numeros(t.replace(Regex("\\s+"), " ").trim())
    }

    /** «treinta y cinco» y «thirty five» → 35. */
    private fun numeros(s: String): String {
        val p = s.split(' ')
        val out = ArrayList<String>()
        var i = 0
        while (i < p.size) {
            val d = decenas[p[i]]
            val conY = p.getOrNull(i + 1) == "y"
            val u = unidades[p.getOrNull(if (conY) i + 2 else i + 1)] ?: ordinales[p.getOrNull(i + 1)]
            val ingles = p[i] in setOf("twenty", "thirty", "forty", "fifty", "sixty", "ninety")
            when {
                d != null && u != null && u in 1..9 && (conY != ingles) -> { out += (d + u).toString(); i += if (conY) 3 else 2 }
                d != null -> { out += d.toString(); i++ }
                unidades[p[i]] != null -> { out += unidades[p[i]].toString(); i++ }
                ordinales[p[i]] != null && p[i] != "second" -> { out += ordinales[p[i]].toString(); i++ }
                else -> { out += p[i]; i++ }
            }
        }
        return out.joinToString(" ")
    }

    fun duracion(s: String): Duration? {
        // «a» y «an» son 1 en inglés; «media hora», «cuarto de hora» y compañía van antes que los números
        var t = " " + base(s) + " "
        var seg = 0L
        fun toma(r: String, n: (MatchResult) -> Long) {
            Regex(r).findAll(t).toList().forEach { seg += n(it) }
            t = t.replace(Regex(r), " ")
        }
        toma("\\b3 cuartos de hora\\b|\\b(?:3|three) quarters of an hour\\b") { 2700 }
        toma("\\b(\\d+) horas? y media\\b|\\b(\\d+) hours? and a half\\b|\\b(\\d+) and a half hours\\b") { m -> m.groupValues.drop(1).first { it.isNotEmpty() }.toLong() * 3600 + 1800 }
        toma("\\bhora y media\\b|\\b(?:an|a) hour and a half\\b") { 5400 }
        toma("\\bhora y cuarto\\b") { 4500 }
        toma("\\bmedia hora\\b|\\bhalf (?:an |a )?hour\\b") { 1800 }
        toma("\\b(?:1 )?cuarto de hora\\b|\\b(?:a )?quarter of an hour\\b") { 900 }
        toma("\\b(\\d+) minutos? y medio\\b") { it.groupValues[1].toLong() * 60 + 30 }
        toma("\\b(\\d+) (?:horas?|hours?|h)\\b") { it.groupValues[1].toLong() * 3600 }
        toma("\\b(\\d+) (?:minutos?|minutes?|mins?|m)\\b") { it.groupValues[1].toLong() * 60 }
        toma("\\b(\\d+) (?:segundos?|seconds?|segs?|secs?|s)\\b") { it.groupValues[1].toLong() }
        toma("\\b(?:a|an) hour\\b") { 3600 }
        toma("\\ba minute\\b") { 60 }
        return if (seg > 0) Duration.ofSeconds(seg) else null
    }

    /** [tardePorDefecto]: «a las cinco» sin más es por la tarde en una cita, pero por la mañana en una alarma. */
    fun momento(s: String, ahora: LocalDateTime, tardePorDefecto: Boolean = false): Momento? {
        var t = " " + base(s) + " "
        val en = Regex("\\b(?:dentro de|en|in) (.+)").find(t)
        val d = duracion(en?.groupValues?.get(1) ?: s)
        if (d != null && (en != null || !Regex(" a las | at |:").containsMatchIn(t))) {
            val f = ahora.plus(d)
            return Momento(f.toLocalDate(), f.toLocalTime().withNano(0), fechaDicha = true)
        }
        fun quita(r: String): MatchResult? {
            val m = Regex(r).find(t) ?: return null
            t = t.replaceRange(m.range, " ")
            return m
        }

        // franja del día: primero, porque «mañana» significa dos cosas
        var pm: Boolean? = null
        var franja: LocalTime? = null
        if (quita("\\b(?:de|por|a) la manana\\b|\\bin the morning\\b|\\bthis morning\\b|\\besta manana\\b|(?<=tomorrow )morning\\b|\\bmorning\\b|\\bde la madrugada\\b") != null) { pm = false; franja = LocalTime.of(9, 0) }
        if (quita("\\b(?:de|por|a|esta) (?:la )?tarde\\b|\\b(?:in the |this )?afternoon\\b|\\b(?:in the |this )?evening\\b") != null) { pm = true; franja = LocalTime.of(17, 0) }
        if (quita("\\b(?:de|por|a|esta) (?:la )?noche\\b|\\btonight\\b|\\bat night\\b") != null) { pm = true; franja = LocalTime.of(21, 0) }
        quita("\\bam\\b")?.let { pm = false }
        quita("\\bpm\\b")?.let { pm = true }

        // día
        val hoy = ahora.toLocalDate()
        var fecha: LocalDate? = null
        val dias = LinkedHashSet<DayOfWeek>()
        when {
            quita("\\bpasado manana\\b|\\b(?:the )?day after tomorrow\\b") != null -> fecha = hoy.plusDays(2)
            quita("\\bmanana\\b|\\btomorrow\\b") != null -> fecha = hoy.plusDays(1)
            quita("\\bhoy\\b|\\btoday\\b") != null -> fecha = hoy
        }
        if (quita("\\btodos los dias\\b|\\bcada dia\\b|\\bevery ?day\\b|\\bdaily\\b|\\ba diario\\b") != null) dias += DayOfWeek.entries
        if (quita("\\bentre semana\\b|\\b(?:on |every )?weekdays?\\b|\\bde 1 a viernes\\b|\\bde lunes a viernes\\b|\\bmonday (?:to|through) friday\\b") != null) dias += DayOfWeek.entries.take(5)
        if (quita("\\blos fines de semana\\b|\\b(?:on |every )?weekends\\b") != null) dias += listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
        val mes = meses.keys.joinToString("|")
        (quita("\\b(\\d{1,2}) (?:de |of )?($mes)\\b")?.let { it.groupValues[1].toInt() to meses.getValue(it.groupValues[2]) }
            ?: quita("\\b($mes) (?:the )?(\\d{1,2})\\b(?!:)")?.let { it.groupValues[2].toInt() to meses.getValue(it.groupValues[1]) })?.let { (dia, m) ->
            fecha = fechaValida(hoy.year, m, dia)?.let { if (it < hoy) fechaValida(hoy.year + 1, m, dia) else it } ?: return null
        }
        if (fecha == null) quita("\\b(?:el )?dia (\\d{1,2})\\b|\\bon the (\\d{1,2})\\b")?.let { m ->
            val dia = m.groupValues.drop(1).first { it.isNotEmpty() }.toInt()
            fecha = (0L..12L).asSequence().mapNotNull { n -> hoy.plusMonths(n).let { fechaValida(it.year, it.monthValue, dia) } }.firstOrNull { it >= hoy } ?: return null
        }
        val repite = Regex("\\b(?:todos los|cada|los|every)\\b").containsMatchIn(t)
        val sem = semana.keys.joinToString("|")
        val nombrados = Regex("\\b($sem)\\b").findAll(t).map { DayOfWeek.of(semana.getValue(it.value)) }.toList()
        if (nombrados.isNotEmpty()) {
            if (repite || nombrados.size > 1 || Regex("\\b(?:${semana.keys.filter { it.endsWith("ys") }.joinToString("|")})\\b").containsMatchIn(t)) dias += nombrados
            else if (fecha == null) fecha = hoy.with(TemporalAdjusters.next(nombrados.first()))
            t = t.replace(Regex("\\b($sem)\\b"), " ")
        }
        if (fecha == null && quita("\\b(?:la )?(?:semana que viene|proxima semana|semana proxima)\\b|\\bnext week\\b") != null) fecha = hoy.with(TemporalAdjusters.next(DayOfWeek.MONDAY))

        // hora
        var hora: LocalTime? = null
        fun pon(h: Int, m: Int) {
            if (h !in 0..24 || m !in 0..59) return
            val hh = when {
                pm == true && h < 12 -> h + 12
                pm == false && h == 12 -> 0
                pm == null && tardePorDefecto && h in 1..7 -> h + 12
                else -> h % 24
            }
            hora = LocalTime.of(hh, m)
        }
        val exactas = { r: String, f: (List<Int>) -> Unit -> if (hora == null) quita(r)?.let { m -> f(m.groupValues.drop(1).filter { it.isNotEmpty() }.map(String::toInt)) } }
        if (quita("\\b(?:al? )?mediodia\\b|\\b(?:at )?noon\\b") != null) hora = LocalTime.NOON
        else if (quita("\\b(?:a )?(?:la )?medianoche\\b|\\b(?:at )?midnight\\b") != null) hora = LocalTime.MIDNIGHT
        exactas("\\b(\\d{1,2}):(\\d{2})\\b") { pon(it[0], it[1]) }
        exactas("\\bhalf past (\\d{1,2})\\b") { pon(it[0], 30) }
        exactas("\\b(?:a )?quarter past (\\d{1,2})\\b") { pon(it[0], 15) }
        exactas("\\b(?:a )?quarter to (\\d{1,2})\\b") { pon(it[0], 0); hora = hora?.minusMinutes(15) }
        exactas("\\b(\\d{1,2}) (?:minutes )?past (\\d{1,2})\\b") { pon(it[1], it[0]) }
        exactas("\\b(\\d{1,2}) (?:minutes )?to (\\d{1,2})\\b") { v -> pon(v[1], 0); hora = hora?.minusMinutes(v[0].toLong()) }
        exactas("\\b(\\d{1,2}) y media\\b") { pon(it[0], 30) }
        exactas("\\b(\\d{1,2}) y cuarto\\b") { pon(it[0], 15) }
        exactas("\\b(\\d{1,2}) menos cuarto\\b") { pon(it[0], 0); hora = hora?.minusMinutes(15) }
        exactas("\\b(\\d{1,2}) menos (\\d{1,2})\\b") { v -> pon(v[0], 0); hora = hora?.minusMinutes(v[1].toLong()) }
        exactas("\\b(\\d{1,2}) (?:y )?(\\d{2})\\b") { pon(it[0], it[1]) }
        exactas("\\b(\\d{1,2}) y (\\d{1,2})\\b") { pon(it[0], it[1]) }
        exactas("\\b(\\d{1,2}) hundred\\b") { pon(it[0], 0) }
        exactas("\\b(\\d{1,2})\\b") { pon(it[0], 0) }
        if (hora == null && franja != null && (fecha != null || dias.isNotEmpty() || !s.isBlank())) hora = franja

        if (hora == null && fecha == null && dias.isEmpty()) return null
        val dicha = fecha != null
        val h = hora
        val f = fecha ?: when {
            dias.isNotEmpty() -> (0L..7L).map { hoy.plusDays(it) }.first { it.dayOfWeek in dias && (it > hoy || h == null || h > ahora.toLocalTime()) }
            h != null && h <= ahora.toLocalTime() -> hoy.plusDays(1)
            else -> hoy
        }
        return Momento(f, h, dias, dicha)
    }

    private val diaDicho = Regex(
        "\\b(?:pasado manana|(?<!la )manana|hoy|todos los dias|cada dia|entre semana|(?:el |este |los |proximo )*(?:lunes|martes|miercoles|jueves|viernes|sabados?|domingos?)" +
            "|day after tomorrow|tomorrow|today|every day|weekdays|(?:next |every |on )*(?:mon|tues|wednes|thurs|fri|satur|sun)days?)\\b",
    )
    private val franjaDicha = Regex("\\b(?:(?:de|por) la (?:manana|tarde|noche|madrugada)|esta (?:tarde|noche)|am|pm|in the (?:morning|afternoon|evening)|tonight|at night)\\b")

    /**
     * Si el modelo se deja el día o la parte del día («el viernes», «de la tarde»), se recupera de la orden: poner una alarma
     * en otro día sin avisar es peor que no ponerla. [ocupado] son otros datos de la orden, como el título de la cita.
     */
    fun completa(orden: String, valor: String, ocupado: String = ""): String {
        fun plano(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("\\b([ap])\\. ?m\\b\\.?"), "$1m")
        var o = plano(orden)
        listOf(valor, ocupado).map(::plano).filter { it.isNotBlank() }.forEach { o = o.replace(it, " ; ") }
        val v = plano(valor)
        val dia = if (diaDicho.containsMatchIn(v)) "" else diaDicho.find(o)?.value.orEmpty()
        val franja = if (franjaDicha.containsMatchIn(v) || Regex("\\b(?:1[3-9]|2[0-3])(?::|\\b)").containsMatchIn(v)) "" else franjaDicha.find(o)?.value.orEmpty()
        return listOf(dia, valor, franja).filter { it.isNotBlank() }.joinToString(" ")
    }

    private fun fechaValida(a: Int, m: Int, d: Int): LocalDate? = try { LocalDate.of(a, m, d) } catch (_: Exception) { null }

    /** «al cincuenta por ciento», «máximo», «80%» → 0..100. */
    fun porcentaje(s: String): Int? {
        val t = base(s)
        if (Regex("\\b(?:maximo|maximum|full|tope|cien|hundred)\\b").containsMatchIn(t)) return 100
        if (Regex("\\b(?:minimo|minimum)\\b").containsMatchIn(t)) return 0
        val extra = mapOf("setenta" to 70, "ochenta" to 80, "seventy" to 70, "eighty" to 80)
        extra.entries.firstOrNull { Regex("\\b${it.key}\\b").containsMatchIn(t) }?.let { return it.value }
        return Regex("\\b(\\d{1,3})\\b").find(t)?.value?.toInt()?.coerceIn(0, 100)
    }
}
