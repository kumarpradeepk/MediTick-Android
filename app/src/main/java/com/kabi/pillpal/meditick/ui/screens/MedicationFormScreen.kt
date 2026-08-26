@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.kabi.pillpal.meditick.ui.screens

import android.app.TimePickerDialog
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import android.content.Context
import androidx.annotation.StringRes
import com.kabi.pillpal.meditick.R
import com.kabi.pillpal.meditick.billing.AIScanPurchaseIdentity
import com.kabi.pillpal.meditick.formatMediumDate
import com.kabi.pillpal.meditick.weekdayInitial
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kabi.pillpal.meditick.data.AppRepository
import com.kabi.pillpal.meditick.data.CatalogEntry
import com.kabi.pillpal.meditick.data.DoseTimePresets
import com.kabi.pillpal.meditick.data.DrugSuggestion
import com.kabi.pillpal.meditick.data.DrugSuggestions
import com.kabi.pillpal.meditick.data.MedicationCatalog
import com.kabi.pillpal.meditick.data.SettingsStore
import com.kabi.pillpal.meditick.model.*
import com.kabi.pillpal.meditick.ui.components.*
import com.kabi.pillpal.meditick.ui.theme.DS
import kotlinx.coroutines.delay
import java.text.DecimalFormatSymbols
import java.util.Calendar
import java.util.UUID

private enum class RhythmMode(@StringRes val title: Int, @StringRes val subtitle: Int) {
    EVERY_DAY(R.string.rhythm_every_day, R.string.rhythm_every_day_sub),
    SPECIFIC(R.string.rhythm_specific, R.string.rhythm_specific_sub),
    EVERY_OTHER(R.string.rhythm_every_other, R.string.rhythm_every_other_sub),
    INTERVAL(R.string.rhythm_interval, R.string.rhythm_interval_sub),
    CYCLIC(R.string.rhythm_cyclic, R.string.rhythm_cyclic_sub),
    AS_NEEDED(R.string.rhythm_as_needed, R.string.rhythm_as_needed_sub),
}

internal enum class FormMealRelation(@StringRes val title: Int) {
    FIXED(R.string.dose_relation_fixed), BEFORE(R.string.dose_relation_before),
    WITH(R.string.dose_relation_with), AFTER(R.string.dose_relation_after),
}

/**
 * One dose being edited: its amount, and either a fixed time or a meal
 * relation. Per-dose relations let a medication be 08:00 fixed *and* 30 minutes
 * before dinner.
 */
internal data class FormDose(
    val id: String = UUID.randomUUID().toString(),
    val time: TimeOfDay = TimeOfDay(8, 0),
    val amount: Double = 1.0,
    val relation: FormMealRelation = FormMealRelation.FIXED,
    val mealSlot: MealSlot = MealSlot.breakfast,
    val offsetMinutes: Int = 30,
) {
    val anchor: MealAnchor?
        get() = when (relation) {
            FormMealRelation.FIXED -> null
            FormMealRelation.BEFORE -> MealAnchor(slot = mealSlot, relation = MealRelation.before, offsetMinutes = offsetMinutes)
            FormMealRelation.WITH -> MealAnchor(slot = mealSlot, relation = MealRelation.with, offsetMinutes = 0)
            FormMealRelation.AFTER -> MealAnchor(slot = mealSlot, relation = MealRelation.after, offsetMinutes = offsetMinutes)
        }

    fun firingTime(mealTimes: MealTimes): TimeOfDay {
        val meal = anchor ?: return time
        val base = mealTimes.time(meal.slot).totalMinutes + meal.signedOffset
        val wrapped = ((base % 1440) + 1440) % 1440
        return TimeOfDay(wrapped / 60, wrapped % 60)
    }

    fun relationLabel(context: Context): String =
        anchor?.label(context) ?: context.getString(R.string.anchor_fixed_time)
}

/**
 * Weekday chips in the locale's own initials, Sunday-first to match the
 * `Calendar.DAY_OF_WEEK` values the schedule stores. 2024-01-07 was a Sunday.
 */
@Composable
private fun sundayFirstInitials(): List<String> {
    val sunday = remember {
        Calendar.getInstance().apply { clear(); set(2024, Calendar.JANUARY, 7, 12, 0, 0) }.timeInMillis
    }
    return remember(java.util.Locale.getDefault()) { (0..6).map { weekdayInitial(sunday + it * 86_400_000L) } }
}

