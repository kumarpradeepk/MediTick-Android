@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.kabi.pillpal.meditick.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.kabi.pillpal.meditick.R
import com.kabi.pillpal.meditick.formatMonthYear
import com.kabi.pillpal.meditick.formatPercent
import com.kabi.pillpal.meditick.formatShortDate
import com.kabi.pillpal.meditick.formatTime
import com.kabi.pillpal.meditick.weekdayInitial
import androidx.compose.ui.unit.dp
import com.kabi.pillpal.meditick.data.AppRepository
import com.kabi.pillpal.meditick.data.SettingsStore
import com.kabi.pillpal.meditick.model.*
import com.kabi.pillpal.meditick.ui.components.*
import com.kabi.pillpal.meditick.ui.theme.DS
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

private val RING_SIZE = 108.dp
private val DAY_CELL = 32.dp
/** The pattern chart's ceiling; every bar is a fraction of it. */
private val BAR_HEIGHT = 88.dp

@Composable
fun ProgressScreen(repository: AppRepository, settings: SettingsStore, isPro: Boolean, onRequirePro: () -> Unit) {
    val data = repository.data
    var allTime by remember { mutableStateOf(false) }
    var selectedDay by remember { mutableLongStateOf(DoseEngine.startOfDay(System.currentTimeMillis())) }
    var displayedMonth by remember { mutableLongStateOf(DoseEngine.startOfDay(System.currentTimeMillis())) }
    var detail by remember { mutableStateOf<String?>(null) }
    val today = DoseEngine.startOfDay(System.currentTimeMillis())
    val earliestTrackedDay = remember(data) {
        DoseEngine.startOfDay((data.logs.map { it.scheduledAt } + data.medications.flatMap { listOf(it.createdAt, it.schedule.startDate) }).minOrNull() ?: today)
    }
    val trackedDays = (DoseEngine.calendarDayDistance(earliestTrackedDay, today) + 1).coerceAtLeast(1)
    val start = if (allTime) {
        earliestTrackedDay
    } else DoseEngine.addDays(today, -6)
    // Prescriptions gate the engine: without them a course whose end date has
    // passed keeps generating doses here, so Progress would disagree with Today.
    val stats = remember(data, allTime) {
        DoseEngine.stats(start, today, data.medications, data.mealTimes, data.logs, prescriptions = data.prescriptions)
    }
    val onTime = remember(data, allTime, settings.onTimeWindowMinutes) { DoseEngine.onTimeRate(data.logs, settings.onTimeWindowMinutes, start) }
    val hasTakenLogs = remember(data, start) { data.logs.any { !it.isAsNeeded && it.status == DoseStatus.taken && it.scheduledAt >= start } }
    val streak = remember(data, trackedDays) { DoseEngine.currentStreak(data, maxDays = trackedDays) }
    val best = remember(data, trackedDays) { DoseEngine.bestStreak(data, maxDays = trackedDays) }
    val selectedDoses = remember(data, selectedDay) { repository.doses(selectedDay) }
    val rangeLogs = remember(data, start, today) {
        data.logs.filter { !it.isAsNeeded && it.scheduledAt >= start && it.scheduledAt < DoseEngine.addDays(today, 1) }
    }
    // Only missed doses: a skip is a resolved outcome the user chose, so
    // listing it here asks them to act on a decision they already made.
    val needsAttention = remember(data, start, today) {
        buildList {
            var cursor = start
            while (cursor <= today) {
                addAll(repository.doses(cursor).filter { it.state == DoseState.MISSED })
                cursor = DoseEngine.addDays(cursor, 1)
            }
        }.sortedByDescending { it.time }.take(6)
    }
    val rangeLabel = stringResource(if (allTime) R.string.progress_range_label_all else R.string.progress_range_label_week)

    ScreenBackground {
        LazyColumn(
            Modifier.fillMaxSize().screenIn().statusBarsPadding(),
            contentPadding = PaddingValues(
                start = DS.space.gutter, end = DS.space.gutter,
                top = DS.space.screenTop, bottom = DS.space.dockClearance,
            ),
            verticalArrangement = Arrangement.spacedBy(DS.space.card),
        ) {
            item {
                Text(stringResource(R.string.progress_title), style = DS.type.display, color = DS.colors.ink)
            }
            if (data.medications.isEmpty()) item {
                Spacer(Modifier.height(55.dp)); FriendlyEmptyState(Icons.Default.BarChart, stringResource(R.string.progress_empty_title),
                    stringResource(R.string.progress_empty_body))
            } else {
                item {
                    RangeSelector(allTime, Modifier.fillMaxWidth().appearFluidly(0)) { wantsAll ->
                        if (!wantsAll) allTime = false else if (isPro) allTime = true else onRequirePro()
                    }
                }
                item {
                    Section(stringResource(R.string.progress_health_insights), Modifier.appearFluidly(1)) {
                        ProgressHero(stats, rangeLabel) { detail = "adherence" }
                    }
                }
                item {
                    Row(Modifier.appearFluidly(2).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(DS.space.row)) {
                        // Momentum first: the streak leads, timing follows.
                        StreakTile(streak, best, Modifier.weight(1f).fillMaxHeight()) { detail = "streak" }
                        // On-time: until a few doses are taken there is no
                        // rate to show — the tile says so instead.
                        if (hasTakenLogs) MetricTile(
                            Icons.Default.Timer, DS.colors.cyan,
                            formatPercent((onTime * 100).toInt()),
                            stringResource(R.string.progress_metric_on_time),
                            stringResource(R.string.progress_metric_window, settings.onTimeWindowMinutes),
                            Modifier.weight(1f).fillMaxHeight(),
                        ) { detail = "timing" }
                        else InsightsSoonTile(Modifier.weight(1f).fillMaxHeight()) { detail = "timing" }
                    }
                }
                item { InsightCard(repository.activeMedications, stats, Modifier.appearFluidly(3)) }
                item {
                    PatternCard(
                        data, if (allTime) DoseEngine.addDays(today, -364) else DoseEngine.addDays(today, -6),
                        today, rangeLabel, Modifier.appearFluidly(4),
                    )
                }
                item {
                    if (allTime) Section(stringResource(R.string.progress_calendar_all_days), Modifier.appearFluidly(5)) {
                        MonthCard(repository, displayedMonth, selectedDay, { displayedMonth = it }, { selectedDay = it })
                    } else Section(
                        stringResource(
                            R.string.progress_calendar_range,
                            formatShortDate(DoseEngine.addDays(today, -6)), formatShortDate(today),
                        ),
                        Modifier.appearFluidly(5),
                    ) {
                        WeekCard(repository, selectedDay) { selectedDay = it }
                    }
                }
                item {
                    Section(
                        stringResource(R.string.progress_logs_for_day, formatShortDate(selectedDay)),
                        Modifier.appearFluidly(6),
                    ) {
                        DayLogs(repository, selectedDoses, selectedDay, settings.onTimeWindowMinutes)
                    }
                }
            }
        }
    }
    detail?.let { kind -> ProgressDetailDialog(kind, stats, onTime, streak, best, settings, rangeLogs, needsAttention, { detail = null }) }
}

