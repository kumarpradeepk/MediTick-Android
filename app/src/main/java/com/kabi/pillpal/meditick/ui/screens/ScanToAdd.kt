@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.camera.core.ExperimentalGetImage::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.kabi.pillpal.meditick.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.kabi.pillpal.meditick.R
import com.kabi.pillpal.meditick.BuildConfig
import com.kabi.pillpal.meditick.billing.AIScanPurchaseIdentity
import com.kabi.pillpal.meditick.data.CatalogEntry
import com.kabi.pillpal.meditick.data.MedicationCatalog
import com.kabi.pillpal.meditick.model.MedicationForm
import com.kabi.pillpal.meditick.ui.components.*
import com.kabi.pillpal.meditick.ui.theme.DS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

// Temporary, scanner-only Pro bypass for local testing. BuildConfig.DEBUG
// makes this false in every release build even if the block is left in place.
internal object ScanDebugOptions {
    val forceProAccess: Boolean = BuildConfig.DEBUG // TEMP: replace with false before committing.
}

/** Keeps image-based AI dormant while on-device OCR remains available. */
internal object ScanFeatures {
    @Volatile
    var aiScanEnabled: Boolean = false
        private set
}

//
// "Scan to Add" — point the camera at a medicine label and MediTick
// identifies the medication, mirroring the iOS ScanToAdd feature:
//  1. On-device OCR (ML Kit) fuzzy-matched against the bundled catalog —
//     free, offline, nothing leaves the device.
//  2. Pro sends one downsampled label frame through the MediTick backend to
//     Claude vision. The backend owns the model key and subscription quota.
//

// MARK: - Candidate model

data class ScanCandidate(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    /** Secondary line, e.g. the brand alias that matched ("NyQuil"). */
    val detail: String? = null,
    /** Raw strength text as read from the label, e.g. "500 mg" or "1.4 %". */
    val strengthText: String? = null,
    val form: MedicationForm? = null,
    /** 0…1 — how sure the matcher is. */
    val confidence: Double,
    val source: Source,
    val category: String? = null,
    val note: String? = null,
) {
    enum class Source { CATALOG, RXNORM, AI }
}

// MARK: - Matching engine (pure, unit-testable — the twin of iOS ScanEngine)

object ScanEngine {

    /** Words that appear on packaging but never help identify the medication. */
    private val noiseWords = setOf(
        "tablets", "tablet", "capsules", "capsule", "caplets", "caplet",
        "softgels", "softgel", "liquid", "syrup", "oral", "solution",
        "suspension", "spray", "drops", "cream", "ointment", "gel",
        "relief", "severe", "extra", "strength", "maximum", "max", "fast",
        "acting", "rapid", "release", "extended", "daily", "nighttime",
        "daytime", "adult", "children", "childrens", "original", "value",
        "pack", "count", "net", "contents", "warning", "warnings", "keep",
        "out", "reach", "directions", "dosage", "use", "uses",
        "active", "ingredient", "ingredients", "each", "contains", "per",
        "the", "and", "for", "with", "new", "free",
    )

    /** Keyword → medication form, checked against the whole recognized text. */
    private val formKeywords = listOf(
        "tablet" to MedicationForm.tablet, "caplet" to MedicationForm.tablet,
        "capsule" to MedicationForm.capsule, "softgel" to MedicationForm.capsule,
        "syrup" to MedicationForm.liquid, "liquid" to MedicationForm.liquid,
        "solution" to MedicationForm.liquid, "suspension" to MedicationForm.liquid,
        "elixir" to MedicationForm.liquid,
        "spray" to MedicationForm.spray,
        "drops" to MedicationForm.drops, "drop" to MedicationForm.drops,
        "cream" to MedicationForm.cream, "ointment" to MedicationForm.cream,
        "gel" to MedicationForm.cream, "lotion" to MedicationForm.cream,
        "inhaler" to MedicationForm.inhaler, "inhalation" to MedicationForm.inhaler,
        "injection" to MedicationForm.injection, "injectable" to MedicationForm.injection,
        "patch" to MedicationForm.patch,
        "powder" to MedicationForm.powder, "sachet" to MedicationForm.powder,
    )

    // Lookahead instead of \b so "%" terminates a match and "g" can't begin
    // one inside "gel"/"gels".
    private val strengthRegex = Regex("""([0-9]+(?:[.,][0-9]+)?)\s*(mg|mcg|g|ml|iu|%)(?![a-z%])""", RegexOption.IGNORE_CASE)

    /** Extracts every strength-looking value ("500 mg", "1.4%", "1000IU"). */
    fun strengths(text: String): List<String> {
        val results = mutableListOf<String>()
        for (match in strengthRegex.findAll(text)) {
            val value = match.groupValues[1].replace(',', '.')
            var unit = match.groupValues[2].lowercase()
            if (unit == "iu") unit = "IU"
            val strength = "$value $unit"
            if (strength !in results) results.add(strength)
        }
        return results
    }

    /** Detects the medication form named on the label, if any. */
    fun formIn(text: String): MedicationForm? {
        val lowered = text.lowercase()
        return formKeywords.firstOrNull { lowered.contains(it.first) }?.second
    }

    /** Ranks catalog entries against the recognized label text. */
    fun candidates(lines: List<String>, entries: List<CatalogEntry>, limit: Int = 4): List<ScanCandidate> {
        val joined = lines.joinToString(" ")
        if (joined.isBlank()) return emptyList()

        val textTokens = tokens(joined)
        if (textTokens.isEmpty()) return emptyList()
        val labelStrengths = strengths(joined)
        val labelForm = formIn(joined)

        data class Scored(val entry: CatalogEntry, val score: Double, val matchedAlias: String?)

        val scored = mutableListOf<Scored>()
        for (entry in entries) {
            var best = matchScore(entry.name, textTokens)
            var alias: String? = null
            for (a in entry.aliases) {
                val s = matchScore(a, textTokens)
                if (s > best) { best = s; alias = a }
            }
            if (best >= 0.55) scored.add(Scored(entry, best, alias))
        }
        scored.sortByDescending { it.score }

        return scored.take(limit).map { hit ->
            // Prefer a strength that this entry is actually sold in.
            val strength = labelStrengths.firstOrNull { raw ->
                hit.entry.strengths.any { normalizedStrength(it) == normalizedStrength(raw) }
            } ?: labelStrengths.firstOrNull()
            ScanCandidate(
                name = hit.entry.name,
                detail = hit.matchedAlias,
                strengthText = strength,
                form = labelForm ?: hit.entry.form,
                confidence = hit.score,
                source = ScanCandidate.Source.CATALOG,
            )
        }
    }