@Composable
fun MedicationFormScreen(
    repository: AppRepository, editingId: String?, prescriptionId: String?,
    onClose: () -> Unit, onSaved: () -> Unit,
    isPro: Boolean = true, aiScanIdentity: AIScanPurchaseIdentity? = null,
    onShowPaywall: () -> Unit = {}, startWithScan: Boolean = false,
) {
    val existing = repository.medication(editingId)
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val catalog = remember { MedicationCatalog.get(context) }
    val presets = remember { SettingsStore.get(context) }.doseTimePresets
    var step by remember { mutableIntStateOf(if (existing == null) 0 else 1) }
    var describe by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var strength by remember { mutableStateOf(existing?.strengthValue?.let(::prettyNumber).orEmpty()) }
    var strengthUnit by remember { mutableStateOf(existing?.strengthUnit ?: "mg") }
    var form by remember { mutableStateOf(existing?.form ?: MedicationForm.tablet) }
    var instructions by remember { mutableStateOf(existing?.instructions.orEmpty()) }
    var trackStock by remember { mutableStateOf(existing?.inventoryEnabled ?: false) }
    var stock by remember { mutableStateOf(prettyNumber(existing?.stock ?: 30.0)) }
    var alertAt by remember { mutableStateOf(prettyNumber(existing?.refillReminderThreshold ?: 7.0)) }
    var associationId by remember { mutableStateOf(existing?.prescriptionID ?: prescriptionId) }
    var mode by remember { mutableStateOf(initialMode(existing?.schedule)) }
    var weekdays by remember { mutableStateOf(existing?.schedule?.weekdays ?: emptySet()) }
    var cycleOn by remember { mutableIntStateOf(existing?.schedule?.cycleActiveDays ?: 21) }
    var cycleOff by remember { mutableIntStateOf(existing?.schedule?.cyclePauseDays ?: 7) }
    var dayInterval by remember { mutableIntStateOf(existing?.schedule?.dayInterval ?: 2) }
    val mealTimes = repository.mealTimes
    var doses by remember { mutableStateOf(initialDoses(existing?.schedule, presets)) }
    var amount by remember { mutableStateOf(prettyNumber(existing?.schedule?.amountPerDose ?: 1.0)) }
    var ongoing by remember { mutableStateOf(existing?.schedule?.endDate == null) }
    var startDate by remember { mutableLongStateOf(existing?.schedule?.startDate ?: startOfToday()) }
    // Calendar days, not elapsed milliseconds: a course spanning a
    // spring-forward is still as many days long as it was saved with.
    var durationDays by remember {
        mutableIntStateOf(
            existing?.schedule?.endDate
                ?.let { DoseEngine.calendarDayDistance(existing.schedule.startDate, it).coerceAtLeast(1) } ?: 14,
        )
    }
    var duplicateName by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf<Medication?>(null) }
    var showScan by remember { mutableStateOf(false) }
    // Scanner-only test entitlement; false in all Release builds.
    val hasProScanAccess = isPro || ScanDebugOptions.forceProAccess
    val effectiveScanIdentity = aiScanIdentity ?: if (ScanDebugOptions.forceProAccess) {
        // Accepted only by a non-production backend with
        // AI_SCAN_ALLOW_DEBUG_IDENTITY=true. Production always rejects it.
        AIScanPurchaseIdentity.debug("meditick-android-local-debug")
    } else null

    /** True once Instant Scan filled the basics — drives the AI-filled tags. */
    var prefilledFromScan by remember { mutableStateOf(false) }

    // Free users get a few real scans before the gate — the feature is
    // experienced, not just advertised. Shared by every door into the scanner.
    fun startScan() {
        if (ScanQuota.canStart(context, isPro)) showScan = true
        else { haptics.warning(); onShowPaywall() }
    }

    // Entering straight from a Home / Add New "Instant Scan" tap.
    LaunchedEffect(startWithScan) {
        if (!startWithScan) return@LaunchedEffect
        if (ScanQuota.canStart(context, hasProScanAccess)) showScan = true else onShowPaywall()
    }

    /** Clears the whole draft for "Add another" from the success screen. */
    fun resetForAnother() {
        saved = null; step = 0; describe = ""; name = ""; strength = ""; strengthUnit = "mg"
        form = MedicationForm.tablet; instructions = ""; trackStock = false; prefilledFromScan = false
        stock = prettyNumber(30.0); alertAt = prettyNumber(7.0)
        mode = RhythmMode.EVERY_DAY; weekdays = emptySet(); cycleOn = 21; cycleOff = 7; dayInterval = 2
        doses = listOf(FormDose(time = presets.morning)); amount = prettyNumber(1.0)
        ongoing = true; startDate = startOfToday(); durationDays = 14
        // The prescription being added to is deliberately kept.
    }

    val suggestions = remember(name) { catalog.search(name) }
    if (showScan) {
        // Full-screen scanner; a picked match prefills the basics and jumps
        // past the describe step, exactly like iOS.
        ScanToAddScreen(
            isPro = hasProScanAccess,
            purchaseIdentity = effectiveScanIdentity,
            onClose = { showScan = false; if (startWithScan && name.isBlank()) onClose() },
            onMatch = { candidate ->
                name = candidate.name
                candidate.strengthText?.let(::parseStrength)?.let { strength = it.first; strengthUnit = it.second }
                candidate.form?.let { form = it }
                candidate.note?.takeIf { instructions.isBlank() }?.let { instructions = it }
                ScanQuota.consume(context, hasProScanAccess)
                // Keep AI-specific field badges hidden while OCR-only
                // scanning is active; fields are still prefilled normally.
                prefilledFromScan = candidate.source == ScanCandidate.Source.AI
                showScan = false
                step = 1
            },
        )
        return
    }
    ScreenBackground {
        saved?.let { done ->
            SavedCelebration(
                medication = done, canAddAnother = isPro,
                onDone = {
                    if (done.addedByScan) ToastCenter.say(context.getString(R.string.scan_added_toast))
                    onSaved()
                },
                onAddAnother = ::resetForAnother,
                onAddMorePro = onShowPaywall,
            )
            return@ScreenBackground
        }
        // The save bar floats over the scroll rather than sitting under it, so
        // the last section fades beneath it instead of ending on a hard edge.
        Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Column(Modifier.fillMaxSize().screenIn()) {
                FormTopBar(
                    title = stringResource(if (existing == null) R.string.form_add_title else R.string.form_edit_title),
                    step = stringResource(R.string.form_step, step + 1),
                    onCancel = onClose,
                    // Editing never offered the scanner, and a match overwrites
                    // the basics wholesale — so the pill stays on the describe
                    // step, before there is anything typed to overwrite.
                    onScan = if (existing == null && step == 0) ({ startScan() }) else null,
                )
                // The step bar glides instead of jumping.
                val stepProgress by animateFloatAsState((step + 1) / 3f, spring(dampingRatio = 0.9f, stiffness = 160f), label = "stepBar")
                LinearProgressIndicator(progress = { stepProgress }, Modifier.fillMaxWidth().height(2.dp), color = DS.colors.mint, trackColor = DS.colors.line)
                // Steps slide in from the side they came from.
                AnimatedContent(
                    targetState = step, modifier = Modifier.weight(1f),
                    transitionSpec = {
                        val forward = targetState > initialState
                        (slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = 380f)) { if (forward) it / 4 else -it / 4 } + fadeIn(tween(200))) togetherWith
                            fadeOut(tween(140))
                    },
                    label = "formStep",
                ) { active ->
                    when (active) {
                        0 -> DescribeStep(describe, { describe = it }, catalog, presets,
                            scanCaption = when {
                                hasProScanAccess -> stringResource(R.string.scan_local_identifying)
                                ScanQuota.remainingFree(context) > 0 -> stringResource(R.string.scan_card_caption_free, ScanQuota.remainingFree(context))
                                else -> stringResource(R.string.scan_card_caption_locked)
                            },
                            onScan = { startScan() },
                            onSuggestion = { suggestion ->
                                haptics.tick()
                                name = suggestion.name
                                suggestion.strengthText?.let(::parseStrength)?.let { strength = it.first; strengthUnit = it.second }
                                suggestion.form?.let { form = it }
                                step = 1
                            },
                            onParsed = { parsed ->
                            name = parsed.name; parsed.strength?.let { strength = it.first; strengthUnit = it.second }
                            parsed.form?.let { form = it }; doses = parsed.doses
                            parsed.durationDays?.let { durationDays = it; ongoing = false }
                            step = 1
                        })
                        1 -> BasicsStep(prefilledFromScan, name, { name = it }, suggestions, { entry ->
                            name = entry.name; form = entry.form
                            entry.strengths.firstOrNull()?.let { parseStrength(it) }?.let { strength = it.first; strengthUnit = it.second }
                        }, strength, { strength = it }, strengthUnit, { strengthUnit = it }, form, { form = it }, instructions, { instructions = it },
                            trackStock, { trackStock = it }, stock, { stock = it }, alertAt, { alertAt = it },
                            repository.prescriptions, associationId, { associationId = it })
                        else -> RhythmStep(mode, { mode = it }, weekdays, { weekdays = it }, cycleOn, { cycleOn = it }, cycleOff, { cycleOff = it },
                            dayInterval, { dayInterval = it }, startDate, { startDate = it },
                            doses, { doses = it }, amount, { amount = it },
                            ongoing, { ongoing = it }, durationDays, { durationDays = it }, presets, mealTimes, repository)
                    }
                }
            }
            SaveBar(Modifier.align(Alignment.BottomCenter)) {
                if (step > 0 && !(existing != null && step == 1)) {
                    RoundIconButton(Icons.Default.ArrowBack, stringResource(R.string.action_back), onClick = { step-- }, modifier = Modifier.size(52.dp))
                    Spacer(Modifier.width(10.dp))
                }
                PrimaryButton(
                    if (step == 2) stringResource(if (existing == null) R.string.form_add_to_routine else R.string.form_save_changes)
                    else stringResource(R.string.action_continue),
                    onClick = {
                        if (step == 0) {
                            smartParse(context, describe, catalog, presets)?.let { parsed ->
                                name = parsed.name
                                parsed.strength?.let { strength = it.first; strengthUnit = it.second }
                                parsed.form?.let { form = it }
                                doses = parsed.doses
                                parsed.durationDays?.let { durationDays = it; ongoing = false }
                            }
                            step = 1
                        } else if (step == 1) step = 2 else {
                            val parsedStrength = strength.decimalOrNull()
                            val duplicate = repository.duplicateMedication(name, parsedStrength, strengthUnit, existing?.id)
                            if (duplicate != null) { haptics.warning(); duplicateName = duplicate.name; return@PrimaryButton }
                            val schedule = buildSchedule(mode, weekdays, cycleOn, cycleOff, dayInterval, doses,
                                amount.decimalOrNull() ?: 1.0, ongoing, durationDays, startDate, mealTimes)
                            val medication = (existing ?: Medication()).copy(
                                name = name.trim(), form = form, strengthValue = parsedStrength, strengthUnit = strengthUnit,
                                colorName = existing?.colorName ?: PillColor.entries[(repository.medications.size) % PillColor.entries.size].name,
                                schedule = schedule, prescriptionID = associationId,
                                instructions = instructions.trim(), inventoryEnabled = trackStock,
                                stock = stock.decimalOrNull() ?: 30.0, refillReminderThreshold = alertAt.decimalOrNull() ?: 7.0,
                                addedByScan = existing?.addedByScan ?: prefilledFromScan,
                            )
                            haptics.success()
                            if (existing == null) { repository.addMedication(medication); saved = medication }
                            else { repository.updateMedication(medication); onSaved() }
                        }
                    }, modifier = Modifier.weight(1f),
                    // An empty weekday set is read as *every* day by the
                    // engine — the opposite of what picking Specific Days
                    // meant — so it cannot be saved, exactly as on iOS.
                    enabled = when (step) {
                        0 -> describe.trim().length > 2
                        1 -> name.isNotBlank()
                        else -> (mode != RhythmMode.SPECIFIC || weekdays.isNotEmpty()) &&
                            (mode == RhythmMode.AS_NEEDED || doses.isNotEmpty())
                    },
                    leading = if (step == 2) Icons.Default.Check else Icons.Default.ArrowForward,
                )
            }
        }
    }
    duplicateName?.let { duplicate ->
        InfoSheet(
            stringResource(R.string.form_duplicate_title),
            stringResource(R.string.form_duplicate_body, duplicate),
            stringResource(R.string.action_ok), onDismiss = { duplicateName = null },
            icon = Icons.Default.ErrorOutline, tint = DS.colors.amber,
        )
    }
}

// ─────────────────────────── Chrome ───────────────────────────

/**
 * Cancel on the left, the screen's uppercase kicker in the middle, the scanner
 * on the right — two hairline pills instead of round icon buttons, because at
 * this width a bare glyph reads as decoration rather than a way out.
 */
@Composable
private fun FormTopBar(title: String, step: String, onCancel: () -> Unit, onScan: (() -> Unit)?) {
    val c = DS.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = DS.space.gutter, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HairlinePill(stringResource(R.string.action_cancel), null, c.ink2, c.line3, c.bg3, onCancel)
        Column(
            Modifier.weight(1f).padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(title.uppercase(), color = c.ink2, style = DS.type.kicker, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(step, color = c.ink3, style = DS.type.captionSmall, maxLines = 1)
        }
        if (onScan != null) {
            HairlinePill(
                stringResource(R.string.scan_instant_title), Icons.Default.DocumentScanner,
                c.mint2, c.mint.copy(alpha = .30f), c.washGreenEnd, onScan,
            )
        }
    }
}

