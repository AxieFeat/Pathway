package pathway.websocket.jetty

import kotlin.time.TimeMark
import pathway.session.CloseReason
import pathway.session.OfferResult
import pathway.session.OutboundWrite
import pathway.session.SessionState
import pathway.session.WebSocketSession
import pathway.websocket.TerminationOrigin
import pathway.websocket.TrackedOffer
import pathway.websocket.TrackedWriteState

/**
 * One tracked application write and separate native staging credit, serialized by the endpoint owner lock.
 */
internal class TrackedPeerState(private val hub: SocketHub, private val core: WebSocketSession) {

    private var active: TrackedWrite? = null

    fun offer(payload: ByteArray, deadline: TimeMark, reservedBytes: Int): TrackedOffer {
        require(reservedBytes in 0..core.messageLimit && payload.size <= reservedBytes) { "Invalid tracked message reservation." }
        if (core.state != SessionState.OPEN) return TrackedOffer.Closed
        if (deadline.hasPassedNow()) return TrackedOffer.Expired
        if (active != null) return TrackedOffer.WouldBlock
        val credit = hub.reserveWriter(payload.size) ?: return TrackedOffer.WouldBlock
        val record = TrackedWrite(deadline, credit)
        val admitted = try {
            core.send(payload)
        } catch (failure: Throwable) {
            hub.releaseWriter(credit)
            throw failure
        }
        if (admitted != OfferResult.ACCEPTED) {
            hub.releaseWriter(credit)
            return if (admitted == OfferResult.CLOSED) TrackedOffer.Closed else TrackedOffer.WouldBlock
        }
        active = record

        return TrackedOffer.Accepted(record.ticket)
    }

    fun expired(): Boolean {
        val record = active ?: return false
        if (!record.deadline.hasPassedNow() && core.closeReason != CloseReason.BACKLOG_EXPIRED &&
                core.closeReason != CloseReason.CLOSE_TIMEOUT) return false
        record.ticket.finish(TrackedWriteState.EXPIRED)

        return true
    }

    fun detach(): TrackedWrite {
        val record = checkNotNull(active)
        hub.detachWriter(record.credit)

        return record
    }

    // The local action owns a detached copy, but only SEND can transfer it to the native writer.
    fun start(record: TrackedWrite): Completion {
        if (active !== record) {
            hub.releaseWriter(record.credit)
            return Completion.RETIRED
        }
        if (record.ticket.state == TrackedWriteState.EXPIRED || record.deadline.hasPassedNow() ||
            core.closeReason == CloseReason.BACKLOG_EXPIRED || core.closeReason == CloseReason.CLOSE_TIMEOUT) {
            record.ticket.finish(TrackedWriteState.EXPIRED)
            core.cancel()
            active = null
            hub.releaseWriter(record.credit)
            return Completion.EXPIRED
        }
        if (core.state == SessionState.CLOSED || record.ticket.state != TrackedWriteState.PENDING) {
            active = null
            record.ticket.finish(TrackedWriteState.FAILED)
            hub.releaseWriter(record.credit)
            return Completion.RETIRED
        }
        return Completion.SEND
    }

    fun callback(record: TrackedWrite, lease: OutboundWrite, success: Boolean): Completion {
        // A callback from a terminated peer still owns this exact detached reservation.
        hub.releaseWriter(record.credit)
        if (active !== record) return Completion.RETIRED
        active = null
        if (record.deadline.hasPassedNow() || record.ticket.state == TrackedWriteState.EXPIRED) {
            record.ticket.finish(TrackedWriteState.EXPIRED)
            core.cancel()

            return Completion.EXPIRED
        }
        if (!success) {
            lease.fail()
            record.ticket.finish(TrackedWriteState.FAILED)
            return Completion.FAILED
        }
        lease.complete()
        if (core.closeReason == CloseReason.BACKLOG_EXPIRED || core.closeReason == CloseReason.CLOSE_TIMEOUT) {
            record.ticket.finish(TrackedWriteState.EXPIRED)
            return Completion.EXPIRED
        }
        if (core.state == SessionState.CLOSED) {
            record.ticket.finish(TrackedWriteState.FAILED)
            return Completion.RETIRED
        }
        record.ticket.finish(TrackedWriteState.LOCAL_COMPLETE)

        return Completion.COMPLETE
    }

    fun terminate(origin: TerminationOrigin) {
        val record = active ?: return
        active = null
        record.ticket.finish(when (origin) {
            TerminationOrigin.LOCAL_DEADLINE -> TrackedWriteState.EXPIRED
            TerminationOrigin.LOCAL_CANCEL, TerminationOrigin.LOCAL_REQUEST -> TrackedWriteState.CANCELLED
            else -> TrackedWriteState.FAILED
        })
        if (!record.credit.detached) hub.releaseWriter(record.credit)
        // Otherwise an exact callback, a discarded pre-submit action or terminal engine stop refunds this reservation.
    }

    internal enum class Completion {

        SEND,
        COMPLETE,
        RETIRED,
        FAILED,
        EXPIRED,
    }
}