/**
 * The screen's section rhythm — eyebrow, breath, content — folded into one
 * container so it survives the list's uniform card spacing.
 */
@Composable
private fun Section(label: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.padding(top = DS.space.section - DS.space.card)) {
        SectionLabel(label, Modifier.padding(start = 2.dp))
        Spacer(Modifier.height(DS.space.kicker))
        content()
    }
}

/**
 * The range switch. The ink lozenge slides between the two options rather than
 * cross-fading in place — that one continuous element is what makes the pair
 * read as a single control instead of two buttons.
 */
@Composable
private fun RangeSelector(allTime: Boolean, modifier: Modifier, onSelect: (Boolean) -> Unit) {
    val c = DS.colors
    BoxWithConstraints(
        modifier.clip(DS.radius.pill).background(c.bg3).border(1.dp, c.line3, DS.radius.pill).padding(4.dp),
    ) {
        val half = maxWidth / 2
        val lozenge by animateDpAsState(if (allTime) half else 0.dp, DS.motion.slow(), label = "rangeLozenge")
        Box(Modifier.offset(x = lozenge).width(half).height(38.dp).clip(DS.radius.pill).background(c.ink))
        Row(Modifier.fillMaxWidth()) {
            RangeChoice(stringResource(R.string.progress_range_week), !allTime, Modifier.weight(1f)) { onSelect(false) }
            RangeChoice(stringResource(R.string.progress_range_all), allTime, Modifier.weight(1f)) { onSelect(true) }
        }
    }
}

