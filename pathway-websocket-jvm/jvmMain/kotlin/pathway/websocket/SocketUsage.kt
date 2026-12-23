package pathway.websocket

/**
 * Point-in-time accounting. Application payload counters exclude engine, TLS, kernel and caller-owned copies.
 *
 * @param connections Platform slots including handshakes and closing transports.
 * @param retainedBytes Inbound and outbound payload bytes still owned by the portable session group.
 * @param retainedMessages Messages still charged to the group, including an outstanding local write.
 * @param assemblyBytes Scratch capacity reserved for unfinished binary messages, with its own group ceiling equal to the byte budget.
 */
public data class SocketUsage(
    public val connections: Int,
    public val retainedBytes: Long,
    public val retainedMessages: Int,
    public val assemblyBytes: Long = 0,
)
