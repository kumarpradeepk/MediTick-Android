@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.kabi.pillpal.meditick.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import com.kabi.pillpal.meditick.R
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.kabi.pillpal.meditick.AppLinks
import com.kabi.pillpal.meditick.LocaleSupport
import com.kabi.pillpal.meditick.ReleaseNotes
import com.kabi.pillpal.meditick.billing.BillingManager
import com.kabi.pillpal.meditick.BuildConfig
import com.kabi.pillpal.meditick.data.*
import com.kabi.pillpal.meditick.model.*
import com.kabi.pillpal.meditick.notifications.NotificationScheduler
import com.kabi.pillpal.meditick.ui.components.*
import com.kabi.pillpal.meditick.ui.theme.DS

@Composable
fun SettingsScreen(
    repository: AppRepository, settings: SettingsStore, billing: BillingManager,
    onShowPaywall: () -> Unit, requestNotificationPermission: () -> Unit,
) {
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    fun openMail(subject: String) {
        val uri = Uri.parse("mailto:tinkersmithstudio@gmail.com?subject=${Uri.encode(subject)}")
        runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, uri)) }
    }
    /** Opens an external destination; a missing browser must never crash Settings. */
    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { message = context.getString(R.string.settings_msg_link_failed) }
    }
    var showAppearance by remember { mutableStateOf(false) }
    var showMeals by remember { mutableStateOf(false) }
    var showPresets by remember { mutableStateOf(false) }
    var showLanguage by remember { mutableStateOf(false) }
    var showSound by remember { mutableStateOf(false) }
    var showWhatsNew by remember { mutableStateOf(false) }
    var infoDialog by remember { mutableStateOf<String?>(null) }
    var confirmErase by remember { mutableStateOf(false) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { runCatching { context.contentResolver.openOutputStream(it)?.bufferedWriter()?.use { writer -> writer.write(repository.exportJson()) } }
            .onSuccess { message = context.getString(R.string.settings_msg_exported) }
            .onFailure { message = context.getString(R.string.settings_msg_export_failed) } }
    }
    fun runImport(uri: Uri) {
        val ok = runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader -> repository.importJson(reader.readText()) } ?: false }.getOrDefault(false)
        message = if (ok) context.resources.getQuantityString(
            R.plurals.settings_msg_restored, repository.medications.size, repository.medications.size,
        ) else context.getString(R.string.settings_msg_bad_backup)
    }
    // An import replaces the whole dataset and there is no undo and no device
    // backup (`allowBackup="false"`), so the file is held unread until the user
    // has been told, in counts, exactly what it is about to overwrite.
    var pendingImport by remember { mutableStateOf<Uri?>(null) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pendingImport = uri
    }
    // Nothing else in the app can tell a user their reminders are switched off,
    // so the status row re-reads the permission every time Settings comes forward.
    val lifecycleOwner = LocalLifecycleOwner.current
    var notificationsEnabled by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // The scheduler drops a Pro tone to Standard once the entitlement lapses, so
    // the row names what will actually play rather than the stored choice.
    val audibleSound = if (billing.isPro) settings.alertSound
        else NotificationScheduler.effectiveSound(context, settings)
    ScreenBackground {
        LazyColumn(
            Modifier.fillMaxSize().screenIn(),
            contentPadding = PaddingValues(
                start = DS.space.gutter, end = DS.space.gutter,
                top = DS.space.screenTop, bottom = DS.space.dockClearance,
            ),
        ) {
            item {
                Spacer(Modifier.statusBarsPadding().height(1.dp))
                Text(
                    stringResource(R.string.settings_title), style = DS.type.display, color = DS.colors.ink,
                    modifier = Modifier.padding(bottom = 20.dp).appearFluidly(0),
                )
            }
            item { ProBanner(billing.isPro, onShowPaywall) }
            item { SettingsGroup(stringResource(R.string.settings_group_pro), 2) {
                SettingsRow(Icons.Default.Redeem, DS.colors.mint, stringResource(R.string.settings_redeem), stringResource(R.string.settings_redeem_sub),
                    onClick = { open("https://play.google.com/redeem") })
                RowDivider(); SettingsRow(Icons.Default.Group, DS.colors.cyan, stringResource(R.string.settings_join_community), stringResource(R.string.settings_join_community_sub),
                    onClick = { open(AppLinks.FACEBOOK_GROUP) })
            } }
            item { SettingsGroup(stringResource(R.string.settings_group_preferences), 3) {
                SettingsRow(if (settings.appearance == AppearanceMode.LIGHT) Icons.Default.LightMode else Icons.Default.DarkMode, DS.colors.mint,
                    stringResource(R.string.settings_appearance),
                    stringResource(
                        R.string.settings_appearance_summary,
                        stringResource(appearanceTitleRes(settings.appearance)),
                        stringResource(accentTitleRes(settings.accent)),
                    ),
                    onClick = { showAppearance = true })
                RowDivider(); SettingsRow(Icons.Default.Restaurant, DS.colors.amber, stringResource(R.string.settings_meal_times), stringResource(R.string.settings_meal_times_sub),
                    onClick = { if (billing.isPro) showMeals = true else onShowPaywall() }) { if (billing.isPro) Chevron() else StatusPill(stringResource(R.string.badge_pro), DS.colors.mint) }
                RowDivider(); SettingsRow(Icons.Default.Widgets, DS.colors.cyan, stringResource(R.string.settings_widgets), stringResource(R.string.settings_widgets_sub), onClick = { infoDialog = "widgets" })
                RowDivider(); SettingsRow(Icons.Default.Schedule, DS.colors.mint, stringResource(R.string.settings_dose_presets), stringResource(R.string.settings_dose_presets_sub), onClick = { showPresets = true })
                RowDivider(); SettingsRow(Icons.Default.Language, DS.colors.mint, stringResource(R.string.settings_language), stringResource(languageTitleRes(settings.languageTag)), onClick = { showLanguage = true })
                RowDivider(); SettingsRow(Icons.Default.Translate, DS.colors.ink2, stringResource(R.string.settings_system_language), stringResource(R.string.settings_system_language_sub), onClick = {
                    val intent = if (android.os.Build.VERSION.SDK_INT >= 33) Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.parse("package:${context.packageName}")) else Intent(Settings.ACTION_LOCALE_SETTINGS)
                    runCatching { context.startActivity(intent) }
                })
                RowDivider(); SettingsRow(Icons.Default.TouchApp, DS.colors.ink2, stringResource(R.string.settings_haptics), stringResource(R.string.settings_haptics_sub)) { MTToggle(settings.hapticsEnabled, settings::setHaptics) }
            } }
            item { SettingsGroup(stringResource(R.string.settings_group_notifications), 4) {
                SettingsRow(Icons.Default.Notifications, DS.colors.mint, stringResource(R.string.settings_notif_permission), stringResource(R.string.settings_notif_permission_sub), onClick = requestNotificationPermission)
                // Amber, not coral: blocked notifications are the same "attention"
                // the refill warning below carries — a state to act on, not a miss
                // that has already happened.
                RowDivider(); SettingsRow(
                    if (notificationsEnabled) Icons.Default.Settings else Icons.Default.NotificationsOff,
                    if (notificationsEnabled) DS.colors.cyan else DS.colors.amber,
                    stringResource(R.string.settings_notif_status),
                    stringResource(if (notificationsEnabled) R.string.settings_notif_status_sub else R.string.settings_notif_status_off_sub),
                    onClick = {
                        val intent = if (android.os.Build.VERSION.SDK_INT >= 26) {
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        } else {
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                        }
                        runCatching { context.startActivity(intent) }
                    },
                ) { if (notificationsEnabled) Chevron() else StatusPill(stringResource(R.string.settings_notif_status_off_badge), DS.colors.amber) }
                RowDivider(); SettingsRow(Icons.Default.NotificationAdd, DS.colors.cyan, stringResource(R.string.settings_dose_reminders), stringResource(R.string.settings_dose_reminders_sub)) { MTToggle(settings.remindersEnabled, onCheckedChange = {
                    settings.setReminders(it); if (it) requestNotificationPermission(); NotificationScheduler.scheduleAll(context)
                }) }
                RowDivider(); SettingsRow(Icons.Default.Alarm, DS.colors.amber, stringResource(R.string.settings_follow_up), stringResource(R.string.settings_follow_up_sub),
                    onClick = if (billing.isPro) null else onShowPaywall) {
                    if (billing.isPro) MTToggle(settings.followUpEnabled, onCheckedChange = { settings.setFollowUp(it); NotificationScheduler.scheduleAll(context) }) else StatusPill(stringResource(R.string.badge_pro), DS.colors.mint)
                }
                if (billing.isPro && settings.followUpEnabled) {
                    RowDivider(); SettingsRow(Icons.Default.Timer, DS.colors.amber, stringResource(R.string.settings_follow_up_delay), pluralStringResource(R.plurals.settings_minutes, settings.nudgeDelayMinutes, settings.nudgeDelayMinutes), onClick = null) {
                        var expanded by remember { mutableStateOf(false) }; Box {
                            TextButton({ expanded = true }) { Text(stringResource(R.string.settings_minutes_short, settings.nudgeDelayMinutes), style = DS.type.labelSmall, color = DS.colors.ink) }
                            DropdownMenu(expanded, { expanded = false }) { listOf(5, 10, 15, 30, 60).forEach { minutes -> DropdownMenuItem({ Text(stringResource(R.string.settings_minutes_short, minutes), style = DS.type.body, color = DS.colors.ink) }, { settings.setNudgeDelay(minutes); expanded = false; NotificationScheduler.scheduleAll(context) }) } }
                        }
                    }
                }
                RowDivider(); SettingsRow(Icons.Default.VisibilityOff, DS.colors.ink2, stringResource(R.string.settings_hide_names), stringResource(R.string.settings_hide_names_sub)) {
                    MTToggle(settings.hideMedicationNames, onCheckedChange = { settings.updateHideMedicationNames(it); NotificationScheduler.scheduleAll(context) })
                }
                RowDivider(); SettingsRow(Icons.Default.MusicNote, DS.colors.cyan, stringResource(R.string.settings_alert_sound), stringResource(alertSoundTitleRes(audibleSound)), onClick = { showSound = true })
                RowDivider(); SettingsRow(Icons.Default.PriorityHigh, DS.colors.ink2, stringResource(R.string.settings_urgent), stringResource(R.string.settings_urgent_sub)) { MTToggle(settings.timeSensitiveEnabled, { settings.setTimeSensitive(it); NotificationScheduler.scheduleAll(context) }) }
                if (android.os.Build.VERSION.SDK_INT >= 31) { RowDivider(); SettingsRow(Icons.Default.AlarmOn, DS.colors.amber, stringResource(R.string.settings_exact_alarm), stringResource(R.string.settings_exact_alarm_sub), onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))) } }) }
                // Amber, not coral: a refill warning is "attention", the same
                // meaning low stock carries everywhere else in the redesign.
                RowDivider(); SettingsRow(Icons.Default.Inventory2, DS.colors.amber, stringResource(R.string.settings_refill_reminders), stringResource(R.string.settings_refill_reminders_sub)) { MTToggle(settings.refillRemindersEnabled, onCheckedChange = { settings.setRefillReminders(it); NotificationScheduler.scheduleAll(context) }) }
            } }
            item { SettingsGroup(stringResource(R.string.settings_group_data), 5) {
                SettingsRow(Icons.Default.UploadFile, DS.colors.mint, stringResource(R.string.settings_export), stringResource(R.string.settings_export_sub), onClick = { exporter.launch("MediTick-backup.json") })
                RowDivider(); SettingsRow(Icons.Default.Download, DS.colors.cyan, stringResource(R.string.settings_import), stringResource(R.string.settings_import_sub), onClick = { importer.launch(arrayOf("application/json", "text/json", "text/plain")) })
                RowDivider(); SettingsRow(Icons.Default.Delete, DS.colors.coral, stringResource(R.string.settings_erase), stringResource(R.string.settings_erase_sub), onClick = { confirmErase = true })
            } }
            item { Box(Modifier.padding(top = DS.space.section).appearFluidly(6)) { CommunityCard(onOpen = ::open) } }
            item { SettingsGroup(stringResource(R.string.settings_group_community), 7) {
                SettingsRow(Icons.Default.BugReport, DS.colors.cyan, stringResource(R.string.settings_feedback), stringResource(R.string.settings_feedback_sub), onClick = { openMail(context.getString(R.string.mail_subject_bug)) })
                RowDivider(); SettingsRow(Icons.Default.Lightbulb, DS.colors.mint, stringResource(R.string.settings_feature_request), stringResource(R.string.settings_feature_request_sub), onClick = { openMail(context.getString(R.string.mail_subject_feature)) })
                RowDivider(); SettingsRow(Icons.Default.Star, DS.colors.amber, stringResource(R.string.settings_review), onClick = {
                    val uri = Uri.parse("market://details?id=${context.packageName}"); runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                })
                RowDivider(); SettingsRow(Icons.Default.Share, DS.colors.cyan, stringResource(R.string.settings_share), onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, context.getString(R.string.settings_share_text))
                    context.startActivity(Intent.createChooser(send, context.getString(R.string.settings_share)))
                })
            } }
            item { SettingsGroup(stringResource(R.string.settings_group_about), 8) {
                if (AppLinks.isConfigured(AppLinks.WEBSITE)) {
                    SettingsRow(Icons.Default.Public, DS.colors.cyan, stringResource(R.string.settings_website), onClick = { open(AppLinks.WEBSITE) }); RowDivider()
                }
                if (AppLinks.isConfigured(AppLinks.THREADS)) {
                    SettingsRow(Icons.Default.AlternateEmail, DS.colors.cyan, stringResource(R.string.brand_threads), onClick = { open(AppLinks.THREADS) }); RowDivider()
                }
                if (AppLinks.isConfigured(AppLinks.INSTAGRAM)) {
                    SettingsRow(Icons.Default.PhotoCamera, DS.colors.cyan, stringResource(R.string.brand_instagram), onClick = { open(AppLinks.INSTAGRAM) }); RowDivider()
                }
                SettingsRow(Icons.Default.NewReleases, DS.colors.mint, stringResource(R.string.settings_whats_new), stringResource(R.string.settings_whats_new_sub, BuildConfig.VERSION_NAME), onClick = { showWhatsNew = true })
                RowDivider(); SettingsRow(Icons.Default.PrivacyTip, DS.colors.ink2, stringResource(R.string.settings_privacy), stringResource(R.string.settings_privacy_sub),
                    onClick = { if (AppLinks.isConfigured(AppLinks.PRIVACY_POLICY)) open(AppLinks.PRIVACY_POLICY) else infoDialog = "privacy" })
                RowDivider(); SettingsRow(Icons.Default.Gavel, DS.colors.ink2, stringResource(R.string.settings_terms), stringResource(R.string.settings_terms_sub),
                    onClick = { if (AppLinks.isConfigured(AppLinks.TERMS_OF_SERVICE)) open(AppLinks.TERMS_OF_SERVICE) else infoDialog = "terms" })
                RowDivider(); SettingsRow(Icons.Default.Info, DS.colors.ink2, stringResource(R.string.settings_about), stringResource(R.string.settings_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toString()), onClick = { infoDialog = "about" })
            } }
            item {
                // The footer is the prototype's two centred lines: who made this
                // and which build, then the standing disclaimer.
                Column(
                    Modifier.fillMaxWidth().padding(top = DS.space.section),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(DS.space.tight),
                ) {
                    Text(
                        AppLinks.TAGLINE + " · " + stringResource(R.string.settings_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toString()),
                        color = DS.colors.ink2, style = DS.type.captionSmall, textAlign = TextAlign.Center,
                    )
                    Text(
                        stringResource(R.string.settings_disclaimer), color = DS.colors.ink2,
                        style = DS.type.captionSmall, textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
    if (showAppearance) AppearanceDialog(settings) { showAppearance = false }
    if (showMeals) MealTimesDialog(repository, onDismiss = { showMeals = false })
    if (showPresets) DoseTimePresetsDialog(settings, onDismiss = { showPresets = false })
    if (confirmErase) ConfirmSheet(
        title = stringResource(R.string.settings_erase_title), body = stringResource(R.string.settings_erase_body),
        confirmText = stringResource(R.string.settings_erase), destructive = true,
        cancelText = stringResource(R.string.action_cancel),
        onConfirm = { repository.eraseAll(); confirmErase = false }, onDismiss = { confirmErase = false },
    )
    pendingImport?.let { uri ->
        ConfirmSheet(
            title = stringResource(R.string.settings_import_confirm_title),
            body = stringResource(
                R.string.settings_import_confirm_body,
                pluralStringResource(R.plurals.settings_import_confirm_medications, repository.medications.size, repository.medications.size),
                pluralStringResource(R.plurals.settings_import_confirm_logs, repository.logs.size, repository.logs.size),
            ),
            confirmText = stringResource(R.string.settings_import_confirm_action), destructive = true,
            cancelText = stringResource(R.string.action_cancel), icon = Icons.Default.Download,
            onConfirm = { pendingImport = null; runImport(uri) }, onDismiss = { pendingImport = null },
        )
    }
    message?.let {
        InfoSheet(stringResource(R.string.app_name), it, stringResource(R.string.action_ok), onDismiss = { message = null },
            icon = Icons.Default.Info, tint = DS.colors.cyan)
    }
    if (showLanguage) LanguageDialog(settings) { showLanguage = false }
    if (showSound) ReminderSoundDialog(settings, audibleSound, billing.isPro, onShowPaywall) { showSound = false }
    if (showWhatsNew) WhatsNewDialog { showWhatsNew = false }
    infoDialog?.let { kind ->
        val (title, copy) = when (kind) {
            "widgets" -> stringResource(R.string.info_widgets_title) to stringResource(R.string.info_widgets_body)
            "privacy" -> stringResource(R.string.info_privacy_title) to stringResource(R.string.info_privacy_body)
            "terms" -> stringResource(R.string.info_terms_title) to stringResource(R.string.info_terms_body)
            else -> stringResource(R.string.settings_about) to
                stringResource(R.string.info_about_body, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toString())
        }
        InfoSheet(title, copy, stringResource(R.string.action_done), onDismiss = { infoDialog = null },
            icon = when (kind) {
                "widgets" -> Icons.Default.Widgets
                "privacy" -> Icons.Default.PrivacyTip
                "terms" -> Icons.Default.Gavel
                else -> Icons.Default.Info
            }, tint = DS.colors.cyan)
    }
}

/**
 * The one card at the top of Settings. Off Pro it is the screen's only filled
 * surface — ink, so the upgrade reads as the page's single commitment; on Pro
 * it steps back to a green wash that states a fact rather than asking for one.
 */
@Composable
private fun ProBanner(isPro: Boolean, onShowPaywall: () -> Unit) {
    val c = DS.colors
    if (isPro) {
        GradientCard(Modifier.fillMaxWidth().appearFluidly(1), wash = CardWash.Green, radius = 28.dp) {
            Row(Modifier.padding(DS.space.cardPadding - 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(DS.radius.iconTile(44.dp)).background(c.mint),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.Check, null, tint = c.onMint, modifier = Modifier.size(20.dp)) }
                Spacer(Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.settings_pro_active), color = c.ink, style = DS.type.rowTitle)
                    Text(stringResource(R.string.settings_pro_thanks), color = c.ink2, style = DS.type.captionSmall)
                }
            }
        }
    } else {
        val interaction = remember { MutableInteractionSource() }
        val haptics = rememberHaptics()
        Row(
            Modifier.fillMaxWidth().appearFluidly(1)
                .pressScale(interaction, PRESS_CARD)
                .shadow(16.dp, DS.radius.card, ambientColor = c.ink.copy(.5f), spotColor = c.ink.copy(.5f))
                .clip(DS.radius.card).background(c.ink)
                .clickable(interaction, ripple(color = c.inkFg)) { haptics.tap(); onShowPaywall() }
                .padding(19.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // IconTile derives its wash and ring from the icon's tint, which
            // disappears on an ink fill — on-ink translucency instead.
            Box(
                Modifier.size(44.dp).clip(DS.radius.iconTile(44.dp)).background(c.onInkWash)
                    .border(1.dp, c.onInkLine, DS.radius.iconTile(44.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.AutoAwesome, null, tint = c.mint, modifier = Modifier.size(19.dp)) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(stringResource(R.string.settings_unlock_pro), color = c.inkFg, style = DS.type.rowTitle)
                Text(stringResource(R.string.settings_unlock_pro_sub), color = c.inkFg2, style = DS.type.captionSmall)
            }
            Spacer(Modifier.width(10.dp))
            Chevron(tint = c.inkFg3)
        }
    }
}

/**
 * Human name for a stored BCP-47 tag; "system" follows the device.
 *
 * Every name but "System" is an autonym and is deliberately *not* translated:
 * someone hunting for their own language scans for "Français", not "French".
 */
@StringRes internal fun languageTitleRes(tag: String): Int = when (tag) {
    LocaleSupport.SYSTEM -> R.string.settings_language_system
    "en" -> R.string.lang_en
    "ar" -> R.string.lang_ar
    "da" -> R.string.lang_da
    "de" -> R.string.lang_de
    "es" -> R.string.lang_es
    "fr" -> R.string.lang_fr
    "it" -> R.string.lang_it
    "ja" -> R.string.lang_ja
    "ko" -> R.string.lang_ko
    "nb" -> R.string.lang_nb
    "nl" -> R.string.lang_nl
    "pt-BR" -> R.string.lang_pt_br
    "ru" -> R.string.lang_ru
    "sv" -> R.string.lang_sv
    "vi" -> R.string.lang_vi
    "zh-Hans" -> R.string.lang_zh_hans
    "zh-Hant" -> R.string.lang_zh_hant
    else -> R.string.settings_language_system
}

/**
 * The languages MediTick ships translated, in the same order as iOS so the
 * two pickers read identically. Anything added here needs a matching
 * `values-<tag>` folder *and* an entry in `res/xml/locales_config.xml`.
 */
internal val supportedLanguageTags = listOf(
    LocaleSupport.SYSTEM, "en", "ar", "da", "de", "es", "fr", "it", "ja", "ko",
    "nb", "nl", "pt-BR", "ru", "sv", "vi", "zh-Hans", "zh-Hant",
)

@StringRes internal fun alertSoundTitleRes(sound: AlertSound): Int = when (sound) {
    AlertSound.STANDARD -> R.string.sound_standard
    AlertSound.CHIME -> R.string.sound_chime
    AlertSound.BELL -> R.string.sound_bell
    AlertSound.URGENT -> R.string.sound_urgent
    AlertSound.SILENT -> R.string.sound_silent
}

@StringRes internal fun appearanceTitleRes(mode: AppearanceMode): Int = when (mode) {
    AppearanceMode.SYSTEM -> R.string.appearance_auto
    AppearanceMode.LIGHT -> R.string.appearance_daylight
    AppearanceMode.DARK -> R.string.appearance_midnight
}

@StringRes internal fun accentTitleRes(accent: AccentId): Int = when (accent) {
    AccentId.AURORA -> R.string.accent_aurora
    AccentId.OCEAN -> R.string.accent_ocean
    AccentId.ORCHID -> R.string.accent_orchid
    AccentId.EMBER -> R.string.accent_ember
}

/** Chime, Bell and Urgent are part of Pro. */
internal fun alertSoundRequiresPro(sound: AlertSound): Boolean =
    sound == AlertSound.CHIME || sound == AlertSound.BELL || sound == AlertSound.URGENT

/** The community card: an invitation plus the two places conversations happen. */
@Composable
private fun CommunityCard(onOpen: (String) -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(DS.space.cardPadding)) {
        Text(stringResource(R.string.settings_community_title), color = DS.colors.ink, style = DS.type.title)
        Spacer(Modifier.height(DS.space.tight))
        Text(stringResource(R.string.settings_community_body), color = DS.colors.ink2, style = DS.type.bodySmall)
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(DS.space.row)) {
            if (AppLinks.isConfigured(AppLinks.FACEBOOK_GROUP)) {
                PrimaryButton(stringResource(R.string.brand_facebook), { onOpen(AppLinks.FACEBOOK_GROUP) }, Modifier.weight(1f))
            }
            if (AppLinks.isConfigured(AppLinks.REDDIT)) {
                GhostButton(stringResource(R.string.brand_reddit), { onOpen(AppLinks.REDDIT) }, Modifier.weight(1f))
            }
        }
    }
}

