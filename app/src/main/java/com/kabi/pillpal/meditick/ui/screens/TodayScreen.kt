@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.kabi.pillpal.meditick.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import com.kabi.pillpal.meditick.R
import com.kabi.pillpal.meditick.formatFullWeekdayDate
import com.kabi.pillpal.meditick.formatPercent
import com.kabi.pillpal.meditick.formatShortDate
import com.kabi.pillpal.meditick.formatTime
import com.kabi.pillpal.meditick.weekdayInitial
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.kabi.pillpal.meditick.data.AppRepository
import com.kabi.pillpal.meditick.model.*
import com.kabi.pillpal.meditick.notifications.NotificationScheduler
import com.kabi.pillpal.meditick.ui.components.*
import com.kabi.pillpal.meditick.ui.theme.DS
import kotlinx.coroutines.delay
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.*

/**
 * The four timeline slots. The representative [hour] is what picks the slot's
 * tint and glyph, so a group headed "Evening" is cyan whatever the exact dose
 * times inside it are.
 */
private enum class DayPart(@StringRes val title: Int, val hour: Int) {
    MORNING(R.string.daypart_morning, 8), MIDDAY(R.string.daypart_midday, 13),
    EVENING(R.string.daypart_evening, 18), BEDTIME(R.string.daypart_bedtime, 22),
}