    /**
     * A short, name-like query string for online fallback lookups: the most
     * promising alphabetic tokens plus the first strength found.
     */
    fun onlineQuery(lines: List<String>): String {
        val joined = lines.joinToString(" ")
        val meaningful = tokens(joined)
            .filter { it.length >= 4 && it !in noiseWords && it.toDoubleOrNull() == null }
            .take(5)
        var query = meaningful.joinToString(" ")
        strengths(joined).firstOrNull()?.let { query += " $it" }
        return query.take(120)
    }

    // MARK: Internals

    private fun tokens(text: String): List<String> =
        text.lowercase().split(Regex("""[^\p{L}\p{N}.%]+""")).filter { it.length >= 2 }

    /**
     * Fraction (0…1) of the candidate name's significant tokens found in the
     * label text, weighted by token length so "acetaminophen" counts for
     * more than "pm". Tokens tolerate one OCR typo.
     */
    private fun matchScore(candidate: String, textTokens: List<String>): Double {
        val candidateTokens = tokens(candidate).filter { it !in noiseWords }
        if (candidateTokens.isEmpty()) return 0.0

        var matchedWeight = 0.0
        var totalWeight = 0.0
        for (token in candidateTokens) {
            val weight = token.length.toDouble()
            totalWeight += weight
            if (textTokens.any { tokensMatch(it, token) }) matchedWeight += weight
        }
        // Very short names ("Zinc") need a full match to count at all.
        val score = matchedWeight / totalWeight
        if (candidateTokens.size == 1 && candidateTokens[0].length <= 4 && score < 1.0) return 0.0
        return score
    }

    private fun tokensMatch(a: String, b: String): Boolean {
        if (a == b) return true
        // Prefix match covers truncated OCR reads of long names.
        if (b.length >= 6 && a.length >= 5 && (b.startsWith(a) || a.startsWith(b))) return true
        // One edit of slack for OCR misreads on longer tokens.
        if (b.length >= 5 && abs(a.length - b.length) <= 1) return editDistanceAtMostOne(a, b)
        return false
    }

    private fun editDistanceAtMostOne(a: String, b: String): Boolean {
        if (abs(a.length - b.length) > 1) return false
        var i = 0; var j = 0; var edits = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) { i++; j++; continue }
            edits++
            if (edits > 1) return false
            when {
                a.length == b.length -> { i++; j++ }
                a.length > b.length -> i++
                else -> j++
            }
        }
        edits += (a.length - i) + (b.length - j)
        return edits <= 1
    }

    private fun normalizedStrength(raw: String): String =
        raw.lowercase().replace(" ", "").replace(",", ".")
}

// MARK: - RxNorm fallback (free NLM web service, text only)

object RxNormService {

    /**
     * Looks up the recognized text against RxNorm's approximate-match
     * service. Free, no API key, US drug names. Fails soft: any network or
     * parsing problem returns an empty list.
     */
    suspend fun approximateMatches(query: String, maxEntries: Int = 4): List<ScanCandidate> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        runCatching {
            val url = URL(
                "https://rxnav.nlm.nih.gov/REST/approximateTerm.json?term=" +
                    URLEncoder.encode(query, "UTF-8") + "&maxEntries=${maxEntries * 3}&option=1",
            )
            val connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = 8000
            connection.readTimeout = 8000
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            if (connection.responseCode != 200) return@runCatching emptyList()

            val raw = JSONObject(body).optJSONObject("approximateGroup")?.optJSONArray("candidate")
                ?: return@runCatching emptyList()
            val seen = mutableSetOf<String>()
            val results = mutableListOf<ScanCandidate>()
            for (index in 0 until raw.length()) {
                val candidate = raw.optJSONObject(index) ?: continue
                val name = candidate.optString("name")
                if (name.isEmpty() || !seen.add(name.lowercase())) continue
                val score = candidate.optString("score").toDoubleOrNull() ?: 0.0
                results.add(ScanCandidate(
                    name = name,
                    strengthText = ScanEngine.strengths(name).firstOrNull(),
                    form = ScanEngine.formIn(name),
                    confidence = minOf(score / 100, 1.0) * 0.75,
                    source = ScanCandidate.Source.RXNORM,
                ))
                if (results.size == maxEntries) break
            }
            results
        }.getOrDefault(emptyList())
    }
}

// MARK: - Server-backed Claude vision recognition (Pro)

object AIScanService {
    val isAvailable: Boolean
        get() = BuildConfig.AI_SCAN_ENDPOINT.isNotBlank() && BuildConfig.AI_SCAN_CLIENT_TOKEN.isNotBlank()

    data class Usage(val used: Int, val limit: Int, val remaining: Int, val resetsAt: String?)
    data class Result(val candidates: List<ScanCandidate>, val usage: Usage?)
    class QuotaException(val usage: Usage?) : Exception()
    class ScanException : Exception()