/** In-app language override; iOS and Android offer the same eight. */
@Composable
private fun LanguageDialog(settings: SettingsStore, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AppSheet(onDismiss, title = stringResource(R.string.settings_language)) {
        SurfaceCard(Modifier.fillMaxWidth().weight(1f, fill = false), radius = 24.dp) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                supportedLanguageTags.forEachIndexed { index, tag ->
                    if (index > 0) RowDivider()
                    val active = settings.languageTag == tag
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                settings.updateLanguageTag(tag)
                                applyAppLocale(context, tag)
                                onDismiss()
                            }
                            .padding(horizontal = DS.space.rowPaddingH, vertical = DS.space.rowPaddingV),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(languageTitleRes(tag)),
                            color = if (active) DS.colors.mint2 else DS.colors.ink,
                            style = DS.type.rowTitleSmall)
                        Spacer(Modifier.weight(1f))
                        if (active) Icon(Icons.Default.Check, null, tint = DS.colors.mint, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

/**
 * Records the choice with the system where the platform supports it, then
 * recreates the Activity so every string re-resolves immediately.
 */
private fun applyAppLocale(context: android.content.Context, tag: String) {
    LocaleSupport.apply(context, tag)
    (context as? android.app.Activity)?.recreate()
}

/**
 * Reminder sound picker: tapping previews, and the choice only applies once
 * saved, so browsing never silently changes what a reminder sounds like.
 */
@Composable
private fun ReminderSoundDialog(
    settings: SettingsStore,
    /** What reminders currently play, which off Pro is not what is stored. */
    current: AlertSound,
    isPro: Boolean,
    onShowPaywall: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var pending by remember { mutableStateOf(current) }

    AppSheet(onDismiss, title = stringResource(R.string.settings_sound_title)) {
        SurfaceCard(Modifier.fillMaxWidth(), radius = 24.dp) {
            AlertSound.entries.forEachIndexed { index, sound ->
                if (index > 0) RowDivider()
                val locked = alertSoundRequiresPro(sound) && !isPro
                Row(
                    Modifier.fillMaxWidth()
                        .clickable {
                            if (locked) onShowPaywall() else {
                                pending = sound
                                NotificationScheduler.previewSound(context, sound)
                            }
                        }
                        .padding(horizontal = DS.space.rowPaddingH, vertical = DS.space.rowPaddingV),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(alertSoundTitleRes(sound)),
                        color = if (pending == sound && !locked) DS.colors.mint2 else DS.colors.ink, style = DS.type.rowTitleSmall)
                    Spacer(Modifier.weight(1f))
                    when {
                        locked -> StatusPill(stringResource(R.string.badge_pro), DS.colors.mint)
                        pending == sound -> Icon(Icons.Default.Check, null, tint = DS.colors.mint, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(DS.space.kicker))
        Text(stringResource(R.string.settings_sound_hint), color = DS.colors.ink2, style = DS.type.captionSmall)
        Spacer(Modifier.height(18.dp))
        PrimaryButton(
            stringResource(R.string.action_save),
            onClick = {
                settings.updateAlertSound(pending)
                // Channels are immutable once created, so the scheduler
                // rebuilds them under a new id before re-queuing.
                NotificationScheduler.scheduleAll(context)
                onDismiss()
            },
            Modifier.fillMaxWidth(),
            // Compared against what plays, not what is stored: a lapsed Pro choice
            // is left on disk so re-subscribing restores it.
            enabled = pending != current,
        )
    }
}

/** The in-app changelog. */
@Composable
private fun WhatsNewDialog(onDismiss: () -> Unit) {
    AppSheet(onDismiss, title = stringResource(R.string.settings_whats_new)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            ReleaseNotes.entries.forEach { entry ->
                Text(
                    listOfNotNull(stringResource(entry.version), entry.date.ifBlank { null }).joinToString(" · ").uppercase(),
                    color = DS.colors.ink2, style = DS.type.kicker,
                )
                Spacer(Modifier.height(DS.space.tight))
                Text(stringResource(entry.lead), color = DS.colors.ink, style = DS.type.body)
                Spacer(Modifier.height(DS.space.row))
                entry.bullets.forEach { bullet ->
                    Text("• " + stringResource(bullet), color = DS.colors.ink2, style = DS.type.bodySmall)
                    Spacer(Modifier.height(DS.space.tight))
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

/** A kicker over one rounded container of rows — the redesign's group idiom. */
@Composable
private fun SettingsGroup(label: String, index: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(top = DS.space.section).appearFluidly(index)) {
        SectionLabel(label, Modifier.padding(start = 2.dp, bottom = DS.space.kicker))
        SurfaceCard(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun AppearanceDialog(settings: SettingsStore, onDismiss: () -> Unit) {
    AppSheet(onDismiss, title = stringResource(R.string.settings_appearance)) {
        SectionLabel(stringResource(R.string.settings_appearance_mode)); Spacer(Modifier.height(DS.space.row))
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { AppearanceMode.entries.forEach { SelectChip(stringResource(appearanceTitleRes(it)), settings.appearance == it, { settings.updateAppearance(it) }) } }
        Spacer(Modifier.height(DS.space.section)); SectionLabel(stringResource(R.string.settings_appearance_accent)); Spacer(Modifier.height(DS.space.row))
        Column(verticalArrangement = Arrangement.spacedBy(DS.space.row)) { AccentId.entries.forEach { accent ->
            val active = settings.accent == accent
            GlassCard(Modifier.fillMaxWidth(), radius = 18.dp, onClick = { settings.updateAccent(accent) }, contentPadding = PaddingValues(13.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(34.dp).clip(RoundedCornerShape(12.dp)).background(accentBrush(accent))); Spacer(Modifier.width(11.dp))
                    Text(stringResource(accentTitleRes(accent)), color = DS.colors.ink, style = DS.type.rowTitleSmall, modifier = Modifier.weight(1f))
                    Icon(if (active) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null,
                        tint = if (active) DS.colors.mint else DS.colors.ink4, modifier = Modifier.size(20.dp))
                }
            }
        } }
        Spacer(Modifier.height(18.dp))
        PrimaryButton(stringResource(R.string.action_done), onDismiss, Modifier.fillMaxWidth())
    }
}

private fun accentBrush(accent: AccentId) = androidx.compose.ui.graphics.Brush.linearGradient(when (accent) {
    AccentId.AURORA -> listOf(androidx.compose.ui.graphics.Color(0xFF8CF5BE), androidx.compose.ui.graphics.Color(0xFF54D8F5))
    AccentId.OCEAN -> listOf(androidx.compose.ui.graphics.Color(0xFF7ECDFF), androidx.compose.ui.graphics.Color(0xFF94A0FF))
    AccentId.ORCHID -> listOf(androidx.compose.ui.graphics.Color(0xFFCDABFF), androidx.compose.ui.graphics.Color(0xFFFF9CD8))
    AccentId.EMBER -> listOf(androidx.compose.ui.graphics.Color(0xFFFFC670), androidx.compose.ui.graphics.Color(0xFFFF8577))
})

@Composable
internal fun MealTimesDialog(repository: AppRepository, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var times by remember { mutableStateOf(repository.mealTimes) }
    AppSheet(onDismiss, title = stringResource(R.string.settings_meal_times)) {
        SurfaceCard(Modifier.fillMaxWidth(), radius = 24.dp) {
            MealSlot.entries.forEachIndexed { index, slot ->
                if (index > 0) RowDivider()
                val time = times.time(slot)
                // The meal rows carry the same day-part run as the timeline:
                // a slot's tint is a function of when it falls, not of its name.
                SettingsRow(
                    slotIconFor(time.hour), slotTint(time.hour), slot.title(context),
                    onClick = {
                        android.app.TimePickerDialog(context, { _, h, m -> times = times.withTime(slot, TimeOfDay(h, m)) }, time.hour, time.minute, false).show()
                    },
                ) { TimePill(time.label(context)) }
            }
        }
        Spacer(Modifier.height(18.dp))
        PrimaryButton(stringResource(R.string.action_save), { repository.setMealTimes(times); onDismiss() }, Modifier.fillMaxWidth())
    }
}

/** A time as a tappable-looking hairline capsule, the prototype's meal-row trailing. */
@Composable
private fun TimePill(text: String) {
    Box(
        Modifier.clip(DS.radius.pill).border(1.dp, DS.colors.line3, DS.radius.pill)
            .padding(horizontal = 13.dp, vertical = 7.dp),
    ) { Text(text, color = DS.colors.ink, style = DS.type.labelSmall) }
}

@Composable
private fun DoseTimePresetsDialog(settings: SettingsStore, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val labels = dayPartLabels()
    AppSheet(onDismiss, title = stringResource(R.string.settings_dose_presets)) {
        SurfaceCard(Modifier.fillMaxWidth(), radius = 24.dp) {
            settings.doseTimePresets.all().forEachIndexed { index, time ->
                if (index > 0) RowDivider()
                SettingsRow(
                    slotIconFor(time.hour), slotTint(time.hour), labels[index],
                    onClick = {
                        android.app.TimePickerDialog(context, { _, hour, minute -> settings.setDoseTimePreset(index, TimeOfDay(hour, minute)) }, time.hour, time.minute, false).show()
                    },
                ) { TimePill(time.label(context)) }
            }
        }
        Spacer(Modifier.height(DS.space.card))
        GhostButton(stringResource(R.string.settings_dose_presets_restore), { settings.restoreDoseTimePresets() }, Modifier.fillMaxWidth(), leading = Icons.Default.Restore)
        Spacer(Modifier.height(DS.space.kicker))
        PrimaryButton(stringResource(R.string.action_done), onDismiss, Modifier.fillMaxWidth())
    }
}