@Composable
fun TodayScreen(
    repository: AppRepository, onAdd: () -> Unit, onMedication: (String) -> Unit,
    onInstantScan: () -> Unit = {},
) {
    val snapshot = repository.data
    var selectedDay by remember { mutableLongStateOf(DoseEngine.startOfDay(System.currentTimeMillis())) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var selectedDose by remember { mutableStateOf<ScheduledDose?>(null) }
    var prnMedication by remember { mutableStateOf<Medication?>(null) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(30_000) } }

    val doses = remember(snapshot, selectedDay, now) { repository.doses(selectedDay, now) }
    val stats = DoseEngine.stats(doses)
    val next = doses.firstOrNull { it.state == DoseState.DUE || it.state == DoseState.UPCOMING }
    val isToday = DoseEngine.startOfDay(now) == selectedDay
    val isFuture = selectedDay > DoseEngine.startOfDay(now)
    ScreenBackground {
        if (repository.activeMedications.isEmpty()) {
            Column(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 24.dp).padding(bottom = 96.dp).screenIn(),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                FriendlyEmptyState(Icons.Default.Medication, stringResource(R.string.today_empty_title),
                    stringResource(R.string.today_empty_body),
                    stringResource(R.string.today_add_first), onAdd)
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.today_takes_30_seconds), color = DS.colors.ink3, style = DS.type.captionSmall)
                Spacer(Modifier.height(28.dp))
                InstantScanCard(
                    title = stringResource(R.string.scan_home_title),
                    subtitle = stringResource(R.string.scan_home_sub),
                    onClick = onInstantScan,
                )
            }
        } else {
            // Clock order, not encounter order: a 2 AM dose is "Bedtime" but
            // still the first thing on the day's timeline, and grouping alone
            // would let it drag tonight's doses up beside this morning's.
            val slots = doses.groupBy { slotFor(it.time) }.entries
                .sortedBy { (_, slotDoses) -> slotDoses.minOf { it.time } }
            val nowSlot = slotFor(now)
            LazyColumn(
                Modifier.fillMaxSize().screenIn(),
                contentPadding = PaddingValues(
                    start = DS.space.gutter, end = DS.space.gutter,
                    top = DS.space.screenTop, bottom = DS.space.dockClearance + 18.dp,
                ),
            ) {
                item {
                    Spacer(Modifier.statusBarsPadding())
                    // Unresolved, not merely upcoming: a missed dose is still
                    // waiting on the user, so "All done" must not claim the day
                    // is clear while one sits missed in the timeline below.
                    Header(now, stats, next, onAdd, Modifier.appearFluidly(0))
                }
                item {
                    DayStrip(repository, selectedDay, Modifier.padding(top = 24.dp).appearFluidly(1)) { selectedDay = it }
                }
                item {
                    HeroCard(
                        stats, next, isToday, isFuture,
                        Modifier.padding(top = 18.dp).appearFluidly(2),
                    ) { selectedDose = it }
                }
                if (isToday) item { MealBanner(repository.mealTimes, Modifier.padding(top = 12.dp).appearFluidly(3)) }

                // Entrance indices are handed out while the list is built, not
                // while an item composes — a counter read during composition
                // would renumber itself on every scroll.
                var cardIndex = 4
                slots.forEachIndexed { slotIndex, (slot, slotDoses) ->
                    val times = slotDoses.groupBy { it.time }.toSortedMap()
                    val indices = times.keys.associateWith { cardIndex++ }
                    item(key = "slot-${slot.part.name}-${slot.leading}") {
                        Column(Modifier.padding(top = if (slotIndex == 0) DS.space.section else 14.dp)) {
                            if (isToday && slot == nowSlot) NowMarker(now)
                            SlotHeader(slot.part, slotDoses.size)
                            times.forEach { (time, atTime) ->
                                val open = atTime.filter { it.state !in setOf(DoseState.TAKEN, DoseState.SKIPPED) }
                                DoseTimeCard(
                                    time = time, doses = atTime, isFuture = isFuture,
                                    // A single open dose already has its own check-off
                                    // circle; "Take all" only earns its place above two.
                                    showTakeAll = !isFuture && open.size > 1,
                                    onTakeAll = { repository.logDoses(open, DoseStatus.taken) },
                                    prescriptionName = { repository.prescription(it.medication.prescriptionID)?.name },
                                    onSelect = { selectedDose = it },
                                    modifier = Modifier.padding(bottom = DS.space.card)
                                        .appearFluidly(indices[time] ?: 4),
                                )
                            }
                        }
                    }
                }
                val prn = repository.activeMedications.filter { it.schedule.kind == ScheduleKind.asNeeded }
                if (prn.isNotEmpty() && isToday) {
                    item {
                        SectionLabel(
                            stringResource(R.string.today_when_you_need_it),
                            Modifier.padding(top = 8.dp, bottom = DS.space.kicker),
                        )
                    }
                    item {
                        SurfaceCard(Modifier.fillMaxWidth()) {
                            prn.forEachIndexed { index, med ->
                                if (index > 0) RowDivider()
                                val count = repository.logs.count {
                                    it.medicationID == med.id && it.isAsNeeded &&
                                        DoseEngine.startOfDay(it.actedAt) == selectedDay
                                }
                                AsNeededRow(med, count) { prnMedication = med }
                            }
                        }
                    }
                }
                // The Instant Scan door sits at the end of the day's list, just
                // above the dock — the design's standing invitation.
                item {
                    InstantScanCard(
                        title = stringResource(R.string.scan_home_title),
                        subtitle = stringResource(R.string.scan_home_sub),
                        modifier = Modifier.padding(top = 18.dp),
                        onClick = onInstantScan,
                    )
                }
            }
        }
    }

    selectedDose?.let { dose -> DoseActionSheet(repository, dose, onDismiss = { selectedDose = null }) }
    prnMedication?.let { med -> AsNeededSheet(repository, med, onDismiss = { prnMedication = null }) }
}

@Composable
private fun Header(
    now: Long, stats: DoseEngine.Stats, next: ScheduledDose?, onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = DS.colors
    val unresolved = stats.missedOrPending
    val cal = Calendar.getInstance().apply { timeInMillis = now }
    val greeting = stringResource(
        when (cal.get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> R.string.today_greeting_morning
            in 12..16 -> R.string.today_greeting_afternoon
            else -> R.string.today_greeting_evening
        },
    )
    // today_left_next_up is an eyebrow written to introduce a name, so the next
    // medication has to follow it. With nothing still to come, everything left
    // open is already missed and the line has to speak for itself.
    val remaining = when {
        unresolved == 0 -> stringResource(R.string.today_all_done)
        next != null ->
            stringResource(R.string.today_left_next_up, unresolved) + " · " + next.medication.name
        else -> pluralStringResource(R.plurals.today_doses_missed, stats.missed, stats.missed)
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f).padding(top = 4.dp)) {
            SectionLabel(formatFullWeekdayDate(now))
            Spacer(Modifier.height(9.dp))
            // The signature two-tone display line: the greeting lands in ink,
            // what is left of the day trails off in ink3.
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = c.ink)) { append(greeting) }
                    append("\n")
                    withStyle(SpanStyle(color = c.ink3)) { append(remaining) }
                },
                style = DS.type.display,
            )
        }
        Spacer(Modifier.width(14.dp))
        // The prototype's bell, wired to the door this screen actually owns —
        // adding a medication. The badge keeps its meaning: something is still
        // waiting today.
        Box {
            RoundIconButton(Icons.Default.Add, stringResource(R.string.today_add_new), onAdd, size = 46.dp)
            if (unresolved > 0) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 9.dp)
                        .size(9.dp).clip(CircleShape).background(c.bg3)
                        .padding(1.5.dp).clip(CircleShape).background(c.mint),
                )
            }
        }
    }
}

