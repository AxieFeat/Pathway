package pathway.websocket.jetty

import java.io.IOException
import org.eclipse.jetty.client.Destination
import org.eclipse.jetty.client.HttpClient
import org.eclipse.jetty.client.Request
import org.eclipse.jetty.io.ClientConnectionFactory
import org.eclipse.jetty.io.EndPoint
import org.eclipse.jetty.util.component.LifeCycle
import org.eclipse.jetty.websocket.client.JettyUpgradeListener

internal class PendingUpgrade(private val client: HttpClient) : JettyUpgradeListener, ClientConnectionFactory.Decorator {

    private var destination: Destination? = null
    private var request: Request? = null
    private var socket: EndPoint? = null
    private var failure: Throwable? = null

    override fun apply(factory: ClientConnectionFactory): ClientConnectionFactory = ClientConnectionFactory { endPoint, context ->
        val cause = synchronized(this) {
            destination = context[Destination.CONTEXT_KEY] as? Destination
            val current = failure
            if (current == null) socket = endPoint
            current
        }
        if (cause != null) {
            endPoint.close(cause)
            throw IOException(CANCELLED, cause)
        }

        // The delegate still owns all HTTP and TLS processing. The tag only scopes native connection cancellation to this upgrade.
        factory.newConnection(endPoint, context)
    }

    override fun onHandshakeRequest(request: Request) {
        val cause = synchronized(this) {
            val current = failure
            if (current == null) this.request = request
            current
        }
        if (cause != null) request.abort(cause)
    }

    fun abort(cause: Throwable) {
        val (active, connection) = synchronized(this) {
            if (failure != null) return
            failure = cause
            val pending = request to socket
            request = null
            socket = null
            pending
        }

        // Aborting a queued HTTP exchange alone can return its unused connection to the HTTP pool.
        try {
            connection?.close(cause)
        } finally {
            active?.abort(cause)
        }
    }

    @Synchronized
    fun release() {
        request = null
        socket = null
    }

    fun retire() {
        val assigned = synchronized(this) {
            val current = destination
            destination = null
            current
        }
        // Only a failure before native connection assignment needs the bounded lookup by tag.
        val retired = assigned ?: client.destinations.firstOrNull { candidate -> candidate.origin.tag === this } ?: return
        if (client.removeDestination(retired)) LifeCycle.stop(retired)
    }

    private companion object {

        private const val CANCELLED = "The upgrade ended before its native connection was established."
    }
}
