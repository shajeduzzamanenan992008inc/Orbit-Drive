package ai.orbitdrive.agent.computeruse

import ai.orbitdrive.agent.screen.IntRect
import ai.orbitdrive.agent.screen.ScreenElement
import ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard
import java.util.Locale

/**
 * Event-driven screen observation builder, FNV-1a change detector, and confidence-scored
 * UI target grounding engine. Prefers Accessibility hierarchy and strictly rejects stale coordinates.
 */
object VisualGroundingAndObservation {

    const val DEFAULT_MIN_CONFIDENCE = 0.55f
    const val DEFAULT_MAX_OBSERVATION_AGE_MS = 4_000L

    private val LOADING_WORDS = listOf("loading", "please wait", "buffering", "লোড হচ্ছে", "অপেক্ষা করুন", "लोड हो रहा")
    private val PERMISSION_PACKAGES = setOf(
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller"
    )
    private val PERMISSION_WORDS = listOf("allow", "don't allow", "while using the app", "permission", "অনুমতি")

    fun buildObservation(
        packageName: String,
        windowId: Int,
        elements: List<ScreenElement>,
        epochId: Long,
        source: ObservationSource = ObservationSource.ACCESSIBILITY_TREE,
        timestampMs: Long = System.currentTimeMillis(),
        isProtected: Boolean = false,
        hasPasswordFocused: Boolean = false,
        screenWidth: Int = 1080,
        screenHeight: Int = 2400
    ): ScreenObservation {
        val visible = elements.filter { it.visible && !it.password }
        val texts = visible.mapNotNull { it.effectiveLabel.takeIf(String::isNotBlank) }.distinct()
        val combinedLower = texts.joinToString(" ").lowercase(Locale.US)

        val screenTitle = visible
            .filter { !it.editable && it.bounds.centerY < screenHeight * 0.18f && it.effectiveLabel.isNotBlank() }
            .minByOrNull { it.bounds.top }
            ?.effectiveLabel
            .orEmpty()
            .take(64)

        val loadingDetected = elements.any {
            it.className.contains("ProgressBar", ignoreCase = true)
        } || LOADING_WORDS.any { combinedLower.contains(it) }

        val permissionDetected = packageName in PERMISSION_PACKAGES ||
            (PERMISSION_WORDS.count { combinedLower.contains(it) } >= 2)

        val dialogDetected = permissionDetected || elements.any {
            it.className.contains("Dialog", ignoreCase = true) || it.className.contains("AlertDialog", ignoreCase = true)
        }

        val interactiveCount = elements.count { it.isActionable && it.visible }
        val fp = SafetyFloorAndTaintGuard.computeUiFingerprint(
            packageName = packageName,
            windowId = windowId,
            visibleLabels = texts.take(80)
        )
        val confidence = when {
            isProtected -> 0.0f
            source == ObservationSource.ACCESSIBILITY_TREE && elements.isNotEmpty() -> 0.92f
            source == ObservationSource.OCR && texts.isNotEmpty() -> 0.72f
            source == ObservationSource.MEDIA_PROJECTION -> 0.65f
            elements.isEmpty() -> 0.10f
            else -> 0.50f
        }

        return ScreenObservation(
            packageName = packageName,
            screenTitle = screenTitle,
            windowId = windowId,
            timestampMs = timestampMs,
            epochId = epochId,
            source = source,
            elements = elements,
            visibleTexts = texts,
            interactiveCount = interactiveCount,
            loadingDetected = loadingDetected,
            dialogDetected = dialogDetected,
            permissionDialogDetected = permissionDetected,
            fingerprintFnv1a = fp,
            confidence = confidence,
            isProtected = isProtected,
            hasPasswordFocused = hasPasswordFocused,
            screenWidth = screenWidth,
            screenHeight = screenHeight
        )
    }

