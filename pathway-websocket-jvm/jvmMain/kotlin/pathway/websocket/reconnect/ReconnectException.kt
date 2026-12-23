package pathway.websocket.reconnect

import pathway.session.reconnect.ReconnectFailure
import pathway.session.reconnect.ReconnectStop

/**
 * Terminal failure of an acquisition. Preserves the underlying cause without reporting or logging it automatically.
 *
 * @property reason Why the finite episode stopped.
 * @property attempts Number of actual attempt permits issued.
 * @property failure Last known failure class, or null if the overall deadline was reached without a failing dial.
 */
public class ReconnectException internal constructor(
    public val reason: ReconnectStop,
    public val attempts: Int,
    public val failure: ReconnectFailure?,
    cause: Throwable?,
) : Exception("Reconnect stopped: $reason after $attempts attempt(s).", cause)
