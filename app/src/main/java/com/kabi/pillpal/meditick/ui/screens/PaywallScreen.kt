package com.kabi.pillpal.meditick.ui.screens

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import com.kabi.pillpal.meditick.R
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kabi.pillpal.meditick.billing.BillingManager
import com.kabi.pillpal.meditick.billing.BillingPlan
import com.kabi.pillpal.meditick.ui.components.*
import com.kabi.pillpal.meditick.ui.theme.DS

@Composable
fun PaywallScreen(billing: BillingManager, onClose: () -> Unit) {
    val activity = LocalActivity.current
    var selectedId by remember { mutableStateOf("yearly") }
    val selected = billing.plans.firstOrNull { it.id == selectedId } ?: billing.plans.firstOrNull()
    LaunchedEffect(billing.isPro) { if (billing.isPro) onClose() }
    ScreenBackground {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = DS.space.gutter).screenIn(),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = DS.space.row), horizontalArrangement = Arrangement.End) {
                RoundIconButton(Icons.Default.Close, stringResource(R.string.action_close), onClose)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Spacer(Modifier.height(DS.space.section))
                SectionLabel(stringResource(R.string.paywall_title), Modifier.appearFluidly(0), color = DS.colors.mint2)
                Spacer(Modifier.height(DS.space.row))
                Text(
                    stringResource(R.string.paywall_headline), style = DS.type.display,
                    color = DS.colors.ink, modifier = Modifier.appearFluidly(1),
                )
                Spacer(Modifier.height(DS.space.section))
                Feature(stringResource(R.string.paywall_feature_alerts), 2)
                Feature(stringResource(R.string.paywall_feature_follow_ups), 3)
                Feature(stringResource(R.string.paywall_feature_unlimited), 4)
                Feature(stringResource(R.string.paywall_feature_insights), 5)
                Spacer(Modifier.height(DS.space.section))
            }
            if (billing.plans.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().appearFluidly(6),
                    horizontalArrangement = Arrangement.spacedBy(DS.space.row),
                ) {
                    billing.plans.forEach { PlanCard(it, it.id == (selected?.id ?: selectedId), { selectedId = it.id }, Modifier.weight(1f)) }
                }
            } else {
                GlassCard(Modifier.fillMaxWidth(), radius = 22.dp, contentPadding = PaddingValues(15.dp)) {
                    Text(if (billing.isLoading) stringResource(R.string.paywall_loading)
                        else billing.lastMessage ?: stringResource(R.string.paywall_unavailable),
                        color = DS.colors.ink2, style = DS.type.bodySmall,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
            Spacer(Modifier.height(14.dp))
            PrimaryButton(if (selected == null) stringResource(R.string.action_try_again) else stringResource(R.string.paywall_upgrade), {
                if (selected != null && activity != null) billing.purchase(activity, selected) else billing.refresh()
            }, Modifier.fillMaxWidth().appearFluidly(7), enabled = !billing.isLoading)
            selected?.let { Text(if (it.id == "lifetime") stringResource(R.string.paywall_lifetime_note) else stringResource(R.string.paywall_renew_note),
                color = DS.colors.ink3, style = DS.type.captionSmall, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 9.dp)) }
            Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), horizontalArrangement = Arrangement.Center) {
                TextButton({ billing.restore() }) { Text(stringResource(R.string.paywall_restore), color = DS.colors.ink2, style = DS.type.captionSmall) }
            }
        }
    }
}

/**
 * A benefit: a small accent disc and a plain line. No icon tile — the tile is
 * the app's "this is a category" shape, and here every row means the same thing.
 */
@Composable private fun Feature(text: String, index: Int) {
    Row(
        Modifier.fillMaxWidth().appearFluidly(index).padding(vertical = DS.space.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(DS.colors.mint.copy(.11f)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.Check, null, tint = DS.colors.mint, modifier = Modifier.size(12.dp)) }
        Spacer(Modifier.width(11.dp))
        Text(text, color = DS.colors.ink, style = DS.type.bodySmall)
    }
}

/**
 * One plan. Selection is carried by the border alone — a filled card would
 * make the chosen plan compete with the ink CTA directly beneath it.
 */
@Composable private fun PlanCard(plan: BillingPlan, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val c = DS.colors
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    val border by animateColorAsState(if (selected) c.mint else c.line2, DS.motion.quick(), label = "planBorder")
    val fill by animateColorAsState(if (selected) c.mint.copy(.07f) else c.bg3, DS.motion.quick(), label = "planFill")
    Column(
        modifier.pressScale(interaction, PRESS_CONTROL)
            .clip(DS.radius.small).background(fill)
            .border(1.5.dp, border, DS.radius.small)
            .clickable(interaction, ripple()) { haptics.tick(); onClick() }
            .padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(plan.title.uppercase(), color = c.ink2, style = DS.type.kickerSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // Three plans share a row where the prototype had two, and a formatted
        // price can be anything from "$5" to "US$ 1 499,00" — so the display
        // size is a ceiling the line shrinks from rather than a fixed size.
        BasicText(
            plan.price, style = DS.type.figureSmall.copy(color = c.ink), maxLines = 1,
            autoSize = TextAutoSize.StepBased(
                minFontSize = DS.type.labelSmall.fontSize,
                maxFontSize = DS.type.figureSmall.fontSize,
            ),
        )
        // "Best value" is the only note that promises a saving, so it is the
        // only one allowed the accent.
        Text(
            plan.subtitle, style = DS.type.captionSmall,
            color = if (plan.id == "yearly") c.mint2 else c.ink3,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}
