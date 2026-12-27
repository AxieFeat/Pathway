package pathway.testkit.network

import java.net.InetSocketAddress
import java.nio.channels.Selector
import java.nio.channels.SocketChannel
import java.nio.channels.UnresolvedAddressException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class RelayPairRegistrationTest {

    @Test
    fun partialOpenCanReleaseBothChannelsAndTheRegisteredKey() {
        Selector.open().use { selector ->
            val client = SocketChannel.open()
            val backend = SocketChannel.open()
            val up = FlowMeter()
            val down = FlowMeter()
            val pair = RelayPair(client, backend, RelayConfig(), up, down, RelayClock())
            val unreachable = InetSocketAddress.createUnresolved("fixture.invalid", FIXTURE_PORT)

            try {
                // A direct internal call forces connect failure after the first key is registered, without any dialing.
                assertFailsWith<UnresolvedAddressException> { pair.open(selector, unreachable) }
                val registered = assertNotNull(client.keyFor(selector))
                assertTrue(registered.isValid)
                assertNull(backend.keyFor(selector))

                pair.close()
                assertFalse(client.isOpen)
                assertFalse(backend.isOpen)
                assertFalse(registered.isValid)
                assertEquals(0L, up.snapshot().queued)
                assertEquals(0L, down.snapshot().queued)
            } finally {
                pair.close()
            }
        }
    }

    private companion object {

        private const val FIXTURE_PORT = 9
    }
}
