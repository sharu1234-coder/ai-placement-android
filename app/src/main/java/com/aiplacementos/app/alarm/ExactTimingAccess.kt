package com.aiplacementos.app.alarm

/**
 * Whether Android will deliver Job Hunt alarms on the minute, and the re-arm a grant needs.
 *
 * Without the "Alarms & reminders" special access -- denied by default from Android 14 -- Job
 * Hunt alarms are armed inexact (see [AlarmScheduler.armJobHuntAlarm]), and Android may
 * deliver an inexact alarm as late as 75% of its lead time, capped at an hour. Measured on an
 * Android 16 emulator: a reminder armed three hours out was given a one-hour window and fired
 * at the end of it, so an interview heads-up meant for an hour before can arrive as the
 * interview starts. The screens that list scheduled reminders and interviews offer the access
 * rather than leave that unsaid.
 */
class ExactTimingAccess(
    private val canScheduleExact: () -> Boolean,
    private val jobHuntAlarms: JobHuntAlarmUpdates,
) {
    /** As of construction or the last [refresh]. */
    var allowed: Boolean = canScheduleExact()
        private set

    /**
     * Re-reads the access. Screens call this on every resume, which is how a grant made on the
     * system page gets noticed. A fresh grant forces a reconcile, and a reconcile re-arms every
     * alarm: the ones armed inexact become exact now, rather than whenever the resume throttle
     * in [JobHuntAlarmSync.requestReconcile] next lets one through.
     */
    fun refresh(): Boolean {
        val now = canScheduleExact()
        if (now && !allowed) jobHuntAlarms.requestReconcile(force = true)
        allowed = now
        return now
    }

    companion object {
        /** Only while the access is missing and something is waiting on an alarm: nobody is
         * asked for a special permission before it would change anything for them. */
        fun shouldOffer(allowed: Boolean, hasScheduled: Boolean): Boolean = hasScheduled && !allowed
    }
}
