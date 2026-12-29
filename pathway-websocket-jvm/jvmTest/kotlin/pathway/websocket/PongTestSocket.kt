package pathway.websocket

import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.eclipse.jetty.websocket.api.Callback
import org.eclipse.jetty.websocket.api.Frame
import org.eclipse.jetty.websocket.api.Session

/**
 * Controls only the actual native callback boundary; the adapter, queue, writer leases and endpoint accounting remain real.
 */
internal class PongTestSocket(private val mode: Mode) {

    private val demandCounter = AtomicInteger()
    private val disconnectCounter = AtomicInteger()
    private val pong = AtomicReference<Callback>()
    private val data = AtomicReference<Callback>()

    val demands: Int get() = demandCounter.get()
    val disconnects: Int get() = disconnectCounter.get()
    val submissionFailure = IllegalStateException(SUBMISSION_FAILURE)
    val fatalSubmissionFailure = AssertionError(SUBMISSION_FAILURE)

    val session = Proxy.newProxyInstance(Session::class.java.classLoader, arrayOf(Session::class.java)) { _, method, arguments ->
        when (method.name) {
            "isSecure" -> true
            "demand" -> {
                demandCounter.incrementAndGet()
                null
            }
            "disconnect" -> {
                disconnectCounter.incrementAndGet()
                null
            }
            "sendBinary" -> {
                assertNull(data.getAndSet(checkNotNull(arguments)[1] as Callback))
                null
            }
            "sendPong" -> {
                val call = checkNotNull(arguments)
                val bytes = (call[0] as ByteBuffer).duplicate()
                assertContentEquals(PAYLOAD, ByteArray(bytes.remaining()).also { bytes.get(it) })
                val callback = call[1] as Callback
                assertNull(pong.getAndSet(callback))
                when (mode) {
                    Mode.HELD -> Unit
                    Mode.INLINE_SUCCESS -> callback.succeed()
                    Mode.THROW -> throw submissionFailure
                    Mode.THROW_FATAL -> throw fatalSubmissionFailure
                }
                null
            }
            else -> throw AssertionError("Unexpected session call: " + method.name)
        }
    } as Session

    fun frame(): Frame = Proxy.newProxyInstance(Frame::class.java.classLoader, arrayOf(Frame::class.java)) { _, method, _ ->
        when (method.name) {
            "getEffectiveOpCode" -> PING_OPCODE
            "getPayload" -> ByteBuffer.wrap(PAYLOAD.copyOf())
            else -> throw AssertionError("Unexpected frame call: " + method.name)
        }
    } as Frame

    fun awaitDemands(expected: Int) {
        val actual = LoopbackFixtures.awaitValue { demands.takeIf { it >= expected } }

        assertEquals(expected, actual)
    }

    fun pongReply(): Callback = assertNotNull(pong.get())

    fun awaitDataWrite(): Callback = LoopbackFixtures.awaitValue { data.get() }

    internal enum class Mode {

        HELD,
        INLINE_SUCCESS,
        THROW,
        THROW_FATAL,
    }

    private companion object {

        private const val PING_OPCODE: Byte = 9
        private const val SUBMISSION_FAILURE = "controlled PONG submission failure"

        private val PAYLOAD = byteArrayOf(1, -2, 0)
    }
}
