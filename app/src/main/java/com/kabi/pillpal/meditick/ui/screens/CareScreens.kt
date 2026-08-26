@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.kabi.pillpal.meditick.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import com.kabi.pillpal.meditick.R
import com.kabi.pillpal.meditick.formatMediumDate
import com.kabi.pillpal.meditick.formatPercent
import com.kabi.pillpal.meditick.formatShortDate
import com.kabi.pillpal.meditick.formatTime
import com.kabi.pillpal.meditick.formatWeekdayDate
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.kabi.pillpal.meditick.data.AppRepository
import com.kabi.pillpal.meditick.data.SettingsStore
import com.kabi.pillpal.meditick.model.*
import com.kabi.pillpal.meditick.ui.components.*
import com.kabi.pillpal.meditick.ui.theme.DS
import java.util.*

private enum class TreatmentType(@StringRes val title: Int) {
    ALL(R.string.care_filter_all),
    MEDICATIONS(R.string.care_filter_medications),
    PRESCRIPTIONS(R.string.care_filter_prescriptions),
}

/** The word for a treatment status, shared by the chips, pills and dialogs. */
@StringRes internal fun TreatmentStatus.titleRes(): Int = when (this) {
    TreatmentStatus.active -> R.string.status_active
    TreatmentStatus.completed -> R.string.status_completed
    TreatmentStatus.archived -> R.string.status_archived
}

// ─────────────────────────── Shared pieces ───────────────────────────

/** Status as colour: the same green / cyan / grey run the chips and pills use. */
@Composable
private fun statusTint(status: TreatmentStatus): Color = when (status) {
    TreatmentStatus.active -> DS.colors.mint
    TreatmentStatus.completed -> DS.colors.cyan
    TreatmentStatus.archived -> DS.colors.ink3
}

/** Completed and archived courses drop the accent wash so green keeps meaning "running". */
private fun statusWash(status: TreatmentStatus) =
    if (status == TreatmentStatus.active) CardWash.Green else CardWash.Cyan

/** The uppercase eyebrow, carrying the redesign's 26-above / 10-below rhythm. */
@Composable
private fun Kicker(text: String, modifier: Modifier = Modifier) {
    SectionLabel(text, modifier.padding(top = DS.space.section, bottom = DS.space.kicker))
}

/**
 * The 5dp meter under a course card and the inventory count. It starts empty
 * and fills on mount, so a screenful of cards reads as filling up rather than
 * arriving already spent.
 */
@Composable
private fun ThinProgress(progress: Float, tint: Color, modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val animated by animateFloatAsState(
        if (shown) progress.coerceIn(0f, 1f) else 0f, DS.motion.ring(), label = "meter",
    )
    Box(modifier.fillMaxWidth().height(5.dp).clip(DS.radius.pill).background(DS.colors.track2)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(animated).clip(DS.radius.pill).background(tint))
    }
}

/** A big number with its small uppercase unit sitting on the same baseline. */
@Composable
private fun Figure(
    value: String, unit: String?, modifier: Modifier = Modifier,
    style: TextStyle = DS.type.figure, unitStyle: TextStyle = DS.type.kickerSmall,
) {
    Row(modifier) {
        Text(value, Modifier.alignByBaseline(), color = DS.colors.ink, style = style)
        if (!unit.isNullOrBlank()) {
            Spacer(Modifier.width(4.dp))
            Text(unit.uppercase(), Modifier.alignByBaseline(), color = DS.colors.ink2, style = unitStyle)
        }
    }
}

/** Name in ink, its qualifier in ink3 — the redesign's two-tone display line. */
@Composable
private fun TwoToneTitle(
    lead: String, trail: String?, modifier: Modifier = Modifier,
    style: TextStyle = DS.type.displaySmall,
) {
    Text(
        buildAnnotatedString {
            append(lead)
            if (!trail.isNullOrBlank()) withStyle(SpanStyle(color = DS.colors.ink3)) { append(" $trail") }
        },
        modifier, color = DS.colors.ink, style = style,
    )
}

/** The compact ink pill in the Treatments header. */
@Composable
private fun InkPillButton(text: String, icon: ImageVector, onClick: () -> Unit) {
    val c = DS.colors
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    Row(
        Modifier.pressScale(interaction, PRESS_CONTROL)
            .clip(DS.radius.pill).background(c.ink)
            .clickable(interaction, ripple(color = c.inkFg)) { haptics.tap(); onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = c.inkFg, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = c.inkFg, style = DS.type.label)
    }
}

/** One of the three equal metric tiles in a PROGRESS row. */
@Composable
private fun MetricTile(tint: Color, value: String, unit: String?, label: String, modifier: Modifier = Modifier) {
    GlassCard(modifier, radius = 26.dp, contentPadding = PaddingValues(horizontal = 15.dp, vertical = 17.dp)) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(tint))
        Spacer(Modifier.height(8.dp))
        Figure(value, unit, style = DS.type.figureSmall, unitStyle = DS.type.labelSmall)
        Spacer(Modifier.height(8.dp))
        // Fixed at two lines so three tiles of unequal wording stay the same height.
        Text(label, color = DS.colors.ink2, style = DS.type.captionSmall, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The small outlined state badge closing a medication row. */
@Composable
private fun BadgePill(text: String, tint: Color) {
    Text(
        text, color = tint, style = DS.type.labelSmall, maxLines = 1,
        modifier = Modifier.clip(DS.radius.pill).border(1.dp, tint.copy(.28f), DS.radius.pill)
            .padding(horizontal = 11.dp, vertical = 6.dp),
    )
}

/**
 * The one row shape the detail screens use: a small tinted tile, a title with
 * an optional second line, and either a right-aligned value or a chevron.
 */
@Composable
private fun DetailRow(
    title: String, modifier: Modifier = Modifier,
    icon: ImageVector? = null, tint: Color = DS.colors.ink2,
    subtitle: String? = null, value: String? = null, onClick: (() -> Unit)? = null,
) {
    val c = DS.colors
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = DS.space.rowPaddingH, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { IconTile(it, tint, 34.dp); Spacer(Modifier.width(13.dp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, color = c.ink, style = DS.type.rowTitleSmall)
            subtitle?.let { Text(it, color = c.ink2, style = DS.type.captionSmall) }
        }
        value?.let { Spacer(Modifier.width(10.dp)); Text(it, color = c.ink2, style = DS.type.labelSmall) }
        if (onClick != null) { Spacer(Modifier.width(8.dp)); Chevron() }
    }
}

/** A logged outcome: a state dot, the word, and the moment right-aligned. */
@Composable
private fun LogRow(tint: Color, label: String, time: String, trailing: @Composable (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = DS.space.rowPaddingH, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(tint))
        Spacer(Modifier.width(12.dp))
        Text(label, Modifier.weight(1f), color = DS.colors.ink, style = DS.type.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(10.dp))
        Text(time, color = DS.colors.ink2, style = DS.type.captionSmall)
        trailing?.invoke()
    }
}

