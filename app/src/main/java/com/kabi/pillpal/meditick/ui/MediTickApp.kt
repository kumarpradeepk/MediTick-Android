@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.kabi.pillpal.meditick.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import com.kabi.pillpal.meditick.R
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kabi.pillpal.meditick.billing.BillingManager
import com.kabi.pillpal.meditick.data.AppRepository
import com.kabi.pillpal.meditick.data.SettingsStore
import com.kabi.pillpal.meditick.ui.components.*
import com.kabi.pillpal.meditick.ui.screens.*
import com.kabi.pillpal.meditick.ui.theme.DS

private sealed interface Route {
    data object Main : Route
    data class MedicationForm(
        val editingId: String? = null,
        val prescriptionId: String? = null,
        /** Opens Instant Scan straight away instead of the describe step. */
        val startWithScan: Boolean = false,
    ) : Route
    data class MedicationDetail(val id: String) : Route
    data class PrescriptionDetail(val id: String) : Route
    data object Paywall : Route
}

private enum class MainTab(@StringRes val title: Int, val selected: ImageVector, val idle: ImageVector) {
    TODAY(R.string.tab_today, Icons.Filled.Home, Icons.Outlined.Home),
    CARE(R.string.tab_treatments, Icons.Filled.Medication, Icons.Outlined.Medication),
    PROGRESS(R.string.tab_progress, Icons.Filled.BarChart, Icons.Outlined.BarChart),
    SETTINGS(R.string.tab_settings, Icons.Filled.Tune, Icons.Outlined.Tune),
}

@Composable
fun MediTickApp(
    repository: AppRepository, settings: SettingsStore, billing: BillingManager,
    requestNotificationPermission: () -> Unit,
) {
    if (!settings.hasCompletedOnboarding) {
        OnboardingScreen(onFinished = { settings.completeOnboarding(); requestNotificationPermission() })
        return
    }

    val routes = remember { mutableStateListOf<Route>(Route.Main) }
    var tabName by rememberSaveable { mutableStateOf(MainTab.TODAY.name) }
    val navigate: (Route) -> Unit = { routes += it }
    val back = { if (routes.size > 1) routes.removeAt(routes.lastIndex) }
    BackHandler(enabled = routes.size > 1, onBack = back)

    // Pushed screens slide in from the right; popping fades the old screen
    // out over the one beneath — the same push/pop grammar as iOS.
    AnimatedContent(
        targetState = routes.last() to routes.size,
        transitionSpec = {
            val push = targetState.second >= initialState.second
            if (push) {
                (slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = 380f)) { it / 4 } + fadeIn(tween(200))) togetherWith
                    fadeOut(tween(180))
            } else {
                fadeIn(tween(200)) togetherWith
                    (slideOutHorizontally(spring(dampingRatio = 0.9f, stiffness = 380f)) { it / 4 } + fadeOut(tween(180)))
            }
        },
        label = "routes",
    ) { (current, _) ->
        // Each pushed route assembles once, on arrival.
        Box(Modifier.fillMaxSize()) { ScreenEntrance {
            when (current) {
                Route.Main -> MainShell(
                    repository, settings, billing, navigate, requestNotificationPermission,
                    tab = MainTab.valueOf(tabName),
                    onTabSelected = { tabName = it.name },
                )
                is Route.MedicationForm -> MedicationFormScreen(
                    repository = repository, editingId = current.editingId, prescriptionId = current.prescriptionId,
                    isPro = billing.isPro,
                    aiScanIdentity = billing.scanIdentity,
                    onClose = back, onSaved = back,
                    onShowPaywall = { navigate(Route.Paywall) },
                    startWithScan = current.startWithScan,
                )
                is Route.MedicationDetail -> MedicationDetailScreen(
                    repository, current.id, onBack = back,
                    onEdit = { navigate(Route.MedicationForm(editingId = current.id)) },
                )
                is Route.PrescriptionDetail -> PrescriptionDetailScreen(
                    repository, current.id, billing.isPro, onBack = back,
                    onMedication = { navigate(Route.MedicationDetail(it)) },
                    onAddMedication = {
                        if (billing.isPro || repository.activeMedications.isEmpty()) navigate(Route.MedicationForm(prescriptionId = current.id))
                        else navigate(Route.Paywall)
                    },
                )
                Route.Paywall -> PaywallScreen(billing, onClose = back)
            }
        } }
    }
}

