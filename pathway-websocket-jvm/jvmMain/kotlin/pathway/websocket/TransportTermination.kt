package pathway.websocket

/**
 * Detached terminal detail from the tracked transport. The status alone cannot distinguish a caller abort from link loss.
 * Supply an actual peer terminal observation to reconnect policy; this value is not proof of identity or authorization.
 *
 * @property status Observed WebSocket closing status.
 * @property origin First known provenance, otherwise unknown.
 */
public data class TransportTermination(public val status: Int, public val origin: TerminationOrigin)