    fun detectScreenChange(
        before: ScreenObservation?,
        after: ScreenObservation,
        expectedApp: String? = null
    ): ScreenChangeKind {
        if (before == null) return ScreenChangeKind.CONTENT_CHANGED
        if (after.permissionDialogDetected && !before.permissionDialogDetected) {
            return ScreenChangeKind.PERMISSION_PROMPT
        }
        if (after.dialogDetected && !before.dialogDetected) {
            return ScreenChangeKind.DIALOG_APPEARED
        }
        if (after.loadingDetected && !before.loadingDetected) {
            return ScreenChangeKind.LOADING
        }
        if (!expectedApp.isNullOrBlank() && after.packageName.isNotBlank() &&
            !after.packageName.equals(expectedApp, ignoreCase = true) &&
            after.packageName != before.packageName
        ) {
            return ScreenChangeKind.UNEXPECTED_APP
        }
        if (after.packageName != before.packageName || after.windowId != before.windowId) {
            return ScreenChangeKind.NAVIGATION
        }
        if (after.fingerprintFnv1a != before.fingerprintFnv1a) {
            return ScreenChangeKind.CONTENT_CHANGED
        }
        return ScreenChangeKind.NO_OP
    }

    /**
     * Grounds a user/planner target query against the latest observation.
     * Never returns password elements; promotes non-clickable child labels to clickable parents.
     */
    fun groundTarget(
        observation: ScreenObservation,
        query: String,
        minConfidence: Float = DEFAULT_MIN_CONFIDENCE
    ): GroundingResult {
        val cleanQuery = query.trim().lowercase(Locale.US)
        if (cleanQuery.isEmpty()) {
            return GroundingResult.NotFound(query, "Empty target query.")
        }
        if (observation.isProtected) {
            return GroundingResult.NotFound(query, "Screen is protected.")
        }

        val sw = observation.screenWidth.coerceAtLeast(1).toFloat()
        val sh = observation.screenHeight.coerceAtLeast(1).toFloat()

        data class Scored(val target: GroundedTarget, val score: Float)
        val scored = ArrayList<Scored>()

        for (el in observation.elements) {
            if (!el.visible || !el.enabled || el.password) continue
            val labelLow = el.text.lowercase(Locale.US).trim()
            val descLow = el.contentDescription.lowercase(Locale.US).trim()
            val hintLow = el.hint.lowercase(Locale.US).trim()
            val resLow = el.shortResourceId.lowercase(Locale.US).trim()

            var score = when {
                labelLow == cleanQuery || descLow == cleanQuery -> 0.96f
                resLow == cleanQuery -> 0.88f
                labelLow.startsWith(cleanQuery) || descLow.startsWith(cleanQuery) -> 0.80f
                cleanQuery.length >= 2 && (labelLow.contains(cleanQuery) || descLow.contains(cleanQuery)) -> 0.70f
                hintLow == cleanQuery -> 0.68f
                cleanQuery.length >= 3 && (resLow.contains(cleanQuery) || hintLow.contains(cleanQuery)) -> 0.58f
                else -> 0f
            }
            if (score <= 0f) continue

            val promoted = if (!el.isActionable && el.parentClickableIndex in observation.elements.indices) {
                observation.elements[el.parentClickableIndex].takeIf { it.isActionable && !it.password }
            } else null

            val actionEl = promoted ?: el
            if (actionEl.isActionable) score = (score + 0.04f).coerceAtMost(0.99f)
            else score -= 0.10f

            if (score < minConfidence) continue

            val bounds = if (actionEl.bounds.isValid) actionEl.bounds else IntRect(0, 0, 1, 1)
            scored.add(
                Scored(
                    target = GroundedTarget(
                        elementId = actionEl.id,
                        label = el.effectiveLabel.ifBlank { actionEl.effectiveLabel.ifBlank { query } },
                        resourceId = actionEl.resourceId,
                        bounds = bounds,
                        centerXNorm = ((bounds.centerX / sw) * 1000f).toInt().coerceIn(0, 1000),
                        centerYNorm = ((bounds.centerY / sh) * 1000f).toInt().coerceIn(0, 1000),
                        confidence = score,
                        source = observation.source,
                        observationTimestampMs = observation.timestampMs,
                        observationFingerprint = observation.fingerprintFnv1a,
                        viaClickableParent = promoted != null
                    ),
                    score = score
                )
            )
        }

        if (scored.isEmpty()) {
            return GroundingResult.NotFound(query, "No visible UI element matched \"$query\" with confidence >= $minConfidence.")
        }

        scored.sortByDescending { it.score }
        val top = scored.first()
        val closeCompetitors = scored.filter { it.score >= top.score - 0.06f && it.target.elementId != top.target.elementId }
        if (closeCompetitors.isNotEmpty() && top.score < 0.94f) {
            return GroundingResult.Ambiguous(
                query = query,
                candidates = (listOf(top) + closeCompetitors).take(4).map { it.target }
            )
        }
        return GroundingResult.Grounded(top.target)
    }

