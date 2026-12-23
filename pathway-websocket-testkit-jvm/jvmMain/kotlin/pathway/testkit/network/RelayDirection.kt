package pathway.testkit.network

/**
 * Names a direction relative to a client dialing the local relay.
 */
public enum class RelayDirection {

    /**
     * From the local client to the configured backend.
     */
    UPLINK,

    /**
     * From the backend to the local client.
     */
    DOWNLINK,
}
