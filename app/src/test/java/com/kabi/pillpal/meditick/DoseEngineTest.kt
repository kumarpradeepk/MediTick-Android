package com.kabi.pillpal.meditick

import com.kabi.pillpal.meditick.model.*
import com.kabi.pillpal.meditick.data.transitionMedicationForPrescription
import com.kabi.pillpal.meditick.data.resolvedPrescriptionStatus
import com.kabi.pillpal.meditick.data.previousLogForDose
import com.kabi.pillpal.meditick.data.inventoryAdjustment
import com.kabi.pillpal.meditick.data.stockRestore
import com.kabi.pillpal.meditick.notifications.NotificationScheduler
import com.kabi.pillpal.meditick.notifications.shouldPreserveManagedAlarm
import com.kabi.pillpal.meditick.ui.screens.initialDoseActedAt
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class DoseEngineTest {
    private val day = DoseEngine.startOfDay(System.currentTimeMillis())

    @Test fun fixedTimesGenerateInOrder() {
        val schedule = DoseSchedule(
            kind = ScheduleKind.fixedTimes,
            times = listOf(TimeOfDay(21, 0), TimeOfDay(8, 30)),
            startDate = day,
        )
        val firing = DoseEngine.firingTimes(schedule, day, MealTimes())
        assertEquals(listOf(8, 21), firing.map { TimeOfDay.fromEpoch(it.time).hour })
    }

    @Test fun perDoseSpecsCarryTheirOwnAmountAndMealRelation() {
        val meals = MealTimes(dinner = TimeOfDay(19, 0))
        val schedule = DoseSchedule(startDate = day).withDoses(
            listOf(
                DoseSpec(amount = 1.0, time = TimeOfDay(8, 0)),
                DoseSpec(
                    amount = 2.0, time = TimeOfDay(9, 0),
                    anchor = MealAnchor(slot = MealSlot.dinner, relation = MealRelation.before, offsetMinutes = 30),
                ),
            ),
            meals,
        )

        val firing = DoseEngine.firingTimes(schedule, day, meals)
        assertEquals(2, firing.size)
        assertEquals(1.0, firing[0].amount, 0.0)
        assertEquals(8, TimeOfDay.fromEpoch(firing[0].time).hour)
        // 30 minutes before a 19:00 dinner.
        assertEquals(2.0, firing[1].amount, 0.0)
        assertEquals(18, TimeOfDay.fromEpoch(firing[1].time).hour)
        assertEquals(30, TimeOfDay.fromEpoch(firing[1].time).minute)
        // Three units a day in total, not two.
        assertEquals(3.0, schedule.unitsPerActiveDay, 0.0)
    }

    @Test fun legacySchedulesStillResolveWithoutDoseSpecs() {
        val schedule = DoseSchedule(
            kind = ScheduleKind.fixedTimes,
            times = listOf(TimeOfDay(7, 0), TimeOfDay(22, 0)),
            amountPerDose = 2.0,
        )
        val resolved = schedule.resolvedDoses
        assertEquals(2, resolved.size)
        assertTrue(resolved.all { it.amount == 2.0 && it.anchor == null })
    }

    @Test fun skippingResolvesTheDayWithoutRaisingAdherence() {
        val yesterday = DoseEngine.addDays(day, -1)
        val medication = Medication(
            name = "Test",
            schedule = DoseSchedule(
                kind = ScheduleKind.fixedTimes,
                times = listOf(TimeOfDay(8, 0), TimeOfDay(20, 0)),
                startDate = DoseEngine.addDays(day, -3),
            ),
        )
        val logs = listOf(
            DoseLog(medicationID = medication.id, scheduledAt = DoseEngine.atTime(yesterday, TimeOfDay(8, 0)), status = DoseStatus.taken),
            DoseLog(medicationID = medication.id, scheduledAt = DoseEngine.atTime(yesterday, TimeOfDay(20, 0)), status = DoseStatus.skipped),
        )

        val doses = DoseEngine.doses(yesterday, listOf(medication), MealTimes(), logs, day)
        val stats = DoseEngine.stats(doses)
        assertEquals(1, stats.taken)
        assertEquals(1, stats.skipped)
        assertEquals(0, stats.missed)
        // Skipped stays in the denominator: 1 of 2 scheduled doses was taken.
        assertEquals(0.5, stats.ratio, 0.0001)
        // But the day still resolved, so it reads as complete on the calendar.
        assertEquals(DoseEngine.DayAdherence.COMPLETE, DoseEngine.dayAdherence(doses))
    }

    @Test fun timingSummaryClassifiesAgainstTheGraceWindow() {
        val scheduled = DoseEngine.atTime(day, TimeOfDay(8, 0))
        val id = "med"
        val logs = listOf(
            DoseLog(medicationID = id, scheduledAt = scheduled, status = DoseStatus.taken, actedAt = scheduled + 10 * 60_000L),
            DoseLog(medicationID = id, scheduledAt = scheduled, status = DoseStatus.taken, actedAt = scheduled - 90 * 60_000L),
            DoseLog(medicationID = id, scheduledAt = scheduled, status = DoseStatus.taken, actedAt = scheduled + 90 * 60_000L),
            DoseLog(medicationID = id, scheduledAt = scheduled, status = DoseStatus.skipped),
        )
        val summary = DoseEngine.timingSummary(logs, day, 30)
        assertEquals(1, summary.onTime)
        assertEquals(1, summary.early)
        assertEquals(1, summary.late)
        assertEquals(1, summary.skipped)
        assertEquals(3, summary.takenTotal)
    }

    @Test fun dayIntervalStretchesTheStockForecast() {
        val medication = Medication(
            schedule = DoseSchedule(kind = ScheduleKind.fixedTimes, times = listOf(TimeOfDay(8, 0)), dayInterval = 2),
            inventoryEnabled = true, stock = 10.0,
        )
        // One dose every other day → 10 doses cover 20 days.
        assertEquals(20, medication.daysOfStockRemaining)
    }

    @Test fun mealAnchorsMoveWithMeals() {
        val schedule = DoseSchedule(
            kind = ScheduleKind.mealBased,
            mealAnchors = listOf(MealAnchor(slot = MealSlot.breakfast, relation = MealRelation.before, offsetMinutes = 30)),
            startDate = day,
        )
        val original = DoseEngine.firingTimes(schedule, day, MealTimes(breakfast = TimeOfDay(8, 0))).single().time
        val moved = DoseEngine.firingTimes(schedule, day, MealTimes(breakfast = TimeOfDay(9, 0))).single().time
        assertEquals(60 * 60_000L, moved - original)
        assertEquals(TimeOfDay(8, 30), TimeOfDay.fromEpoch(moved))
    }

    @Test fun cyclesRespectActiveAndPauseDays() {
        val schedule = DoseSchedule(
            kind = ScheduleKind.fixedTimes,
            times = listOf(TimeOfDay(9, 0)), startDate = day,
            cycleActiveDays = 2, cyclePauseDays = 1,
        )
        assertTrue(DoseEngine.isActive(schedule, day))
        assertTrue(DoseEngine.isActive(schedule, DoseEngine.addDays(day, 1)))
        assertFalse(DoseEngine.isActive(schedule, DoseEngine.addDays(day, 2)))
        assertTrue(DoseEngine.isActive(schedule, DoseEngine.addDays(day, 3)))
    }

    @Test fun doseStatesResolveAndLogsWin() {
        val scheduled = DoseEngine.atTime(day, TimeOfDay(9, 0))
        val medication = Medication(name = "Metformin", schedule = DoseSchedule(
            kind = ScheduleKind.fixedTimes, times = listOf(TimeOfDay(9, 0)), startDate = day,
        ))
        val missed = DoseEngine.doses(day, listOf(medication), MealTimes(), emptyList(), scheduled + 2 * 60 * 60_000L).single()
        assertEquals(DoseState.MISSED, missed.state)

        val log = DoseLog(medicationID = medication.id, scheduledAt = scheduled, status = DoseStatus.taken, actedAt = scheduled + 5 * 60_000L)
        val taken = DoseEngine.doses(day, listOf(medication), MealTimes(), listOf(log), scheduled + 2 * 60 * 60_000L).single()
        assertEquals(DoseState.TAKEN, taken.state)
        assertEquals(1, DoseEngine.stats(listOf(taken)).taken)
    }

    @Test fun weekdayFilterUsesCalendarNumbering() {
        val weekday = Calendar.getInstance().apply { timeInMillis = day }.get(Calendar.DAY_OF_WEEK)
        val schedule = DoseSchedule(kind = ScheduleKind.fixedTimes, startDate = day, weekdays = setOf(weekday))
        assertTrue(DoseEngine.isActive(schedule, day))
        assertFalse(DoseEngine.isActive(schedule, DoseEngine.addDays(day, 1)))
    }

    @Test fun dayIntervalUsesCalendarDays() {
        val schedule = DoseSchedule(kind = ScheduleKind.fixedTimes, startDate = day, dayInterval = 3)
        assertTrue(DoseEngine.isActive(schedule, day))
        assertFalse(DoseEngine.isActive(schedule, DoseEngine.addDays(day, 1)))
        assertFalse(DoseEngine.isActive(schedule, DoseEngine.addDays(day, 2)))
        assertTrue(DoseEngine.isActive(schedule, DoseEngine.addDays(day, 3)))
        // The wording of the summary is now a localized resource, so it needs a
        // Context and belongs to an instrumented test; the cadence itself — the
        // engine behaviour — is what the assertions above pin down.
        assertEquals(3, schedule.dayInterval)
    }

    @Test fun treatmentCompletionAndArchiveKeepSeparateChildProvenance() {
        val rx = "rx-1"
        val child = Medication(name = "Child", prescriptionID = rx)
        val completed = transitionMedicationForPrescription(child, rx, TreatmentStatus.completed, day)
        assertFalse(completed.isArchived)
        assertEquals(rx, completed.completedByPrescriptionID)

        val archived = transitionMedicationForPrescription(completed, rx, TreatmentStatus.archived, day + 1)
        assertTrue(archived.isArchived)
        assertEquals(rx, archived.archivedByPrescriptionID)
        assertEquals(rx, archived.completedByPrescriptionID)

        val restored = transitionMedicationForPrescription(archived, rx, TreatmentStatus.completed, day + 2)
        assertFalse(restored.isArchived)
        assertNull(restored.archivedByPrescriptionID)
        assertEquals(rx, restored.completedByPrescriptionID)
        assertEquals(day, restored.completedAt)
    }

    @Test fun treatmentRestorePreservesPreexistingManualArchive() {
        val rx = "rx-1"
        val manuallyArchived = Medication(name = "Child", prescriptionID = rx, isArchived = true, archivedAt = day)
        val completed = transitionMedicationForPrescription(manuallyArchived, rx, TreatmentStatus.completed, day + 1)
        val restored = transitionMedicationForPrescription(completed, rx, TreatmentStatus.active, day + 2)
        assertTrue(restored.isArchived)
        assertNull(restored.archivedByPrescriptionID)
    }

    @Test fun treatmentTransitionsPreserveIndependentCompletion() {
        val rx = "rx-1"
        val independentTime = day - 10_000L
        val precompleted = Medication(name = "Child", prescriptionID = rx, completedAt = independentTime)
        val archived = transitionMedicationForPrescription(precompleted, rx, TreatmentStatus.archived, day)
        val restored = transitionMedicationForPrescription(archived, rx, TreatmentStatus.active, day + 1)
        assertEquals(independentTime, restored.completedAt)
        assertNull(restored.completedByPrescriptionID)
    }

    @Test fun sameDayLifecycleCutoffKeepsEarlierHistoryAndStopsLaterDoses() {
        val morning = DoseEngine.atTime(day, TimeOfDay(8, 0))
        val noon = DoseEngine.atTime(day, TimeOfDay(12, 0))
        val medication = Medication(
            name = "Course", completedAt = noon, completedByPrescriptionID = "rx",
            schedule = DoseSchedule(kind = ScheduleKind.fixedTimes, times = listOf(TimeOfDay(8, 0), TimeOfDay(16, 0)), startDate = day),
        )
        val doses = DoseEngine.doses(day, listOf(medication), MealTimes(), emptyList(), noon)
        assertEquals(listOf(morning), doses.map { it.time })
    }

    @Test fun sameDayArchiveCutoffKeepsEarlierHistoryAndStopsLaterDoses() {
        val noon = DoseEngine.atTime(day, TimeOfDay(12, 0))
        val medication = Medication(
            name = "Course", isArchived = true, archivedAt = noon, archivedByPrescriptionID = "rx",
            schedule = DoseSchedule(kind = ScheduleKind.fixedTimes, times = listOf(TimeOfDay(8, 0), TimeOfDay(16, 0)), startDate = day),
        )
        assertEquals(1, DoseEngine.doses(day, listOf(medication), MealTimes(), emptyList(), noon).size)
    }

    @Test fun dayIntervalExtendsStockForecast() {
        val medication = Medication(
            inventoryEnabled = true, stock = 10.0,
            schedule = DoseSchedule(kind = ScheduleKind.fixedTimes, times = listOf(TimeOfDay(8, 0)), dayInterval = 2),
        )
        assertEquals(20, medication.daysOfStockRemaining)
    }

    @Test fun finiteCourseUsesDateAwareEffectiveStatus() {
        val ended = Prescription(status = TreatmentStatus.active, endDate = DoseEngine.addDays(day, -1))
        assertEquals(TreatmentStatus.completed, ended.effectiveStatus(day))
        assertEquals(TreatmentStatus.active, ended.effectiveStatus(DoseEngine.addDays(day, -1)))
        assertEquals(TreatmentStatus.completed, Medication(prescriptionID = ended.id).effectiveStatus(ended, day))
    }

    @Test fun completedCourseArchivesAndRestoresAsCompleted() {
        val archived = Prescription(
            status = TreatmentStatus.archived,
            statusBeforeArchive = TreatmentStatus.completed,
        )
        assertEquals(TreatmentStatus.completed, resolvedPrescriptionStatus(archived, TreatmentStatus.active))
    }

    @Test fun unresolvedSnoozeSurvivesBulkRescheduling() {
        val medicationId = "med"
        assertTrue(shouldPreserveManagedAlarm(NotificationScheduler.KIND_SNOOZE, medicationId, day, emptyList()))
        val resolved = DoseLog(medicationID = medicationId, scheduledAt = day, status = DoseStatus.taken)
        assertFalse(shouldPreserveManagedAlarm(NotificationScheduler.KIND_SNOOZE, medicationId, day, listOf(resolved)))
        assertFalse(shouldPreserveManagedAlarm(NotificationScheduler.KIND_DOSE, medicationId, day, emptyList()))
    }

    @Test fun priorDayDoseDefaultsLoggedTimeToOccurrenceDateAndFutureDoseClampsToNow() {
        val now = DoseEngine.addDays(day, 2)
        assertEquals(day, initialDoseActedAt(day, now))
        assertEquals(now, initialDoseActedAt(DoseEngine.addDays(now, 1), now))
    }

    @Test fun finishedCourseStopsSchedulingItsMedications() {
        // The course ended five days ago but was never marked completed, and the
        // medication has no end date of its own — the H1 shape.
        val rx = Prescription(
            name = "Antibiotics", startDate = DoseEngine.addDays(day, -10), endDate = DoseEngine.addDays(day, -5),
        )
        val medication = Medication(
            name = "Amoxicillin", prescriptionID = rx.id,
            schedule = DoseSchedule(
                kind = ScheduleKind.fixedTimes, times = listOf(TimeOfDay(8, 0), TimeOfDay(20, 0)),
                startDate = DoseEngine.addDays(day, -10),
            ),
        )
        assertEquals(2, DoseEngine.doses(day, listOf(medication), MealTimes(), emptyList(), day).size)
        assertEquals(0, DoseEngine.doses(day, listOf(medication), MealTimes(), emptyList(), day, listOf(rx)).size)
        // Days from while the course was still running keep their history.
        val during = DoseEngine.addDays(day, -7)
        assertEquals(2, DoseEngine.doses(during, listOf(medication), MealTimes(), emptyList(), day, listOf(rx)).size)
        // An ongoing course never gates anything.
        assertEquals(
            2,
            DoseEngine.doses(day, listOf(medication), MealTimes(), emptyList(), day, listOf(rx.copy(endDate = null))).size,
        )
    }

    @Test fun ownEndDateCompletesAMedicationWithoutAStatusWrite() {
        val medication = Medication(
            name = "Seven day course",
            schedule = DoseSchedule(startDate = DoseEngine.addDays(day, -7), endDate = DoseEngine.addDays(day, -1)),
        )
        assertEquals(TreatmentStatus.completed, medication.effectiveStatus(at = day))
        assertEquals(TreatmentStatus.active, medication.effectiveStatus(at = DoseEngine.addDays(day, -1)))
        // An open-ended medication is unaffected.
        assertEquals(TreatmentStatus.active, medication.copy(
            schedule = medication.schedule.copy(endDate = null),
        ).effectiveStatus(at = day))
    }

    @Test fun dayPartBoundariesFollowThePresetHourRanges() {
        // Bedtime wraps midnight, so morning starts at 4 — the same range
        // `DaySlot.presetHourRange` uses when the form places a preset. Without
        // the wrap a 2 AM dose gets a sunrise glyph in amber, on screens where
        // amber means "morning".
        assertEquals(DoseEngine.SLOT_BEDTIME, DoseEngine.daySlotForHour(0))
        assertEquals(DoseEngine.SLOT_BEDTIME, DoseEngine.daySlotForHour(3))
        assertEquals(DoseEngine.SLOT_MORNING, DoseEngine.daySlotForHour(4))
        assertEquals(DoseEngine.SLOT_MORNING, DoseEngine.daySlotForHour(11))
        assertEquals(DoseEngine.SLOT_MIDDAY, DoseEngine.daySlotForHour(12))
        assertEquals(DoseEngine.SLOT_MIDDAY, DoseEngine.daySlotForHour(16))
        assertEquals(DoseEngine.SLOT_EVENING, DoseEngine.daySlotForHour(17))
        assertEquals(DoseEngine.SLOT_EVENING, DoseEngine.daySlotForHour(20))
        assertEquals(DoseEngine.SLOT_BEDTIME, DoseEngine.daySlotForHour(21))
        assertEquals(DoseEngine.SLOT_BEDTIME, DoseEngine.daySlotForHour(23))
        assertEquals(DoseEngine.SLOT_MIDDAY, DoseEngine.daySlotForTime(DoseEngine.atTime(day, TimeOfDay(16, 30))))
    }

    @Test fun onTimeFiguresIgnoreDosesLoggedAheadOfNow() {
        val now = DoseEngine.atTime(day, TimeOfDay(9, 0))
        val tonight = DoseEngine.atTime(day, TimeOfDay(20, 0))
        val logs = listOf(
            DoseLog(medicationID = "med", scheduledAt = tonight, status = DoseStatus.taken, actedAt = now),
        )
        assertEquals(0, DoseEngine.timingSummary(logs, day, 30, now).takenTotal)
        // Once tonight arrives it counts, and eleven hours early is not on time.
        assertEquals(1, DoseEngine.timingSummary(logs, day, 30, tonight).takenTotal)
        assertEquals(1, DoseEngine.timingSummary(logs, day, 30, tonight).early)
        assertEquals(1.0, DoseEngine.onTimeRate(logs, 30, day, now), 0.0)
        assertEquals(0.0, DoseEngine.onTimeRate(logs, 30, day, tonight), 0.0)
    }

    @Test fun undoingADoseTakenFromAnEmptyBottleCreatesNoUnits() {
        val emptied = DoseLog(
            medicationID = "med", scheduledAt = day, status = DoseStatus.taken, amount = 2.0, stockDelta = 0.0,
        )
        assertEquals(0.0, emptied.stockRestore(), 0.0)
        assertEquals(0.0, inventoryAdjustment(emptied, DoseStatus.skipped, 2.0), 0.0)
        // Logs from before the delta was recorded keep the nominal behaviour.
        assertEquals(2.0, inventoryAdjustment(emptied.copy(stockDelta = null), DoseStatus.skipped, 2.0), 0.0)
        assertEquals(1.5, DoseLog(
            medicationID = "med", scheduledAt = day, status = DoseStatus.taken, amount = 2.0, stockDelta = -1.5,
        ).stockRestore(), 0.0)
    }

    @Test fun fallbackDoseFindsPersistedOccurrenceLogForIdempotentTake() {
        val medication = Medication(name = "Stocked")
        val staleDose = ScheduledDose(medication, day, null, DoseState.DUE, log = null)
        val persisted = DoseLog(medicationID = medication.id, scheduledAt = day, status = DoseStatus.taken)
        assertEquals(persisted, previousLogForDose(listOf(persisted), staleDose))
        assertEquals(DoseStatus.taken, previousLogForDose(listOf(persisted), staleDose)?.status)
        assertEquals(0.0, inventoryAdjustment(persisted, DoseStatus.taken, medication.schedule.amountPerDose), 0.0)
    }
}