    /**
     * Prevents tapping stale coordinates after observation expiry or screen transitions.
     */
    fun isCoordinateFresh(
        target: GroundedTarget,
        currentObservation: ScreenObservation,
        nowMs: Long = currentObservation.timestampMs,
        maxAgeMs: Long = DEFAULT_MAX_OBSERVATION_AGE_MS
    ): Boolean {
        if (currentObservation.isProtected) return false
        if (target.observationFingerprint != currentObservation.fingerprintFnv1a) return false
        val age = nowMs - target.observationTimestampMs
        return age in 0L..maxAgeMs
    }

    fun isAnnotationFresh(
        spec: VisualAnnotationSpec,
        currentObservation: ScreenObservation
    ): Boolean = !currentObservation.isProtected &&
        spec.observationFingerprint == currentObservation.fingerprintFnv1a &&
        spec.displayRotation == currentObservation.displayRotation

    /**
     * Maps normalized (0..1000) portrait-oriented coordinates to display pixel coordinates
     * respecting Android display rotation (Surface.ROTATION_0/90/180/270).
     */
    fun mapNormalizedToDisplayPixels(
        xNorm: Int,
        yNorm: Int,
        screenWidth: Int,
        screenHeight: Int,
        displayRotation: Int
    ): Pair<Float, Float> {
        val nx = (xNorm.coerceIn(0, 1000)) / 1000f
        val ny = (yNorm.coerceIn(0, 1000)) / 1000f
        val w = screenWidth.coerceAtLeast(1).toFloat()
        val h = screenHeight.coerceAtLeast(1).toFloat()
        return when (displayRotation) {
            1 -> Pair((1f - ny) * w, nx * h)      // Surface.ROTATION_90
            2 -> Pair((1f - nx) * w, (1f - ny) * h) // Surface.ROTATION_180
            3 -> Pair(ny * w, (1f - nx) * h)      // Surface.ROTATION_270
            else -> Pair(nx * w, ny * h)          // Surface.ROTATION_0
        }
    }

    /**
     * Enriches an empty or low-confidence accessibility observation with on-device OCR elements.
     * Never populates protected screens.
     */
    fun mergeOcrFallback(
        base: ScreenObservation,
        ocrElements: List<ScreenElement>
    ): ScreenObservation {
        if (base.isProtected || ocrElements.isEmpty()) return base
        val merged = (base.elements + ocrElements).distinctBy { "${it.effectiveLabel}|${it.bounds.left},${it.bounds.top}" }
        val source = if (base.elements.isEmpty()) ObservationSource.OCR else base.source
        return buildObservation(
            packageName = base.packageName,
            windowId = base.windowId,
            elements = merged,
            epochId = base.epochId,
            source = source,
            timestampMs = base.timestampMs,
            isProtected = false,
            hasPasswordFocused = base.hasPasswordFocused,
            screenWidth = base.screenWidth,
            screenHeight = base.screenHeight
        ).copy(
            displayRotation = base.displayRotation,
            screenshotBytes = base.screenshotBytes
        )
    }
}
