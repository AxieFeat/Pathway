package pathway.websocket.reconnect

import java.util.concurrent.ScheduledThreadPoolExecutor

internal object ReconnectTimers {

    // One monotonic timer thread is shared by all episodes. Cancelling removes a delayed task rather than retaining it until its due date.
    val clock = ScheduledThreadPoolExecutor(1) { task -> Thread(task, "pathway-reconnect-timer").apply { isDaemon = true } }.apply {
        removeOnCancelPolicy = true
    }
}