    suspend fun analyze(
        image: ByteArray,
        hintText: String,
        purchaseIdentity: AIScanPurchaseIdentity,
    ): Result = withContext(Dispatchers.IO) {
        if (!isAvailable) throw ScanException()
        val connection = URL(BuildConfig.AI_SCAN_ENDPOINT).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 12_000
            connection.readTimeout = 30_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Authorization", "Bearer ${BuildConfig.AI_SCAN_CLIENT_TOKEN}")
            val body = JSONObject()
                .put("image_base64", Base64.encodeToString(image, Base64.NO_WRAP))
                .put("media_type", "image/jpeg")
                .put("hint_text", hintText.take(1500))
                .put("identity", purchaseIdentity.putInto(JSONObject()))
                .toString()
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

            val status = connection.responseCode
            val responseText = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            val root = runCatching { JSONObject(responseText) }.getOrNull()
            val usage = root?.optJSONObject("usage")?.let(::parseUsage)
            if (status == 429) throw QuotaException(usage)
            if (status != 200 || root == null) throw ScanException()

            val raw = root.optJSONArray("candidates") ?: JSONArray()
            val candidates = buildList {
                for (index in 0 until minOf(raw.length(), 3)) {
                    val item = raw.optJSONObject(index) ?: continue
                    val name = item.optString("name").trim()
                    if (name.isEmpty()) continue
                    val generic = item.optString("generic").trim().ifEmpty { null }
                    val form = MedicationForm.entries.firstOrNull { it.name == item.optString("form").lowercase() }
                    add(ScanCandidate(
                        name = name,
                        detail = generic?.takeUnless { it.equals(name, ignoreCase = true) },
                        strengthText = item.optString("strength").trim().ifEmpty { null },
                        form = form ?: MedicationForm.other,
                        confidence = item.optDouble("confidence", .9).coerceIn(0.0, 1.0),
                        source = ScanCandidate.Source.AI,
                        category = item.optString("category").trim().ifEmpty { null },
                        note = item.optString("note").trim().ifEmpty { null },
                    ))
                }
            }
            Result(candidates, usage)
        } finally {
            connection.disconnect()
        }
    }

    private fun parseUsage(raw: JSONObject) = Usage(
        used = raw.optInt("used"),
        limit = raw.optInt("limit", 30),
        remaining = raw.optInt("remaining"),
        resetsAt = raw.optString("resets_at").takeIf { it.isNotEmpty() && it != "null" },
    )
}

private fun compressedScanImage(file: File): ByteArray? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > 1400) sample *= 2
    val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    return ByteArrayOutputStream().use { output ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 72, output)
        bitmap.recycle()
        output.toByteArray()
    }
}

// MARK: - Free on-device scan metering (Pro AI quota is enforced server-side)

object ScanQuota {
    const val FREE_SCANS = 3
    /** The lifetime allowance attached to a server-verified Pro purchase. */
    const val AI_SCANS = 100
    private const val USED_KEY = "freeScansUsed"
    private const val AI_REMAINING_KEY = "aiScansRemaining"
    private const val AI_QUOTA_VERSION_KEY = "aiQuotaVersion"

    private fun prefs(context: Context) = context.getSharedPreferences("meditick.scan", Context.MODE_PRIVATE)

    fun remainingFree(context: Context): Int = maxOf(FREE_SCANS - prefs(context).getInt(USED_KEY, 0), 0)

    fun canStart(context: Context, isPro: Boolean): Boolean = isPro || remainingFree(context) > 0

    /**
     * A scan is "spent" only when the user accepts a match — retries and
     * abandoned scans stay free, so trying the feature never feels risky.
     */
    fun consume(context: Context, isPro: Boolean) {
        if (isPro) return
        val store = prefs(context)
        store.edit().putInt(USED_KEY, store.getInt(USED_KEY, 0) + 1).apply()
    }

    /**
     * The Pro allowance is metered server-side, so the last figure the backend
     * reported is cached here — the entry cards can name a number before the
     * first scan of a session instead of showing a blank.
     */
    fun aiRemaining(context: Context): Int {
        val store = prefs(context)
        return if (store.getInt(AI_QUOTA_VERSION_KEY, 0) >= 2) {
            store.getInt(AI_REMAINING_KEY, AI_SCANS)
        } else AI_SCANS
    }

    fun rememberAIRemaining(context: Context, remaining: Int) {
        prefs(context).edit()
            .putInt(AI_REMAINING_KEY, remaining.coerceIn(0, AI_SCANS))
            .putInt(AI_QUOTA_VERSION_KEY, 2)
            .apply()
    }
}

// MARK: - Scan screen

private enum class ScanState { RUNNING, DENIED, UNAVAILABLE }

/** Where the camera is in the Instant Scan story. */
private enum class ScanPhase { SEARCHING, LOCKED, ANALYZING, FOUND }

