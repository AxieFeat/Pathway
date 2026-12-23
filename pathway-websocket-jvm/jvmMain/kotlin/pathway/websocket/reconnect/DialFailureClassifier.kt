package pathway.websocket.reconnect

import java.io.EOFException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.channels.ClosedChannelException
import java.security.cert.CertificateException
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeoutException
import javax.net.ssl.SSLException
import org.eclipse.jetty.websocket.api.exceptions.CloseException
import org.eclipse.jetty.websocket.api.exceptions.ProtocolException
import org.eclipse.jetty.websocket.api.exceptions.UpgradeException
import pathway.session.reconnect.ReconnectFailure

internal object DialFailureClassifier {

    private const val MAX_CAUSES = 24

    fun classify(error: Throwable): ReconnectFailure {
        val causes = ArrayList<Throwable>()
        var current: Throwable? = error
        while (current != null) {
            if (causes.size >= MAX_CAUSES || causes.any { prior -> prior === current }) return ReconnectFailure.REFUSED
            causes.add(current)
            current = current.cause
        }

        // A nested trust/protocol failure dominates a transient outer wrapper (including EOF or timeout).
        if (causes.any { cause -> cause is SSLException || cause is CertificateException }) return ReconnectFailure.TRUST
        if (causes.any { cause -> cause is ProtocolException || cause is java.net.ProtocolException }) return ReconnectFailure.PROTOCOL
        if (causes.any { cause -> cause is SecurityException || cause is IllegalArgumentException }) return ReconnectFailure.REFUSED
        val closes = causes.filterIsInstance<CloseException>().map { cause -> ReconnectFailure.fromCloseStatus(cause.statusCode) }
        closes.firstOrNull { close -> !close.retryable }?.let { close -> return close }
        if (causes.any { cause -> cause is CancellationException }) return ReconnectFailure.CANCELLED
        val statuses = causes.filterIsInstance<UpgradeException>().map { cause -> cause.responseStatusCode }.filter { status -> status > 0 }
        if (statuses.any { status -> status !in TRANSIENT_HTTP }) return ReconnectFailure.REFUSED
        if (statuses.isNotEmpty()) return ReconnectFailure.BUSY
        if (closes.isNotEmpty()) return closes.first()
        if (causes.any { cause -> cause is TimeoutException || cause is SocketTimeoutException }) return ReconnectFailure.TIMEOUT
        if (causes.any { cause -> isLinkFailure(cause) }) return ReconnectFailure.TRANSIENT

        return ReconnectFailure.REFUSED
    }

    private fun isLinkFailure(cause: Throwable): Boolean {
        return cause is ConnectException || cause is NoRouteToHostException || cause is UnknownHostException || cause is SocketException ||
                cause is EOFException || cause is ClosedChannelException
    }

    private val TRANSIENT_HTTP = setOf(408, 429, 502, 503, 504)
}
