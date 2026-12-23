package pathway.session

/**
 * Transport guarantee for a single live connection, not a promise of application receipt or replay after disconnect.
 */
public enum class DeliveryGuarantee {

    /**
     * Bytes are ordered and reliable on the established connection; loss can delay every later message.
     */
    ORDERED_RELIABLE,
}
