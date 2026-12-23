package pathway.testkit.network

internal class RelayClock {

    private val origin = System.nanoTime()

    fun now(): Long = System.nanoTime() - origin
}