@Composable
private fun MainShell(
    repository: AppRepository, settings: SettingsStore, billing: BillingManager,
    navigate: (Route) -> Unit, requestNotificationPermission: () -> Unit,
    tab: MainTab, onTabSelected: (MainTab) -> Unit,
) {
    var showAddChoice by remember { mutableStateOf(false) }
    var showPrescriptionEditor by remember { mutableStateOf(false) }

    // One door to the add flow so the paywall gate can never be bypassed by a
    // new entry point — Today's card, the Add New sheet and the dock share it.
    fun openAddMedication(withScan: Boolean) {
        showAddChoice = false
        if (billing.isPro || repository.activeMedications.isEmpty()) {
            navigate(Route.MedicationForm(startWithScan = withScan))
        } else {
            navigate(Route.Paywall)
        }
    }
    Box(Modifier.fillMaxSize()) {
        // Tabs cross-fade with a gentle upward settle instead of snapping.
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                (fadeIn(tween(220)) + androidx.compose.animation.slideInVertically(tween(260)) { it / 30 }) togetherWith
                    fadeOut(tween(140))
            },
            label = "tabs",
        ) { active -> ScreenEntrance {
            when (active) {
                MainTab.TODAY -> TodayScreen(repository,
                    onAdd = { showAddChoice = true },
                    onMedication = { navigate(Route.MedicationDetail(it)) },
                    onInstantScan = { openAddMedication(true) },
                )
                MainTab.CARE -> CareScreen(repository,
                    onAddMedication = { prescriptionId ->
                        if (billing.isPro || repository.activeMedications.isEmpty()) navigate(Route.MedicationForm(prescriptionId = prescriptionId))
                        else navigate(Route.Paywall)
                    },
                    onMedication = { navigate(Route.MedicationDetail(it)) },
                    onPrescription = { navigate(Route.PrescriptionDetail(it)) },
                )
                MainTab.PROGRESS -> ProgressScreen(repository, settings, billing.isPro,
                    onRequirePro = { navigate(Route.Paywall) })
                MainTab.SETTINGS -> SettingsScreen(repository, settings, billing,
                    onShowPaywall = { navigate(Route.Paywall) }, requestNotificationPermission = requestNotificationPermission)
            }
        } }
        Dock(
            selected = tab, onSelect = onTabSelected,
            onAdd = { showAddChoice = true },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        ToastHost()
    }
    if (showAddChoice) ModalBottomSheet(
        onDismissRequest = { showAddChoice = false }, containerColor = DS.colors.bg3,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = DS.radius.sheet, dragHandle = { SheetDragHandle() }, scrimColor = DS.colors.scrim,
    ) {
        ScreenEntrance { Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 30.dp)) {
            Text(stringResource(R.string.add_sheet_title), style = DS.type.sheetTitle, color = DS.colors.ink, modifier = Modifier.appearFluidly(0))
            Spacer(Modifier.height(15.dp))
            InstantScanCard(
                title = stringResource(R.string.scan_instant_title),
                subtitle = stringResource(R.string.scan_local_identifying),
                modifier = Modifier.appearFluidly(1),
                radius = 22.dp, borderWidth = 1.dp,
            ) { openAddMedication(true) }
            Spacer(Modifier.height(9.dp))
            AddChoiceRow(Icons.Default.Description, DS.colors.cyan, stringResource(R.string.add_sheet_prescription), stringResource(R.string.add_sheet_prescription_sub), Modifier.appearFluidly(2)) {
                showAddChoice = false; showPrescriptionEditor = true
            }
            Spacer(Modifier.height(9.dp))
            AddChoiceRow(Icons.Default.Medication, DS.colors.amber, stringResource(R.string.add_sheet_medication), stringResource(R.string.add_sheet_medication_sub), Modifier.appearFluidly(3)) {
                openAddMedication(false)
            }
        } }
    }
    if (showPrescriptionEditor) PrescriptionEditor(null, { showPrescriptionEditor = false }) { value, _ ->
        repository.addPrescription(value); showPrescriptionEditor = false
    }
}

@Composable
private fun AddChoiceRow(
    icon: ImageVector, tint: androidx.compose.ui.graphics.Color, title: String, subtitle: String,
    modifier: Modifier = Modifier, onClick: () -> Unit,
) {
    GlassCard(modifier.fillMaxWidth(), radius = 22.dp, onClick = onClick, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, tint, 42.dp); Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = DS.type.rowTitleSmall, color = DS.colors.ink)
                Text(subtitle, color = DS.colors.ink2, style = DS.type.captionSmall)
            }
            Chevron()
        }
    }
}