/**
 * Splits a formatted clock time into the three parts the hero line sets at
 * three different sizes. The string is walked rather than pattern-matched
 * because the minute separator and the side the day marker sits on are the
 * locale's choice, not ours — and a 24-hour locale has no marker at all.
 */
private fun clockParts(formatted: String): Triple<String, String, String> {
    val first = formatted.indexOfFirst(Char::isDigit)
    if (first < 0) return Triple(formatted, "", "")
    val last = formatted.indexOfLast(Char::isDigit) + 1
    val clock = formatted.substring(first, last)
    val marker = formatted.substring(last).trim().ifEmpty { formatted.substring(0, first).trim() }
    val hourEnd = clock.indexOfFirst { !it.isDigit() }.takeIf { it > 0 } ?: clock.length
    return Triple(clock.substring(0, hourEnd), clock.substring(hourEnd), marker)
}

/**
 * How far a course has run. [figure] is the days still to go on a bounded
 * course and the days elapsed on an ongoing one; [fraction] is null when there
 * is no end date, because an open course has no denominator to fill against.
 */
private data class CourseSpan(val figure: Int, val fraction: Float?)

private fun courseSpan(rx: Prescription, now: Long = System.currentTimeMillis()): CourseSpan {
    val today = DoseEngine.startOfDay(now)
    val start = DoseEngine.startOfDay(rx.startDate)
    val end = rx.endDate?.let(DoseEngine::startOfDay)
    val elapsed = DoseEngine.calendarDayDistance(start, today)
    if (end == null) return CourseSpan(elapsed + 1, null)
    val total = DoseEngine.calendarDayDistance(start, end).coerceAtLeast(1)
    return CourseSpan(
        DoseEngine.calendarDayDistance(today, end).coerceAtLeast(0),
        (elapsed.toFloat() / total).coerceIn(0f, 1f),
    )
}

// ─────────────────────────── Treatments ───────────────────────────

@Composable
fun CareScreen(
    repository: AppRepository, onAddMedication: (String?) -> Unit,
    onMedication: (String) -> Unit, onPrescription: (String) -> Unit,
) {
    val snapshot = repository.data
    var showAddMode by remember { mutableStateOf(false) }
    var showPrescription by remember { mutableStateOf(false) }
    var showArchived by remember { mutableStateOf(false) }
    var typeFilter by remember { mutableStateOf(TreatmentType.ALL) }
    var statusFilter by remember { mutableStateOf(TreatmentStatus.active) }
    val visiblePrescriptions = snapshot.prescriptions.filter { it.effectiveStatus() == statusFilter }
    val visibleMedications = snapshot.medications.filter { medication ->
        val parent = repository.prescription(medication.prescriptionID)
        (typeFilter == TreatmentType.MEDICATIONS || parent == null) && medication.effectiveStatus(parent) == statusFilter
    }
    ScreenBackground {
        LazyColumn(
            Modifier.fillMaxSize().screenIn(),
            contentPadding = PaddingValues(
                start = DS.space.gutter, end = DS.space.gutter,
                top = 12.dp, bottom = DS.space.dockClearance + 18.dp,
            ),
        ) {
            item {
                Spacer(Modifier.statusBarsPadding().height(1.dp))
                Row(Modifier.fillMaxWidth().appearFluidly(0), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.tab_treatments), Modifier.weight(1f),
                        color = DS.colors.ink, style = DS.type.display,
                    )
                    InkPillButton(stringResource(R.string.action_add), Icons.Default.Add) { showAddMode = true }
                }
            }
            item {
                Spacer(Modifier.height(20.dp))
                // Both chip rows scroll rather than wrap: a filter that reflows to
                // a second line moves the content below it every time it is used.
                Row(
                    Modifier.appearFluidly(1).horizontalScroll(rememberScrollState()).padding(1.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    TreatmentType.entries.forEach { value ->
                        SelectChip(stringResource(value.title), typeFilter == value, { typeFilter = value }, dot = DS.colors.mint)
                    }
                }
                Spacer(Modifier.height(9.dp))
                Row(
                    Modifier.appearFluidly(2).horizontalScroll(rememberScrollState()).padding(1.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    TreatmentStatus.entries.forEach { value ->
                        SelectChip(stringResource(value.titleRes()), statusFilter == value, { statusFilter = value })
                    }
                }
            }
            if (snapshot.medications.isEmpty() && snapshot.prescriptions.isEmpty()) {
                item {
                    Spacer(Modifier.height(74.dp))
                    FriendlyEmptyState(Icons.Default.Medication, stringResource(R.string.care_empty_title),
                        stringResource(R.string.care_empty_body),
                        stringResource(R.string.today_add_first), { showAddMode = true })
                }
            } else {
                if (typeFilter != TreatmentType.MEDICATIONS && visiblePrescriptions.isNotEmpty()) {
                    item { Kicker(stringResource(R.string.care_section_prescriptions)) }
                    itemsIndexed(visiblePrescriptions, key = { _, rx -> rx.id }) { index, rx ->
                        PrescriptionCard(repository, rx, Modifier.appearFluidly(index + 3)) { onPrescription(rx.id) }
                        Spacer(Modifier.height(DS.space.card))
                    }
                }
                if (typeFilter != TreatmentType.PRESCRIPTIONS && visibleMedications.isNotEmpty()) {
                    item {
                        Kicker(
                            stringResource(
                                if (typeFilter == TreatmentType.MEDICATIONS || snapshot.prescriptions.isEmpty()) R.string.care_section_medications
                                else R.string.care_section_standalone,
                            ),
                        )
                    }
                    item {
                        SurfaceCard(Modifier.fillMaxWidth().appearFluidly(5)) {
                            visibleMedications.forEachIndexed { index, med ->
                                if (index > 0) RowDivider()
                                MedicationRow(med, statusFilter) { onMedication(med.id) }
                            }
                        }
                    }
                }
                val archived = emptyList<Medication>()
                if (archived.isNotEmpty()) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().clickable { showArchived = !showArchived }
                                .padding(top = DS.space.section, bottom = DS.space.kicker),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SectionLabel(stringResource(R.string.care_archived_count, archived.size)); Spacer(Modifier.width(5.dp))
                            Icon(if (showArchived) Icons.Default.ExpandMore else Icons.Default.ChevronRight, null, tint = DS.colors.ink3, modifier = Modifier.size(17.dp))
                        }
                    }
                    if (showArchived) item {
                        SurfaceCard(Modifier.fillMaxWidth()) {
                            archived.forEachIndexed { index, med ->
                                if (index > 0) RowDivider()
                                MedicationRow(med, TreatmentStatus.archived) { onMedication(med.id) }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showAddMode) AppSheet({ showAddMode = false }, title = stringResource(R.string.care_what_adding)) {
        ModeCard(Icons.Default.Description, DS.colors.violet, stringResource(R.string.care_mode_prescription), stringResource(R.string.care_mode_prescription_sub), Modifier.appearFluidly(1)) {
            showAddMode = false; showPrescription = true
        }
        Spacer(Modifier.height(DS.space.card))
        ModeCard(Icons.Default.Medication, DS.colors.mint, stringResource(R.string.care_mode_single), stringResource(R.string.care_mode_single_sub), Modifier.appearFluidly(2)) {
            showAddMode = false; onAddMedication(null)
        }
    }
    if (showPrescription) PrescriptionEditor(null, onDismiss = { showPrescription = false }) { value, _ ->
        repository.addPrescription(value); showPrescription = false
    }
}

@Composable
private fun ModeCard(icon: ImageVector, tint: Color, title: String, subtitle: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    GlassCard(modifier.fillMaxWidth(), radius = 24.dp, onClick = onClick, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, tint, 46.dp); Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = DS.colors.ink, style = DS.type.rowTitle)
                Text(subtitle, color = DS.colors.ink2, style = DS.type.captionSmall)
            }
            Spacer(Modifier.width(10.dp)); Chevron()
        }
    }
}

