package com.naituw.humaninloop.store

/**
 * How often the Inbox reminds the user about monthly broker traffic use: every [gigabytes] GiB,
 * or never ([OFF]). Mirrors `ios/Packages/AskHumanKit/Sources/AHStore/TrafficReminder.swift`.
 */
enum class TrafficReminderStep(val gigabytes: Int) {
    OFF(0),
    GB_1(1),
    GB_2(2),
    GB_5(5),
    GB_10(10),
    ;

    companion object {
        val STANDARD: TrafficReminderStep = GB_1

        fun fromGigabytes(gb: Int): TrafficReminderStep =
            entries.firstOrNull { it.gigabytes == gb } ?: STANDARD
    }
}

/**
 * Monthly traffic threshold reminder shown in the Inbox:
 * - `reached == false`: in the last fifth (>= 80%) approaching [gigabytes] GiB.
 * - `reached == true`: at or past [gigabytes] GiB (and below the 80% lead of the next multiple).
 */
data class TrafficReminder(
    val gigabytes: Int,
    val reached: Boolean,
) {
    companion object {
        /** One binary gigabyte (1024^3 bytes). */
        const val GIGABYTE: Long = 1L shl 30

        /**
         * Computes the active reminder for [bytes] used this month under [step], or `null` when
         * [step] is [TrafficReminderStep.OFF] or usage is below 80% of the first multiple.
         */
        fun due(bytes: Long, step: TrafficReminderStep): TrafficReminder? {
            if (step == TrafficReminderStep.OFF || bytes <= 0L) return null
            val unit = step.gigabytes.toLong() * GIGABYTE
            val wholeLong = bytes / unit
            val whole = wholeLong.coerceAtMost((Int.MAX_VALUE / step.gigabytes - 1).toLong()).toInt()
            // `unit - unit / 5` is the first whole byte at or past 80% of the step.
            if (bytes % unit >= unit - unit / 5L) {
                return TrafficReminder(gigabytes = (whole + 1) * step.gigabytes, reached = false)
            }
            if (whole <= 0) return null
            return TrafficReminder(gigabytes = whole * step.gigabytes, reached = true)
        }
    }
}

/**
 * The highest monthly reminder dismissed by the user (`YYYY-MM|<gb>`).
 * Hides that reminder and lower multiples within [month]; the next multiple or a new month reappears.
 */
data class ClosedTrafficReminder(
    val month: String,
    val gigabytes: Int,
) {
    fun hides(reminder: TrafficReminder, currentMonth: String): Boolean =
        month == currentMonth && reminder.gigabytes <= gigabytes

    /** Persisted string representation: `"2026-11|2"`. */
    val stored: String get() = "$month|$gigabytes"

    companion object {
        fun parse(stored: String?): ClosedTrafficReminder? {
            if (stored.isNullOrEmpty()) return null
            val parts = stored.split('|')
            if (parts.size != 2) return null
            val month = parts[0]
            val gb = parts[1].toIntOrNull() ?: return null
            if (month.isEmpty() || gb <= 0) return null
            return ClosedTrafficReminder(month = month, gigabytes = gb)
        }
    }
}
