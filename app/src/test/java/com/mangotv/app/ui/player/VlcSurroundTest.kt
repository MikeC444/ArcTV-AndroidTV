package com.mangotv.app.ui.player

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioTrack

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class VlcSurroundTest {

    @Test
    fun `surround is woken before every video, not only the first one of a run`() {
        var writes = 0
        val counter = ShadowAudioTrack.OnAudioDataWrittenListener { _, _, format -> if (format.channelCount == 6) writes++ }
        ShadowAudioTrack.addAudioDataListener(counter)
        try {
            primeSurroundOutput()
            val first = writes
            primeSurroundOutput()
            assertTrue(first > 0)
            assertEquals(first * 2, writes)
        } finally {
            ShadowAudioTrack.removeAudioDataListener(counter)
        }
    }

    @Test
    fun `the next video waits for the one before it to let go of the sound output`() {
        val closed = AtomicBoolean(false)
        closeVlcPlayer { Thread.sleep(150); closed.set(true) }
        awaitClosedVlcPlayers()
        assertTrue(closed.get())
    }

    @Test
    fun `a player that hangs while closing does not hold the next video up for long`() {
        val hang = CountDownLatch(1)
        try {
            closeVlcPlayer { hang.await(20, TimeUnit.SECONDS) }
            val start = System.nanoTime()
            awaitClosedVlcPlayers(timeoutMs = 200)
            val waited = (System.nanoTime() - start) / 1_000_000
            assertTrue("waited $waited ms", waited in 150..3_000)
            assertFalse(hang.count == 0L)
        } finally {
            hang.countDown()
        }
    }
}
