package com.socialreset.app.keeper

import kotlin.math.roundToInt

/** Finds how many minutes a sentence asks for. With several amounts the largest wins; the cap bounds it anyway. */
object MinuteParser {
    private const val MAX = 1440

    fun parse(text: String): Int? {
        val normalized = normalize(text)
        normalized.trim().toDoubleOrNull()?.let { return it.toMinutes() }
        return DURATION.findAll(normalized).mapNotNull { match ->
            val (hours, extraMinutes, minutes, seconds) = match.destructured
            when {
                hours.isNotEmpty() -> hours.toDouble() * 60 + (extraMinutes.toDoubleOrNull() ?: 0.0)
                minutes.isNotEmpty() -> minutes.toDouble()
                else -> seconds.toDouble() / 60
            }.toMinutes()
        }.maxOrNull()
    }

    private fun Double.toMinutes(): Int? = if (this <= 0) null else coerceIn(1.0, MAX.toDouble()).roundToInt()

    private fun normalize(text: String): String {
        val words = text.lowercase().replace(Regex("(?<=[a-z])-(?=[a-z])"), " ")
        val phrased = PHRASES.fold(words) { acc, (pattern, minutes) -> acc.replace(pattern, " $minutes min ") }
        val halves = phrased.replace(HOURS_AND_HALF) { "${it.groupValues[1].numberWord()}.5 hours" }
        return NUMBER_WORDS.replace(halves) { it.value.numberWord() }
    }

    private fun String.numberWord(): String =
        toIntOrNull()?.toString() ?: split(Regex("\\s+")).sumOf { NUMBERS[it] ?: 0 }.toString()

    private val NUMBERS: Map<String, Int> = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
        "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    ).withIndex().associate { it.value to it.index } +
        listOf("twenty", "thirty", "forty", "fifty", "sixty", "ninety").zip(listOf(20, 30, 40, 50, 60, 90))

    private val WORD = NUMBERS.keys.sortedByDescending { it.length }.joinToString("|")
    private val NUMBER_WORDS = Regex("\\b(?:$WORD)\\b(?:\\s+(?:one|two|three|four|five|six|seven|eight|nine)\\b)?")
    private val HOURS_AND_HALF = Regex("\\b(\\d{1,3}|$WORD)\\s+and\\s+a\\s+half\\s+hours?\\b")

    private val PHRASES = listOf(
        "(?:an?\\s+|one\\s+|1\\s+)?hour\\s+and\\s+a\\s+half" to 90,
        "three\\s+quarters?\\s+of\\s+an\\s+hour" to 45,
        "(?:a\\s+)?quarter\\s+(?:of\\s+an\\s+|of\\s+|an\\s+)?hour" to 15,
        "half\\s+(?:of\\s+)?(?:an?\\s+)?hour" to 30,
        "an?\\s+(?:whole\\s+|full\\s+)?hour" to 60,
        "a\\s+couple\\s+(?:of\\s+)?(?:more\\s+)?min(?:ute)?s" to 2,
        "a\\s+few\\s+(?:more\\s+)?min(?:ute)?s" to 5,
        "a\\s+min(?:ute)?" to 1,
    ).map { (pattern, minutes) -> Regex("\\b$pattern\\b") to minutes }

    private const val N = "(\\d{1,9}(?:\\.\\d{1,3})?)"
    private const val FILLER = "\\s*(?:more\\s+|extra\\s+|full\\s+|whole\\s+)?"
    private val DURATION = Regex(
        "$N$FILLER(?:hours?|hrs?|h)(?![a-z])(?:\\s*(?:and\\s+)?(\\d{1,3})(?!\\d)\\s*(?:minutes?|mins?|m)?(?![a-z]))?" +
            "|$N$FILLER(?:minutes?|mins?|m)(?![a-z])" +
            "|$N$FILLER(?:seconds?|secs?)(?![a-z])"
    )
}