/** The small capsule button the redesign uses for screen-level chrome. */
@Composable
private fun HairlinePill(
    text: String, icon: ImageVector?, tint: Color, border: Color, fill: Color, onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    Row(
        Modifier.pressScale(interaction, PRESS_CONTROL)
            .clip(DS.radius.pill).background(fill).border(1.dp, border, DS.radius.pill)
            .clickable(interaction, ripple()) { haptics.tap(); onClick() }
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(it, null, tint = tint, modifier = Modifier.size(13.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, color = tint, style = DS.type.labelSmall, maxLines = 1)
    }
}

/**
 * The floating commit bar. The scrim fades the page out under it rather than
 * cutting it off, which is what lets the content scroll behind the button.
 */
@Composable
private fun SaveBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val c = DS.colors
    Row(
        modifier.fillMaxWidth()
            .background(Brush.verticalGradient(0f to Color.Transparent, .34f to c.bg3.copy(alpha = .92f), 1f to c.bg3))
            .padding(start = DS.space.gutter, end = DS.space.gutter, top = 26.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** kicker + optional right-aligned summary, then the content it labels. */
@Composable
private fun FormSection(
    label: String, modifier: Modifier = Modifier, trailing: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(label)
            if (trailing != null) {
                Spacer(Modifier.weight(1f))
                Text(trailing, color = DS.colors.ink2, style = DS.type.captionSmall)
            }
        }
        Spacer(Modifier.height(DS.space.kicker))
        content()
    }
}

/**
 * The step header: an eyebrow over the signature two-tone display line. Steps
 * with no supporting sentence of their own land as a plain display title, which
 * the design allows.
 */
@Composable
private fun StepHeader(kicker: String, headline: String, continuation: String? = null, modifier: Modifier = Modifier) {
    val c = DS.colors
    Column(modifier.padding(horizontal = 2.dp)) {
        SectionLabel(kicker)
        Spacer(Modifier.height(9.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = c.ink)) { append(headline) }
                continuation?.let { append("\n"); withStyle(SpanStyle(color = c.ink3)) { append(it) } }
            },
            style = DS.type.display,
        )
    }
}

/** A single-choice row: the disc fills with the accent, the row lifts to bg2. */
@Composable
private fun RadioRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    val c = DS.colors
    val haptics = rememberHaptics()
    val fill by animateColorAsState(if (selected) c.bg2 else c.bg3, DS.motion.quick(), label = "radioFill")
    val ring by animateColorAsState(if (selected) c.mint else c.line2, DS.motion.quick(), label = "radioRing")
    val disc by animateColorAsState(if (selected) c.mint else Color.Transparent, DS.motion.quick(), label = "radioDisc")
    Row(
        Modifier.fillMaxWidth().background(fill).clickable { haptics.tick(); onClick() }
            .padding(horizontal = DS.space.rowPaddingH, vertical = DS.space.rowPaddingV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(20.dp).clip(CircleShape).background(disc).border(1.5.dp, ring, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (selected) Box(Modifier.size(8.dp).clip(CircleShape).background(c.onMint)) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = c.ink, style = DS.type.rowTitleSmall)
            Text(subtitle, color = c.ink2, style = DS.type.captionSmall)
        }
    }
}

/** A nested panel inside a card — one hairline step lighter than its parent. */
@Composable
private fun NestedPanel(label: String, count: String?, content: @Composable ColumnScope.() -> Unit) {
    val c = DS.colors
    RowDivider()
    Column(Modifier.fillMaxWidth().background(c.surface3)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 11.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label.uppercase(), color = c.ink2, style = DS.type.kickerSmall)
            if (count != null) {
                Spacer(Modifier.weight(1f))
                Text(count, color = c.ink2, style = DS.type.captionSmall)
            }
        }
        content()
    }
}