@Composable
private fun RangeChoice(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    // Only the label tint changes here; the lozenge behind supplies the movement.
    val label by animateColorAsState(
        if (selected) DS.colors.inkFg else DS.colors.ink2, DS.motion.normal(), label = "rangeLabel",
    )
    Box(
        modifier.height(38.dp).clip(DS.radius.pill)
            .clickable(remember { MutableInteractionSource() }, null) { if (!selected) haptics.tick(); onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = label, style = DS.type.label)
    }
}

@Composable
private fun ProgressHero(stats: DoseEngine.Stats, label: String, onClick: () -> Unit) {
    val c = DS.colors
    GradientCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Column(Modifier.padding(horizontal = DS.space.cardPadding, vertical = 22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgressRing(stats.ratio.toFloat(), Modifier.size(RING_SIZE), 10.dp) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(formatPercent((stats.ratio * 100).toInt()), color = c.ink, style = DS.type.figureSmall)
                        Text(stringResource(R.string.progress_taken_word), color = c.ink2, style = DS.type.captionSmall)
                    }
                }
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DS.space.tight)) {
                    SectionLabel(label, color = c.ink3)
                    LegendDot(c.mint, stringResource(R.string.state_taken), stats.taken)
                    LegendDot(c.amber, stringResource(R.string.state_skipped), stats.skipped)
                    LegendDot(c.coral, stringResource(R.string.state_missed), stats.missed)
                }
            }
            Spacer(Modifier.height(16.dp))
            // The plain-words reading, straight from the reference app.
            Text(
                stringResource(R.string.progress_took_doses, stats.taken, stats.scheduled),
                color = c.ink2, style = DS.type.bodySmall,
            )
        }
    }
}

@Composable private fun LegendDot(color: Color, title: String, count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color)); Spacer(Modifier.width(9.dp))
        Text(title, color = DS.colors.ink2, style = DS.type.bodySmall, modifier = Modifier.weight(1f))
        Text(count.toString(), color = DS.colors.ink, style = DS.type.rowTitle)
    }
}

/** The on-time tile before any dose exists: a promise, not a dash. */
@Composable
private fun InsightsSoonTile(modifier: Modifier, onClick: () -> Unit) {
    val c = DS.colors
    GlassCard(modifier, onClick = onClick, contentPadding = PaddingValues(18.dp)) {
        Icon(Icons.Default.Timer, null, tint = c.cyan, modifier = Modifier.size(18.dp))
        Spacer(Modifier.height(9.dp))
        Icon(Icons.Default.AutoAwesome, null, tint = c.ink3, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(9.dp))
        Text(stringResource(R.string.progress_metric_on_time), color = c.ink2, style = DS.type.captionSmall)
        Text(stringResource(R.string.progress_insights_soon), color = c.ink3, style = DS.type.captionSmall)
    }
}