@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
@Composable
fun ScanToAddScreen(
    isPro: Boolean,
    purchaseIdentity: AIScanPurchaseIdentity?,
    onClose: () -> Unit,
    onMatch: (ScanCandidate) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val catalog = remember { MedicationCatalog.get(context) }
    val imageCapture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }

    var state by remember {
        mutableStateOf(
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
                ScanState.RUNNING else ScanState.DENIED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        state = if (granted) ScanState.RUNNING else ScanState.DENIED
    }
    var askedOnce by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (state != ScanState.RUNNING && !askedOnce) {
            askedOnce = true
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Recognized lines accumulate across frames (with vote counts) so a
    // steady label converges on a stable reading.
    val lineVotes = remember { mutableMapOf<String, Int>() }
    var recognizedLines by remember { mutableStateOf(listOf<String>()) }
    var analysisEnabled by remember { mutableStateOf(true) }
    val analysisEnabledNow by rememberUpdatedState(analysisEnabled)

    var matches by remember { mutableStateOf(listOf<ScanCandidate>()) }
    var showMatches by remember { mutableStateOf(false) }
    var identifying by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    var searchedOnline by remember { mutableStateOf(false) }
    var aiError by remember { mutableStateOf<String?>(null) }
    var aiRemaining by remember { mutableIntStateOf(ScanQuota.aiRemaining(context)) }
    var checkStage by remember { mutableIntStateOf(0) }
    var stableHits by remember { mutableIntStateOf(0) }
    var torchOn by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<androidx.camera.core.Camera?>(null) }
    val isAI = ScanFeatures.aiScanEnabled && isPro &&
        AIScanService.isAvailable && purchaseIdentity != null

    val phase = when {
        showMatches -> ScanPhase.FOUND
        finished -> ScanPhase.FOUND
        identifying -> ScanPhase.ANALYZING
        recognizedLines.isNotEmpty() -> ScanPhase.LOCKED
        else -> ScanPhase.SEARCHING
    }

    fun presentMatches() {
        haptics.tap()
        analysisEnabled = false
        showMatches = true
    }

    fun resumeScanning() {
        stableHits = 0
        lineVotes.clear()
        recognizedLines = emptyList()
        analysisEnabled = true
        aiError = null
        finished = false
        checkStage = 0
    }

    /**
     * The landing the design asks for: the ring closes, the check draws, and
     * only then do the results glide up. A failed scan skips the celebration.
     */
    fun land(succeeded: Boolean) {
        identifying = false
        if (!succeeded) { presentMatches(); return }
        finished = true
        haptics.success()
        scope.launch {
            delay(1500)
            presentMatches()
        }
    }

    fun identifyLocally(errorMessage: String? = null) {
        scope.launch {
            val local = ScanEngine.candidates(recognizedLines, catalog.all())
            if (local.isEmpty()) {
                val query = ScanEngine.onlineQuery(recognizedLines)
                matches = RxNormService.approximateMatches(query)
                searchedOnline = query.isNotEmpty()
            } else {
                matches = local.take(4)
                searchedOnline = false
            }
            aiError = errorMessage
            land(errorMessage == null && matches.isNotEmpty())
        }
    }

    fun identifyNow() {
        if (identifying || finished) return
        identifying = true
        analysisEnabled = false
        checkStage = 0
        aiError = null

        if (!isAI || purchaseIdentity == null) {
            identifyLocally()
            return
        }

        val photo = File.createTempFile("meditick-scan-", ".jpg", context.cacheDir)
        val options = ImageCapture.OutputFileOptions.Builder(photo).build()
        imageCapture.takePicture(options, ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                scope.launch {
                    try {
                        val bytes = withContext(Dispatchers.IO) { compressedScanImage(photo) } ?: throw AIScanService.ScanException()
                        val result = AIScanService.analyze(bytes, recognizedLines.joinToString("\n"), purchaseIdentity)
                        matches = result.candidates
                        result.usage?.remaining?.let { aiRemaining = it; ScanQuota.rememberAIRemaining(context, it) }
                        searchedOnline = false
                        if (matches.isEmpty()) aiError = context.getString(R.string.scan_ai_no_match)
                        land(matches.isNotEmpty())
                    } catch (quota: AIScanService.QuotaException) {
                        aiRemaining = quota.usage?.remaining ?: 0
                        ScanQuota.rememberAIRemaining(context, aiRemaining)
                        matches = emptyList()
                        aiError = context.getString(R.string.scan_ai_limit)
                        land(false)
                    } catch (_: Exception) {
                        identifyLocally(context.getString(R.string.scan_ai_fallback))
                    } finally {
                        photo.delete()
                    }
                }
            }

            override fun onError(exception: ImageCaptureException) {
                photo.delete()
                identifyLocally(context.getString(R.string.scan_ai_fallback))
            }
        })
    }

    // The three "what MediTick is doing" rows tick over while the model works.
    LaunchedEffect(identifying) {
        if (!identifying) return@LaunchedEffect
        while (identifying && checkStage < 3) {
            delay(1200)
            checkStage += 1
        }
    }

    // Auto-present as soon as the reading is stable and confident — the
    // "it just recognized it" moment from the reference flow.
    LaunchedEffect(recognizedLines) {
        if (isAI || showMatches || identifying || finished) return@LaunchedEffect
        val local = ScanEngine.candidates(recognizedLines, catalog.all())
        val best = local.firstOrNull()
        if (best == null || best.confidence < 0.8) { stableHits = 0; return@LaunchedEffect }
        stableHits += 1
        if (stableHits < 2) return@LaunchedEffect
        matches = local
        searchedOnline = false
        land(true)
    }

    Box(Modifier.fillMaxSize().drawBehind { drawRect(scanGround(size)) }) {
        when (state) {
            ScanState.RUNNING -> {
                // Camera preview + throttled ML Kit OCR.
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        val previewView = PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
                        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                        var lastAnalysis = 0L
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                        analysis.setAnalyzer(ContextCompat.getMainExecutor(ctx)) { proxy ->
                            // Throttle OCR — a few analyses per second is
                            // plenty for a label.
                            val now = SystemClock.elapsedRealtime()
                            val media = proxy.image
                            if (!analysisEnabledNow || media == null || now - lastAnalysis < 400) { proxy.close(); return@setAnalyzer }
                            lastAnalysis = now
                            val input = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                            recognizer.process(input)
                                .addOnSuccessListener { result ->
                                    val lines = result.textBlocks.flatMap { it.lines }
                                        .map { it.text.trim() }.filter { it.length >= 2 }
                                    for (line in lines) lineVotes[line] = (lineVotes[line] ?: 0) + 1
                                    // Keep the table bounded on busy scenes.
                                    if (lineVotes.size > 60) {
                                        val keep = lineVotes.entries.sortedByDescending { it.value }.take(40)
                                        lineVotes.clear(); keep.forEach { lineVotes[it.key] = it.value }
                                    }
                                    recognizedLines = lineVotes.entries.sortedByDescending { it.value }.map { it.key }
                                }
                                .addOnCompleteListener { proxy.close() }
                        }
                        val providerFuture = ProcessCameraProvider.getInstance(ctx)
                        providerFuture.addListener({
                            runCatching {
                                val provider = providerFuture.get()
                                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                                provider.unbindAll()
                                camera = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis, imageCapture)
                            }.onFailure { state = ScanState.UNAVAILABLE }
                        }, ContextCompat.getMainExecutor(ctx))
                        previewView
                    },
                )
                ScanOverlay(
                    phase = phase,
                    isAI = isAI,
                    cameraReady = camera != null,
                    onIdentify = { haptics.tap(); identifyNow() },
                )
            }
            ScanState.DENIED -> PermissionScreen(
                title = stringResource(R.string.scan_camera_needed_title),
                message = stringResource(R.string.scan_camera_needed_body),
                showsSettingsButton = true,
            )
            ScanState.UNAVAILABLE -> PermissionScreen(
                title = stringResource(R.string.scan_camera_unavailable_title),
                message = stringResource(R.string.scan_camera_unavailable_body),
                showsSettingsButton = false,
            )
        }

        if (identifying || finished) AnalyzingOverlay(
            stage = checkStage,
            finished = finished,
            isAI = isAI,
            best = matches.firstOrNull(),
        )

        // Chrome: close · which screen this is · torch.
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScanChromeButton(Icons.Default.Close, stringResource(R.string.action_close), onClick = onClose)
            Text(
                stringResource(R.string.scan_instant_title).uppercase(),
                color = ScanInk.kicker, style = DS.type.kicker,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            if (state == ScanState.RUNNING && !identifying && !finished) ScanChromeButton(
                if (torchOn) Icons.Default.FlashOn else Icons.Default.FlashOff, null, active = torchOn,
            ) { torchOn = !torchOn; camera?.cameraControl?.enableTorch(torchOn) }
            else Spacer(Modifier.size(42.dp))
        }
    }

    if (showMatches) ResultsSheet(
        matches = matches, searchedOnline = searchedOnline,
        isAIResult = matches.firstOrNull()?.source == ScanCandidate.Source.AI,
        aiRemaining = aiRemaining, errorMessage = aiError,
        onPick = { candidate ->
            haptics.success()
            showMatches = false
            onMatch(candidate)
        },
        onTryAgain = { showMatches = false; resumeScanning() },
        onDismiss = { showMatches = false; resumeScanning() },
    )
}

