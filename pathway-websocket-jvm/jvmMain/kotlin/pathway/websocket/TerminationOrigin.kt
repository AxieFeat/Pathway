package pathway.websocket

/**
 * First known provenance of this peer's terminal transport observation. Unknown is never inferred to mean remote loss.
 */
public enum class TerminationOrigin {

    LOCAL_REQUEST,
    LOCAL_CANCEL,
    LOCAL_DEADLINE,
    LOCAL_POLICY,
    PEER_CLOSE,
    TRANSPORT_FAILURE,
    UNKNOWN,
}