/** Current streak, with the best run in mint under an up-right arrow. */
@Composable
private fun StreakTile(streak: Int, best: Int, modifier: Modifier, onClick: () -> Unit) {
    val c = DS.colors
    // The one ambient motion on this screen: a slow amber breath behind the
    // corner, marking the only figure here that can still grow today.
    val breath = rememberInfiniteTransition(label = "streakBreath")
    val pulse by breath.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(DS.motion.BREATHE, easing = DS.motion.gentle), RepeatMode.Reverse),
        label = "streakPulse",
    )
    GlassCard(modifier, onClick = onClick, contentPadding = PaddingValues(18.dp)) {
        Box(Modifier.fillMaxWidth()) {
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = 44.dp, y = (-44).dp).size(74.dp)
                    .graphicsLayer {
                        val scale = 1f + .22f * pulse
                        scaleX = scale; scaleY = scale; alpha = .5f - .34f * pulse
                    }
                    .clip(CircleShape).background(c.amber.copy(alpha = .11f)),
            )
            Column {
                Icon(Icons.Default.LocalFireDepartment, null, tint = c.amber, modifier = Modifier.size(18.dp))
                Spacer(Modifier.height(9.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(streak.toString(), color = c.ink, style = DS.type.figureSmall)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.progress_days_word).uppercase(), color = c.ink2,
                        style = DS.type.kickerSmall, modifier = Modifier.padding(bottom = 5.dp),
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(stringResource(R.string.progress_metric_streak), color = c.ink2, style = DS.type.captionSmall)
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.TrendingUp, null, tint = c.mint2, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.progress_best_days, best), color = c.mint2, style = DS.type.captionSmall)
                }
            }
        }
    }
}

@Composable
private fun MetricTile(icon: ImageVector, tint: Color, value: String, title: String, subtitle: String, modifier: Modifier, onClick: () -> Unit) {
    val c = DS.colors
    GlassCard(modifier, onClick = onClick, contentPadding = PaddingValues(18.dp)) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.height(9.dp))
        Text(value, color = c.ink, style = DS.type.figureSmall)
        Spacer(Modifier.height(2.dp))
        Text(title, color = c.ink2, style = DS.type.captionSmall)
        Text(subtitle, color = c.ink3, style = DS.type.captionSmall)
    }
}

@Composable
private fun InsightCard(activeMedications: List<Medication>, stats: DoseEngine.Stats, modifier: Modifier = Modifier) {
    val c = DS.colors
    val message = when {
        // Archived and completed medications keep whatever stock they had, so
        // scanning them would prompt a refill for a course nobody is taking.
        activeMedications.any { it.needsRefill } ->
            stringResource(R.string.progress_insight_refill, activeMedications.first { it.needsRefill }.name)
        stats.missed > 0 ->
            pluralStringResource(R.plurals.progress_insight_missed, stats.missed, stats.missed)
        stats.skipped > 0 -> stringResource(R.string.progress_insight_skipped)
        else -> stringResource(R.string.progress_insight_calm)
    }
    GradientCard(modifier.fillMaxWidth(), radius = 28.dp) {
        Row(Modifier.padding(19.dp), verticalAlignment = Alignment.Top) {
            IconTile(Icons.Default.AutoAwesome, c.mint, 40.dp); Spacer(Modifier.width(13.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                SectionLabel(stringResource(R.string.progress_insight_label), color = c.mint2)
                // A sentence, not a label — it gets the taller leading of body copy.
                Text(message, color = c.ink, style = DS.type.bodySmall.copy(lineHeight = DS.type.body.lineHeight))
            }
        }
    }
}

/** Where the doses actually land: one bar per day part, tinted by that part. */
@Composable
internal fun PatternCard(data: AppData, from: Long, to: Long, rangeLabel: String, modifier: Modifier = Modifier) {
    val c = DS.colors
    // Null only when the range holds no resolved dose at all — four zero-height
    // bars read as a broken chart, not as a clean week. It used to hide until
    // something had been missed; iOS shows the chart whenever there is data, and
    // this is the rule both platforms now follow.
    val ratios = remember(data.logs.size, data.medications.size, from, to) {
        val taken = IntArray(4); val scheduled = IntArray(4)
        var resolved = 0
        var day = DoseEngine.startOfDay(from)
        val end = DoseEngine.startOfDay(to)
        while (day <= end) {
            DoseEngine.doses(day, data.medications, data.mealTimes, data.logs, prescriptions = data.prescriptions).forEach { dose ->
                val slot = DoseEngine.daySlotForTime(dose.time)
                // taken ÷ scheduled, the same denominator as the ring above:
                // skipped, missed and still-pending doses all count against a
                // bar, or a morning read 100% while the ring read 50%.
                scheduled[slot]++
                if (dose.state == DoseState.TAKEN) taken[slot]++
                if (dose.state != DoseState.UPCOMING && dose.state != DoseState.DUE) resolved++
            }
            day = DoseEngine.addDays(day, 1)
        }
        if (resolved == 0) null
        else List(4) { if (scheduled[it] == 0) 0f else taken[it].toFloat() / scheduled[it] }
    } ?: return

    var grown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { grown = true }
    val labels = listOf(
        R.string.daypart_morning, R.string.daypart_midday,
        R.string.daypart_evening, R.string.daypart_bedtime,
    )
    val tints = listOf(c.amber, c.mint, c.cyan, c.ink)
    GlassCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(19.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(stringResource(R.string.progress_patterns_label))
            Spacer(Modifier.weight(1f))
            Text(rangeLabel, color = c.ink3, style = DS.type.captionSmall)
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ratios.forEachIndexed { index, ratio ->
                val height by animateDpAsState(
                    if (grown) BAR_HEIGHT * ratio else 0.dp, DS.motion.ring(), label = "patternBar",
                )
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(formatPercent((ratio * 100).toInt()), color = c.ink2, style = DS.type.captionSmall)
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.height(BAR_HEIGHT), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().height(height).clip(DS.radius.bar).background(tints[index]))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(labels[index]).uppercase(), color = c.ink3, style = DS.type.kickerSmall)
                }
            }
        }
    }
}