/** A catalog hit: tile, name, detail, and the form as an outlined badge. */
@Composable
private fun SuggestionRow(
    icon: ImageVector, tint: Color, name: String, detail: String?, badge: String?,
    index: Int, onClick: () -> Unit,
) {
    val c = DS.colors
    if (index > 0) RowDivider()
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp)
            .appearFluidly(index),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon, tint, 34.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, color = c.ink, style = DS.type.rowTitleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!detail.isNullOrBlank()) {
                Text(detail, color = c.ink2, style = DS.type.captionSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (badge != null) {
            Spacer(Modifier.width(10.dp))
            Text(
                badge, color = c.ink2, style = DS.type.captionSmall, maxLines = 1,
                modifier = Modifier.clip(DS.radius.pill).border(1.dp, c.line2, DS.radius.pill)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

/**
 * Chip dot identity per form. The dots reuse the app's four meanings — green,
 * cyan, amber, coral — rather than inventing a colour per form.
 */
@Composable
private fun formTint(form: MedicationForm): Color = when (form) {
    MedicationForm.pill, MedicationForm.tablet, MedicationForm.gummy, MedicationForm.inhaler -> DS.colors.mint
    MedicationForm.capsule, MedicationForm.drops, MedicationForm.spray -> DS.colors.cyan
    MedicationForm.liquid, MedicationForm.patch, MedicationForm.powder -> DS.colors.amber
    MedicationForm.injection -> DS.colors.coral
    MedicationForm.cream, MedicationForm.other -> DS.colors.ink2
}

/**
 * The post-save celebration, mirroring the iOS success screen: confetti, a
 * springing accent check tile, the medication's name, and the next move —
 * done, add another, or the Pro gate when the free tier is already full.
 */
@Composable
private fun SavedCelebration(
    medication: Medication, canAddAnother: Boolean,
    onDone: () -> Unit, onAddAnother: () -> Unit, onAddMorePro: () -> Unit,
) {
    val c = DS.colors
    val context = LocalContext.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        ConfettiBurst()
        Column(
            Modifier.fillMaxSize().padding(horizontal = 26.dp).screenIn(),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            AnimatedVisibility(
                shown,
                enter = scaleIn(spring(dampingRatio = 0.5f, stiffness = 300f), initialScale = 0.4f) + fadeIn(tween(220)),
            ) {
                Box(
                    Modifier.size(92.dp)
                        .shadow(20.dp, DS.radius.hero, ambientColor = c.glow.copy(.5f), spotColor = c.glow.copy(.5f))
                        .clip(DS.radius.hero).background(c.mint),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.Check, null, tint = c.onMint, modifier = Modifier.size(44.dp)) }
            }
            Spacer(Modifier.height(22.dp))
            Text(
                stringResource(
                    if (medication.prescriptionID != null) R.string.form_success_added_rx else R.string.form_success_scheduled,
                    medication.name,
                ),
                style = DS.type.displaySmall, color = c.ink, textAlign = TextAlign.Center,
                modifier = Modifier.appearFluidly(1),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                medication.schedule.summary(context),
                color = c.ink2, style = DS.type.body, textAlign = TextAlign.Center,
                modifier = Modifier.appearFluidly(2),
            )
            Spacer(Modifier.height(30.dp))
            PrimaryButton(
                stringResource(if (medication.prescriptionID != null) R.string.form_success_view_rx else R.string.form_success_done),
                onDone, Modifier.fillMaxWidth().appearFluidly(3),
            )
            Spacer(Modifier.height(10.dp))
            if (canAddAnother) {
                GhostButton(stringResource(R.string.form_success_add_another), onAddAnother, Modifier.fillMaxWidth().appearFluidly(4))
            } else {
                // The free tier caps at one active medication — the success
                // screen must not offer a way around the gate.
                GhostButton(stringResource(R.string.form_success_add_more_pro), onAddMorePro, Modifier.fillMaxWidth().appearFluidly(4))
            }
        }
    }
}

private data class ParsedDraft(
    val name: String, val strength: Pair<String, String>?, val form: MedicationForm?,
    val doses: List<FormDose>, val durationDays: Int? = null,
)

// ─────────────────────────── Step 1 · describe ───────────────────────────

@Composable
private fun DescribeStep(text: String, onText: (String) -> Unit, catalog: MedicationCatalog, presets: DoseTimePresets, scanCaption: String, onScan: () -> Unit, onSuggestion: (DrugSuggestion) -> Unit, onParsed: (ParsedDraft) -> Unit) {
    val context = LocalContext.current
    val c = DS.colors
    val parsed = remember(text, presets, context) { smartParse(context, text, catalog, presets) }

    // Search-as-you-type: the catalog answers instantly, RxTerms broadens
    // the list after a debounce when the network allows.
    val nameQuery = remember(text) {
        text.trim().split(Regex("""\s+""")).firstOrNull()?.takeIf { token ->
            token.length >= 2 && token.all { it.isLetter() }
        }.orEmpty()
    }
    val localSuggestions = remember(nameQuery) {
        if (nameQuery.isEmpty()) emptyList() else DrugSuggestions.local(catalog, nameQuery)
    }
    var indexSuggestions by remember { mutableStateOf(listOf<DrugSuggestion>()) }
    var onlineSuggestions by remember { mutableStateOf(listOf<DrugSuggestion>()) }
    LaunchedEffect(nameQuery) {
        indexSuggestions = emptyList()
        onlineSuggestions = emptyList()
        if (nameQuery.length < 3) return@LaunchedEffect
        val seen = localSuggestions.map { it.name.lowercase() }.toMutableSet()
        // Offline breadth from the bundled 19k-name index, off the UI thread.
        indexSuggestions = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            DrugSuggestions.fromIndex(context, nameQuery, seen)
        }
        indexSuggestions.forEach { seen.add(it.name.lowercase()) }
        // Then the network, debounced — purely additive when it answers.
        kotlinx.coroutines.delay(350)
        onlineSuggestions = DrugSuggestions.online(nameQuery).filter { it.name.lowercase() !in seen }
    }
    val suggestions = (localSuggestions + indexSuggestions + onlineSuggestions).take(6)
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = DS.space.gutter, end = DS.space.gutter,
            top = DS.space.screenTop, bottom = DS.space.dockClearance,
        ),
    ) {
        item {
            StepHeader(
                stringResource(R.string.describe_label), stringResource(R.string.describe_question),
                stringResource(R.string.describe_hint), Modifier.appearFluidly(0),
            )

            Spacer(Modifier.height(DS.space.section))
            SurfaceCard(Modifier.fillMaxWidth().appearFluidly(1)) {
                MediTickTextField(
                    text, onText, minLines = 4, textStyle = DS.type.title,
                    placeholder = stringResource(R.string.describe_placeholder),
                )
                AnimatedVisibility(
                    suggestions.isNotEmpty(),
                    enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 380f)) + fadeIn(tween(200)),
                    exit = shrinkVertically(tween(160)) + fadeOut(tween(120)),
                ) {
                    Column {
                        NestedPanel(
                            stringResource(R.string.scan_matches_title),
                            pluralStringResource(R.plurals.care_medication_count, suggestions.size, suggestions.size),
                        ) {
                            suggestions.forEachIndexed { index, suggestion ->
                                SuggestionRow(
                                    formIcon(suggestion.form ?: MedicationForm.tablet),
                                    formTint(suggestion.form ?: MedicationForm.tablet),
                                    suggestion.name,
                                    listOfNotNull(suggestion.strengthText, suggestion.detail).joinToString(" · "),
                                    suggestion.form?.title(context),
                                    index,
                                ) { onSuggestion(suggestion) }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(DS.space.card))
            FlowRow(
                Modifier.appearFluidly(2),
                horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                listOf(
                    R.string.describe_chip_morning, R.string.describe_chip_twice, R.string.describe_chip_before,
                    R.string.describe_chip_after, R.string.describe_chip_9pm, R.string.describe_chip_500mg,
                ).map { stringResource(it) }.forEach { chip ->
                    SelectChip(chip, false, { onText((text.trim() + " " + chip).trim()) })
                }
            }

            Spacer(Modifier.height(DS.space.section))
            // Instant Scan — point the camera at the label instead of typing.
            Row(
                Modifier.appearFluidly(3),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.weight(1f).height(1.dp).background(c.line))
                Text(stringResource(R.string.scan_or_skip_typing), color = c.ink3, style = DS.type.kickerSmall)
                Box(Modifier.weight(1f).height(1.dp).background(c.line))
            }
            Spacer(Modifier.height(DS.space.kicker))
            InstantScanCard(
                title = stringResource(R.string.scan_instant_title),
                subtitle = scanCaption,
                modifier = Modifier.appearFluidly(4),
                onClick = onScan,
            )

            Spacer(Modifier.height(DS.space.section))
            FormSection(stringResource(R.string.describe_examples), Modifier.appearFluidly(5)) {
                SurfaceCard(Modifier.fillMaxWidth()) {
                    listOf(
                        R.string.describe_example_1, R.string.describe_example_2,
                        R.string.describe_example_3, R.string.describe_example_4,
                    ).map { stringResource(it) }.forEachIndexed { index, example ->
                        if (index > 0) RowDivider()
                        Row(
                            Modifier.fillMaxWidth().clickable { onText(example) }
                                .padding(horizontal = DS.space.rowPaddingH, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.FormatQuote, null, tint = c.ink4, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(example, color = c.ink2, style = DS.type.bodySmall)
                        }
                    }
                }
            }

            AnimatedVisibility(
                parsed != null,
                enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 380f)) + fadeIn(tween(220)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(140)),
            ) {
                parsed?.let {
                    Column {
                        Spacer(Modifier.height(DS.space.section))
                        GradientCard(Modifier.fillMaxWidth(), onClick = { onParsed(it) }) {
                            Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconTile(Icons.Default.AutoAwesome, c.mint, 44.dp)
                                Spacer(Modifier.width(13.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    SectionLabel(stringResource(R.string.describe_understood))
                                    Text(
                                        listOfNotNull(it.name, it.strength?.let { s -> context.getString(R.string.amount_with_unit, s.first, s.second) }).joinToString(" · "),
                                        color = c.ink, style = DS.type.rowTitle,
                                    )
                                    Text(it.doses.joinToString { d -> d.time.label(context) }, color = c.ink2, style = DS.type.captionSmall)
                                }
                                Chevron(c.mint)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────────── Step 2 · basics ───────────────────────────

@Composable
private fun BasicsStep(
    prefilled: Boolean,
    name: String, onName: (String) -> Unit, suggestions: List<CatalogEntry>, onSuggestion: (CatalogEntry) -> Unit,
    strength: String, onStrength: (String) -> Unit, unit: String, onUnit: (String) -> Unit,
    form: MedicationForm, onForm: (MedicationForm) -> Unit, instructions: String, onInstructions: (String) -> Unit,
    track: Boolean, onTrack: (Boolean) -> Unit, stock: String, onStock: (String) -> Unit, alert: String, onAlert: (String) -> Unit,
    prescriptions: List<Prescription>, associationId: String?, onAssociation: (String?) -> Unit,
) {
    val context = LocalContext.current
    val c = DS.colors
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = DS.space.gutter, end = DS.space.gutter,
            top = DS.space.screenTop, bottom = DS.space.dockClearance,
        ),
    ) {
        item {
            StepHeader(
                stringResource(R.string.basics_label), stringResource(R.string.basics_headline),
                modifier = Modifier.appearFluidly(0),
            )

            Spacer(Modifier.height(DS.space.section))
            if (prefilled) {
                Row(
                    Modifier.fillMaxWidth().appearFluidly(1).clip(DS.radius.field)
                        .background(c.mint.copy(alpha = .08f))
                        .border(1.dp, c.mint.copy(alpha = .25f), DS.radius.field)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.AutoAwesome, null, tint = c.mint, modifier = Modifier.size(13.dp))
                    Text(stringResource(R.string.scan_prefilled_banner), color = c.mint2, style = DS.type.captionSmall)
                }
                Spacer(Modifier.height(DS.space.card))
            }

            FormSection(stringResource(R.string.progress_generic_medication), Modifier.appearFluidly(2)) {
                SurfaceCard(Modifier.fillMaxWidth()) {
                    AIFilledField(prefilled && name.isNotBlank(), stringResource(R.string.scan_ai_filled)) {
                        MediTickTextField(name, onName, singleLine = true, placeholder = stringResource(R.string.basics_field_name))
                    }
                    if (suggestions.isNotEmpty() && name.length >= 2) {
                        val hits = suggestions.take(4)
                        NestedPanel(
                            stringResource(R.string.scan_matches_title),
                            pluralStringResource(R.plurals.care_medication_count, hits.size, hits.size),
                        ) {
                            hits.forEachIndexed { index, entry ->
                                SuggestionRow(
                                    formIcon(entry.form), formTint(entry.form), entry.name,
                                    entry.strengths.take(3).joinToString(" · "), entry.form.title(context), index,
                                ) { onSuggestion(entry) }
                            }
                        }
                    }
                    RowDivider()
                    AIFilledField(prefilled && strength.isNotBlank(), stringResource(R.string.scan_ai_filled_short)) {
                        MediTickTextField(
                            strength, { onStrength(filterDecimal(it)) },
                            singleLine = true, label = stringResource(R.string.basics_field_strength),
                        )
                    }
                    // The units wrap under the field rather than sitting beside
                    // it: six of them plus whatever unit an imported medication
                    // carries does not fit a single line in every language.
                    FlowRow(
                        Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        (StrengthUnit.all + unit).distinctBy { it.lowercase() }.forEach { option ->
                            SelectChip(option, unit.equals(option, ignoreCase = true), { onUnit(option) })
                        }
                    }
                }
            }

            Spacer(Modifier.height(DS.space.section))
            FormSection(stringResource(R.string.basics_section_form), Modifier.appearFluidly(3)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    MedicationForm.pickerOrder.forEach { candidate ->
                        Box {
                            SelectChip(candidate.title(context), form == candidate, { onForm(candidate) }, dot = formTint(candidate))
                            // The form the scan chose wears the sparkle, like the design.
                            if (prefilled && form == candidate) Box(
                                Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-7).dp)
                                    .size(16.dp).clip(CircleShape).background(c.mint),
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Default.AutoAwesome, null, tint = c.onMint, modifier = Modifier.size(9.dp)) }
                        }
                    }
                }
            }

            Spacer(Modifier.height(DS.space.section))
            FormSection(stringResource(R.string.care_filter_prescriptions), Modifier.appearFluidly(4)) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().clickable { menu = true }
                                .padding(horizontal = DS.space.rowPaddingH, vertical = DS.space.rowPaddingV),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconTile(Icons.Default.Description, c.cyan, 34.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                prescriptions.firstOrNull { it.id == associationId }?.name
                                    ?: stringResource(R.string.basics_no_prescription),
                                color = c.ink, style = DS.type.rowTitleSmall, modifier = Modifier.weight(1f),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Icon(Icons.Default.ExpandMore, null, tint = c.ink3, modifier = Modifier.size(18.dp))
                        }
                    }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(stringResource(R.string.basics_no_prescription)) }, { onAssociation(null); menu = false })
                        prescriptions.filter { it.effectiveStatus() == TreatmentStatus.active }.forEach { rx ->
                            DropdownMenuItem({ Text(rx.name) }, { onAssociation(rx.id); menu = false })
                        }
                    }
                }
            }

            Spacer(Modifier.height(DS.space.section))
            FormSection(stringResource(R.string.detail_supply), Modifier.appearFluidly(5)) {
                SurfaceCard(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().clickable { onTrack(!track) }
                            .padding(horizontal = DS.space.rowPaddingH, vertical = DS.space.rowPaddingV),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconTile(Icons.Default.Inventory2, c.amber, 34.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.basics_track_supply), color = c.ink, style = DS.type.rowTitleSmall)
                            Text(stringResource(R.string.basics_track_supply_sub), color = c.ink2, style = DS.type.captionSmall)
                        }
                        Spacer(Modifier.width(10.dp))
                        MTToggle(track, onTrack)
                    }
                    if (track) {
                        RowDivider()
                        val stockValue = stock.decimalOrNull() ?: 0.0
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = DS.space.rowPaddingH, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(stringResource(R.string.basics_field_stock).uppercase(), color = c.ink2, style = DS.type.kickerSmall)
                                Text(
                                    form.unitName(context, stockValue).uppercase(),
                                    color = c.ink2, style = DS.type.kickerSmall,
                                )
                            }
                            // A box of tablets is counted in handfuls, so the
                            // step is 5 — the same jump the prototype takes.
                            StepperField(
                                stock, { onStock(filterDecimal(it)) },
                                { onStock(prettyNumber(stockValue.stepped(-5.0, 0.0, 500.0))) },
                                { onStock(prettyNumber(stockValue.stepped(5.0, 0.0, 500.0))) },
                            )
                        }
                        RowDivider()
                        val alertValue = alert.decimalOrNull() ?: 0.0
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = DS.space.rowPaddingH, vertical = DS.space.rowPaddingV),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconTile(Icons.Default.NotificationsActive, c.amber, 34.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                stringResource(R.string.basics_field_alert), color = c.ink,
                                style = DS.type.rowTitleSmall, modifier = Modifier.weight(1f),
                            )
                            StepperField(
                                alert, { onAlert(filterDecimal(it)) },
                                { onAlert(prettyNumber(alertValue.stepped(-1.0, 0.0, 99.0))) },
                                { onAlert(prettyNumber(alertValue.stepped(1.0, 0.0, 99.0))) },
                                compact = true,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(DS.space.section))
            FormSection(stringResource(R.string.rx_notes), Modifier.appearFluidly(6)) {
                SurfaceCard(Modifier.fillMaxWidth()) {
                    AIFilledField(prefilled && instructions.isNotBlank(), stringResource(R.string.scan_ai_filled)) {
                        MediTickTextField(
                            instructions, onInstructions, minLines = 2, textStyle = DS.type.body,
                            placeholder = stringResource(R.string.basics_field_instructions),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Wraps a field the scan populated: an "AI FILLED" tag riding the top edge and
 * a mint outline that fades out, so the eye lands on what to verify.
 */
@Composable
private fun AIFilledField(show: Boolean, badge: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (!show) { Box(modifier) { content() }; return }
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(1600); settled = true }
    val highlight by animateColorAsState(
        if (settled) Color.Transparent else DS.colors.mint.copy(alpha = .45f),
        tween(1200), label = "aiFieldHighlight",
    )
    // The tag sits inside the field, not riding its top edge: the fields now
    // live in a clipped card, which would cut an overhanging badge in half.
    Box(modifier.border(1.5.dp, highlight, DS.radius.field)) {
        content()
        AIFilledBadge(badge, Modifier.align(Alignment.TopEnd).offset(x = (-14).dp, y = 11.dp))
    }
}

// ─────────────────────────── Step 3 · rhythm ───────────────────────────

@Composable
private fun RhythmStep(
    mode: RhythmMode, onMode: (RhythmMode) -> Unit, weekdays: Set<Int>, onWeekdays: (Set<Int>) -> Unit,
    cycleOn: Int, onCycleOn: (Int) -> Unit, cycleOff: Int, onCycleOff: (Int) -> Unit,
    dayInterval: Int, onDayInterval: (Int) -> Unit, startDate: Long, onStartDate: (Long) -> Unit,
    doses: List<FormDose>, onDoses: (List<FormDose>) -> Unit,
    amount: String, onAmount: (String) -> Unit, ongoing: Boolean, onOngoing: (Boolean) -> Unit,
    duration: Int, onDuration: (Int) -> Unit, presets: DoseTimePresets, mealTimes: MealTimes,
    repository: AppRepository,
) {
    val context = LocalContext.current
    val c = DS.colors
    var editing by remember { mutableStateOf<FormDose?>(null) }
    var showAddDose by remember { mutableStateOf(false) }
    var showMealTimes by remember { mutableStateOf(false) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = DS.space.gutter, end = DS.space.gutter,
            top = DS.space.screenTop, bottom = DS.space.dockClearance,
        ),
    ) {
        item {
            StepHeader(
                stringResource(R.string.rhythm_label), stringResource(R.string.rhythm_headline),
                modifier = Modifier.appearFluidly(0),
            )

            Spacer(Modifier.height(DS.space.section))
            FormSection(stringResource(R.string.detail_schedule), Modifier.appearFluidly(1)) {
                SurfaceCard(Modifier.fillMaxWidth()) {
                    RhythmMode.entries.forEachIndexed { index, candidate ->
                        if (index > 0) RowDivider()
                        RadioRow(
                            stringResource(candidate.title), stringResource(candidate.subtitle),
                            mode == candidate, { onMode(candidate) },
                        )
                    }
                }
            }

            if (mode == RhythmMode.SPECIFIC) {
                Spacer(Modifier.height(DS.space.card))
                SurfaceCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.rhythm_section_days).uppercase(), color = c.ink2, style = DS.type.kickerSmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            sundayFirstInitials().forEachIndexed { index, title ->
                                DayToggle(title, index + 1 in weekdays, Modifier.weight(1f)) {
                                    onWeekdays(if (index + 1 in weekdays) weekdays - (index + 1) else weekdays + (index + 1))
                                }
                            }
                        }
                    }
                }
            }

            if (mode == RhythmMode.INTERVAL) {
                Spacer(Modifier.height(DS.space.card))
                SurfaceCard(Modifier.fillMaxWidth()) {
                    // "Repeat every N days" is a placeholder, not a label — it
                    // would put a literal N on screen beside the real number.
                    StepperRow(stringResource(R.string.rhythm_section_days), dayInterval, 2..365, onDayInterval)
                }
            }

            if (mode == RhythmMode.CYCLIC) {
                Spacer(Modifier.height(DS.space.card))
                SurfaceCard(Modifier.fillMaxWidth()) {
                    StepperRow(stringResource(R.string.rhythm_days_on), cycleOn, 1..90, onCycleOn)
                    RowDivider()
                    StepperRow(stringResource(R.string.rhythm_days_off), cycleOff, 1..90, onCycleOff)
                }
            }

            if (mode != RhythmMode.AS_NEEDED) {
                Spacer(Modifier.height(DS.space.section))
                FormSection(
                    stringResource(R.string.rhythm_section_doses), Modifier.appearFluidly(2),
                    trailing = pluralStringResource(R.plurals.schedule_times_per_day, doses.size, doses.size),
                ) {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        doses.forEachIndexed { index, dose ->
                            if (index > 0) RowDivider()
                            DoseRow(
                                dose, mealTimes, canRemove = doses.size > 1,
                                onOpen = { editing = dose },
                                onAmount = { next ->
                                    onDoses(doses.map { if (it.id == dose.id) it.copy(amount = next) else it })
                                },
                                onRemove = { onDoses(doses.filterNot { it.id == dose.id }) },
                            )
                        }
                        RowDivider()
                        Row(
                            Modifier.fillMaxWidth().clickable { showAddDose = true }.padding(14.dp),
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.Add, null, tint = c.mint2, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.rhythm_add_dose), color = c.mint2, style = DS.type.rowTitleSmall)
                        }
                    }
                }

                // Only relevant once something is actually tied to a meal.
                if (doses.any { it.relation != FormMealRelation.FIXED }) {
                    Spacer(Modifier.height(DS.space.section))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        SectionLabel(stringResource(R.string.rhythm_meal_linked))
                        Spacer(Modifier.weight(1f))
                        Text(
                            stringResource(R.string.action_edit), color = c.mint2, style = DS.type.labelSmall,
                            modifier = Modifier.clip(DS.radius.pill).clickable { showMealTimes = true }
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                    Spacer(Modifier.height(DS.space.kicker))
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(R.string.rhythm_meal_auto), color = c.ink2, style = DS.type.captionSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                MealSlot.entries.forEach { slot ->
                                    StatusPill(
                                        stringResource(R.string.rhythm_meal_pill, slot.title(context), mealTimes.time(slot).label(context)),
                                        mealSlotTint(slot),
                                    )
                                }
                            }
                            Text(stringResource(R.string.rhythm_meal_synced), color = c.mint2, style = DS.type.captionSmall)
                        }
                    }
                }
            }

            if (mode == RhythmMode.AS_NEEDED) {
                Spacer(Modifier.height(DS.space.section))
                FormSection(stringResource(R.string.dose_section_amount), Modifier.appearFluidly(2)) {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        MediTickTextField(
                            amount, { onAmount(filterDecimal(it)) },
                            singleLine = true, label = stringResource(R.string.rhythm_amount_per_dose),
                        )
                    }
                }
            }

            if (mode != RhythmMode.AS_NEEDED) {
                // No "Duration" string of its own exists, so the ongoing row
                // carries the label the prototype puts in a kicker.
                Spacer(Modifier.height(DS.space.section))
                SurfaceCard(Modifier.fillMaxWidth().appearFluidly(3)) {
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            val cal = Calendar.getInstance().apply { timeInMillis = startDate }
                            android.app.DatePickerDialog(
                                context,
                                { _, y, m, d -> onStartDate(Calendar.getInstance().apply { clear(); set(y, m, d) }.timeInMillis) },
                                cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH),
                            ).show()
                        }.padding(horizontal = DS.space.rowPaddingH, vertical = DS.space.rowPaddingV),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconTile(Icons.Default.CalendarMonth, c.cyan, 34.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            stringResource(R.string.rhythm_start_date, formatMediumDate(startDate)),
                            color = c.ink, style = DS.type.rowTitleSmall, modifier = Modifier.weight(1f),
                        )
                        Chevron()
                    }
                    RowDivider()
                    Row(
                        Modifier.fillMaxWidth().clickable { onOngoing(!ongoing) }
                            .padding(horizontal = DS.space.rowPaddingH, vertical = DS.space.rowPaddingV),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.rhythm_ongoing), color = c.ink, style = DS.type.rowTitleSmall)
                            Text(
                                if (ongoing) stringResource(R.string.rhythm_no_end_date)
                                else pluralStringResource(R.plurals.rhythm_course_days, duration, duration),
                                color = c.ink2, style = DS.type.captionSmall,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        MTToggle(ongoing, onOngoing)
                    }
                    if (!ongoing) {
                        RowDivider()
                        // A slider could neither reach nor preserve the 365 the
                        // parser and an import can both produce, and dragging
                        // it rewrote a longer stored course down to its ceiling.
                        StepperRow(stringResource(R.string.rhythm_section_days), duration, 1..365, onDuration)
                    }
                }
            }

            // The promise the whole flow rests on, kept in sight at the point
            // the user hands over their prescriptions.
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Default.Shield, null, tint = c.ink3, modifier = Modifier.size(15.dp))
                Text(stringResource(R.string.onboarding_feature_private), color = c.ink2, style = DS.type.captionSmall)
            }
        }
    }

    if (showAddDose) {
        AddDoseDialog(presets, onDismiss = { showAddDose = false }) { added ->
            onDoses((doses + added).sortedBy { it.time.totalMinutes })
            showAddDose = false
        }
    }
    editing?.let { target ->
        DoseEditorDialog(
            draft = target, mealTimes = mealTimes,
            onDismiss = { editing = null },
            onSave = { updated ->
                onDoses(doses.map { if (it.id == updated.id) updated else it })
                editing = null
            },
            onRemove = {
                onDoses(doses.filterNot { it.id == target.id })
                editing = null
            },
            canRemove = doses.size > 1,
        )
    }
    if (showMealTimes) MealTimesDialog(repository, onDismiss = { showMealTimes = false })
}

