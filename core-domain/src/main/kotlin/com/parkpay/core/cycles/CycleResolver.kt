package com.parkpay.core.cycles

import com.parkpay.core.model.Card
import com.parkpay.core.model.CardCycle
import com.parkpay.core.model.CycleStage
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Computed calendar dates for a single billing cycle of a card. */
data class ResolvedCycleWindow(
    val cycleKey: String,
    val startDate: LocalDate,
    val billDate: LocalDate,
    val dueDate: LocalDate
)

/**
 * Pure date calculator mapping any transaction date onto a [Card]'s billing cycle.
 * Handles variable month lengths (28/29/30/31) and cross-month due dates cleanly.
 */
object CycleResolver {

    private val shortDateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)

    /** Resolves which billing cycle window [date] falls into for a card with [statementDay] & [dueDay]. */
    fun resolveWindow(
        statementDay: Int,
        dueDay: Int,
        date: LocalDate
    ): ResolvedCycleWindow {
        val currentYm = YearMonth.from(date)
        val thisMonthBillDate = clampedDate(currentYm, statementDay)
        val billMonth = if (!date.isAfter(thisMonthBillDate)) {
            currentYm
        } else {
            currentYm.plusMonths(1)
        }
        return windowForBillMonth(statementDay, dueDay, billMonth)
    }

    /** Resolves a cycle window given an epoch millisecond timestamp and time zone. */
    fun resolveWindow(
        statementDay: Int,
        dueDay: Int,
        epochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ResolvedCycleWindow {
        val localDate = Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalDate()
        return resolveWindow(statementDay, dueDay, localDate)
    }

    /** Builds the deterministic window for the billing cycle closing in [billMonth]. */
    fun windowForBillMonth(
        statementDay: Int,
        dueDay: Int,
        billMonth: YearMonth
    ): ResolvedCycleWindow {
        val billDate = clampedDate(billMonth, statementDay)
        val prevBillDate = clampedDate(billMonth.minusMonths(1), statementDay)
        val startDate = prevBillDate.plusDays(1)
        val dueMonth = if (dueDay > statementDay) billMonth else billMonth.plusMonths(1)
        val dueDate = clampedDate(dueMonth, dueDay)
        val cycleKey = "%04d-%02d".format(Locale.US, billMonth.year, billMonth.monthValue)
        return ResolvedCycleWindow(
            cycleKey = cycleKey,
            startDate = startDate,
            billDate = billDate,
            dueDate = dueDate
        )
    }

    /** Determines whether a cycle is CURRENT, BILLED_DUE, or PAID on [todayEpochDay]. */
    fun stageFor(cycle: CardCycle, todayEpochDay: Long): CycleStage {
        return when {
            cycle.isPaid -> CycleStage.PAID
            todayEpochDay > cycle.billEpochDay -> CycleStage.BILLED_DUE
            else -> CycleStage.CURRENT
        }
    }

    fun formatCycleRange(startEpochDay: Long, billEpochDay: Long): String {
        val start = LocalDate.ofEpochDay(startEpochDay).format(shortDateFormatter)
        val bill = LocalDate.ofEpochDay(billEpochDay).format(shortDateFormatter)
        return "$start – $bill"
    }

    fun formatDueDate(dueEpochDay: Long): String {
        return LocalDate.ofEpochDay(dueEpochDay).format(shortDateFormatter)
    }

    fun previewCurrentCycle(
        statementDay: Int,
        dueDay: Int,
        today: LocalDate = LocalDate.now()
    ): String {
        val window = resolveWindow(statementDay, dueDay, today)
        val start = window.startDate.format(shortDateFormatter)
        val bill = window.billDate.format(shortDateFormatter)
        val due = window.dueDate.format(shortDateFormatter)
        return "$start – $bill · Due $due"
    }

    fun toCardCycle(
        id: String,
        card: Card,
        window: ResolvedCycleWindow
    ): CardCycle = CardCycle(
        id = id,
        cardId = card.id,
        cycleKey = window.cycleKey,
        startEpochDay = window.startDate.toEpochDay(),
        billEpochDay = window.billDate.toEpochDay(),
        dueEpochDay = window.dueDate.toEpochDay(),
        isPaid = false,
        paidAtMs = null
    )

    private fun clampedDate(yearMonth: YearMonth, desiredDay: Int): LocalDate {
        val safeDay = desiredDay.coerceIn(1, yearMonth.lengthOfMonth())
        return yearMonth.atDay(safeDay)
    }
}