@Composable
private fun PrescriptionCard(repository: AppRepository, rx: Prescription, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val effectiveStatus = rx.effectiveStatus()
    val tint = statusTint(effectiveStatus)
    val span = courseSpan(rx)
    val count = repository.medicationsIn(rx.id).size
    GradientCard(modifier.fillMaxWidth(), radius = 30.dp, onClick = onClick, wash = statusWash(effectiveStatus)) {
        Column(Modifier.padding(DS.space.cardPadding)) {
            Row {
                IconTile(Icons.Default.Description, tint, 44.dp)
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(rx.name, color = DS.colors.ink, style = DS.type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOf(rx.condition, rx.prescriber, pluralStringResource(R.plurals.care_medication_count, count, count))
                            .filter { it.isNotBlank() }.joinToString(" · "),
                        color = DS.colors.ink2, style = DS.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Figure(span.figure.toString(), stringResource(R.string.progress_days_word), style = DS.type.figureSmall)
            }
            span.fraction?.let { Spacer(Modifier.height(15.dp)); ThinProgress(it, tint) }
            Spacer(Modifier.height(15.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(stringResource(effectiveStatus.titleRes()), tint)
                Spacer(Modifier.weight(1f))
                Chevron()
            }
        }
    }
}

@Composable
private fun MedicationRow(med: Medication, status: TreatmentStatus, onClick: () -> Unit) {
    val context = LocalContext.current
    val c = DS.colors
    val badgeTint = if (med.needsRefill) c.amberText else when (status) {
        TreatmentStatus.active -> c.mint2
        TreatmentStatus.completed -> c.cyanText
        TreatmentStatus.archived -> c.ink3
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = DS.space.rowPaddingH, vertical = DS.space.rowPaddingV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MedicationIcon(med, 42.dp)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(med.name, color = c.ink, style = DS.type.rowTitleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (med.addedByScan) { Spacer(Modifier.width(8.dp)); ScannedBadge() }
            }
            Text(
                listOfNotNull(
                    med.strengthLabel, med.schedule.summary(context),
                    // A low count moves out of this line entirely: with three
                    // meal anchors in the summary it is the first thing the
                    // single-line ellipsis eats.
                    if (med.inventoryEnabled && !med.needsRefill) {
                        stringResource(R.string.care_stock_left, prettyNumber(med.stock))
                    } else null,
                ).joinToString(" · "),
                color = c.ink2, style = DS.type.captionSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        // The refill marker earns its own slot so the state reads as a shape as
        // well as a colour — the badge beside it still says "Active".
        if (med.needsRefill) {
            Spacer(Modifier.width(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.ErrorOutline,
                    stringResource(R.string.notif_title_running_low, med.name),
                    Modifier.size(14.dp), tint = c.amberText,
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    stringResource(R.string.care_stock_left, prettyNumber(med.stock)),
                    color = c.amberText, style = DS.type.captionSmall, maxLines = 1,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        BadgePill(
            if (med.schedule.kind == ScheduleKind.asNeeded) stringResource(R.string.detail_as_needed)
            else stringResource(status.titleRes()),
            badgeTint,
        )
        Spacer(Modifier.width(8.dp))
        Chevron()
    }
}

// ─────────────────────────── Medication detail ───────────────────────────

@Composable
fun MedicationDetailScreen(repository: AppRepository, medicationId: String, onBack: () -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    val med = repository.medication(medicationId)
    if (med == null) { LaunchedEffect(Unit) { onBack() }; return }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmArchive by remember { mutableStateOf(false) }
    var refillAmount by remember { mutableStateOf("") }
    var showRefill by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }
    var showAsNeeded by remember { mutableStateOf(false) }
    var logDose by remember { mutableStateOf<ScheduledDose?>(null) }
    val nextDose = remember(repository.data, med.id) { repository.nextDoseFor(med.id) }
    val medicationStatus = med.effectiveStatus(repository.prescription(med.prescriptionID))
    ScreenBackground {
        LazyColumn(
            Modifier.fillMaxSize().screenIn(),
            contentPadding = PaddingValues(horizontal = DS.space.gutter, vertical = 12.dp),
        ) {
            item {
                Spacer(Modifier.statusBarsPadding().height(1.dp))
                DetailTopBar(onBack, onEdit)
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth().appearFluidly(0), verticalAlignment = Alignment.CenterVertically) {
                    MedicationIcon(med, 60.dp)
                    Spacer(Modifier.width(15.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TwoToneTitle(med.name, med.strengthLabel)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusPill(
                                listOfNotNull(stringResource(medicationStatus.titleRes()), med.form.title(context)).joinToString(" · "),
                                statusTint(medicationStatus),
                            )
                            if (med.addedByScan) { Spacer(Modifier.width(8.dp)); ScannedBadge() }
                        }
                    }
                }
            }
            nextDose?.let { next -> item {
                Kicker(stringResource(R.string.detail_next_dose))
                GradientCard(Modifier.fillMaxWidth().appearFluidly(1)) {
                    Column(Modifier.padding(DS.space.cardPadding)) {
                        val (hour, minutes, marker) = clockParts(formatTime(context, next.time))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                            Text(hour, Modifier.alignByBaseline(), color = DS.colors.ink, style = DS.type.hero)
                            if (minutes.isNotEmpty()) Text(minutes, Modifier.alignByBaseline(), color = DS.colors.ink2, style = DS.type.body)
                            if (marker.isNotEmpty()) {
                                Spacer(Modifier.width(3.dp))
                                Text(marker.uppercase(), Modifier.alignByBaseline(), color = DS.colors.ink2, style = DS.type.kickerSmall)
                            }
                            Spacer(Modifier.weight(1f))
                            AccentPillButton(stringResource(R.string.action_take_now), { logDose = next })
                        }
                        Spacer(Modifier.height(17.dp))
                        HorizontalDivider(color = DS.colors.divider)
                        Spacer(Modifier.height(14.dp))
                        Text(
                            listOf(formatWeekdayDate(next.time), med.doseLabel(context)).joinToString(" · "),
                            color = DS.colors.ink2, style = DS.type.bodySmall,
                        )
                    }
                }
            } }
            if (nextDose == null && med.schedule.kind == ScheduleKind.asNeeded && medicationStatus == TreatmentStatus.active) item {
                Kicker(stringResource(R.string.detail_as_needed))
                GradientCard(Modifier.fillMaxWidth().appearFluidly(1)) {
                    Row(Modifier.fillMaxWidth().padding(DS.space.cardPadding), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(stringResource(R.string.action_take_now), color = DS.colors.ink, style = DS.type.title)
                            Text(med.doseLabel(context), color = DS.colors.ink2, style = DS.type.bodySmall)
                        }
                        Spacer(Modifier.width(12.dp))
                        AccentPillButton(stringResource(R.string.action_take), { showAsNeeded = true })
                    }
                }
            }
            item {
                Kicker(stringResource(R.string.detail_schedule))
                SurfaceCard(Modifier.fillMaxWidth().appearFluidly(2)) {
                    val specs = med.schedule.resolvedDoses
                    if (specs.isEmpty()) {
                        // Interval and as-needed rhythms have no fixed slots to list.
                        DetailRow(
                            med.schedule.summary(context), icon = Icons.Default.Schedule, tint = DS.colors.mint,
                            subtitle = med.schedule.frequencySummary(context), value = med.doseLabel(context),
                        )
                    } else {
                        // `DoseSpec.time` is only the clock time captured when the
                        // schedule was last saved; the engine throws it away for an
                        // anchored dose and re-resolves against the current meal
                        // times, so the row resolves too rather than contradicting
                        // the alarm the user will actually get.
                        val mealTimes = repository.mealTimes
                        specs.map { it to it.firingTime(mealTimes) }
                            .sortedBy { (_, firing) -> firing.totalMinutes }
                            .forEachIndexed { index, (spec, firing) ->
                                if (index > 0) RowDivider()
                                DetailRow(
                                    firing.label(context),
                                    icon = slotIconFor(firing.hour), tint = slotTint(firing.hour),
                                    subtitle = spec.anchor?.label(context) ?: stringResource(R.string.anchor_fixed_time),
                                    value = stringResource(R.string.amount_with_unit, prettyNumber(spec.amount), med.form.unitName(context, spec.amount)),
                                )
                            }
                        RowDivider()
                        DetailRow(
                            med.schedule.frequencySummary(context), icon = Icons.Default.Repeat,
                            subtitle = stringResource(R.string.detail_amount_per_dose), value = med.doseLabel(context),
                        )
                    }
                    if (med.instructions.isNotBlank()) {
                        RowDivider()
                        DetailRow(med.instructions, icon = Icons.Default.Notes, tint = DS.colors.violet)
                    }
                }
            }
            item {
                Kicker(stringResource(R.string.detail_supply))
                if (med.inventoryEnabled) {
                    // The model never stores a pack size, so the meter has no true
                    // full mark: it reads against four times the refill threshold,
                    // which puts the alert line at a quarter full.
                    val full = (med.refillReminderThreshold * 4).coerceAtLeast(1.0)
                    GlassCard(Modifier.fillMaxWidth().appearFluidly(3), contentPadding = PaddingValues(DS.space.cardPadding)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                            Figure(prettyNumber(med.stock), med.form.unitName(context, med.stock))
                            Spacer(Modifier.weight(1f))
                            GhostButton(stringResource(R.string.detail_refill), { showRefill = true })
                        }
                        Spacer(Modifier.height(14.dp))
                        ThinProgress((med.stock / full).toFloat(), if (med.needsRefill) DS.colors.amber else DS.colors.mint)
                        Spacer(Modifier.height(14.dp))
                        Text(
                            med.daysOfStockRemaining?.let { stringResource(R.string.detail_supply_alert_days, prettyNumber(med.refillReminderThreshold), it) }
                                ?: stringResource(R.string.detail_supply_alert, prettyNumber(med.refillReminderThreshold)),
                            color = DS.colors.ink2, style = DS.type.captionSmall,
                        )
                    }
                } else SurfaceCard(Modifier.fillMaxWidth().appearFluidly(3)) {
                    DetailRow(
                        stringResource(R.string.detail_supply_untracked), icon = Icons.Default.Inventory2,
                        tint = DS.colors.ink3, subtitle = stringResource(R.string.detail_supply_enable),
                    )
                }
            }
            val history = repository.logs.filter { it.medicationID == med.id }.sortedByDescending { it.actedAt }.take(10)
            if (history.isNotEmpty()) item {
                Kicker(stringResource(R.string.detail_recent_history))
                SurfaceCard(Modifier.fillMaxWidth().appearFluidly(4)) {
                    history.forEachIndexed { index, log ->
                        if (index > 0) RowDivider()
                        LogRow(
                            if (log.status == DoseStatus.taken) DS.colors.mint else DS.colors.amber,
                            if (log.isAsNeeded) stringResource(R.string.detail_history_as_needed) else stringResource(doseStatusRes(log.status)),
                            formatWeekdayDate(log.actedAt) + " · " + formatTime(context, log.actedAt),
                        )
                    }
                    RowDivider()
                    DetailRow(
                        stringResource(R.string.detail_view_medication_logs),
                        subtitle = stringResource(R.string.detail_view_medication_logs_sub),
                        onClick = { showLogs = true },
                    )
                }
            }
            item {
                Spacer(Modifier.height(DS.space.section))
                GhostButton(
                    stringResource(if (med.isArchived) R.string.detail_restore_medication else R.string.detail_archive_medication),
                    onClick = { if (med.isArchived) repository.archiveMedication(med.id, false) else confirmArchive = true },
                    Modifier.fillMaxWidth(), leading = if (med.isArchived) Icons.Default.Unarchive else Icons.Default.Archive,
                )
                Spacer(Modifier.height(10.dp))
                DangerButton(stringResource(R.string.detail_delete_medication), { confirmDelete = true }, Modifier.fillMaxWidth(), leading = Icons.Default.Delete)
                Spacer(Modifier.navigationBarsPadding().height(10.dp))
            }
        }
    }
    if (confirmDelete) ConfirmSheet(
        title = stringResource(R.string.confirm_delete_medication_title, med.name),
        body = stringResource(R.string.confirm_delete_medication_body),
        confirmText = stringResource(R.string.action_delete), destructive = true,
        cancelText = stringResource(R.string.action_cancel),
        onConfirm = { repository.deleteMedication(med.id); onBack() }, onDismiss = { confirmDelete = false },
    )
    if (confirmArchive) ConfirmSheet(
        title = stringResource(R.string.confirm_archive_medication_title, med.name),
        body = stringResource(R.string.confirm_archive_medication_body),
        confirmText = stringResource(R.string.rx_action_archive), icon = Icons.Default.Archive,
        cancelText = stringResource(R.string.action_cancel),
        onConfirm = { repository.archiveMedication(med.id, true); confirmArchive = false }, onDismiss = { confirmArchive = false },
    )
    if (showRefill) AppSheet({ showRefill = false }, title = stringResource(R.string.refill_title)) {
        MediTickTextField(refillAmount, { refillAmount = it.filter(Char::isDigit) }, placeholder = stringResource(R.string.refill_units_label), singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(18.dp))
        PrimaryButton(stringResource(R.string.action_add), { repository.refillStock(med.id, refillAmount.toDoubleOrNull() ?: 0.0); showRefill = false }, Modifier.fillMaxWidth(), leading = Icons.Default.Add)
    }
    logDose?.let { dose -> LogDoseDialog(repository, dose, { logDose = null }) }
    if (showAsNeeded) AsNeededSheet(repository, med) { showAsNeeded = false }
    if (showLogs) LogsDialog(stringResource(R.string.logs_title, med.name), repository.logs.filter { it.medicationID == med.id }.sortedByDescending { it.actedAt }, repository, { showLogs = false })
}

// ─────────────────────────── Prescription detail ───────────────────────────

@Composable
fun PrescriptionDetailScreen(
    repository: AppRepository, prescriptionId: String, isPro: Boolean, onBack: () -> Unit,
    onMedication: (String) -> Unit, onAddMedication: () -> Unit,
) {
    val context = LocalContext.current
    val rx = repository.prescription(prescriptionId)
    if (rx == null) { LaunchedEffect(Unit) { onBack() }; return }
    var edit by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var pendingStatus by remember { mutableStateOf<TreatmentStatus?>(null) }
    var addMenu by remember { mutableStateOf(false) }
    var chooseExisting by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }
    val medications = repository.medicationsIn(rx.id)
    val effectiveStatus = rx.effectiveStatus()
    val progressSettings = remember { SettingsStore.get(repository.appContext) }
    val today = DoseEngine.startOfDay(System.currentTimeMillis())
    val progressStart = DoseEngine.startOfDay(rx.startDate)
    val progressEnd = minOf(today, rx.endDate?.let(DoseEngine::startOfDay) ?: today)
    val rxStats = remember(repository.data, rx) {
        var total = DoseEngine.Stats()
        var cursor = progressStart
        while (cursor <= progressEnd) {
            total += DoseEngine.stats(repository.doses(cursor).filter { it.medication.prescriptionID == rx.id })
            cursor = DoseEngine.addDays(cursor, 1)
        }
        total
    }
    val rxLogs = repository.logsForPrescription(rx.id).filter {
        !it.isAsNeeded && it.scheduledAt >= progressStart && it.scheduledAt < DoseEngine.addDays(progressEnd, 1)
    }
    val takenLogs = rxLogs.filter { it.status == DoseStatus.taken }
    val rxOnTime = takenLogs.takeIf { it.isNotEmpty() }?.let {
        DoseEngine.onTimeRate(it, progressSettings.onTimeWindowMinutes, progressStart)
    }
    val tint = statusTint(effectiveStatus)
    val span = courseSpan(rx)
    ScreenBackground {
        LazyColumn(
            Modifier.fillMaxSize().screenIn(),
            contentPadding = PaddingValues(horizontal = DS.space.gutter, vertical = 12.dp),
        ) {
            item {
                Spacer(Modifier.statusBarsPadding().height(1.dp))
                DetailTopBar(onBack) { edit = true }
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth().appearFluidly(0), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.Description, tint, 60.dp)
                    Spacer(Modifier.width(15.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TwoToneTitle(rx.name, rx.condition.takeIf { it.isNotBlank() })
                        StatusPill(stringResource(R.string.status_treatment, stringResource(effectiveStatus.titleRes())), tint)
                    }
                }
            }
            item {
                Spacer(Modifier.height(DS.space.section))
                GradientCard(Modifier.fillMaxWidth().appearFluidly(1), radius = 30.dp, wash = statusWash(effectiveStatus)) {
                    Column(Modifier.padding(DS.space.cardPadding)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                            Figure(span.figure.toString(), stringResource(R.string.progress_days_word))
                            Spacer(Modifier.weight(1f))
                            StatusPill(
                                pluralStringResource(R.plurals.care_medication_count, medications.size, medications.size),
                                tint,
                            )
                        }
                        span.fraction?.let { Spacer(Modifier.height(15.dp)); ThinProgress(it, tint) }
                        Spacer(Modifier.height(17.dp))
                        HorizontalDivider(color = DS.colors.divider)
                        Spacer(Modifier.height(14.dp))
                        Text(
                            rx.endDate?.let { stringResource(R.string.rx_period_range, formatMediumDate(rx.startDate), formatMediumDate(it)) }
                                ?: stringResource(R.string.rx_period_ongoing, formatMediumDate(rx.startDate)),
                            color = DS.colors.ink2, style = DS.type.bodySmall,
                        )
                        val contacts = listOf(
                            rx.prescriber.takeIf { it.isNotBlank() }?.let { stringResource(R.string.rx_prescribed_by, it) },
                            rx.facility.takeIf { it.isNotBlank() },
                            rx.contact.takeIf { it.isNotBlank() },
                        ).filterNotNull()
                        if (contacts.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text(contacts.joinToString(" · "), color = DS.colors.ink3, style = DS.type.captionSmall)
                        }
                    }
                }
            }
            item { Kicker(stringResource(R.string.care_section_medications)) }
            item {
                SurfaceCard(Modifier.fillMaxWidth().appearFluidly(2)) {
                    medications.forEachIndexed { index, med ->
                        if (index > 0) RowDivider()
                        MedicationRow(med, med.effectiveStatus(rx)) { onMedication(med.id) }
                    }
                    if (medications.isNotEmpty()) RowDivider()
                    DetailRow(
                        stringResource(R.string.rx_add_medication), icon = Icons.Default.Add, tint = DS.colors.mint,
                        subtitle = stringResource(if (!isPro && repository.activeMedications.isNotEmpty()) R.string.rx_add_medication_locked else R.string.rx_add_medication_sub),
                        onClick = { if (!isPro && repository.activeMedications.isNotEmpty()) onAddMedication() else addMenu = true },
                    )
                }
            }
            item {
                Kicker(stringResource(R.string.rx_progress_and_logs))
                Row(Modifier.fillMaxWidth().appearFluidly(3), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricTile(DS.colors.mint, rxStats.taken.toString(), null, stringResource(R.string.state_taken), Modifier.weight(1f))
                    MetricTile(DS.colors.amber, rxStats.skipped.toString(), null, stringResource(R.string.state_skipped), Modifier.weight(1f))
                    MetricTile(DS.colors.coral, rxStats.missed.toString(), null, stringResource(R.string.state_missed), Modifier.weight(1f))
                }
                Spacer(Modifier.height(DS.space.card))
                SurfaceCard(Modifier.fillMaxWidth().appearFluidly(4)) {
                    DetailRow(
                        if (rxStats.decided == 0) stringResource(R.string.rx_no_decided)
                        else stringResource(R.string.rx_adherence, formatPercent((rxStats.ratio * 100).toInt())),
                        icon = Icons.Default.BarChart, tint = DS.colors.cyan,
                        subtitle = stringResource(R.string.rx_counts, rxStats.taken, rxStats.skipped, rxStats.missed),
                    )
                    RowDivider()
                    DetailRow(
                        rxOnTime?.let { stringResource(R.string.rx_on_time, formatPercent((it * 100).toInt())) } ?: stringResource(R.string.rx_no_taken),
                        icon = Icons.Default.Timer, tint = DS.colors.violet,
                        subtitle = stringResource(R.string.rx_within_window, progressSettings.onTimeWindowMinutes),
                    )
                    RowDivider()
                    DetailRow(
                        stringResource(R.string.rx_view_logs), subtitle = stringResource(R.string.rx_view_logs_sub),
                        onClick = { showLogs = true },
                    )
                }
            }
            if (rx.notes.isNotBlank()) item {
                Kicker(stringResource(R.string.rx_notes))
                GlassCard(Modifier.fillMaxWidth().appearFluidly(5), contentPadding = PaddingValues(DS.space.cardPadding)) {
                    Text(rx.notes, color = DS.colors.ink2, style = DS.type.body)
                }
            }
            item {
                Spacer(Modifier.height(DS.space.section))
                when (effectiveStatus) {
                    TreatmentStatus.active -> {
                        GhostButton(stringResource(R.string.rx_mark_complete), { pendingStatus = TreatmentStatus.completed }, Modifier.fillMaxWidth(), leading = Icons.Default.CheckCircle)
                        Spacer(Modifier.height(10.dp))
                        GhostButton(stringResource(R.string.rx_archive), { pendingStatus = TreatmentStatus.archived }, Modifier.fillMaxWidth(), leading = Icons.Default.Archive)
                    }
                    TreatmentStatus.completed -> GhostButton(stringResource(R.string.rx_reactivate), { pendingStatus = TreatmentStatus.active }, Modifier.fillMaxWidth(), leading = Icons.Default.Refresh)
                    TreatmentStatus.archived -> GhostButton(stringResource(R.string.rx_restore), { pendingStatus = TreatmentStatus.active }, Modifier.fillMaxWidth(), leading = Icons.Default.Restore)
                }
                Spacer(Modifier.height(10.dp))
                DangerButton(stringResource(R.string.rx_delete), { delete = true }, Modifier.fillMaxWidth(), leading = Icons.Default.Delete)
                Spacer(Modifier.navigationBarsPadding().height(10.dp))
            }
        }
    }
    if (edit) PrescriptionEditor(rx, { edit = false }, linkedMedicationCount = medications.size) { value, updateDates ->
        repository.updatePrescription(value, updateDates); edit = false
    }
    pendingStatus?.let { status ->
        val reactivating = status == TreatmentStatus.active && effectiveStatus == TreatmentStatus.completed
        ConfirmSheet(
            title = stringResource(when (status) {
                TreatmentStatus.completed -> R.string.rx_confirm_complete_title
                TreatmentStatus.archived -> R.string.rx_confirm_archive_title
                TreatmentStatus.active -> if (reactivating) R.string.rx_confirm_reactivate_title else R.string.rx_confirm_restore_title
            }),
            body = stringResource(when (status) {
                TreatmentStatus.completed -> R.string.rx_confirm_complete_body
                TreatmentStatus.archived -> R.string.rx_confirm_archive_body
                TreatmentStatus.active -> if (reactivating) R.string.rx_confirm_reactivate_body else R.string.rx_confirm_restore_body
            }),
            confirmText = stringResource(when {
                status == TreatmentStatus.active && reactivating -> R.string.rx_action_reactivate
                status == TreatmentStatus.active -> R.string.rx_action_restore
                status == TreatmentStatus.completed -> R.string.rx_action_complete
                else -> R.string.rx_action_archive
            }),
            icon = when (status) {
                TreatmentStatus.completed -> Icons.Default.CheckCircle
                TreatmentStatus.archived -> Icons.Default.Archive
                TreatmentStatus.active -> Icons.Default.Restore
            },
            cancelText = stringResource(R.string.action_cancel),
            onConfirm = { repository.setPrescriptionStatus(rx.id, status); pendingStatus = null },
            onDismiss = { pendingStatus = null },
        ) }
    if (delete) ConfirmSheet(
        title = stringResource(R.string.rx_confirm_delete_title),
        body = stringResource(R.string.rx_confirm_delete_body),
        confirmText = stringResource(R.string.action_delete), destructive = true,
        cancelText = stringResource(R.string.action_cancel),
        onConfirm = { repository.deletePrescription(rx.id); onBack() }, onDismiss = { delete = false },
    )
    if (addMenu) AppSheet({ addMenu = false }, title = stringResource(R.string.rx_add_medication)) {
        SurfaceCard(Modifier.fillMaxWidth()) {
            DetailRow(
                stringResource(R.string.rx_add_new_medication), icon = Icons.Default.Add, tint = DS.colors.mint,
                subtitle = stringResource(R.string.rx_add_new_medication_sub),
                onClick = { addMenu = false; onAddMedication() },
            )
            RowDivider()
            DetailRow(
                stringResource(R.string.rx_add_existing), icon = Icons.Default.Link, tint = DS.colors.cyan,
                subtitle = stringResource(R.string.rx_add_existing_sub),
                onClick = { addMenu = false; chooseExisting = true },
            )
        }
    }
    if (chooseExisting) AppSheet({ chooseExisting = false }, title = stringResource(R.string.rx_add_existing)) {
        val standalone = repository.medications.filter { it.prescriptionID == null }
        if (standalone.isEmpty()) Text(
            stringResource(R.string.rx_no_standalone), Modifier.padding(vertical = 20.dp),
            color = DS.colors.ink3, style = DS.type.body,
        )
        else SurfaceCard(Modifier.fillMaxWidth()) {
            standalone.forEachIndexed { index, med ->
                if (index > 0) RowDivider()
                DetailRow(
                    med.name, icon = Icons.Default.Medication, tint = DS.colors.mint,
                    subtitle = med.strengthLabel,
                    onClick = { repository.linkMedication(med.id, rx.id); chooseExisting = false },
                )
            }
        }
    }
    if (showLogs) LogsDialog(stringResource(R.string.logs_title, rx.name), repository.logsForPrescription(rx.id), repository, { showLogs = false })
}