/** A weekday cell: ink-filled when the day is on, hairline when it is off. */
@Composable
private fun DayToggle(label: String, on: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    val c = DS.colors
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val fill by animateColorAsState(if (on) c.ink else c.bg3, DS.motion.quick(), label = "dayFill")
    val edge by animateColorAsState(if (on) c.ink else c.line2, DS.motion.quick(), label = "dayEdge")
    val label2 by animateColorAsState(if (on) c.inkFg else c.ink2, DS.motion.quick(), label = "dayLabel")
    Box(
        modifier.height(40.dp).pressScale(interaction, PRESS_ICON)
            .clip(DS.radius.dayCell).background(fill).border(1.dp, edge, DS.radius.dayCell)
            .clickable(interaction, ripple()) { haptics.tick(); onToggle() },
        contentAlignment = Alignment.Center,
    ) { Text(label, color = label2, style = DS.type.labelSmall) }
}

/** Label on the left, a full-size stepper with a typeable figure on the right. */
@Composable
private fun StepperRow(label: String, value: Int, range: IntRange, onValue: (Int) -> Unit) {
    // The field keeps its own text because an Int cannot hold the empty string
    // the user passes through on the way from 2 to 28; it re-syncs on commit
    // and again when focus leaves, so a half-typed entry never outlives it.
    var text by remember(value) { mutableStateOf(value.toString()) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = DS.space.rowPaddingH, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = DS.colors.ink, style = DS.type.rowTitleSmall, modifier = Modifier.weight(1f))
        StepperField(
            text,
            { raw ->
                text = raw.filter(Char::isDigit).take(3)
                text.toIntOrNull()?.takeIf { it in range }?.let(onValue)
            },
            { onValue(value.stepped(-1, range)) },
            { onValue(value.stepped(1, range)) },
            onFocusLost = { text = value.toString() },
        )
    }
}

