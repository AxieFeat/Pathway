package pathway.session

internal class SimpleOutboundWrite(
    override val bytes: BorrowedBytes,
    private var notification: ((Boolean) -> Unit)?,
) : OutboundWrite {

    override fun complete() {
        finish(isSuccess = true)
    }

    override fun fail() {
        finish(isSuccess = false)
    }

    fun revoke() {
        // A retained but terminal handle must not hold its connection and other queues alive.
        notification = null
    }

    private fun finish(isSuccess: Boolean) {
        val notify = notification ?: return
        revoke()

        notify(isSuccess)
    }
}
