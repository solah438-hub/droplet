package com.eclipsevault.droplet

import com.eclipsevault.droplet.core.desktop.awaitRelayReply
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.SocketTimeoutException
import java.util.concurrent.CompletableFuture

class RelayDeadlineTest {
    @Test
    fun stalledCallbackCancelsTheRequest() {
        var canceled = false
        try {
            awaitRelayReply(CompletableFuture<Unit>(), 10) { canceled = true }
            fail("A stalled relay request must end")
        } catch (_: SocketTimeoutException) {
            assertTrue(canceled)
        }
    }

    @Test
    fun successfulCallbackReturnsWithoutCancelling() {
        val result = CompletableFuture.completedFuture(201)
        assertEquals(201, awaitRelayReply(result, 500) { fail("Unexpected cancellation") })
    }
}