/**
 * The detail header: two circular buttons and nothing between them. The screen
 * names itself in the display line below, so a bar title would say it twice.
 */
@Composable
private fun DetailTopBar(onBack: () -> Unit, onEdit: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton(Icons.Default.ArrowBack, stringResource(R.string.action_back), onBack)
        Spacer(Modifier.weight(1f))
        RoundIconButton(Icons.Default.Edit, stringResource(R.string.action_edit), onEdit)
    }
}

// ─────────────────────────── Sheets ───────────────────────────

@Composable
fun PrescriptionEditor(
    existing: Prescription?,
    onDismiss: () -> Unit,
    linkedMedicationCount: Int = 0,
    onSave: (Prescription, Boolean) -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var condition by remember { mutableStateOf(existing?.condition.orEmpty()) }
    var prescriber by remember { mutableStateOf(existing?.prescriber.orEmpty()) }
    var facility by remember { mutableStateOf(existing?.facility.orEmpty()) }
    var contact by remember { mutableStateOf(existing?.contact.orEmpty()) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }
    var startDate by remember { mutableLongStateOf(existing?.startDate ?: startOfToday()) }
    var ongoing by remember { mutableStateOf(existing?.endDate == null) }
    var endDate by remember { mutableLongStateOf(existing?.endDate ?: DoseEngine.addDays(startDate, 14)) }
    var updateLinkedDates by remember(existing?.id) { mutableStateOf(true) }
    AppSheet(onDismiss, title = stringResource(if (existing == null) R.string.rx_editor_new else R.string.rx_editor_edit)) {
        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            item { MediTickTextField(name, { name = it }, placeholder = stringResource(R.string.rx_field_plan_name), singleLine = true, modifier = Modifier.fillMaxWidth()) }
            item { MediTickTextField(condition, { condition = it }, placeholder = stringResource(R.string.rx_field_condition), singleLine = true, modifier = Modifier.fillMaxWidth()) }
            item { MediTickTextField(prescriber, { prescriber = it }, placeholder = stringResource(R.string.rx_field_prescriber), singleLine = true, modifier = Modifier.fillMaxWidth()) }
            item { MediTickTextField(facility, { facility = it }, placeholder = stringResource(R.string.rx_field_facility), singleLine = true, modifier = Modifier.fillMaxWidth()) }
            item { MediTickTextField(contact, { contact = it }, placeholder = stringResource(R.string.rx_field_contact), singleLine = true, modifier = Modifier.fillMaxWidth()) }
            item { GhostButton(stringResource(R.string.rx_start, formatMediumDate(startDate)), { showDatePicker(context, startDate) { startDate = it; if (endDate < it) endDate = it } }, Modifier.fillMaxWidth(), leading = Icons.Default.CalendarMonth) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.rx_ongoing), Modifier.weight(1f), color = DS.colors.ink, style = DS.type.rowTitleSmall)
                    MTToggle(ongoing, { ongoing = it })
                }
            }
            if (!ongoing) item { GhostButton(stringResource(R.string.rx_end, formatMediumDate(endDate)), { showDatePicker(context, endDate) { endDate = it.coerceAtLeast(startDate) } }, Modifier.fillMaxWidth(), leading = Icons.Default.EventBusy) }
            if (existing != null && linkedMedicationCount > 0) item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(pluralStringResource(R.plurals.rx_update_linked, linkedMedicationCount, linkedMedicationCount), color = DS.colors.ink, style = DS.type.rowTitleSmall)
                        Text(stringResource(R.string.rx_apply_dates), color = DS.colors.ink3, style = DS.type.captionSmall)
                    }
                    Spacer(Modifier.width(12.dp))
                    MTToggle(updateLinkedDates, { updateLinkedDates = it })
                }
            }
            item { MediTickTextField(notes, { notes = it }, placeholder = stringResource(R.string.rx_field_notes), minLines = 2, modifier = Modifier.fillMaxWidth()) }
        }
        Spacer(Modifier.height(18.dp))
        PrimaryButton(
            stringResource(R.string.action_save),
            { if (name.isNotBlank()) onSave((existing ?: Prescription()).copy(name = name.trim(), condition = condition.trim(), prescriber = prescriber.trim(), facility = facility.trim(), contact = contact.trim(), startDate = startDate, endDate = if (ongoing) null else endDate, notes = notes.trim()), updateLinkedDates) },
            Modifier.fillMaxWidth(), enabled = name.isNotBlank(), leading = Icons.Default.Check,
        )
    }
}