private val DOCK_HEIGHT = 72.dp
private val DOCK_INSET = 8.dp
private val FAB_SIZE = 56.dp
private val FAB_MARGIN = 7.dp
private val LOZENGE_WIDTH = 48.dp

/**
 * The floating dock. Its one moving part is the ink lozenge, which slides
 * behind the active tab's icon rather than fading in place — that single
 * continuous element is what tells you the tabs are one row and not four
 * separate buttons.
 */
@Composable
private fun Dock(selected: MainTab, onSelect: (MainTab) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val c = DS.colors
    val haptics = rememberHaptics()
    val addInteraction = remember { MutableInteractionSource() }
    val addPressed by addInteraction.collectIsPressedAsState()
    // The plus turns a quarter as it is pressed — the same gesture that opens
    // the sheet also previews the "close" affordance it will become.
    val addRotation by animateFloatAsState(
        if (addPressed) 90f else 0f, DS.motion.sprung(), label = "fabTurn",
    )

    BoxWithConstraints(
        modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp).navigationBarsPadding()
            .fillMaxWidth().height(DOCK_HEIGHT)
            .shadow(20.dp, DS.radius.dock, ambientColor = c.ink.copy(.28f), spotColor = c.ink.copy(.28f))
            .clip(DS.radius.dock).background(c.dockBg)
            .border(1.dp, c.line, DS.radius.dock),
    ) {
        // Four equal tab slots with the FAB spliced between the second and third.
        val slotWidth = (maxWidth - DOCK_INSET * 2 - FAB_SIZE - FAB_MARGIN * 2) / 4
        val order = listOf(MainTab.TODAY, MainTab.CARE, MainTab.PROGRESS, MainTab.SETTINGS)
        fun centerOf(index: Int): Dp {
            val before = if (index < 2) 0.dp else FAB_SIZE + FAB_MARGIN * 2
            return DOCK_INSET + before + slotWidth * (index + 0.5f)
        }
        val lozengeLeft by animateDpAsState(
            centerOf(order.indexOf(selected)) - LOZENGE_WIDTH / 2,
            DS.motion.sprung(), label = "dockLozenge",
        )
        Box(
            Modifier.offset(x = lozengeLeft, y = 14.dp)
                .size(LOZENGE_WIDTH, 26.dp)
                .clip(RoundedCornerShape(12.dp)).background(c.ink),
        )
        Row(
            Modifier.fillMaxSize().padding(horizontal = DOCK_INSET),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DockItem(MainTab.TODAY, selected, onSelect, Modifier.weight(1f))
            DockItem(MainTab.CARE, selected, onSelect, Modifier.weight(1f))
            Box(
                Modifier.padding(horizontal = FAB_MARGIN).size(FAB_SIZE)
                    .pressScale(addInteraction, PRESS_ICON)
                    .graphicsLayer { rotationZ = addRotation }
                    .shadow(14.dp, DS.radius.fab, ambientColor = c.mint.copy(.6f), spotColor = c.mint.copy(.6f))
                    .clip(DS.radius.fab).background(c.mint)
                    .clickable(addInteraction, ripple(color = c.onMint)) { haptics.tap(); onAdd() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Add, stringResource(R.string.add_sheet_medication), tint = c.onMint, modifier = Modifier.size(24.dp)) }
            DockItem(MainTab.PROGRESS, selected, onSelect, Modifier.weight(1f))
            DockItem(MainTab.SETTINGS, selected, onSelect, Modifier.weight(1f))
        }
    }
}

@Composable
private fun DockItem(item: MainTab, selected: MainTab, onSelect: (MainTab) -> Unit, modifier: Modifier) {
    val active = item == selected
    val c = DS.colors
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    // Only the tints cross-fade; the lozenge behind supplies the movement.
    val iconTint by androidx.compose.animation.animateColorAsState(
        if (active) c.inkFg else c.ink2, DS.motion.normal(), label = "dockIconTint",
    )
    val labelTint by androidx.compose.animation.animateColorAsState(
        if (active) c.ink else c.ink3, DS.motion.normal(), label = "dockLabelTint",
    )
    Column(
        modifier.fillMaxHeight().pressScale(interaction, 0.94f)
            .clickable(interaction, indication = null) { if (!active) { haptics.tick(); onSelect(item) } },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.height(26.dp), contentAlignment = Alignment.Center) {
            Icon(
                if (active) item.selected else item.idle, stringResource(item.title),
                tint = iconTint, modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.height(5.dp))
        Text(stringResource(item.title), style = DS.type.tab, color = labelTint)
    }
}