@Composable
private fun DayStrip(repository: AppRepository, selectedDay: Long, modifier: Modifier = Modifier, onSelect: (Long) -> Unit) {
    val today = DoseEngine.startOfDay(System.currentTimeMillis())
    val haptics = rememberHaptics()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        (-3..3).forEach { offset ->
            val day = DoseEngine.addDays(today, offset)
            val selected = day == selectedDay
            val dayDoses = repository.doses(day)
            val dayStats = DoseEngine.stats(dayDoses)
            val labelTint by animateColorAsState(
                if (selected) DS.colors.ink else DS.colors.ink3, DS.motion.quick(), label = "dayInitial",
            )
            val interaction = remember { MutableInteractionSource() }
            // The MediTick signature: each day is a miniature daily ring. The
            // tint comes from the engine's own verdict rather than a rule
            // spelled out here — a day resolved entirely by skipping is
            // complete, which an inline `taken == scheduled` test calls partial.
            val isFutureDay = day > today
            val tint = if (isFutureDay) null else when (DoseEngine.dayAdherence(dayDoses)) {
                DoseEngine.DayAdherence.COMPLETE -> DS.colors.mint
                DoseEngine.DayAdherence.PARTIAL -> DS.colors.amber
                DoseEngine.DayAdherence.MISSED -> DS.colors.coral
                DoseEngine.DayAdherence.NONE -> null
            }
            val ratio = if (dayStats.scheduled == 0) 0f else dayStats.taken.toFloat() / dayStats.scheduled
            Column(
                Modifier.weight(1f)
                    .pressScale(interaction, PRESS_ICON)
                    .clip(DS.radius.dayCell)
                    .clickable(interaction, ripple()) { haptics.tick(); onSelect(day) }
                    .padding(top = 8.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(weekdayInitial(day).uppercase(), color = labelTint, style = DS.type.kickerSmall)
                Spacer(Modifier.height(8.dp))
                MiniDayRing(
                    number = SimpleDateFormat("d", Locale.getDefault()).format(Date(day)),
                    progress = if (tint == DS.colors.mint) 1f else ratio,
                    tint = tint, selected = selected,
                )
            }
        }
    }
}