/**
 * A day's legend state. The reading itself belongs to the engine — a day whose
 * doses were all deliberately skipped is complete, and a day nobody has reached
 * yet is not "partial" — so this only maps its verdict onto the legend hues.
 */
@Composable
private fun dayLegendColor(doses: List<ScheduledDose>): Color? = when (DoseEngine.dayAdherence(doses)) {
    DoseEngine.DayAdherence.COMPLETE -> DS.colors.mint
    DoseEngine.DayAdherence.PARTIAL -> DS.colors.amber
    DoseEngine.DayAdherence.MISSED -> DS.colors.coral
    DoseEngine.DayAdherence.NONE -> null
}

/**
 * One day, everywhere it appears: weekday, a rounded square carrying the date,
 * and the day's legend state as a dot beneath. Selecting fills the square with
 * ink, so the strip never needs a second highlight colour.
 */
@Composable
private fun DayCell(
    number: String, weekday: String?, tint: Color?, selected: Boolean,
    modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit,
) {
    val c = DS.colors
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val fill by animateColorAsState(if (selected) c.ink else c.bg3, DS.motion.normal(), label = "dayFill")
    val edge by animateColorAsState(if (selected) c.ink else c.line, DS.motion.normal(), label = "dayEdge")
    val digits by animateColorAsState(if (selected) c.inkFg else c.ink, DS.motion.quick(), label = "dayDigits")
    Column(
        modifier.pressScale(interaction, PRESS_CONTROL)
            .clickable(interaction, null, enabled = enabled) { haptics.tick(); onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        weekday?.let {
            Text(it.uppercase(), color = c.ink3, style = DS.type.kickerSmall)
            Spacer(Modifier.height(8.dp))
        }
        Box(
            Modifier.size(DAY_CELL).clip(DS.radius.dayCell).background(fill)
                .border(1.dp, edge, DS.radius.dayCell),
            contentAlignment = Alignment.Center,
        ) { Text(number, color = digits, style = DS.type.labelSmall) }
        Spacer(Modifier.height(7.dp))
        Box(Modifier.size(5.dp).clip(CircleShape).background(tint ?: c.line2))
    }
}

@Composable
private fun WeekCard(repository: AppRepository, selected: Long, onSelect: (Long) -> Unit) {
    val today = DoseEngine.startOfDay(System.currentTimeMillis())
    Column {
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                (-6..0).forEach { offset ->
                    val day = DoseEngine.addDays(today, offset)
                    DayCell(
                        number = SimpleDateFormat("d", Locale.getDefault()).format(Date(day)),
                        weekday = weekdayInitial(day),
                        tint = dayLegendColor(repository.doses(day)),
                        selected = day == selected,
                        modifier = Modifier.weight(1f),
                    ) { onSelect(day) }
                }
            }
        }
        Spacer(Modifier.height(DS.space.kicker))
        AdherenceLegend()
    }
}

