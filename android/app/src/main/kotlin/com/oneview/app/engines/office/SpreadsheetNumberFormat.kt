package com.oneview.app.engines.office

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Applies the commonly used parts of Excel number format codes: positive/negative/zero sections,
 * currency symbols and other literals, decimals, grouping, percentages, dates, and times.
 * Anything it does not understand is shown as the plain stored value.
 */
internal object SpreadsheetNumberFormat {

    private val BUILT_IN = mapOf(
        1 to "0", 2 to "0.00", 3 to "#,##0", 4 to "#,##0.00",
        5 to "$#,##0", 6 to "$#,##0", 7 to "$#,##0.00", 8 to "$#,##0.00",
        9 to "0%", 10 to "0.00%",
        14 to "m/d/yyyy", 15 to "d-mmm-yy", 16 to "d-mmm", 17 to "mmm-yy",
        18 to "h:mm", 19 to "h:mm:ss", 20 to "h:mm", 21 to "h:mm:ss", 22 to "m/d/yyyy h:mm",
        37 to "#,##0", 38 to "#,##0", 39 to "#,##0.00", 40 to "#,##0.00",
        41 to "#,##0", 42 to "$#,##0", 43 to "#,##0.00", 44 to "$#,##0.00",
        45 to "mm:ss", 46 to "[h]:mm:ss", 47 to "mm:ss"
    )

    private const val MAX_DATE_SERIAL = 2_958_466.0 // 9999-12-31
    private const val DATE_1904_OFFSET_DAYS = 1_462

    /** One section of a format code split into literal text around its digit placeholders. */
    private class Section(val prefix: String, val digits: String, val suffix: String, val isPercent: Boolean)

    fun format(rawValue: String, formatId: Int, customCode: String?, uses1904Dates: Boolean): String {
        val number = rawValue.toDoubleOrNull() ?: return rawValue
        val code = customCode ?: BUILT_IN[formatId] ?: return general(rawValue)
        val sections = splitSections(code)
        val keywords = withoutLiterals(sections[0]).lowercase(Locale.US)

        if (keywords.isBlank() || keywords.contains("general") || keywords.contains('@')) return general(rawValue)
        if (keywords.any { it in "ydhs" } || keywords.contains("mm")) {
            return formatDateTime(number, sections[0], keywords, uses1904Dates) ?: general(rawValue)
        }
        if (keywords.contains('e') || keywords.contains('/')) return general(rawValue) // scientific, fractions

        // Sections with conditions ([>=100000]...) do not mean positive;negative;zero.
        val conditional = sections.any { Regex("""\[[<>=]""").containsMatchIn(it) }
        val index = when {
            conditional -> 0
            number < 0 && sections.size > 1 -> 1
            number == 0.0 && sections.size > 2 -> 2
            else -> 0
        }
        val section = parse(sections[index])
        if (section.digits.isEmpty()) return (section.prefix + section.suffix).trim()

        val text = formatDigits(abs(number), section, forceGrouping = conditional)
        val sign = if (number < 0 && index == 0 && text.any { it in '1'..'9' }) "-" else ""
        return (sign + section.prefix.trimStart() + text + section.suffix).trim()
    }

    /** Hides binary rounding noise (0.30000000000000004) the way Excel's General format does. */
    private fun general(rawValue: String): String {
        if (rawValue.length <= 16 || !rawValue.contains('.')) return rawValue
        return runCatching {
            BigDecimal(rawValue).round(MathContext(15)).stripTrailingZeros().toPlainString()
        }.getOrDefault(rawValue).takeIf { it.length <= 24 } ?: rawValue
    }

    private fun formatDigits(value: Double, section: Section, forceGrouping: Boolean): String {
        val integerPart = section.digits.substringBefore('.')
        val decimalPart = section.digits.substringAfter('.', "")
        val required = decimalPart.count { it == '0' }
        val allowed = decimalPart.count { it in "0#?" }
        // Commas after the last digit placeholder scale by a thousand each (#,##0,,"M").
        val scaleCommas = section.digits.takeLastWhile { it == ',' }.length +
            if (decimalPart.isNotEmpty()) integerPart.takeLastWhile { it == ',' }.length else 0
        var scaled = BigDecimal.valueOf(value).movePointLeft(3 * scaleCommas)
        if (section.isPercent) scaled = scaled.movePointRight(2)
        scaled = scaled.setScale(allowed, RoundingMode.HALF_UP)

        val grouping = forceGrouping || integerPart.trimEnd(',').contains(',')
        var text = String.format(Locale.US, if (grouping) "%,.${allowed}f" else "%.${allowed}f", scaled)
        repeat(allowed - required) { text = text.removeSuffix("0") }
        return text.removeSuffix(".")
    }