/**
 * `MTStepper` with its figure typeable. Stepping alone cannot reach a value
 * that is not congruent to the step — an imported stock of 28 could only become
 * 23 or 33, and a 28-day interval would be 26 taps — so here the number stays a
 * field, flanked by − / + the way the design draws it.
 */
@Composable
private fun StepperField(
    value: String, onValue: (String) -> Unit, onDecrement: () -> Unit, onIncrement: () -> Unit,
    modifier: Modifier = Modifier, compact: Boolean = false, onFocusLost: () -> Unit = {},
) {
    val c = DS.colors
    val haptics = rememberHaptics()
    Row(
        modifier.then(if (compact) Modifier.border(1.dp, c.line, DS.radius.pill).padding(5.dp) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 9.dp else 12.dp),
    ) {
        StepperGlyph(Icons.Default.Remove, compact, stringResource(R.string.dose_decrease)) {
            haptics.tick(); onDecrement()
        }
        BasicTextField(
            value, onValue,
            modifier = Modifier.width(if (compact) 44.dp else 72.dp)
                .onFocusChanged { if (!it.isFocused) onFocusLost() },
            textStyle = (if (compact) DS.type.labelSmall else DS.type.figureSmall)
                .copy(color = c.ink, textAlign = TextAlign.Center),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            cursorBrush = SolidColor(c.mint),
        )
        StepperGlyph(Icons.Default.Add, compact, stringResource(R.string.dose_increase)) {
            haptics.tick(); onIncrement()
        }
    }
}

/**
 * The ± disc, matching `MTStepper`'s — including the 48dp target overflowing
 * the 26dp compact disc, so the finger area grows without the hairline pill
 * drawn around it growing too.
 */
@Composable
private fun StepperGlyph(icon: ImageVector, compact: Boolean, description: String, onClick: () -> Unit) {
    val c = DS.colors
    val interaction = remember { MutableInteractionSource() }
    val diameter = if (compact) 26.dp else 34.dp
    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Box(
            Modifier.requiredSize(48.dp).clickable(interaction, null) { onClick() },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(diameter).pressScale(interaction, PRESS_ICON).clip(CircleShape)
                    .background(if (compact) c.divider2 else c.bg3)
                    .then(if (compact) Modifier else Modifier.border(1.dp, c.line3, CircleShape))
                    .indication(interaction, ripple()),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, description, tint = c.ink, modifier = Modifier.size(if (compact) 11.dp else 14.dp)) }
        }
    }
}

/**
 * The same rule `MTStepper` polices for its own bounds, for the sites whose
 * figure is a field: stepping past a bound is a no-op rather than a snap, so an
 * unbounded refill that left stock at 1090 survives a stray tap on "+".
 */
private fun Int.stepped(delta: Int, range: IntRange): Int = when {
    delta > 0 -> if (this >= range.last) this else (this + delta).coerceAtMost(range.last)
    delta < 0 -> if (this <= range.first) this else (this + delta).coerceAtLeast(range.first)
    else -> this
}

private fun Double.stepped(delta: Double, min: Double, max: Double): Double = when {
    delta > 0 -> if (this >= max) this else (this + delta).coerceAtMost(max)
    delta < 0 -> if (this <= min) this else (this + delta).coerceAtLeast(min)
    else -> this
}

/**
 * `prettyNumber` formats with the locale's decimal separator and the keyboard
 * offers it too, so a comma-locale value arrives as "1,5". Accept it and
 * normalise before parsing, as iOS does — filtering it out read one and a half
 * as fifteen.
 */
private val decimalSeparator: Char get() = DecimalFormatSymbols.getInstance().decimalSeparator

private fun filterDecimal(raw: String): String =
    raw.filter { it.isDigit() || it == '.' || it == decimalSeparator }

private fun String.decimalOrNull(): Double? = replace(decimalSeparator, '.').toDoubleOrNull()

