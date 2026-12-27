package com.socialreset.app.ui.people

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CodeCameraTest {
    private val invite = "socialreset://pair?sid=0f8e2a4c-77aa-4c1e-9d53-1f0c2b7a9e10&code=Kq3_x-9Z.AbCdEfGhIjKlMnOpQrStUv"
    private val stride = 704
    private val width = 640
    private val height = 480

    /** The code as the app draws it, in a grey room, the way a camera hands it over: rows longer than the picture. */
    private fun picture(turned: Boolean): ByteArray {
        val matrix = qrMatrix(invite)
        val cell = 7
        val out = ByteArray(stride * height) { 200.toByte() }
        for (y in 0 until matrix.height * cell) for (x in 0 until matrix.width * cell) {
            val dark = matrix.get(x / cell, y / cell).toInt() == 1
            val (px, py) = if (turned) height - 60 - y to 100 + x else 100 + x to 60 + y
            if (dark && px in 0 until width && py in 0 until height) out[py * stride + px] = 40
        }
        return out
    }

    @Test
    fun `our own code can be read, upright and with the phone turned`() {
        assertEquals(invite, readQr(picture(turned = false), stride, width, height))
        assertEquals(invite, readQr(picture(turned = true), stride, width, height))
    }

    @Test
    fun `a picture without a code is nothing`() {
        assertNull(readQr(ByteArray(stride * height) { (it % 251).toByte() }, stride, width, height))
    }
}
