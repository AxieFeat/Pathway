package pathway.websocket

import java.io.File
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import pathway.session.OfferResult

internal class ForkedTransportTest {

    @Test
    fun independentJdkProcessGetsItsOwnOpaqueMessageBack() {
        JvmWebSocketServer.listenLoopback(LoopbackFixtures.options).use { server ->
            val child = start(LoopbackFixtures.uri(server.port).toString())
            try {
                val peer = LoopbackFixtures.awaitValue(server::pollAccepted)
                val bytes = LoopbackFixtures.awaitValue(peer::poll)
                assertEquals(OfferResult.ACCEPTED, peer.send(bytes))
                assertTrue(child.waitFor(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS))
                val output = child.inputStream.bufferedReader().use { reader -> reader.readText() }

                assertEquals(0, child.exitValue(), output)
                assertContains(output, "cross-process-echo-ok")
                assertEquals(LoopbackFixtures.NORMAL_CLOSE, LoopbackFixtures.status(peer))
            } finally {
                child.destroyForcibly()
            }
        }
    }

    private fun start(address: String): Process {
        val suffix = if (System.getProperty("os.name").startsWith("Windows")) ".exe" else ""
        val java = Path.of(System.getProperty("java.home"), "bin", "java$suffix")
        val classes = listOf(ForkedClientProbe::class.java, Unit::class.java)
        val classpath = classes.joinToString(File.pathSeparator) { type ->
            Path.of(type.protectionDomain.codeSource.location.toURI()).toString()
        }

        return ProcessBuilder(java.toString(), "-cp", classpath, ForkedClientProbe::class.java.name, address).redirectErrorStream(true).start()
    }
}