// MARK: - Camera chrome
//
// The camera is the one surface that stays dark in both appearance modes, so
// this is the single place the design language spends literal white alphas
// instead of tokens — a theme-following chrome over a live preview would be
// invisible in Daylight.

private object ScanInk {
    val backdrop = Color(0xFF0B0B0C)
    val lift = Color(0xFF26262B)
    val mid = Color(0xFF131316)
    val fill = Color.White.copy(alpha = .05f)
    val hairline = Color.White.copy(alpha = .10f)
    val chipFill = Color.White.copy(alpha = .08f)
    val chipLine = Color.White.copy(alpha = .16f)
    val bracket = Color.White.copy(alpha = .85f)
    val headline = Color.White
    val label = Color.White.copy(alpha = .72f)
    val kicker = Color.White.copy(alpha = .62f)
    val hint = Color.White.copy(alpha = .58f)
}

/** Near-black, lifted where the reticle sits so the frame reads as the subject. */
private fun scanGround(size: Size) = Brush.radialGradient(
    listOf(ScanInk.lift, ScanInk.mid, ScanInk.backdrop),
    center = Offset(size.width * .5f, size.height * .34f),
    radius = size.width * 1.2f,
)

/**
 * The faint diagonal sheen that breathes across the dark ground. Along with
 * the reticle sweep it is the whole ambient-motion budget for this screen.
 */
private fun Modifier.scanSheen(): Modifier = composed {
    val transition = rememberInfiniteTransition(label = "sheen")
    val strength by transition.animateFloat(
        .05f, .12f,
        infiniteRepeatable(tween(2500, easing = DS.motion.gentle), RepeatMode.Reverse),
        label = "sheenStrength",
    )
    drawBehind {
        drawRect(
            Brush.linearGradient(
                listOf(Color.White.copy(alpha = strength), Color.Transparent),
                start = Offset(size.width * .08f, 0f),
                end = Offset(size.width * .78f, size.height * .38f),
            ),
        )
    }
}

@Composable
private fun ScanChromeButton(
    icon: ImageVector,
    description: String?,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val c = DS.colors
    val interaction = remember { MutableInteractionSource() }
    val fill by animateColorAsState(if (active) c.mint else ScanInk.chipFill, DS.motion.quick(), label = "chromeFill")
    val edge by animateColorAsState(if (active) c.mint else ScanInk.chipLine, DS.motion.quick(), label = "chromeEdge")
    val tint by animateColorAsState(if (active) c.onMint else Color.White, DS.motion.quick(), label = "chromeTint")
    Box(
        Modifier.size(42.dp).pressScale(interaction, PRESS_ICON)
            .clip(CircleShape).background(fill).border(1.dp, edge, CircleShape)
            .clickable(interaction, ripple(color = Color.White), onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = tint, modifier = Modifier.size(17.dp)) }
}

// MARK: - Reticle

/**
 * The frame, which owns its own bounds: the moment the label has been read it
 * shrinks and rises, handing the lower half of the screen to the result panel.
 */
@Composable
private fun ScanReticle(
    found: Boolean,
    compact: Boolean,
    sweeping: Boolean,
    modifier: Modifier = Modifier,
    center: @Composable BoxScope.() -> Unit = {},
) {
    val c = DS.colors
    val shape = RoundedCornerShape(26.dp)
    val inset by animateDpAsState(if (compact) 92.dp else 46.dp, DS.motion.slow(), label = "reticleInset")
    val top by animateDpAsState(if (compact) 88.dp else 124.dp, DS.motion.slow(), label = "reticleTop")
    val height by animateDpAsState(if (compact) 166.dp else 246.dp, DS.motion.slow(), label = "reticleHeight")
    val bracket by animateColorAsState(if (found) c.mint else ScanInk.bracket, DS.motion.normal(), label = "bracket")
    val wash by animateFloatAsState(if (found) 1f else 0f, DS.motion.normal(), label = "reticleWash")

    val transition = rememberInfiniteTransition(label = "reticle")
    // The four corners share one beat, a fifth of a cycle apart, so the frame
    // reads as alive without any single corner pulling the eye.
    val corner0 by transition.animateFloat(.55f, 1f, cornerPulse(0), label = "corner0")
    val corner1 by transition.animateFloat(.55f, 1f, cornerPulse(1), label = "corner1")
    val corner2 by transition.animateFloat(.55f, 1f, cornerPulse(2), label = "corner2")
    val corner3 by transition.animateFloat(.55f, 1f, cornerPulse(3), label = "corner3")
    val sweep by transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2100, easing = DS.motion.gentle)), label = "sweep",
    )

    Box(modifier.fillMaxSize().statusBarsPadding()) {
        Box(Modifier.padding(top = top, start = inset, end = inset).fillMaxWidth().height(height)) {
            Box(
                Modifier.matchParentSize().clip(shape)
                    .background(ScanInk.fill).border(1.dp, ScanInk.hairline, shape),
                contentAlignment = Alignment.Center,
            ) {
                if (sweeping) {
                    val band = 26.dp
                    // The line fades in and out at the two ends of its travel
                    // rather than jumping back to the top.
                    val visibility = when {
                        sweep < .12f -> sweep / .12f
                        sweep > .88f -> (1f - sweep) / .12f
                        else -> 1f
                    }
                    Box(
                        Modifier.align(Alignment.TopCenter)
                            .offset(y = (height - band) * sweep)
                            .fillMaxWidth().height(band).alpha(visibility)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, c.mint.copy(alpha = .28f), Color.Transparent),
                                ),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.fillMaxWidth().height(2.dp).background(
                                Brush.horizontalGradient(listOf(Color.Transparent, c.mint, Color.Transparent)),
                            ),
                        )
                    }
                }
                if (wash > 0f) Box(Modifier.matchParentSize().background(c.mint.copy(alpha = .10f * wash)))
                center()
            }
            Canvas(Modifier.matchParentSize()) {
                drawCornerBrackets(
                    bracket, listOf(corner0, corner1, corner2, corner3),
                    arm = 40.dp.toPx(), stroke = 3.dp.toPx(), radius = 26.dp.toPx(),
                )
            }
        }
    }
}

