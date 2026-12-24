package ai.antigem.domain.power

data class PowerOptions(
    val automatic: Boolean = true,
    val automaticMinutes: Int = 10,
    val manualMinutes: Int = 60,
    val keepDisplay: Boolean = true,
    val wifi: Boolean = true
) {
    companion object {
        const val MAX_MINUTES = 24 * 60
        const val CONFIRM_ABOVE = 120
    }
}

/** Deadlines use monotonic milliseconds. The platform owns visibility, timers and sleep prevention. */
class WorkPowerPolicy {
    data class Plan(
        val automaticUntil: Long?,
        val manualUntil: Long?,
        val display: Boolean,
        val wifi: Boolean,
        val nextChange: Long?
    )

    private class Work(val started: Long, var background: Long? = null)
    private val active = mutableMapOf<String, Work>()
    private var manualStart: Long? = null

    fun startManual(now: Long) { manualStart = now }
    fun stopManual() { manualStart = null }

    /**
     * Stable IDs prevent progress events, recomposition and overlapping work from renewing a stuck
     * turn. Keep expired entries until idle. A long foreground turn still gets its full first
     * background allowance, but switching windows or cycling the screen cannot replenish it.
     */
    fun update(now: Long, ids: Set<String>, visible: Boolean, options: PowerOptions): Plan {
        active.keys.retainAll(ids)
        val duration = options.automaticMinutes.coerceIn(1, PowerOptions.MAX_MINUTES) * 60_000L
        var foregroundUntil = 0L
        var backgroundUntil = 0L
        for (id in ids) {
            val work = active.getOrPut(id) { Work(now) }
            if (visible) {
                foregroundUntil = maxOf(foregroundUntil, work.started + duration)
            } else if (options.automatic) {
                val start = work.background ?: now.also { work.background = it }
                backgroundUntil = maxOf(backgroundUntil, start + duration)
            }
        }
        val manual = manualStart?.let {
            it + options.manualMinutes.coerceIn(1, PowerOptions.MAX_MINUTES) * 60_000L
        }?.takeIf { it > now }
        if (manual == null) stopManual()
        val auto = backgroundUntil.takeIf { it > now }
        val foreground = foregroundUntil.takeIf { it > now }
        return Plan(
            automaticUntil = auto,
            manualUntil = manual,
            display = options.keepDisplay && foreground != null,
            wifi = options.wifi && (manual != null || auto != null || (options.automatic && foreground != null)),
            nextChange = listOfNotNull(auto, manual, foreground).minOrNull()
        )
    }
}