/** One dose time: slot tile, the time, the amount, and a way to drop it. */
@Composable
private fun DoseRow(
    dose: FormDose, mealTimes: MealTimes, canRemove: Boolean,
    onOpen: () -> Unit, onAmount: (Double) -> Unit, onRemove: () -> Unit,
) {
    val c = DS.colors
    val context = LocalContext.current
    val firing = dose.firingTime(mealTimes)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen)
            .padding(start = DS.space.rowPaddingH, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(slotIconFor(firing.hour), slotTint(firing.hour), 34.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(firing.label(context), color = c.ink, style = DS.type.rowTitle)
            Text(dose.relationLabel(context), color = c.ink2, style = DS.type.captionSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        // Half-dose steps: splitting a tablet is routine.
        MTStepper(dose.amount, onAmount, step = 0.5, range = 0.5..20.0, compact = true)
        if (canRemove) {
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier.size(28.dp).pressScale(interaction, PRESS_ICON).clip(CircleShape)
                    .clickable(interaction, ripple()) { onRemove() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Close, stringResource(R.string.dose_remove), tint = c.ink4, modifier = Modifier.size(13.dp)) }
        }
    }
}

/** Meal identity, on the same day-part run as every other tinted thing. */
@Composable
private fun mealSlotTint(slot: MealSlot): Color = when (slot) {
    MealSlot.breakfast -> DS.colors.amber
    MealSlot.lunch -> DS.colors.mint
    MealSlot.dinner -> DS.colors.cyan
    MealSlot.bedtime -> DS.colors.ink2
}

/** Picks a time for a new dose: a common preset, or any time at all. */
@Composable
private fun AddDoseDialog(presets: DoseTimePresets, onDismiss: () -> Unit, onAdd: (FormDose) -> Unit) {
    val context = LocalContext.current
    val c = DS.colors
    val labels = dayPartLabels()
    AppSheet(onDismiss, stringResource(R.string.rhythm_add_dose)) {
        Text(stringResource(R.string.dose_add_hint), color = c.ink2, style = DS.type.captionSmall)
        Spacer(Modifier.height(16.dp))
        SurfaceCard(Modifier.fillMaxWidth()) {
            presets.all().forEachIndexed { index, preset ->
                if (index > 0) RowDivider()
                Row(
                    Modifier.fillMaxWidth().clickable { onAdd(FormDose(time = preset)) }
                        .padding(horizontal = DS.space.rowPaddingH, vertical = DS.space.rowPaddingV),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconTile(slotIconFor(preset.hour), slotTint(preset.hour), 34.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(labels[index], color = c.ink, style = DS.type.rowTitleSmall, modifier = Modifier.weight(1f))
                    Text(preset.label(context), color = c.ink2, style = DS.type.labelSmall)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        GhostButton(
            stringResource(R.string.dose_custom_time),
            onClick = {
                TimePickerDialog(context, { _, h, m -> onAdd(FormDose(time = TimeOfDay(h, m))) },
                    presets.morning.hour, presets.morning.minute, false).show()
            },
            Modifier.fillMaxWidth(), leading = Icons.Default.Schedule,
        )
    }
}

/** The four dose-time presets, in order. Shared with Settings. */
@Composable
internal fun dayPartLabels(): List<String> = listOf(
    stringResource(R.string.daypart_morning), stringResource(R.string.daypart_midday),
    stringResource(R.string.daypart_evening), stringResource(R.string.daypart_bedtime),
)

/** Edits one dose: how much, and whether it is a fixed time or tied to a meal. */
@Composable
private fun DoseEditorDialog(
    draft: FormDose, mealTimes: MealTimes, onDismiss: () -> Unit,
    onSave: (FormDose) -> Unit, onRemove: () -> Unit, canRemove: Boolean,
) {
    val context = LocalContext.current
    val c = DS.colors
    var working by remember(draft.id) { mutableStateOf(draft) }

    ModalBottomSheet(
        onDismissRequest = onDismiss, containerColor = c.bg3,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = DS.radius.sheet, dragHandle = { SheetDragHandle() },
        scrimColor = c.scrim,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = DS.space.gutter).padding(bottom = 30.dp).verticalScroll(rememberScrollState())) {
            SectionLabel(stringResource(R.string.dose_edit_title))
            Spacer(Modifier.height(6.dp))
            Text(working.firingTime(mealTimes).label(context), color = c.ink, style = DS.type.displaySmall)
            Spacer(Modifier.height(DS.space.section))

            SectionLabel(stringResource(R.string.dose_section_amount))
            Spacer(Modifier.height(DS.space.kicker))
            SurfaceCard(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = DS.space.rowPaddingH, vertical = 14.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Half-dose steps: splitting a tablet is routine.
                    MTStepper(
                        working.amount, { working = working.copy(amount = it) },
                        step = 0.5, range = 0.5..20.0,
                    )
                }
            }

            Spacer(Modifier.height(DS.space.section))
            SectionLabel(stringResource(R.string.dose_section_timing))
            Spacer(Modifier.height(DS.space.kicker))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                FormMealRelation.entries.forEach { option ->
                    SelectChip(stringResource(option.title), working.relation == option, { working = working.copy(relation = option) })
                }
            }

            Spacer(Modifier.height(DS.space.card))
            if (working.relation == FormMealRelation.FIXED) {
                GhostButton(
                    stringResource(R.string.dose_reminder_time, working.time.label(context)),
                    onClick = {
                        TimePickerDialog(context, { _, h, m -> working = working.copy(time = TimeOfDay(h, m)) },
                            working.time.hour, working.time.minute, false).show()
                    },
                    Modifier.fillMaxWidth(), leading = Icons.Default.Schedule,
                )
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    MealSlot.entries.forEach { slot ->
                        SelectChip(
                            slot.title(context), working.mealSlot == slot,
                            { working = working.copy(mealSlot = slot) }, dot = mealSlotTint(slot),
                        )
                    }
                }
                if (working.relation != FormMealRelation.WITH) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        pluralStringResource(
                            if (working.relation == FormMealRelation.BEFORE) R.plurals.dose_offset_before else R.plurals.dose_offset_after,
                            working.offsetMinutes, working.offsetMinutes,
                        ),
                        color = c.ink2, style = DS.type.captionSmall,
                    )
                    Slider(
                        working.offsetMinutes.toFloat(),
                        { working = working.copy(offsetMinutes = it.toInt()) },
                        valueRange = 0f..180f, steps = 35,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(
                        R.string.dose_meal_note,
                        working.mealSlot.title(context), mealTimes.time(working.mealSlot).label(context),
                    ),
                    color = c.ink3, style = DS.type.captionSmall,
                )
            }

            Spacer(Modifier.height(20.dp))
            PrimaryButton(stringResource(R.string.action_save), { onSave(working) }, Modifier.fillMaxWidth(), leading = Icons.Default.Check)
            if (canRemove) {
                Spacer(Modifier.height(10.dp))
                DangerButton(stringResource(R.string.dose_remove), onRemove, Modifier.fillMaxWidth(), leading = Icons.Default.RemoveCircle)
            }
        }
    }
}

// The parser reads free text the *user* types, so its trigger words have to
// exist in the user's language — matching only English made the whole feature
// a no-op in the other fifteen locales. Each resource is a comma-separated
// token list; the English tokens are merged back in so an English label
// ("twice daily") still parses in a non-English UI.
private fun lexicon(context: Context, @StringRes res: Int, english: List<String>): List<String> =
    (context.getString(res).lowercase().split(',').map(String::trim).filter(String::isNotEmpty) + english)
        .distinct()

private fun CharSequence.containsAny(needles: List<String>) = needles.any { it.isNotEmpty() && contains(it) }

/** Arabic-Indic and Persian digits, so "٨ صباحًا" parses like "8 am". */
private fun normalizeDigits(text: String): String = buildString(text.length) {
    for (ch in text) {
        val v = Character.digit(ch, 10)
        append(if (v in 0..9 && ch.code > 127) '0' + v else ch)
    }
}

/**
 * A number immediately before a day/week/month word: "for 7 days",
 * "pendant 2 semaines", "7日間". Every locale the app ships in puts the count
 * first, and matching the other order would read "每周2次" (twice a week) as a
 * two-week course.
 */
private fun durationDays(context: Context, text: String): Int? {
    val groups = listOf(
        lexicon(context, R.string.parse_unit_day, listOf("day", "days")) to 1,
        lexicon(context, R.string.parse_unit_week, listOf("week", "weeks")) to 7,
        lexicon(context, R.string.parse_unit_month, listOf("month", "months")) to 30,
    )
    for ((units, multiplier) in groups) {
        for (unit in units) {
            if (unit.isEmpty()) continue
            val value = Regex("(\\d{1,3})\\s*" + Regex.escape(unit)).find(text)
                ?.groupValues?.get(1)?.toIntOrNull() ?: continue
            if (value > 0) return (value * multiplier).coerceIn(1, 365)
        }
    }
    return null
}

