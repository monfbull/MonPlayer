package com.nuvio.tv.livetv.data

/**
 * How far a whole playlist and guide update has got, as one percentage. Each step has a fixed
 * share of the bar (roughly how long it takes on a TV box); a step with nothing to do is simply
 * passed over. Never goes back: a guide that has to be read a second time holds the figure still.
 */
internal class RefreshProgress {
    enum class Step(val weight: Int) { PLAYLISTS(20), CHANNELS(10), GUIDES(25), READING(40), FINISHING(5) }

    private var steps: List<Step> = emptyList()
    private var from = 0.0
    private var share = 0.0
    private var best = 0.0

    @get:Synchronized val active: Boolean get() = steps.isNotEmpty()

    /** 0–99 while an update runs, null otherwise. (It's gone from the screen once it's done.) */
    @get:Synchronized val percent: Int? get() = if (steps.isEmpty()) null else (best * 100).toInt().coerceIn(0, 99)

    @Synchronized fun start(vararg parts: Step) { steps = parts.toList(); from = 0.0; share = 0.0; best = 0.0 }

    @Synchronized fun stop() { steps = emptyList() }

    /** Now on item [index] (from 0) of [count] in [step]. */
    @Synchronized fun part(step: Step, index: Int = 0, count: Int = 1) {
        val at = steps.indexOf(step)
        if (at < 0) return
        val total = steps.sumOf { it.weight }.toDouble()
        val before = steps.take(at).sumOf { it.weight } / total
        share = step.weight / total / count.coerceAtLeast(1)
        from = before + share * index.coerceIn(0, count.coerceAtLeast(1))
        best = maxOf(best, from)
    }

    /** [done] of [total] through the current item; an unknown total leaves the figure as it is. */
    @Synchronized fun within(done: Long, total: Long?) {
        if (steps.isEmpty() || total == null || total <= 0) return
        best = maxOf(best, from + share * (done.toDouble() / total).coerceIn(0.0, 0.99))
    }
}