/** Complete · Partial · Missed · No doses — the strip's color key. */
@Composable
private fun AdherenceLegend() {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        @Composable fun key(color: androidx.compose.ui.graphics.Color?, label: String) {
            if (color != null) Box(Modifier.size(6.dp).clip(CircleShape).background(color))
            else Box(Modifier.size(6.dp).clip(CircleShape).border(1.dp, DS.colors.ink4, CircleShape))
            Spacer(Modifier.width(5.dp))
            Text(label, color = DS.colors.ink3, style = DS.type.captionSmall)
            Spacer(Modifier.width(12.dp))
        }
        key(DS.colors.mint, stringResource(R.string.progress_legend_complete))
        key(DS.colors.amber, stringResource(R.string.progress_legend_partial))
        key(DS.colors.coral, stringResource(R.string.progress_legend_missed))
        key(null, stringResource(R.string.progress_legend_none))
    }
}

@Composable
private fun MonthCard(
    repository: AppRepository,
    displayedMonth: Long,
    selected: Long,
    onMonthChange: (Long) -> Unit,
    onSelect: (Long) -> Unit,
) {
    val c = DS.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val today = DoseEngine.startOfDay(System.currentTimeMillis())
    val month = Calendar.getInstance().apply {
        timeInMillis = displayedMonth
        set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val currentMonth = Calendar.getInstance().apply { timeInMillis = today }
    val monthOrdinal = month.get(Calendar.YEAR) * 12 + month.get(Calendar.MONTH)
    val currentOrdinal = currentMonth.get(Calendar.YEAR) * 12 + currentMonth.get(Calendar.MONTH)
    fun shifted(amount: Int): Long = (month.clone() as Calendar).apply { add(Calendar.MONTH, amount) }.timeInMillis

    val leading = (month.get(Calendar.DAY_OF_WEEK) + 5) % 7
    val cells = MutableList<Long?>(leading) { null }.apply {
        repeat(month.getActualMaximum(Calendar.DAY_OF_MONTH)) { dayIndex ->
            add((month.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, dayIndex + 1) }.timeInMillis)
        }
        while (size % 7 != 0) add(null)
    }
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ onMonthChange(shifted(-1)) }) { Icon(Icons.Default.ChevronLeft, stringResource(R.string.progress_previous_month), tint = c.ink2) }
            TextButton({
                android.app.DatePickerDialog(context, { _, year, monthIndex, dayOfMonth ->
                    val chosen = Calendar.getInstance().apply { clear(); set(year, monthIndex, dayOfMonth) }
                    val first = (chosen.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
                    onMonthChange(first.timeInMillis); onSelect(chosen.timeInMillis.coerceAtMost(today))
                }, month.get(Calendar.YEAR), month.get(Calendar.MONTH), month.get(Calendar.DAY_OF_MONTH)).show()
            }, Modifier.weight(1f)) {
                Icon(Icons.Default.CalendarMonth, null, Modifier.size(15.dp), tint = c.ink2); Spacer(Modifier.width(6.dp))
                Text(formatMonthYear(month.timeInMillis), textAlign = TextAlign.Center, color = c.ink, style = DS.type.rowTitleSmall)
            }
            IconButton({ onMonthChange(shifted(1)) }, enabled = monthOrdinal < currentOrdinal) { Icon(Icons.Default.ChevronRight, stringResource(R.string.progress_next_month), tint = c.ink2) }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            mondayFirstInitials().forEach { label ->
                Text(label.uppercase(), Modifier.weight(1f), color = c.ink3, style = DS.type.kickerSmall, textAlign = TextAlign.Center)
            }
        }
        Spacer(Modifier.height(10.dp))
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                week.forEach { dayValue ->
                    if (dayValue == null) Spacer(Modifier.weight(1f)) else {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            DayCell(
                                number = Calendar.getInstance().apply { timeInMillis = dayValue }.get(Calendar.DAY_OF_MONTH).toString(),
                                weekday = null,
                                tint = dayLegendColor(repository.doses(dayValue)),
                                selected = dayValue == selected,
                                enabled = dayValue <= today,
                            ) { onSelect(dayValue) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressDetailDialog(
    kind: String,
    stats: DoseEngine.Stats,
    onTime: Double,
    streak: Int,
    best: Int,
    settings: SettingsStore,
    rangeLogs: List<DoseLog>,
    needsAttention: List<ScheduledDose>,
    onDismiss: () -> Unit,
) {
    val c = DS.colors
    val context = LocalContext.current
    val title = stringResource(
        when (kind) {
            "timing" -> R.string.progress_detail_timing_title
            "streak" -> R.string.progress_detail_streak_title
            else -> R.string.progress_detail_adherence_title
        },
    )
    AppSheet(onDismiss, title = title) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (kind) {
                    "timing" -> {
                        Text(
                            if (stats.taken == 0) stringResource(R.string.progress_detail_no_taken)
                            else stringResource(
                                R.string.progress_detail_on_time_rate,
                                formatPercent((onTime * 100).toInt()), settings.onTimeWindowMinutes,
                            ),
                            color = c.ink, style = DS.type.body,
                        )
                        val window = settings.onTimeWindowMinutes * 60_000L
                        val taken = rangeLogs.filter { it.status == DoseStatus.taken }
                        val early = taken.count { it.actedAt - it.scheduledAt < -window }
                        val onTimeCount = taken.count { abs(it.actedAt - it.scheduledAt) <= window }
                        val late = taken.count { it.actedAt - it.scheduledAt > window }
                        val skipped = rangeLogs.count { it.status == DoseStatus.skipped }
                        Text(stringResource(R.string.progress_detail_breakdown, early, onTimeCount, late, skipped), color = c.ink2, style = DS.type.bodySmall)
                        Text(stringResource(R.string.progress_detail_choose_window), color = c.ink3, style = DS.type.captionSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            listOf(15, 30, 60).forEach { minutes ->
                                SelectChip(stringResource(R.string.progress_metric_window, minutes), settings.onTimeWindowMinutes == minutes, { settings.setOnTimeWindow(minutes) })
                            }
                        }
                    }
                    "streak" -> {
                        Text(stringResource(R.string.progress_detail_streak_line, streak, best), color = c.ink, style = DS.type.rowTitle)
                        Text(stringResource(R.string.progress_detail_streak_body), color = c.ink2, style = DS.type.bodySmall)
                    }
                    else -> {
                        Text(stringResource(R.string.progress_detail_adherence_rate, formatPercent((stats.ratio * 100).toInt())), color = c.ink, style = DS.type.rowTitle)
                        Text(
                            stringResource(
                                R.string.progress_detail_counts,
                                stats.scheduled, stats.taken, stats.skipped, stats.missed, stats.pending,
                            ),
                            color = c.ink2, style = DS.type.bodySmall,
                        )
                        Text(stringResource(R.string.progress_detail_adherence_body), color = c.ink3, style = DS.type.bodySmall)
                        RowDivider()
                        Text(stringResource(R.string.progress_detail_needs_attention), color = c.ink, style = DS.type.rowTitle)
                        if (needsAttention.isEmpty()) Text(stringResource(R.string.progress_detail_no_attention), color = c.ink3, style = DS.type.bodySmall)
                        needsAttention.forEach { dose ->
                            Text(
                                stringResource(
                                    R.string.progress_detail_attention_row,
                                    dose.medication.name,
                                    formatShortDate(dose.time) + " " + formatTime(context, dose.time),
                                    stringResource(doseStateRes(dose.state)),
                                ),
                                color = if (dose.state == DoseState.MISSED) c.coral else c.amber,
                                style = DS.type.captionSmall,
                            )
                        }
                    }
            }
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton(stringResource(R.string.action_done), onDismiss, Modifier.fillMaxWidth())
    }
}

/**
 * Monday-first column headings in the active locale's own initials.
 * 2024-01-01 was a Monday, so stepping a week from it names every weekday
 * without hardcoding "M T W T F S S" — which is wrong everywhere but English.
 */
@Composable
private fun mondayFirstInitials(): List<String> {
    val monday = remember {
        Calendar.getInstance().apply {
            clear(); set(2024, Calendar.JANUARY, 1, 12, 0, 0)
        }.timeInMillis
    }
    return remember(Locale.getDefault()) { (0..6).map { weekdayInitial(monday + it * 86_400_000L) } }
}

@Composable
private fun DayLogs(repository: AppRepository, doses: List<ScheduledDose>, day: Long, onTimeWindow: Int) {
    val c = DS.colors
    val context = LocalContext.current
    val prnLogs = repository.logs.filter { it.isAsNeeded && DoseEngine.startOfDay(it.actedAt) == day }
    if (doses.isEmpty() && prnLogs.isEmpty()) {
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 30.dp)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.EventBusy, null, tint = c.ink3, modifier = Modifier.size(28.dp))
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.progress_no_logs_day), color = c.ink3, style = DS.type.bodySmall, textAlign = TextAlign.Center)
            }
        }
        return
    }
    SurfaceCard(Modifier.fillMaxWidth()) {
        doses.forEachIndexed { index, dose ->
            if (index > 0) RowDivider()
            val tint = when (dose.state) {
                DoseState.TAKEN -> c.mint
                DoseState.SKIPPED -> c.amber
                DoseState.MISSED -> c.coral
                else -> c.ink3
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = DS.space.rowPaddingH, vertical = DS.space.rowPaddingV),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The tile carries the outcome, so the row needs no status pill
                // competing with the medication's own name.
                IconTile(formIcon(dose.medication.form), tint, 34.dp); Spacer(Modifier.width(12.dp))
                val status = stringResource(
                    when (dose.state) {
                        DoseState.TAKEN -> dose.log?.let {
                            when {
                                abs(it.actedAt - it.scheduledAt) <= onTimeWindow * 60_000L -> R.string.state_on_time
                                it.actedAt < it.scheduledAt -> R.string.state_early
                                else -> R.string.state_late
                            }
                        } ?: R.string.state_taken
                        else -> doseStateRes(dose.state)
                    },
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(dose.medication.name, color = c.ink, style = DS.type.rowTitleSmall)
                    Text(status, color = c.ink2, style = DS.type.captionSmall)
                }
                Spacer(Modifier.width(10.dp))
                Text(formatTime(context, dose.time), color = c.ink2, style = DS.type.caption)
            }
        }
        prnLogs.forEach { log ->
            RowDivider()
            Row(
                Modifier.fillMaxWidth().padding(start = DS.space.rowPaddingH, end = 6.dp, top = DS.space.rowPaddingV, bottom = DS.space.rowPaddingV),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val med = repository.medication(log.medicationID)
                med?.let { MedicationIcon(it, 34.dp) }; Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(med?.name ?: stringResource(R.string.progress_generic_medication), color = c.ink, style = DS.type.rowTitleSmall)
                    Text(stringResource(R.string.progress_as_needed_log, prettyNumber(log.amount)), color = c.ink2, style = DS.type.captionSmall)
                }
                Text(formatTime(context, log.actedAt), color = c.ink2, style = DS.type.caption)
                IconButton({ repository.deleteLog(log.id) }) { Icon(Icons.Default.DeleteOutline, stringResource(R.string.progress_delete_log), tint = c.ink3) }
            }
        }
    }
}