private fun showDatePicker(context: android.content.Context, initial: Long, onDate: (Long) -> Unit) {
    val cal = Calendar.getInstance().apply { timeInMillis = initial }
    android.app.DatePickerDialog(context, { _, year, month, day -> onDate(Calendar.getInstance().apply { clear(); set(year, month, day) }.timeInMillis) }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
}

@Composable
fun LogDoseDialog(repository: AppRepository, dose: ScheduledDose, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var actedAt by remember(dose.id) { mutableLongStateOf(System.currentTimeMillis()) }
    var note by remember(dose.id) { mutableStateOf("") }
    val haptics = rememberHaptics()
    AppSheet(onDismiss, title = stringResource(R.string.dose_log_title)) {
        Text(
            stringResource(R.string.today_dose_line, dose.medication.name, dose.medication.doseLabel(context)),
            color = DS.colors.ink2, style = DS.type.body,
        )
        Spacer(Modifier.height(14.dp))
        GhostButton(stringResource(R.string.dose_logged_time, formatTime(context, actedAt)), {
            val calendar = Calendar.getInstance().apply { timeInMillis = actedAt }
            android.app.TimePickerDialog(context, { _, hour, minute ->
                actedAt = Calendar.getInstance().apply { timeInMillis = actedAt; set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute) }.timeInMillis
            }, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), false).show()
        }, Modifier.fillMaxWidth(), leading = Icons.Default.Schedule)
        Spacer(Modifier.height(10.dp))
        MediTickTextField(note, { note = it }, placeholder = stringResource(R.string.dose_note_optional), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(18.dp))
        PrimaryButton(stringResource(R.string.action_take), { haptics.success(); repository.logDose(dose, DoseStatus.taken, actedAt, note); onDismiss() }, Modifier.fillMaxWidth(), leading = Icons.Default.Check, tone = ButtonTone.Accent)
        Spacer(Modifier.height(10.dp))
        GhostButton(stringResource(R.string.action_skip), { repository.logDose(dose, DoseStatus.skipped, actedAt, note); onDismiss() }, Modifier.fillMaxWidth(), leading = Icons.Default.RemoveCircleOutline, tint = DS.colors.amber, borderTint = DS.colors.amber.copy(.3f), fillTint = DS.colors.amber.copy(.1f))
    }
}