private fun cornerPulse(index: Int) = infiniteRepeatable(
    tween<Float>(1200, easing = DS.motion.gentle),
    RepeatMode.Reverse,
    initialStartOffset = StartOffset(index * 200),
)

/** The four L-shaped brackets that frame the label, each on its own beat. */
private fun DrawScope.drawCornerBrackets(
    color: Color, alphas: List<Float>, arm: Float, stroke: Float, radius: Float,
) {
    val half = stroke / 2f
    val w = size.width
    val h = size.height
    fun corner(index: Int, x: Float, y: Float, dx: Float, dy: Float) {
        val path = Path().apply {
            moveTo(x + dx * arm, y + dy * half)
            lineTo(x + dx * (radius + half), y + dy * half)
            quadraticTo(x + dx * half, y + dy * half, x + dx * half, y + dy * (radius + half))
            lineTo(x + dx * half, y + dy * arm)
        }
        drawPath(path, color.copy(alpha = color.alpha * alphas[index]), style = Stroke(stroke, cap = StrokeCap.Round))
    }
    corner(0, 0f, 0f, 1f, 1f)
    corner(1, w, 0f, -1f, 1f)
    corner(2, 0f, h, 1f, -1f)
    corner(3, w, h, -1f, -1f)
}

// MARK: - Camera overlay

@Composable
private fun ScanOverlay(phase: ScanPhase, isAI: Boolean, cameraReady: Boolean, onIdentify: () -> Unit) {
    val c = DS.colors
    val locked = phase != ScanPhase.SEARCHING
    val handedOver = phase == ScanPhase.ANALYZING || phase == ScanPhase.FOUND

    Box(Modifier.fillMaxSize().scanSheen()) {
        // Only the two edges are darkened. A full scrim would fight the very
        // thing the user is trying to aim at.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to ScanInk.backdrop.copy(alpha = .74f),
                    .22f to Color.Transparent,
                    .58f to Color.Transparent,
                    1f to ScanInk.backdrop.copy(alpha = .84f),
                ),
            ),
        )
        ScanReticle(found = locked, compact = handedOver, sweeping = !locked)

        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                .padding(horizontal = 26.dp).padding(bottom = 34.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(if (locked) R.string.scan_locked else R.string.scan_looking),
                color = ScanInk.headline, style = DS.type.title.copy(fontWeight = FontWeight.Normal),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(7.dp))
            Text(
                stringResource(R.string.scan_position),
                color = ScanInk.hint, style = DS.type.caption, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(30.dp))
            if (isAI) {
                Row(
                    Modifier.clip(DS.radius.pill).background(ScanInk.chipFill)
                        .border(1.dp, ScanInk.chipLine, DS.radius.pill)
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Icon(Icons.Default.AutoAwesome, null, tint = c.mint, modifier = Modifier.size(11.dp))
                    Text(stringResource(R.string.scan_ai_checks), color = ScanInk.label, style = DS.type.labelSmall)
                }
                Spacer(Modifier.height(20.dp))
            }
            ScanShutter(
                label = stringResource(if (isAI) R.string.scan_identify_ai else R.string.scan_identify),
                enabled = locked && cameraReady, onClick = onIdentify,
            )
        }
    }
}

