package com.parkpay.core.notifications

import com.google.common.truth.Truth.assertThat
import com.parkpay.core.model.Card
import com.parkpay.core.model.CardCycle
import com.parkpay.core.model.CurrencyCycleTotals
import com.parkpay.core.model.CycleStage
import com.parkpay.core.model.CycleSummary
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class DueReminderPlannerTest {

    private val dueDate = LocalDate.of(2026, 12, 24)
    private val hsbcCard = Card(
        id = "c-hsbc",
        nickname = "HSBC live+",
        last4Hint = "1364",
        statementDay = 4,
        dueDay = 24,
        createdAtMs = 1L
    )
    private val rblCard = Card(
        id = "c-rbl",
        nickname = "RBL Play",
        last4Hint = "6599",
        statementDay = 14,
        dueDay = 24,
        createdAtMs = 1L
    )

    private fun cycleSummary(
        id: String,
        card: Card,
        due: LocalDate = dueDate,
        remainingMinor: Long = 172_200L,
        currencyCode: String = "INR",
        stage: CycleStage = CycleStage.BILLED_DUE,
        isPaid: Boolean = false,
        archived: Boolean = false
    ): CycleSummary {
        return CycleSummary(
            card = card.copy(archived = archived),
            cycle = CardCycle(
                id = id,
                cardId = card.id,
                cycleKey = "2026-12",
                startEpochDay = due.minusDays(49).toEpochDay(),
                billEpochDay = due.minusDays(20).toEpochDay(),
                dueEpochDay = due.toEpochDay(),
                isPaid = isPaid
            ),
            stage = stage,
            daysUntilDue = 0L,
            totalsByCurrency = listOf(
                CurrencyCycleTotals(
                    currencyCode = currencyCode,
                    confirmedPurchasesMinor = remainingMinor,
                    confirmedRefundsMinor = 0L,
                    netSpendMinor = remainingMinor,
                    setAsideMinor = 0L,
                    remainingToSetAsideMinor = remainingMinor,
                    excessBufferMinor = 0L
                )
            ),
            transactionCount = 2,
            pendingReviewCount = 0
        )
    }

    @Test
    fun `matches exact approved milestones and intertwined morning and evening slots`() {
        val summary = cycleSummary("cyc-1", hsbcCard)

        // D-7 fires at 11:00 AM only
        assertThat(
            DueReminderPlanner.dueItemsForSlot(
                listOf(summary), dueDate.minusDays(7).toEpochDay(), DueReminderMilestone.MORNING_SLOT, "INR", emptySet()
            ).single().milestone
        ).isEqualTo(DueReminderMilestone.SEVEN_DAYS_BEFORE)
        assertThat(
            DueReminderPlanner.dueItemsForSlot(
                listOf(summary), dueDate.minusDays(7).toEpochDay(), DueReminderMilestone.EVENING_SLOT, "INR", emptySet()
            )
        ).isEmpty()

        // D-3 fires at 9:30 PM only
        assertThat(
            DueReminderPlanner.dueItemsForSlot(
                listOf(summary), dueDate.minusDays(3).toEpochDay(), DueReminderMilestone.EVENING_SLOT, "INR", emptySet()
            ).single().milestone
        ).isEqualTo(DueReminderMilestone.THREE_DAYS_BEFORE)
        assertThat(
            DueReminderPlanner.dueItemsForSlot(
                listOf(summary), dueDate.minusDays(3).toEpochDay(), DueReminderMilestone.MORNING_SLOT, "INR", emptySet()
            )
        ).isEmpty()

        // D-1 fires at 11:00 AM only
        assertThat(
            DueReminderPlanner.dueItemsForSlot(
                listOf(summary), dueDate.minusDays(1).toEpochDay(), DueReminderMilestone.MORNING_SLOT, "INR", emptySet()
            ).single().milestone
        ).isEqualTo(DueReminderMilestone.ONE_DAY_BEFORE)
        assertThat(
            DueReminderPlanner.dueItemsForSlot(
                listOf(summary), dueDate.minusDays(1).toEpochDay(), DueReminderMilestone.EVENING_SLOT, "INR", emptySet()
            )
        ).isEmpty()

        // D+1 overdue fires at 9:30 PM only
        assertThat(
            DueReminderPlanner.dueItemsForSlot(
                listOf(summary), dueDate.plusDays(1).toEpochDay(), DueReminderMilestone.EVENING_SLOT, "INR", emptySet()
            ).single().milestone
        ).isEqualTo(DueReminderMilestone.ONE_DAY_OVERDUE)
        assertThat(
            DueReminderPlanner.dueItemsForSlot(
                listOf(summary), dueDate.plusDays(1).toEpochDay(), DueReminderMilestone.MORNING_SLOT, "INR", emptySet()
            )
        ).isEmpty()

        // Unselected days (D-5, D-2, D-0, D+2) stay silent in both slots
        listOf(-5L, -2L, 0L, 2L).forEach { offset ->
            assertThat(
                DueReminderPlanner.dueItemsForSlot(
                    listOf(summary), dueDate.plusDays(offset).toEpochDay(), DueReminderMilestone.MORNING_SLOT, "INR", emptySet()
                )
            ).isEmpty()
            assertThat(
                DueReminderPlanner.dueItemsForSlot(
                    listOf(summary), dueDate.plusDays(offset).toEpochDay(), DueReminderMilestone.EVENING_SLOT, "INR", emptySet()
                )
            ).isEmpty()
        }
    }

    @Test
    fun `skips paid cycles, covered cycles, unbilled cycles, archived cards, and already-sent keys`() {
        val day = dueDate.minusDays(1).toEpochDay()
        val summaries = listOf(
            cycleSummary("paid", hsbcCard, isPaid = true),
            cycleSummary("covered", hsbcCard, remainingMinor = 0L),
            cycleSummary("current", hsbcCard, stage = CycleStage.CURRENT),
            cycleSummary("archived", hsbcCard, archived = true),
            cycleSummary("sent", hsbcCard)
        )

        val result = DueReminderPlanner.dueItemsForSlot(
            billedDueCycles = summaries,
            todayEpochDay = day,
            slot = DueReminderMilestone.MORNING_SLOT,
            defaultCurrencyCode = "INR",
            alreadySentKeys = setOf("sent|d_minus_1")
        )
        assertThat(result).isEmpty()
    }

    @Test
    fun `builds exact approved wording for all single milestones and batched multi-card alert`() {
        val d7 = DueReminderItem("c1", "HSBC live+", dueDate.toEpochDay(), "INR", 172_200L, DueReminderMilestone.SEVEN_DAYS_BEFORE)
        val p7 = DueReminderPlanner.buildPayload(listOf(d7), dueDate.minusDays(7).toEpochDay())!!
        assertThat(p7.title).isEqualTo("HSBC live+ due in 7 days")
        assertThat(p7.body).isEqualTo("₹1,722 still left to set aside before 24 Dec.")

        val d3 = d7.copy(milestone = DueReminderMilestone.THREE_DAYS_BEFORE)
        val p3 = DueReminderPlanner.buildPayload(listOf(d3), dueDate.minusDays(3).toEpochDay())!!
        assertThat(p3.title).isEqualTo("HSBC live+ due in 3 days")
        assertThat(p3.body).isEqualTo("₹1,722 left to set aside for your 24 Dec bill.")

        val d1 = d7.copy(milestone = DueReminderMilestone.ONE_DAY_BEFORE)
        val p1 = DueReminderPlanner.buildPayload(listOf(d1), dueDate.minusDays(1).toEpochDay())!!
        assertThat(p1.title).isEqualTo("HSBC live+ due tomorrow")
        assertThat(p1.body).isEqualTo("Move ₹1,722 to your set-aside account before tomorrow's due date.")

        val dp1 = d7.copy(milestone = DueReminderMilestone.ONE_DAY_OVERDUE)
        val pp1 = DueReminderPlanner.buildPayload(listOf(dp1), dueDate.plusDays(1).toEpochDay())!!
        assertThat(pp1.title).isEqualTo("HSBC live+ bill overdue")
        assertThat(pp1.body).isEqualTo("₹1,722 still pending from your 24 Dec due date. Tap to review.")

        val second = DueReminderItem("c2", "RBL Play", dueDate.plusDays(6).toEpochDay(), "INR", 111_800L, DueReminderMilestone.SEVEN_DAYS_BEFORE)
        val batched = DueReminderPlanner.buildPayload(listOf(second, d1), dueDate.minusDays(1).toEpochDay())!!
        assertThat(batched.title).isEqualTo("2 card bills need attention")
        assertThat(batched.body).isEqualTo("₹2,840 total left to set aside. Earliest due: HSBC live+ (24 Dec).")
    }

    @Test
    fun `nextSlotTriggerEpochMs and activeSlotAt pick exact 11_00 and 21_30 slots`() {
        val zone = ZoneId.of("Asia/Kolkata")
        val morning = ZonedDateTime.of(2026, 12, 19, 10, 0, 0, 0, zone)
        val afternoon = ZonedDateTime.of(2026, 12, 19, 11, 5, 0, 0, zone)
        val lateNight = ZonedDateTime.of(2026, 12, 19, 22, 0, 0, 0, zone)

        assertThat(DueReminderPlanner.nextSlotTriggerEpochMs(morning))
            .isEqualTo(ZonedDateTime.of(2026, 12, 19, 11, 0, 0, 0, zone).toInstant().toEpochMilli())
        assertThat(DueReminderPlanner.nextSlotTriggerEpochMs(afternoon))
            .isEqualTo(ZonedDateTime.of(2026, 12, 19, 21, 30, 0, 0, zone).toInstant().toEpochMilli())
        assertThat(DueReminderPlanner.nextSlotTriggerEpochMs(lateNight))
            .isEqualTo(ZonedDateTime.of(2026, 12, 20, 11, 0, 0, 0, zone).toInstant().toEpochMilli())

        assertThat(DueReminderPlanner.activeSlotAt(morning)).isNull()
        assertThat(DueReminderPlanner.activeSlotAt(afternoon)).isEqualTo(DueReminderMilestone.MORNING_SLOT)
        assertThat(DueReminderPlanner.activeSlotAt(lateNight)).isEqualTo(DueReminderMilestone.EVENING_SLOT)
    }
}