@Composable
private fun HeroCard(
    stats: DoseEngine.Stats, next: ScheduledDose?, isToday: Boolean, isFuture: Boolean,
    modifier: Modifier = Modifier, onTake: (ScheduledDose) -> Unit,
) {
    val c = DS.colors
    val context = LocalContext.current
    GradientCard(modifier.fillMaxWidth(), wash = CardWash.Green) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // Adherence is taken ÷ scheduled — a skipped dose resolves the
                // day without raising the ring, which is why this is not
                // completionRatio. A day with nothing scheduled reads 0%, not
                // the 100% Stats.ratio returns for an empty denominator.
                val adherence = if (stats.scheduled == 0) 0f else stats.taken.toFloat() / stats.scheduled
                ProgressRing(adherence, Modifier.size(124.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(formatPercent((adherence * 100).toInt()), color = c.ink, style = DS.type.figure)
                        Text(stringResource(R.string.today_ring_label), color = c.ink2, style = DS.type.kickerSmall)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.today_doses_ticked, stats.taken, stats.scheduled),
                    color = c.ink2, style = DS.type.captionSmall, textAlign = TextAlign.Center,
                    modifier = Modifier.width(124.dp),
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                SectionLabel(
                    if (next == null) stringResource(R.string.today_daily_plan)
                    else stringResource(doseStateRes(next.state)),
                )
                Text(
                    next?.medication?.name ?: when {
                        stats.scheduled == 0 -> stringResource(R.string.today_quiet_day)
                        stats.missed > 0 -> pluralStringResource(R.plurals.today_doses_missed, stats.missed, stats.missed)
                        stats.taken == stats.scheduled -> stringResource(R.string.today_all_done)
                        else -> stringResource(R.string.today_day_complete)
                    },
                    color = c.ink, style = DS.type.title,
                )
                Text(
                    next?.let { stringResource(R.string.today_dose_line, it.timeLabel(context), it.medication.doseLabel(context)) }
                        ?: if (stats.missed > 0) stringResource(R.string.today_tap_missed)
                        else stringResource(R.string.today_doses_ticked, stats.taken, stats.scheduled),
                    color = c.ink2, style = DS.type.caption,
                )
                if (next != null && isToday && !isFuture) {
                    Spacer(Modifier.height(4.dp))
                    AccentPillButton(stringResource(R.string.action_take_now), { onTake(next) })
                }
            }
        }
    }
}

@Composable
private fun MealBanner(mealTimes: MealTimes, modifier: Modifier = Modifier) {
    val c = DS.colors
    val context = LocalContext.current
    // Informational only: the prototype's "Set" and dismiss controls would need
    // a callback and a dismissed flag this screen does not own.
    GradientCard(modifier.fillMaxWidth(), radius = 26.dp, wash = CardWash.Amber) {
        Row(
            Modifier.padding(horizontal = 15.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTile(Icons.Default.Restaurant, c.amber, 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.today_meals_in_sync), color = c.ink, style = DS.type.rowTitleSmall)
                Text(
                    stringResource(R.string.today_meal_summary, mealTimes.breakfast.label(context), mealTimes.dinner.label(context)),
                    color = c.ink2, style = DS.type.captionSmall,
                )
            }
            Spacer(Modifier.width(10.dp))
            Icon(Icons.Default.Sync, null, tint = c.ink3, modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * The one piece of ambient motion on the timeline: a dot that breathes a ring
 * outwards, marking where "now" falls in the day.
 */
@Composable
private fun NowMarker(now: Long, modifier: Modifier = Modifier) {
    val c = DS.colors
    val context = LocalContext.current
    val transition = rememberInfiniteTransition(label = "nowMarker")
    val pulse by transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2600, easing = DS.motion.standard), RepeatMode.Restart), label = "nowPulse",
    )
    Row(modifier.padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(9.dp)
                    .graphicsLayer {
                        val spread = 1f + 1.6f * pulse
                        scaleX = spread; scaleY = spread; alpha = .42f * (1f - pulse)
                    }
                    .clip(CircleShape).background(c.mint),
            )
            Box(Modifier.size(9.dp).clip(CircleShape).background(c.mint))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(R.string.today_now, TimeOfDay.fromEpoch(now).label(context)),
            color = c.mint2, style = DS.type.kickerSmall,
        )
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier.weight(1f).height(1.dp)
                .background(Brush.horizontalGradient(listOf(c.mint.copy(.42f), Color.Transparent))),
        )
    }
}

