package com.socialreset.app.keeper

import org.junit.Assert.assertEquals
import org.junit.Test

class ReasonSorterTest {
    /** The numbers come from training/train.py. If they drift apart, the phone runs another model than the tested one. */
    @Test
    fun `reads a sentence exactly like the trained model`() {
        val lines = javaClass.getResource("/parity.tsv")!!.readText().trimEnd('\n').split('\n')
        assertEquals(44, lines.size)
        lines.forEach { line ->
            val (text, label, chances) = line.split('\t')
            assertEquals(text, label, ReasonSorter.sort(text).name)
            chances.split(' ').zip(ReasonSorter.chances(text)).forEach { (expected, got) -> assertEquals(text, expected.toDouble(), got, 1e-3) }
        }
    }
}
