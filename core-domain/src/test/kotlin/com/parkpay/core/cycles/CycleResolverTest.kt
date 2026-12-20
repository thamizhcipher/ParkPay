package com.parkpay.core.cycles

import com.google.common.truth.Truth.assertThat
import com.parkpay.core.model.CardCycle
import com.parkpay.core.model.CycleStage
import org.junit.Test
import java.time.LocalDate

class CycleResolverTest {

    @Test
    fun `dec 14 purchase with statement day 4 and due day 19 lands in dec 5 to jan 4 cycle due jan 19`() {
        val window = CycleResolver.resolveWindow(
            statementDay = 4,
            dueDay = 19,
            date = LocalDate.of(2026, 12, 14)
        )

        assertThat(window.cycleKey).isEqualTo("2027-01")
        assertThat(window.startDate).isEqualTo(LocalDate.of(2026, 12, 5))
        assertThat(window.billDate).isEqualTo(LocalDate.of(2027, 1, 4))
        assertThat(window.dueDate).isEqualTo(LocalDate.of(2027, 1, 19))
    }

    @Test
    fun `statement day inclusive boundary belongs to closing cycle and next day starts new cycle`() {
        val onBillDay = CycleResolver.resolveWindow(4, 19, LocalDate.of(2027, 1, 4))
        val dayAfterBill = CycleResolver.resolveWindow(4, 19, LocalDate.of(2027, 1, 5))

        assertThat(onBillDay.cycleKey).isEqualTo("2027-01")
        assertThat(dayAfterBill.cycleKey).isEqualTo("2027-02")
        assertThat(dayAfterBill.startDate).isEqualTo(LocalDate.of(2027, 1, 5))
        assertThat(dayAfterBill.billDate).isEqualTo(LocalDate.of(2027, 2, 4))
        assertThat(dayAfterBill.dueDate).isEqualTo(LocalDate.of(2027, 2, 19))
    }

    @Test
    fun `due day earlier than statement day rolls due date to following month`() {
        val window = CycleResolver.resolveWindow(
            statementDay = 20,
            dueDay = 5,
            date = LocalDate.of(2026, 12, 25)
        )

        assertThat(window.startDate).isEqualTo(LocalDate.of(2026, 12, 21))
        assertThat(window.billDate).isEqualTo(LocalDate.of(2027, 1, 20))
        assertThat(window.dueDate).isEqualTo(LocalDate.of(2027, 2, 5))
    }

    @Test
    fun `day 31 clamps cleanly across february and leap years`() {
        val nonLeapFeb = CycleResolver.resolveWindow(31, 15, LocalDate.of(2027, 2, 14))
        assertThat(nonLeapFeb.startDate).isEqualTo(LocalDate.of(2027, 2, 1))
        assertThat(nonLeapFeb.billDate).isEqualTo(LocalDate.of(2027, 2, 28))
        assertThat(nonLeapFeb.dueDate).isEqualTo(LocalDate.of(2027, 3, 15))

        val leapFeb = CycleResolver.resolveWindow(31, 15, LocalDate.of(2028, 2, 29))
        assertThat(leapFeb.startDate).isEqualTo(LocalDate.of(2028, 2, 1))
        assertThat(leapFeb.billDate).isEqualTo(LocalDate.of(2028, 2, 29))
        assertThat(leapFeb.dueDate).isEqualTo(LocalDate.of(2028, 3, 15))
    }

    @Test
    fun `stage transitions from current to billed_due to paid`() {
        val cycle = CardCycle(
            id = "c1",
            cardId = "card1",
            cycleKey = "2027-01",
            startEpochDay = LocalDate.of(2026, 12, 5).toEpochDay(),
            billEpochDay = LocalDate.of(2027, 1, 4).toEpochDay(),
            dueEpochDay = LocalDate.of(2027, 1, 19).toEpochDay(),
            isPaid = false
        )

        assertThat(CycleResolver.stageFor(cycle, LocalDate.of(2027, 1, 4).toEpochDay()))
            .isEqualTo(CycleStage.CURRENT)
        assertThat(CycleResolver.stageFor(cycle, LocalDate.of(2027, 1, 5).toEpochDay()))
            .isEqualTo(CycleStage.BILLED_DUE)
        assertThat(
            CycleResolver.stageFor(
                cycle.copy(isPaid = true),
                LocalDate.of(2027, 1, 5).toEpochDay()
            )
        ).isEqualTo(CycleStage.PAID)
    }
}