@Composable
private fun SlotHeader(part: DayPart, count: Int, modifier: Modifier = Modifier) {
    val c = DS.colors
    Row(
        modifier.fillMaxWidth().padding(horizontal = 2.dp).padding(bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(slotIconFor(part.hour), slotTint(part.hour), 30.dp)
        Spacer(Modifier.width(10.dp))
        Text(stringResource(part.title), color = c.ink, style = DS.type.rowTitleSmall)
        Spacer(Modifier.weight(1f))
        Text(
            stringResource(R.string.amount_with_unit, count.toString(), pluralStringResource(R.plurals.unit_dose, count)),
            color = c.ink3, style = DS.type.captionSmall,
        )
    }
}

/** Every dose sharing one clock time, in one card headed by that time. */
@Composable
private fun DoseTimeCard(
    time: Long, doses: List<ScheduledDose>, isFuture: Boolean, showTakeAll: Boolean,
    onTakeAll: () -> Unit, prescriptionName: (ScheduledDose) -> String?,
    onSelect: (ScheduledDose) -> Unit, modifier: Modifier = Modifier,
) {
    val c = DS.colors
    val context = LocalContext.current
    SurfaceCard(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 17.dp, end = 17.dp, top = 14.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(TimeOfDay.fromEpoch(time).label(context), color = c.ink2, style = DS.type.labelSmall)
            Spacer(Modifier.weight(1f))
            if (showTakeAll) {
                AccentPillButton(
                    stringResource(R.string.today_take_all), onTakeAll,
                    leading = null, tone = ButtonTone.Ink,
                )
            }
        }
        doses.forEach { dose ->
            RowDivider()
            DoseRow(dose, isFuture, prescriptionName(dose)) { onSelect(dose) }
        }
    }
}

@Composable
private fun DoseRow(dose: ScheduledDose, isFuture: Boolean, prescriptionName: String?, onClick: () -> Unit) {
    val c = DS.colors
    val context = LocalContext.current
    val taken = dose.state == DoseState.TAKEN
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 17.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A taken dose loses its identity colour — the row is done, so it stops
        // competing with the ones still open.
        if (taken) IconTile(formIcon(dose.medication.form), c.ink3, 44.dp)
        else MedicationIcon(dose.medication, 44.dp)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                dose.medication.name, color = if (taken) c.ink2 else c.ink, style = DS.type.rowTitleSmall,
                textDecoration = if (taken) TextDecoration.LineThrough else null,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                DoseStateMark(dose.state)
                Spacer(Modifier.width(6.dp))
                Text(
                    listOfNotNull(
                        stringResource(doseStateRes(dose.state)), dose.medication.strengthLabel,
                        dose.medication.doseLabel(context), prescriptionName,
                    ).joinToString(" · "),
                    color = c.ink2, style = DS.type.captionSmall,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        DoseCheckButton(dose.state, isFuture, onClick)
    }
}

/** The 5dp state dot in front of a dose row's status line. */
@Composable
private fun DoseStateMark(state: DoseState) {
    Box(Modifier.size(5.dp).clip(CircleShape).background(doseStateTint(state)))
}

@Composable
private fun doseStateTint(state: DoseState): Color = when (state) {
    DoseState.TAKEN -> DS.colors.mint
    DoseState.SKIPPED -> DS.colors.amber
    DoseState.MISSED -> DS.colors.coral
    DoseState.DUE -> DS.colors.ink2
    DoseState.UPCOMING -> DS.colors.ink3
}

/**
 * The dose check-off. A hairline ring while the dose is open, filling with the
 * accent once it is taken — the one circle on the screen that means "do this".
 */
@Composable
private fun DoseCheckButton(state: DoseState, isFuture: Boolean, onClick: () -> Unit) {
    val c = DS.colors
    val taken = state == DoseState.TAKEN
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    val fill by animateColorAsState(if (taken) c.mint else c.bg3, DS.motion.normal(), label = "checkFill")
    val edge by animateColorAsState(
        when {
            taken -> c.mint
            state == DoseState.MISSED -> c.coral.copy(.40f)
            state == DoseState.SKIPPED -> c.amber.copy(.40f)
            isFuture -> c.line
            else -> c.line2
        },
        DS.motion.normal(), label = "checkEdge",
    )
    Box(
        Modifier.size(36.dp).pressScale(interaction, PRESS_ICON)
            .clip(CircleShape).background(fill).border(1.5.dp, edge, CircleShape)
            .clickable(interaction, ripple()) { haptics.tap(); onClick() },
        contentAlignment = Alignment.Center,
    ) {
        when {
            taken -> Icon(Icons.Default.Check, stringResource(doseStateRes(state)), tint = c.onMint, modifier = Modifier.size(15.dp))
            state == DoseState.SKIPPED -> Icon(Icons.Default.Remove, stringResource(doseStateRes(state)), tint = c.amber, modifier = Modifier.size(13.dp))
            else -> Unit
        }
    }
}