/** The shutter: a white ring around a white disc, dimmed until a label is in frame. */
@Composable
private fun ScanShutter(label: String, enabled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val alpha by animateFloatAsState(if (enabled) 1f else .4f, DS.motion.normal(), label = "shutterAlpha")
    // The caption names the control, so it lives inside the same clickable: the
    // shutter is what a screen reader announces, and the words are tappable too.
    // Indication stays on the disc, so the ripple is still a circle on a circle.
    Column(
        Modifier
            .clickable(interaction, null, enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(74.dp).alpha(alpha)
                .pressScale(interaction, PRESS_CONTROL)
                .clip(CircleShape).indication(interaction, ripple(color = Color.White))
                .border(3.dp, Color.White.copy(alpha = .9f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.size(56.dp).clip(CircleShape).background(Color.White)) }
        Spacer(Modifier.height(18.dp))
        Text(label, color = ScanInk.label, style = DS.type.rowTitleSmall)
    }
}

// MARK: - Analyzing overlay

@Composable
private fun AnalyzingOverlay(stage: Int, finished: Boolean, isAI: Boolean, best: ScanCandidate?) {
    val context = LocalContext.current
    Box(Modifier.fillMaxSize().drawBehind { drawRect(scanGround(size)) }.scanSheen()) {
        ScanReticle(found = finished, compact = finished, sweeping = !finished) {
            if (finished) FoundSeal() else SpecimenCard()
        }

        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                .padding(horizontal = 26.dp).padding(bottom = 40.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (finished) {
                val what = best?.form?.title(context)?.lowercase()
                    ?: best?.name
                    ?: stringResource(R.string.scan_none_title)
                Text(
                    stringResource(R.string.scan_found, what),
                    color = ScanInk.headline, style = DS.type.title.copy(fontWeight = FontWeight.Normal),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(7.dp))
                Text(
                    stringResource(
                        R.string.scan_found_sub,
                        ((best?.confidence ?: 0.0) * 100).roundToInt().coerceIn(0, 100),
                    ),
                    color = ScanInk.hint, style = DS.type.caption, textAlign = TextAlign.Center,
                )
            } else {
                Text(
                    stringResource(if (isAI) R.string.scan_ai_identifying else R.string.scan_local_identifying),
                    color = ScanInk.headline, style = DS.type.title.copy(fontWeight = FontWeight.Normal),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(7.dp))
                Text(
                    stringResource(
                        listOf(
                            R.string.scan_phase_1, R.string.scan_phase_2,
                            R.string.scan_phase_3, R.string.scan_phase_4,
                        )[stage.coerceIn(0, 3)],
                    ),
                    color = ScanInk.hint, style = DS.type.caption, textAlign = TextAlign.Center,
                )
            }

            Spacer(Modifier.height(26.dp))
            Column(
                Modifier.widthIn(max = 270.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                listOf(R.string.scan_check_read, R.string.scan_check_form, R.string.scan_check_details)
                    .forEachIndexed { index, label ->
                        CheckRow(
                            label = stringResource(label),
                            done = finished || stage > index,
                            active = !finished && stage == index,
                        )
                    }
            }
        }
    }
}

/** The guess cycling inside the frame while the model works. */
@Composable
private fun SpecimenCard() {
    val guesses = remember { listOf(MedicationForm.tablet, MedicationForm.capsule, MedicationForm.powder, MedicationForm.liquid) }
    var guess by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1200)
            guess = (guess + 1) % guesses.size
        }
    }
    Crossfade(guesses[guess], animationSpec = DS.motion.normal(), label = "guess") { form ->
        Icon(formIcon(form), null, tint = ScanInk.label, modifier = Modifier.size(46.dp))
    }
}