    private fun formatDateTime(number: Double, section: String, keywords: String, uses1904Dates: Boolean): String? {
        if (number < 0 || number >= MAX_DATE_SERIAL) return null
        val hasTime = keywords.any { it in "hs" }
        val hasDate = keywords.any { it in "yd" } || !hasTime
        val totalSeconds = (number * 86_400.0).roundToLong()

        if (Regex("""\[(h+|m+|s+)]""", RegexOption.IGNORE_CASE).containsMatchIn(section)) { // elapsed time
            return String.format(Locale.US, "%d:%02d:%02d", totalSeconds / 3600, totalSeconds / 60 % 60, totalSeconds % 60)
        }
        val serialOffset = if (uses1904Dates) DATE_1904_OFFSET_DAYS else 0
        val moment = LocalDateTime.of(1899, 12, 30, 0, 0)
            .plusDays(serialOffset.toLong())
            .plusSeconds(totalSeconds)
        val time = if (keywords.contains('s')) "HH:mm:ss" else "HH:mm"
        val pattern = when {
            hasDate && hasTime -> "yyyy-MM-dd $time"
            hasDate -> "yyyy-MM-dd"
            else -> time
        }
        return moment.format(DateTimeFormatter.ofPattern(pattern, Locale.US))
    }

    private fun splitSections(code: String): List<String> {
        val sections = mutableListOf(StringBuilder())
        var inQuotes = false
        var i = 0
        while (i < code.length) {
            val c = code[i]
            when {
                c == '\\' && !inQuotes && i + 1 < code.length -> sections.last().append(c).append(code[++i])
                c == ';' && !inQuotes -> sections.add(StringBuilder())
                else -> {
                    if (c == '"') inQuotes = !inQuotes
                    sections.last().append(c)
                }
            }
            i++
        }
        return sections.map { it.toString() }
    }

    /** Format keywords only: drops quoted text, escapes, padding, and [..] except elapsed time. */
    private fun withoutLiterals(section: String): String = section
        .replace(Regex("\"[^\"]*\"?"), "")
        .replace(Regex("""\\.|[_*]."""), "")
        .replace(Regex("""\[(h+|m+|s+)]""", RegexOption.IGNORE_CASE), "$1")
        .replace(Regex("""\[[^\]]*]"""), "")
        .replace(Regex("AM/PM|A/P", RegexOption.IGNORE_CASE), "")

    private fun parse(section: String): Section {
        val prefix = StringBuilder()
        val digits = StringBuilder()
        val suffix = StringBuilder()
        var isPercent = false
        fun literal(text: String) {
            (if (digits.isEmpty()) prefix else suffix).append(text)
        }
        var i = 0
        while (i < section.length) {
            val c = section[i]
            when {
                c == '"' -> {
                    val end = section.indexOf('"', i + 1).let { if (it < 0) section.length else it }
                    literal(section.substring(i + 1, end))
                    i = end
                }
                c == '\\' -> if (i + 1 < section.length) literal(section[++i].toString())
                c == '_' || c == '*' -> i++ // padding and fill characters
                c == '[' -> {
                    val end = section.indexOf(']', i).let { if (it < 0) section.length else it }
                    val tag = section.substring(i + 1, end)
                    if (tag.startsWith("$")) literal(tag.drop(1).substringBefore('-')) // [$₹-4009]
                    i = end
                }
                c in "0#?" || (c == ',' || c == '.') && digits.isNotEmpty() || c == '.' -> digits.append(c)
                c == '%' -> {
                    isPercent = true
                    literal("%")
                }
                else -> literal(c.toString())
            }
            i++
        }
        return Section(prefix.toString(), digits.toString(), suffix.toString(), isPercent)
    }
}
