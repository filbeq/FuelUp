package io.github.filbeq.fuelup.data

/** How far a refresh has come, for the first-run progress card (issue #19). */
sealed interface LoadProgress {
    /** Downloading; [percent] of the bytes so far, or null when a file's size is unknown. */
    data class Downloading(val percent: Int?) : LoadProgress

    /** Downloaded: checking, cleaning and reading the data, then preparing the map. */
    data object Preparing : LoadProgress
}

/**
 * One whole percentage for a download made of [parts] files, which may arrive
 * at the same time (MIMIT's two files, on two threads): `floor(100 · read / total)`
 * over all the files, clamped to 0..100 and never going back.
 *
 * Nothing is reported until every file's size is known ([setTotal]); if any is
 * unknown (-1, no `Content-Length`) the percentage is null (an indeterminate
 * bar). [report] is called only when the value changes, under a lock, so the
 * reports arrive in order.
 */
class DownloadProgress(parts: Int, private val report: (Int?) -> Unit) {
    private val totals = LongArray(parts) { NOT_SET }
    private val read = LongArray(parts)
    private var reported: Int? = null
    private var reportedOnce = false

    /** The size of file [part] in bytes, or -1 if unknown. */
    @Synchronized
    fun setTotal(part: Int, total: Long) {
        totals[part] = if (total < 0) UNKNOWN else total
        update()
    }

    /** [bytes] more bytes of file [part] have arrived. */
    @Synchronized
    fun add(part: Int, bytes: Int) {
        read[part] += bytes
        update()
    }

    private fun update() {
        if (totals.any { it == NOT_SET }) return
        val percent = if (totals.any { it == UNKNOWN }) {
            null
        } else {
            val total = totals.sum()
            val done = read.sum()
            val value = if (total == 0L) 100 else (100 * done / total).coerceIn(0, 100).toInt()
            maxOf(value, reported ?: 0)
        }
        if (reportedOnce && percent == reported) return
        reportedOnce = true
        reported = percent
        report(percent)
    }

    private companion object {
        const val NOT_SET = -2L
        const val UNKNOWN = -1L
    }
}