@Composable
fun LogsDialog(title: String, logs: List<DoseLog>, repository: AppRepository, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AppSheet(onDismiss, title = title) {
        if (logs.isEmpty()) Text(stringResource(R.string.logs_empty), color = DS.colors.ink3, style = DS.type.body)
        else SurfaceCard(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            LazyColumn {
                items(logs, key = { it.id }) { log ->
                    LogRow(
                        if (log.status == DoseStatus.taken) DS.colors.mint else DS.colors.amber,
                        repository.medication(log.medicationID)?.name ?: stringResource(R.string.progress_generic_medication),
                        stringResource(
                            R.string.log_row,
                            stringResource(doseStatusRes(log.status)),
                            formatShortDate(log.actedAt) + " " + formatTime(context, log.actedAt),
                        ),
                    ) {
                        IconButton({ repository.deleteLog(log.id) }, Modifier.size(30.dp)) {
                            Icon(Icons.Default.DeleteOutline, stringResource(R.string.progress_delete_log), tint = DS.colors.ink3, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton(stringResource(R.string.action_done), onDismiss, Modifier.fillMaxWidth())
    }
}

/** The word for a logged outcome — "Taken" / "Skipped". */
@StringRes internal fun doseStatusRes(status: DoseStatus): Int =
    if (status == DoseStatus.taken) R.string.state_taken else R.string.state_skipped