@Composable
private fun AsNeededRow(medication: Medication, loggedToday: Int, onClick: () -> Unit) {
    val c = DS.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 17.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(formIcon(medication.form), c.cyan, 42.dp)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(medication.name, color = c.ink, style = DS.type.rowTitleSmall)
            Text(
                if (loggedToday == 0) stringResource(R.string.today_no_doses_logged)
                else pluralStringResource(R.plurals.today_taken_today, loggedToday, loggedToday),
                color = c.ink2, style = DS.type.captionSmall,
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(Modifier.size(30.dp).clip(CircleShape).background(c.mint), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Add, stringResource(R.string.action_log_dose), tint = c.onMint, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun DoseActionSheet(repository: AppRepository, dose: ScheduledDose, onDismiss: () -> Unit) {
    val c = DS.colors
    val resolved = repository.doses(dose.time).firstOrNull { it.id == dose.id } ?: dose
    val context = LocalContext.current
    val haptics = rememberHaptics()
    var actedAt by remember(resolved.id) { mutableLongStateOf(resolved.log?.actedAt ?: initialDoseActedAt(resolved.time)) }
    var note by remember(resolved.id) { mutableStateOf("") }
    AppSheet(onDismiss) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.appearFluidly(0)) { MedicationIcon(resolved.medication, 62.dp) }
            Spacer(Modifier.height(12.dp))
            Text(resolved.medication.name, style = DS.type.displaySmall, color = c.ink, modifier = Modifier.appearFluidly(1))
            Text(
                stringResource(R.string.today_dose_line, resolved.timeLabel(context), resolved.medication.doseLabel(context)),
                color = c.ink2, style = DS.type.caption, modifier = Modifier.appearFluidly(1),
            )
            Spacer(Modifier.height(22.dp))
            if (resolved.state == DoseState.TAKEN || resolved.state == DoseState.SKIPPED) {
                PrimaryButton(
                    stringResource(if (resolved.state == DoseState.TAKEN) R.string.dose_undo_taken else R.string.dose_undo_skipped),
                    { repository.removeLog(resolved); onDismiss() }, Modifier.fillMaxWidth().appearFluidly(2), leading = Icons.Default.Undo,
                )
            } else {
                Row(Modifier.fillMaxWidth().appearFluidly(2), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton(formatShortDate(actedAt), onClick = {
                        val calendar = Calendar.getInstance().apply { timeInMillis = actedAt }
                        android.app.DatePickerDialog(context, { _, year, month, dayOfMonth ->
                            actedAt = Calendar.getInstance().apply {
                                timeInMillis = actedAt; set(Calendar.YEAR, year); set(Calendar.MONTH, month); set(Calendar.DAY_OF_MONTH, dayOfMonth)
                            }.timeInMillis.coerceAtMost(System.currentTimeMillis())
                        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show()
                    }, Modifier.weight(1f), leading = Icons.Default.CalendarMonth)
                    GhostButton(formatTime(context, actedAt), onClick = {
                        val calendar = Calendar.getInstance().apply { timeInMillis = actedAt }
                        android.app.TimePickerDialog(context, { _, h, m ->
                            actedAt = Calendar.getInstance().apply {
                                timeInMillis = actedAt; set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                            }.timeInMillis.coerceAtMost(System.currentTimeMillis())
                        }, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), false).show()
                    }, Modifier.weight(1f), leading = Icons.Default.Schedule)
                }
                Spacer(Modifier.height(8.dp))
                SurfaceCard(Modifier.fillMaxWidth().appearFluidly(3), radius = 18.dp) {
                    MediTickTextField(note, { note = it }, placeholder = stringResource(R.string.dose_note_optional))
                }
                Spacer(Modifier.height(12.dp))
                // Logging a dose is the one action that carries the filled
                // accent, so the green always means the same thing.
                PrimaryButton(stringResource(R.string.dose_mark_as_taken), { haptics.success(); repository.logDose(resolved, DoseStatus.taken, actedAt, note); onDismiss() }, Modifier.fillMaxWidth().appearFluidly(4), leading = Icons.Default.Check, tone = ButtonTone.Accent)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.appearFluidly(5), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton(stringResource(R.string.action_snooze), onClick = { NotificationScheduler.scheduleSnooze(repository.appContext, resolved.medication.id, resolved.time, 15); onDismiss() }, Modifier.weight(1f), leading = Icons.Default.Snooze)
                    GhostButton(stringResource(R.string.action_skip), onClick = { repository.logDose(resolved, DoseStatus.skipped, actedAt, note); onDismiss() }, Modifier.weight(1f), leading = Icons.Default.RemoveCircleOutline, tint = c.amber, borderTint = c.amber.copy(.3f), fillTint = c.amber.copy(.1f))
                }
            }
        }
    }
}

