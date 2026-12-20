package com.parkpay.core.notifications

import com.parkpay.core.model.CurrencyCatalog
import com.parkpay.core.model.CycleStage
import com.parkpay.core.model.CycleSummary
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Approved due-date reminder milestones with intertwined 11:00 AM / 9:30 PM slots.
 */
enum class DueReminderMilestone(
    val key: String,
    val daysFromDue: Long,
    val hour: Int,
    val minute: Int
) {
    SEVEN_DAYS_BEFORE(key = "d_minus_7", daysFromDue = -7L, hour = 11, minute = 0),
    THREE_DAYS_BEFORE(key = "d_minus_3", daysFromDue = -3L, hour = 21, minute = 30),
    ONE_DAY_BEFORE(key = "d_minus_1", daysFromDue = -1L, hour = 11, minute = 0),
    ONE_DAY_OVERDUE(key = "d_plus_1", daysFromDue = 1L, hour = 21, minute = 30);

    companion object {
        val MORNING_SLOT: Pair<Int, Int> = 11 to 0
        val EVENING_SLOT: Pair<Int, Int> = 21 to 30

        fun forDayAndSlot(daysFromDue: Long, slot: Pair<Int, Int>): DueReminderMilestone? {
            return entries.firstOrNull {
                it.daysFromDue == daysFromDue && it.hour == slot.first && it.minute == slot.second
            }
        }
    }
}

data class DueReminderItem(
    val cycleId: String,
    val cardNickname: String,
    val dueEpochDay: Long,
    val currencyCode: String,
    val remainingMinor: Long,
    val milestone: DueReminderMilestone
) {
    fun dedupeKey(): String = "$cycleId|${milestone.key}"
}

data class DueReminderPayload(
    val title: String,
    val body: String,
    val items: List<DueReminderItem>,
    val notificationId: Int
)

/**
 * Pure, deterministic planner for offline credit-card due-date reminders.
 */
object DueReminderPlanner {

    private val dayFirstDateFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.US)
    private val morningStart = LocalTime.of(11, 0)
    private val morningEndExclusive = LocalTime.of(18, 0)
    private val eveningStart = LocalTime.of(21, 30)

    fun formatDueDateDayFirst(dueEpochDay: Long): String {
        return LocalDate.ofEpochDay(dueEpochDay).format(dayFirstDateFormatter)
    }

    /**
     * Maps current local wall-clock time to an active reminder delivery window,
     * allowing generous Doze tolerance while preventing stale off-hour alerts.
     */
    fun activeSlotAt(now: ZonedDateTime): Pair<Int, Int>? {
        val time = now.toLocalTime()
        return when {
            !time.isBefore(morningStart) && time.isBefore(morningEndExclusive) ->
                DueReminderMilestone.MORNING_SLOT
            !time.isBefore(eveningStart) ->
                DueReminderMilestone.EVENING_SLOT
            else -> null
        }
    }

    /** Returns the epoch millisecond timestamp of the next strictly future 11:00 AM or 9:30 PM slot. */
    fun nextSlotTriggerEpochMs(now: ZonedDateTime): Long {
        val today = now.toLocalDate()
        val zone = now.zone
        val candidates = listOf(
            today.atTime(11, 0).atZone(zone),
            today.atTime(21, 30).atZone(zone),
            today.plusDays(1).atTime(11, 0).atZone(zone)
        )
        val next = candidates.first { it.isAfter(now) }
        return next.toInstant().toEpochMilli()
    }

    /**
     * Selects billed, unpaid cycles with remaining balance matching today's [slot] milestone
     * that have not already fired for that milestone.
     */
    fun dueItemsForSlot(
        billedDueCycles: List<CycleSummary>,
        todayEpochDay: Long,
        slot: Pair<Int, Int>,
        defaultCurrencyCode: String,
        alreadySentKeys: Set<String>
    ): List<DueReminderItem> {
        return billedDueCycles.mapNotNull { summary ->
            if (summary.cycle.isPaid || summary.card.archived || summary.stage != CycleStage.BILLED_DUE) {
                return@mapNotNull null
            }
            val primaryTotal = summary.totalsByCurrency
                .firstOrNull { it.currencyCode == defaultCurrencyCode && it.remainingToSetAsideMinor > 0L }
                ?: summary.totalsByCurrency.firstOrNull { it.remainingToSetAsideMinor > 0L }
                ?: return@mapNotNull null

            val daysFromDue = todayEpochDay - summary.cycle.dueEpochDay
            val milestone = DueReminderMilestone.forDayAndSlot(daysFromDue, slot)
                ?: return@mapNotNull null

            val item = DueReminderItem(
                cycleId = summary.cycle.id,
                cardNickname = summary.card.nickname,
                dueEpochDay = summary.cycle.dueEpochDay,
                currencyCode = primaryTotal.currencyCode,
                remainingMinor = primaryTotal.remainingToSetAsideMinor,
                milestone = milestone
            )
            if (item.dedupeKey() in alreadySentKeys) null else item
        }.sortedWith(compareBy<DueReminderItem> { it.dueEpochDay }.thenBy { it.cardNickname })
    }

    /** Builds either a single-card reminder or a batched summary when multiple cards fire together. */
    fun buildPayload(items: List<DueReminderItem>, epochDay: Long): DueReminderPayload? {
        if (items.isEmpty()) return null

        val notificationId = ("due_reminders|$epochDay|${items.first().milestone.hour}:${items.first().milestone.minute}").hashCode()

        if (items.size == 1) {
            val item = items.single()
            val formattedAmount = CurrencyCatalog.formatMinor(item.remainingMinor, item.currencyCode)
            val dueDate = formatDueDateDayFirst(item.dueEpochDay)
            val (title, body) = when (item.milestone) {
                DueReminderMilestone.SEVEN_DAYS_BEFORE ->
                    "${item.cardNickname} due in 7 days" to
                        "$formattedAmount still left to set aside before $dueDate."
                DueReminderMilestone.THREE_DAYS_BEFORE ->
                    "${item.cardNickname} due in 3 days" to
                        "$formattedAmount left to set aside for your $dueDate bill."
                DueReminderMilestone.ONE_DAY_BEFORE ->
                    "${item.cardNickname} due tomorrow" to
                        "Move $formattedAmount to your set-aside account before tomorrow's due date."
                DueReminderMilestone.ONE_DAY_OVERDUE ->
                    "${item.cardNickname} bill overdue" to
                        "$formattedAmount still pending from your $dueDate due date. Tap to review."
            }
            return DueReminderPayload(
                title = title,
                body = body,
                items = items,
                notificationId = notificationId
            )
        }

        val ordered = items.sortedWith(compareBy<DueReminderItem> { it.dueEpochDay }.thenBy { it.cardNickname })
        val earliest = ordered.first()
        val earliestDue = formatDueDateDayFirst(earliest.dueEpochDay)
        val distinctCurrencies = ordered.map { it.currencyCode }.distinct()
        val body = if (distinctCurrencies.size == 1) {
            val currency = distinctCurrencies.single()
            val totalMinor = ordered.sumOf { it.remainingMinor }
            val formattedTotal = CurrencyCatalog.formatMinor(totalMinor, currency)
            "$formattedTotal total left to set aside. Earliest due: ${earliest.cardNickname} ($earliestDue)."
        } else {
            "Multiple currencies left to set aside. Earliest due: ${earliest.cardNickname} ($earliestDue)."
        }
        return DueReminderPayload(
            title = "${ordered.size} card bills need attention",
            body = body,
            items = ordered,
            notificationId = notificationId
        )
    }
}