/** The lock: an accent disc that lands with a small overshoot, plus one spark ring. */
@Composable
private fun FoundSeal() {
    val c = DS.colors
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val pop by animateFloatAsState(if (shown) 1f else .6f, DS.motion.sprung(), label = "seal")
    val ping by animateFloatAsState(if (shown) 2.1f else .6f, DS.motion.ring(), label = "ping")
    val pingAlpha by animateFloatAsState(if (shown) 0f else .8f, DS.motion.ring(), label = "pingAlpha")
    Box(contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(58.dp).graphicsLayer(scaleX = ping, scaleY = ping, alpha = pingAlpha)
                .border(2.dp, c.mint, CircleShape),
        )
        Box(
            Modifier.size(58.dp).graphicsLayer(scaleX = pop, scaleY = pop)
                .clip(CircleShape).background(c.mint),
            contentAlignment = Alignment.Center,
        ) {
            // White, not `onMint` — this disc only ever appears on the dark
            // camera surface, where the Midnight near-black check would sink.
            Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun CheckRow(label: String, done: Boolean, active: Boolean) {
    val c = DS.colors
    val shape = RoundedCornerShape(7.dp)
    val transition = rememberInfiniteTransition(label = "checkRow")
    val pulse by transition.animateFloat(
        .55f, 1f,
        infiniteRepeatable(tween(1100, easing = DS.motion.gentle), RepeatMode.Reverse),
        label = "pulse",
    )
    val alpha by animateFloatAsState(if (done || active) 1f else .45f, DS.motion.normal(), label = "rowAlpha")
    Row(
        Modifier.fillMaxWidth().alpha(alpha),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        when {
            done -> Box(
                Modifier.size(20.dp).clip(shape).background(c.mint.copy(alpha = .16f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Check, null, tint = c.mint, modifier = Modifier.size(11.dp)) }
            active -> Box(Modifier.size(20.dp).alpha(pulse).border(2.dp, c.mint, shape))
            else -> Box(Modifier.size(20.dp).border(2.dp, ScanInk.hairline, shape))
        }
        Text(
            label, style = DS.type.bodySmall,
            color = when {
                done -> ScanInk.label
                active -> ScanInk.headline
                else -> ScanInk.hint
            },
        )
    }
}

// MARK: - Result panel

@Composable
private fun ResultsSheet(
    matches: List<ScanCandidate>, searchedOnline: Boolean,
    isAIResult: Boolean, aiRemaining: Int, errorMessage: String?,
    onPick: (ScanCandidate) -> Unit, onTryAgain: () -> Unit, onDismiss: () -> Unit,
) {
    val c = DS.colors
    val best = matches.firstOrNull()
    ModalBottomSheet(
        onDismissRequest = onDismiss, containerColor = c.bg3,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = DS.radius.sheet, dragHandle = { SheetDragHandle() },
        scrimColor = c.scrim,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = DS.space.gutter).padding(bottom = 28.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ResultChip(
                    stringResource(if (best == null) R.string.scan_no_confident else R.string.scan_confirm_title),
                    tint = if (best == null) c.ink3 else c.mint,
                    labelTint = if (best == null) c.ink2 else c.mint2,
                )
                Spacer(Modifier.weight(1f))
                best?.let {
                    Text(
                        "${(it.confidence * 100).roundToInt().coerceIn(0, 100)}%",
                        color = c.ink2, style = DS.type.labelSmall,
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.scan_match_label), color = c.ink3, style = DS.type.kickerSmall)
                }
            }
            Spacer(Modifier.height(15.dp))

            // The two-tone display line: what was read, then how strong it is.
            Text(
                if (best == null) androidx.compose.ui.text.AnnotatedString(stringResource(R.string.scan_none_title))
                else buildAnnotatedString {
                    append(best.name)
                    best.strengthText?.let { withStyle(SpanStyle(color = c.ink3)) { append(" $it") } }
                },
                color = c.ink, style = DS.type.displaySmall,
            )
            Spacer(Modifier.height(16.dp))

            Column(
                Modifier.verticalScroll(rememberScrollState()).weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (best == null) {
                    Text(
                        stringResource(if (searchedOnline) R.string.scan_none_online else R.string.scan_none_local),
                        color = c.ink2, style = DS.type.body,
                    )
                } else {
                    // The eyebrow is what separates the read the app trusts
                    // from the alternatives listed under it.
                    SectionLabel(stringResource(R.string.scan_best_match))
                    ScanFieldsCard(best)
                    best.note?.let { Text(it, color = c.ink2, style = DS.type.captionSmall) }
                    matches.drop(1).forEachIndexed { index, candidate ->
                        RunnerUpRow(candidate, Modifier.appearFluidly(2 + index)) { onPick(candidate) }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                if (errorMessage != null) {
                    Text(errorMessage, color = c.coral, style = DS.type.captionSmall, textAlign = TextAlign.Center)
                } else if (isAIResult) {
                    Text(
                        stringResource(R.string.scan_ai_remaining, aiRemaining),
                        color = c.ink3, style = DS.type.captionSmall, textAlign = TextAlign.Center,
                    )
                }
                Text(
                    stringResource(if (isAIResult) R.string.scan_ai_verify else R.string.scan_verify),
                    color = c.ink3, style = DS.type.captionSmall, textAlign = TextAlign.Center,
                )
                best?.let {
                    PrimaryButton(
                        stringResource(R.string.scan_use_match), { onPick(it) },
                        Modifier.fillMaxWidth(), leading = Icons.Default.Check,
                    )
                }
                GhostButton(stringResource(R.string.scan_try_again), onTryAgain, Modifier.fillMaxWidth())
            }
        }
    }
}

/** One extracted field: a tile, an uppercase name, and the reading itself. */
private data class ScanField(val icon: ImageVector, val tint: Color, val label: String, val value: String?)

@Composable
private fun ScanFieldsCard(candidate: ScanCandidate) {
    val c = DS.colors
    val context = LocalContext.current
    val source = stringResource(
        when (candidate.source) {
            ScanCandidate.Source.CATALOG -> R.string.scan_source_catalog
            ScanCandidate.Source.RXNORM -> R.string.scan_source_rxnorm
            ScanCandidate.Source.AI -> R.string.scan_source_ai
        },
    )
    val matchLabel = stringResource(R.string.scan_match_label)
    val alias = candidate.detail?.let { stringResource(R.string.scan_matched_alias, it) }
    val percent = (candidate.confidence * 100).roundToInt().coerceIn(0, 100)
    val fields = buildList {
        add(
            ScanField(
                formIcon(candidate.form ?: MedicationForm.other), c.cyan, source,
                candidate.form?.title(context) ?: candidate.strengthText,
            ),
        )
        add(ScanField(Icons.Default.AutoAwesome, c.mint, matchLabel, "$percent%"))
        when {
            candidate.category != null -> add(ScanField(Icons.Default.Category, c.amber, candidate.category, alias))
            alias != null -> add(ScanField(Icons.Default.Search, c.amber, alias, null))
        }
    }
    SurfaceCard(radius = 24.dp) {
        fields.forEachIndexed { index, field ->
            if (index > 0) RowDivider()
            Row(
                Modifier.fillMaxWidth().appearFluidly(index).padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconTile(field.icon, field.tint, 32.dp)
                Text(
                    field.label.uppercase(), color = c.ink2, style = DS.type.kickerSmall,
                    modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                field.value?.let {
                    Text(it, color = c.ink, style = DS.type.rowTitleSmall, textAlign = TextAlign.End)
                }
            }
        }
    }
}

/** The panel's heading chip: a dot, then a wide-tracked label. */
@Composable
private fun ResultChip(text: String, tint: Color, labelTint: Color) {
    Row(
        Modifier.clip(DS.radius.pill).background(tint.copy(alpha = .10f))
            .border(1.dp, tint.copy(alpha = .26f), DS.radius.pill)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(tint))
        Text(text.uppercase(), color = labelTint, style = DS.type.kickerSmall)
    }
}

@Composable
private fun RunnerUpRow(candidate: ScanCandidate, modifier: Modifier = Modifier, onPick: () -> Unit) {
    val c = DS.colors
    val percent = (candidate.confidence * 100).roundToInt().coerceIn(0, 100)
    GlassCard(
        modifier.fillMaxWidth(), radius = 22.dp, onClick = onPick,
        contentPadding = PaddingValues(horizontal = 15.dp, vertical = 13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            IconTile(formIcon(candidate.form ?: MedicationForm.other), c.ink3, 38.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(candidate.name, color = c.ink, style = DS.type.rowTitleSmall)
                candidate.note?.let {
                    Text(it, color = c.ink3, style = DS.type.captionSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Text("$percent%", color = c.ink3, style = DS.type.labelSmall)
            Chevron()
        }
    }
}

@Composable
private fun PermissionScreen(title: String, message: String, showsSettingsButton: Boolean) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().padding(horizontal = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(56.dp).clip(CircleShape).background(ScanInk.chipFill)
                .border(1.dp, ScanInk.chipLine, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.PhotoCamera, null, tint = ScanInk.label, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.height(18.dp))
        Text(title, color = ScanInk.headline, style = DS.type.displaySmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(message, color = ScanInk.hint, style = DS.type.body, textAlign = TextAlign.Center)
        if (showsSettingsButton) {
            Spacer(Modifier.height(22.dp))
            // The ink pill would disappear into this near-black ground in
            // Daylight, so the settings CTA wears the camera chrome instead.
            GhostButton(
                stringResource(R.string.scan_open_settings),
                {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                        )
                    }
                },
                Modifier.padding(horizontal = 20.dp).fillMaxWidth(),
                tint = Color.White, borderTint = ScanInk.chipLine, fillTint = ScanInk.chipFill,
            )
        }
    }
}
