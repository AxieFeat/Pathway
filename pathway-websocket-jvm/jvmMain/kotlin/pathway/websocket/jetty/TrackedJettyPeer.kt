package pathway.websocket.jetty

import kotlin.time.TimeMark
import kotlin.time.TimeSource
import pathway.session.OfferResult
import pathway.session.WebSocketSession
import pathway.websocket.TrackedOffer
import pathway.websocket.TrackedSocketPeer
import pathway.websocket.TransportTermination

internal class TrackedJettyPeer(
    hub: SocketHub, core: WebSocketSession, isInbound: Boolean, secureExpected: Boolean,
) : JettyPeer(hub, core, isInbound, secureExpected), TrackedSocketPeer {

    override val openedAt: TimeMark get() = checkNotNull(establishedAt)
    override val secureTransport: Boolean get() = secureAttested
    override val terminationDetail: TransportTermination? get() = terminalDetail

    override fun offerTracked(payload: ByteArray, deadline: TimeMark, reservedBytes: Int): TrackedOffer =
        trackedOffer(payload, deadline, reservedBytes)

    override fun send(payload: ByteArray): OfferResult {
        val deadline = TimeSource.Monotonic.markNow() + hub.options.session.maxAge
        return when (offerTracked(payload, deadline, payload.size)) {
            is TrackedOffer.Accepted -> OfferResult.ACCEPTED
            TrackedOffer.WouldBlock, TrackedOffer.Expired -> OfferResult.WOULD_BLOCK
            TrackedOffer.Closed -> OfferResult.CLOSED
        }
    }
}
