package com.socialreset.app.keeper

import java.io.DataInputStream
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Reads what a reason is about, in English and in Hindi written in Latin letters. A small trained
 * table that ships with the app: no network, and nothing to load but 130 KB. It is made by
 * training/train.py, which has to cut a sentence into the same [slots].
 */
object ReasonSorter {
    private const val SLOTS = 1 shl 15

    /** Less sure than this counts as vague, and the Keeper asks. */
    private const val FLOOR = 0.45

    /** The order of the weights in the file. */
    private val LABELS = listOf(Intent.NEED, Intent.URGE, Intent.BREAK, Intent.VAGUE)

    private class Table(val bias: FloatArray, val scale: Float, val weights: ByteArray)

    private val table by lazy {
        DataInputStream(checkNotNull(javaClass.getResourceAsStream("/reasons.bin"))).use { file ->
            Table(FloatArray(LABELS.size) { file.readFloat() }, file.readFloat(), ByteArray(LABELS.size * SLOTS).also(file::readFully))
        }
    }

    fun sort(text: String): Intent {
        if (clean(text).isEmpty()) return Intent.VAGUE
        val chances = chances(text)
        val best = chances.indices.maxBy { chances[it] }
        return if (chances[best] >= FLOOR) LABELS[best] else Intent.VAGUE
    }

    internal fun chances(text: String): List<Double> {
        val slots = slots(text)
        val scores = LABELS.indices.map { label ->
            table.bias[label] + slots.entries.sumOf { (slot, weight) -> table.weights[label * SLOTS + slot] * table.scale * weight }
        }
        val powers = scores.map { exp(it - scores.max()) }
        return powers.map { it / powers.sum() }
    }

    /** Groups of 2 to 5 letters, words and pairs of words, each hashed to a slot. */
    private fun slots(text: String): Map<Int, Double> {
        val words = clean(text)
        val found = HashMap<Int, Int>()
        fun add(feature: String) = found.merge(slot(feature), 1, Int::plus)
        for (word in words) {
            for (size in 2..5) " $word ".windowed(size).forEach(::add)
            add("w:$word")
        }
        words.zipWithNext { first, second -> add("p:$first $second") }
        val weights = found.mapValues { 1 + ln(it.value.toDouble()) }
        val length = sqrt(weights.values.sumOf { it * it })
        return weights.mapValues { it.value / length }
    }

    private fun slot(feature: String): Int = feature.hashCode().let { (it xor (it ushr 15)) and (SLOTS - 1) }

    private fun clean(text: String): List<String> =
        text.lowercase().replace('’', '\'').replace(OTHER, " ").split(' ').filter { it.isNotEmpty() }

    private val OTHER = Regex("[^a-z0-9' ]")
}
