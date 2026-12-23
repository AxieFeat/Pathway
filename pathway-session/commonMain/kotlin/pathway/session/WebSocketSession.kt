package pathway.session

/**
 * Ordered, reliable binary-message session. It does not interpret payloads or provide datagrams or remote acknowledgements.
 * A single serialized owner must drive its methods and deadlines; callbacks must not block that owner.
 */
public interface WebSocketSession {

    /**
     * Local lifecycle state. Call [tick] to observe time passing when no I/O occurs.
     */
    public val state: SessionState

    /**
     * First terminal reason, otherwise null.
     */
    public val closeReason: CloseReason?

    /**
     * Delivery guarantee of messages submitted to one live connection.
     */
    public val delivery: DeliveryGuarantee
        get() = DeliveryGuarantee.ORDERED_RELIABLE

    /**
     * Maximum complete message, including any consumer-defined envelope.
     */
    public val messageLimit: Int

    /**
     * Incoming payloads retained until the consumer returns or the connection closes.
     */
    public val inbound: QueueLoad

    /**
     * Outgoing payloads retained until local completion or terminal close.
     */
    public val outbound: QueueLoad

    /**
     * True when the local close was requested and all pending writes have completed.
     * The adapter is responsible for sending one closing frame and observing its peer.
     */
    public val isReadyToClose: Boolean

    /**
     * Offers a complete application message in FIFO order. Only accepted payloads are copied.
     *
     * @param payload Caller-owned bytes, reused freely after the call.
     *
     * @return Admission result, not a notification of remote execution.
     *
     * @throws IllegalArgumentException If an open producer offers more than [messageLimit] bytes.
     */
    @Throws(IllegalArgumentException::class)
    public fun send(payload: ByteArray): OfferResult

    /**
     * Accepts a fully reassembled binary message from the adapter. Oversized messages close the session before a copy.
     * A blocked adapter must pause reads or terminate rather than placing retries in another unbounded queue.
     *
     * @param payload Complete peer message; the platform adapter must also bound its own reassembly.
     *
     * @return Admission result.
     */
    public fun receiveBinary(payload: ByteArray): OfferResult

    /**
     * Reports a text message to this binary-only port and terminates it without reading the text.
     */
    public fun receiveText()

    /**
     * Delivers at most one incoming message. Nested reads do not overlap an active borrow.
     * Callback failures propagate; the borrow is revoked and its budget released in either case.
     *
     * @param consumer Nonblocking callback which may copy but must not retain the view for later use.
     *
     * @return True when a callback ran.
     */
    public fun readNext(consumer: (BorrowedBytes) -> Unit): Boolean

    /**
     * Borrows the next FIFO message for the writer. At most one write may be outstanding.
     *
     * @return Exclusive write, or null if nothing can be submitted now.
     */
    public fun nextWrite(): OutboundWrite?

    /**
     * Rejects new input and output and starts a bounded closing handshake. Repeated calls do not extend its deadline.
     */
    public fun requestClose()

    /**
     * Reports the peer's close and revokes remaining borrows. No message is replayed.
     */
    public fun peerClosed()

    /**
     * Immediately terminates the connection and releases queued and borrowed data. Repeated calls are harmless.
     */
    public fun cancel()

    /**
     * Advances deadlines even when the network is idle. Call from an owner timer at the required deadline resolution.
     */
    public fun tick()
}
