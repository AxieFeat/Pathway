package pathway.session.reconnect

/**
 * Immutable command from a single-owner policy. Times are elapsed milliseconds since this particular episode began.
 */
public sealed interface ReconnectStep {

    /**
     * Wait until [atMillis]; neither a native connection nor a payload is held by this command.
     */
    public class Waiting internal constructor(public val atMillis: Long) : ReconnectStep

    /**
     * Permit for exactly one dial. Callbacks must return this same object, not just its ordinal, to fence earlier generations.
     *
     * @property number One-based attempt within this episode.
     * @property expiresAtMillis Exclusive deadline for accepting the resulting peer.
     */
    public class Attempt internal constructor(public val number: Int, public val expiresAtMillis: Long) : ReconnectStep

    /**
     * Finished episode with the reported [reason].
     */
    public class Finished internal constructor(public val reason: ReconnectStop) : ReconnectStep
}