internal fun initialDoseActedAt(scheduledAt: Long, now: Long = System.currentTimeMillis()): Long =
    minOf(scheduledAt, now)

@Composable
fun AsNeededSheet(repository: AppRepository, medication: Medication, onDismiss: () -> Unit) {
    val c = DS.colors
    val context = LocalContext.current
    val haptics = rememberHaptics()
    // A comma-locale keyboard offers "," for the decimal point, and dropping it
    // turned "1,5" into a logged 15 — a real dose in the history and 15 units
    // off the shelf. The stored default still arrives with a period, so both
    // are accepted and normalised before parsing.
    val decimalSeparator = remember { DecimalFormatSymbols.getInstance().decimalSeparator }
    var amount by remember { mutableStateOf(medication.schedule.amountPerDose.toString()) }
    var note by remember { mutableStateOf("") }
    AppSheet(onDismiss) {
        SectionLabel(stringResource(R.string.dose_as_needed_title), Modifier.appearFluidly(0))
        Spacer(Modifier.height(6.dp))
        Text(medication.name, style = DS.type.displaySmall, color = c.ink, modifier = Modifier.appearFluidly(1))
        Spacer(Modifier.height(18.dp))
        SurfaceCard(Modifier.fillMaxWidth().appearFluidly(2), radius = 18.dp) {
            MediTickTextField(
                amount, { input -> amount = input.filter { ch -> ch.isDigit() || ch == '.' || ch == decimalSeparator } },
                placeholder = stringResource(R.string.dose_amount_label, medication.form.unitName(context, 2.0)),
            )
        }
        Spacer(Modifier.height(10.dp))
        SurfaceCard(Modifier.fillMaxWidth().appearFluidly(3), radius = 18.dp) {
            MediTickTextField(note, { note = it }, placeholder = stringResource(R.string.dose_note_optional))
        }
        Spacer(Modifier.height(18.dp))
        PrimaryButton(stringResource(R.string.action_log_dose), { haptics.success(); repository.logAsNeeded(medication, amount.replace(decimalSeparator, '.').toDoubleOrNull() ?: 1.0, note); onDismiss() }, Modifier.fillMaxWidth().appearFluidly(4), leading = Icons.Default.Check, tone = ButtonTone.Accent)
    }
}

/** The dose-state word, shared by Today and Progress. */
@StringRes internal fun doseStateRes(state: DoseState): Int = when (state) {
    DoseState.TAKEN -> R.string.state_taken
    DoseState.SKIPPED -> R.string.state_skipped
    DoseState.MISSED -> R.string.state_missed
    DoseState.DUE -> R.string.state_due
    DoseState.UPCOMING -> R.string.state_upcoming
}

private fun partForHour(hour: Int): DayPart = when (hour) {
    in 5..10 -> DayPart.MORNING
    in 11..15 -> DayPart.MIDDAY
    in 16..20 -> DayPart.EVENING
    else -> DayPart.BEDTIME
}

/**
 * One group on the timeline. [leading] separates the two halves of a day part
 * that wraps midnight: 02:00 and 22:00 are both "Bedtime", but one opens the
 * day and the other closes it, so they cannot share a group without breaking
 * clock order. It is derived by walking back to midnight rather than hardcoded,
 * so a boundary set that does not wrap simply never marks a group leading.
 */
private data class TimelineSlot(val part: DayPart, val leading: Boolean)

private fun slotFor(time: Long): TimelineSlot {
    val hour = TimeOfDay.fromEpoch(time).hour
    val part = partForHour(hour)
    return TimelineSlot(part, leading = (0..hour).all { partForHour(it) == part })
}