private fun smartParse(
    context: Context, text: String, catalog: MedicationCatalog, presets: DoseTimePresets,
): ParsedDraft? {
    val clean = normalizeDigits(text.trim()); if (clean.length < 3) return null
    val words = clean.split(Regex("[\\s,]+"))
    val stop = lexicon(
        context, R.string.parse_stopwords,
        listOf("every", "each", "twice", "once", "daily", "take", "with", "before", "after",
               "morning", "night", "evening", "noon", "midday", "bed", "bedtime", "lunch",
               "dinner", "breakfast", "meal", "meals", "the", "and", "at"),
    ).toSet()
    val word = words.firstOrNull { it.length >= 3 && it.all(Char::isLetter) && it.lowercase() !in stop } ?: return null
    val entry = catalog.resolve(word)
    val name = entry?.name ?: word.replaceFirstChar(Char::uppercase)
    val strengthToken = words.firstNotNullOfOrNull(::parseStrength)
    val lower = clean.lowercase()
    val amWords = lexicon(context, R.string.parse_marker_am, listOf("am"))
    val pmWords = lexicon(context, R.string.parse_marker_pm, listOf("pm"))
    // "8pm", "8:30 pm", ja "午後8時" — the marker can lead or trail the number.
    val clockSep = "[:時时點点시]"
    val meridiemTimes = buildList {
        for ((words, isPm) in listOf(amWords to false, pmWords to true)) {
            val alt = words.filter(String::isNotEmpty).joinToString("|") { Regex.escape(it) }
            if (alt.isEmpty()) continue
            val patterns = listOf(
                Regex("(\\d{1,2})(?:$clockSep(\\d{2}))?\\s*(?:$alt)"),
                Regex("(?:$alt)\\s*(\\d{1,2})(?:$clockSep(\\d{2}))?"),
            )
            for (pattern in patterns) for (match in pattern.findAll(lower)) {
                val raw = match.groupValues[1].toIntOrNull() ?: continue
                val minute = match.groupValues[2].toIntOrNull() ?: 0
                if (raw !in 1..12 || minute !in 0..59) continue
                add(TimeOfDay(if (isPm) (raw % 12) + 12 else raw % 12, minute))
            }
        }
    }
    // Only look for bare 24-hour times when no meridiem was found, so
    // "8:30 pm" is not also read as 08:30.
    val twentyFourHour = if (meridiemTimes.isNotEmpty()) emptyList() else
        Regex("([01]?\\d|2[0-3])$clockSep([0-5]\\d)").findAll(lower).mapNotNull { match ->
            val hour = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            val minute = match.groupValues[2].toIntOrNull() ?: return@mapNotNull null
            TimeOfDay(hour, minute)
        }.toList()
    val slots = buildList {
        if (lower.containsAny(lexicon(context, R.string.parse_slot_morning, listOf("morning", "breakfast")))) add(presets.morning)
        if (lower.containsAny(lexicon(context, R.string.parse_slot_midday, listOf("noon", "midday", "lunch")))) add(presets.midday)
        if (lower.containsAny(lexicon(context, R.string.parse_slot_evening, listOf("evening", "night", "dinner")))) add(presets.evening)
        if (lower.containsAny(lexicon(context, R.string.parse_slot_bedtime, listOf("bedtime", "bed")))) add(presets.bedtime)
    }
    val twiceWords = lexicon(context, R.string.parse_twice, listOf("twice", "2x", "two times"))
    val times = (meridiemTimes + twentyFourHour + slots).distinct()
        .ifEmpty { if (lower.containsAny(twiceWords)) listOf(presets.morning, presets.evening) else listOf(presets.morning) }
    val relation = when {
        lower.containsAny(lexicon(context, R.string.parse_meal_before,
            listOf("before meal", "before food", "before breakfast", "before lunch", "before dinner"))) -> FormMealRelation.BEFORE
        lower.containsAny(lexicon(context, R.string.parse_meal_after,
            listOf("after meal", "after food", "after breakfast", "after lunch", "after dinner"))) -> FormMealRelation.AFTER
        lower.containsAny(lexicon(context, R.string.parse_meal_with,
            listOf("with meal", "with food"))) -> FormMealRelation.WITH
        else -> FormMealRelation.FIXED
    }
    val duration = durationDays(context, lower)
    // The parser reads one relation for the whole phrase; seed every dose with
    // it, then each can be retimed on its own in the editor.
    val doses = times.sorted().map { time ->
        FormDose(
            time = time,
            relation = relation,
            mealSlot = when (time.hour) {
                in 5..10 -> MealSlot.breakfast
                in 11..15 -> MealSlot.lunch
                in 16..20 -> MealSlot.dinner
                else -> MealSlot.bedtime
            },
        )
    }
    return ParsedDraft(name, strengthToken ?: entry?.strengths?.singleOrNull()?.let(::parseStrength), entry?.form, doses, duration)
}

internal fun parseStrength(raw: String): Pair<String, String>? {
    val concentration = Regex(
        """^(\d+(?:\.\d+)?)\s*(mcg|mg|g|iu)\s*/\s*(\d+(?:\.\d+)?)\s*(ml|l)$""",
        RegexOption.IGNORE_CASE,
    ).find(raw.trim())
    if (concentration != null) {
        val numerator = concentration.groupValues[2].let { if (it.equals("iu", true)) "IU" else it.lowercase() }
        val volume = concentration.groupValues[4].let { if (it.equals("ml", true)) "mL" else "L" }
        return concentration.groupValues[1] to "$numerator/${concentration.groupValues[3]} $volume"
    }
    val match = Regex("(\\d+(?:\\.\\d+)?)\\s*(mcg|mg|g|ml|iu|%)", RegexOption.IGNORE_CASE).find(raw) ?: return null
    return match.groupValues[1] to match.groupValues[2].let { if (it.equals("iu", true)) "IU" else it.lowercase() }
}

private fun initialMode(schedule: DoseSchedule?): RhythmMode = when {
    schedule == null -> RhythmMode.EVERY_DAY
    schedule.kind == ScheduleKind.asNeeded -> RhythmMode.AS_NEEDED
    schedule.dayInterval > 2 -> RhythmMode.INTERVAL
    schedule.dayInterval == 2 -> RhythmMode.EVERY_OTHER
    schedule.cycleActiveDays == 1 && schedule.cyclePauseDays == 1 -> RhythmMode.EVERY_OTHER
    schedule.cycleActiveDays != null -> RhythmMode.CYCLIC
    schedule.weekdays.isNotEmpty() -> RhythmMode.SPECIFIC
    else -> RhythmMode.EVERY_DAY
}

/** Rebuilds the editable dose list, preserving each dose's amount and relation. */
private fun initialDoses(schedule: DoseSchedule?, presets: DoseTimePresets): List<FormDose> {
    if (schedule == null) return listOf(FormDose(time = presets.morning))

    if (schedule.kind == ScheduleKind.interval) {
        // Materialise an hourly-interval schedule into concrete times so
        // editing one preserves when it actually fires.
        val drafts = buildList {
            if (schedule.intervalHours <= 0) return@buildList
            var cursor = schedule.intervalStart.totalMinutes
            while (cursor <= schedule.intervalEnd.totalMinutes && size < 12) {
                add(FormDose(time = TimeOfDay(cursor / 60, cursor % 60), amount = schedule.amountPerDose))
                cursor += schedule.intervalHours * 60
            }
        }
        return drafts.ifEmpty { listOf(FormDose(time = presets.morning)) }
    }

    val drafts = schedule.resolvedDoses.map { spec ->
        val anchor = spec.anchor
        FormDose(
            time = spec.time,
            amount = spec.amount,
            relation = when (anchor?.relation) {
                MealRelation.before -> FormMealRelation.BEFORE
                MealRelation.with -> FormMealRelation.WITH
                MealRelation.after -> FormMealRelation.AFTER
                null -> FormMealRelation.FIXED
            },
            mealSlot = anchor?.slot ?: MealSlot.breakfast,
            offsetMinutes = anchor?.offsetMinutes?.coerceAtLeast(0) ?: 30,
        )
    }
    return drafts.ifEmpty { listOf(FormDose(time = presets.morning)) }
}

private fun buildSchedule(
    mode: RhythmMode, weekdays: Set<Int>, on: Int, off: Int, intervalDays: Int,
    doses: List<FormDose>, amount: Double, ongoing: Boolean, duration: Int, start: Long,
    mealTimes: MealTimes,
): DoseSchedule {
    val end = if (ongoing) null else DoseEngine.addDays(start, duration)
    val cycle = when (mode) { RhythmMode.CYCLIC -> on to off; else -> null }
    val cadence = when (mode) { RhythmMode.EVERY_OTHER -> 2; RhythmMode.INTERVAL -> intervalDays.coerceAtLeast(2); else -> 1 }
    val days = if (mode == RhythmMode.SPECIFIC) weekdays else emptySet()

    val base = DoseSchedule(
        weekdays = days, dayInterval = cadence,
        cycleActiveDays = cycle?.first, cyclePauseDays = cycle?.second,
        startDate = start, endDate = end, amountPerDose = amount,
    )
    if (mode == RhythmMode.AS_NEEDED) {
        return base.copy(kind = ScheduleKind.asNeeded, doses = emptyList(), endDate = null)
    }

    // Two doses resolving to the same minute would collide on one occurrence
    // key, so keep the first of each.
    val seen = mutableSetOf<Int>()
    val specs = doses.mapNotNull { draft ->
        val time = draft.firingTime(mealTimes)
        if (!seen.add(time.totalMinutes)) return@mapNotNull null
        DoseSpec(amount = draft.amount.coerceAtLeast(0.25), time = time, anchor = draft.anchor)
    }
    return base.copy(kind = ScheduleKind.fixedTimes).withDoses(specs, mealTimes)
}
