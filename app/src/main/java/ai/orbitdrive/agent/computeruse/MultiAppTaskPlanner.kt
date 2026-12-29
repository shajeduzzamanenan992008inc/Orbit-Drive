package ai.orbitdrive.agent.computeruse

import ai.orbitdrive.agent.security.SafetyFloorAndTaintGuard

/**
 * Decomposes multi-app Android user goals into ordered [MultiAppStep]s with explicit
 * app transitions, dependencies, conditions, risk assessment, fallback hints, and verification goals (English & Bangla).
 */
object MultiAppTaskPlanner {

    private val PRIMARY_SPLIT = Regex("""(?i)\s*(?:,\s*then\s+|,\s*and then\s+|\s+and then\s+|,\s*তারপর\s+|\s+তারপর\s+|,\s*এরপর\s+|\s+এরপর\s+|,\s*)\s*""")
    private val BARE_THEN_SPLIT = Regex("""(?i)\s+then\s+""")
    private val SEARCH_FIND = Regex("""(?i)^(?:find|search(?: for)?|look up)\s+(.+)$""")
    private val SEARCH_FIND_BN = Regex("""^(.+?)\s+(?:খোঁজো|খুঁজে দাও|সার্চ করো)$""")
    private val READ_INFO = Regex("""(?i)^(?:read|summarize|check|explain)\s+(?:the\s+)?(.+)$""")
    private val READ_INFO_BN = Regex("""^(.+?)\s+(?:পড়ো|চেক করো|দেখো|জানাও)$""")
    private val CONDITIONAL_EN = Regex("""(?i)^if\s+(.+?)\s*(?:,\s*then\s+|,\s*|\s+then\s+)(.+)$""")
    private val CONDITIONAL_BN = Regex("""^যদি\s+(.+?)\s*,?\s+(?:তাহলে|তবে)\s+(.+)$""")

    private fun splitClauses(goal: String): List<String> {
        val out = ArrayList<String>()
        for (chunk in PRIMARY_SPLIT.split(goal)) {
            val trimmed = chunk.trim().trimEnd('.', '।')
            if (trimmed.length < 3) continue
            val isConditional = CONDITIONAL_EN.matchEntire(trimmed) != null ||
                CONDITIONAL_BN.matchEntire(trimmed) != null
            if (isConditional) {
                out.add(trimmed)
            } else {
                BARE_THEN_SPLIT.split(trimmed)
                    .map { it.trim().trimEnd('.', '।') }
                    .filter { it.length >= 3 }
                    .forEach { out.add(it) }
            }
        }
        return out
    }

    fun decompose(rawGoal: String): MultiAppPlan? {
        val goal = rawGoal.trim()
        if (goal.isEmpty()) return null
        val rawClauses = splitClauses(goal)
        val clauses = ArrayList<String>(rawClauses.size)
        for (c in rawClauses) {
            if (clauses.lastOrNull()?.equals(c, ignoreCase = true) != true) {
                clauses.add(c)
            }
        }
        if (clauses.size < 2 && CONDITIONAL_EN.matchEntire(goal) == null && CONDITIONAL_BN.matchEntire(goal) == null) {
            return null
        }
        val effectiveClauses = if (clauses.isEmpty()) listOf(goal) else clauses

        val steps = ArrayList<MultiAppStep>(effectiveClauses.size)
        var lastApp = ""

        for ((idx, rawClause) in effectiveClauses.withIndex()) {
            val dep = if (idx == 0) null else idx - 1
            val condMatchEn = CONDITIONAL_EN.matchEntire(rawClause)
            val condMatchBn = if (condMatchEn == null) CONDITIONAL_BN.matchEntire(rawClause) else null
            val condition = condMatchEn?.groupValues?.getOrNull(1)?.trim()
                ?: condMatchBn?.groupValues?.getOrNull(1)?.trim()
                ?: ""
            val clause = condMatchEn?.groupValues?.getOrNull(2)?.trim()
                ?: condMatchBn?.groupValues?.getOrNull(2)?.trim()
                ?: rawClause

            val parsed = BanglaEnglishIntentParser.parse(clause)
            val actionHint = when {
                parsed is ParsedComputerIntent.Action -> {
                    if (parsed.request.appName.isNotBlank()) lastApp = parsed.request.appName
                    parsed.request
                }
                SEARCH_FIND.matches(clause) -> {
                    val q = SEARCH_FIND.matchEntire(clause)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                    ComputerActionRequest(
                        type = ComputerActionType.READ_SCREEN,
                        targetQuery = q,
                        text = q,
                        appName = lastApp,
                        expectedState = "search:$q",
                        humanExplanation = "Find \"$q\" in ${lastApp.ifBlank { "current app" }}."
                    )
                }
                SEARCH_FIND_BN.matches(clause) -> {
                    val q = SEARCH_FIND_BN.matchEntire(clause)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                    ComputerActionRequest(
                        type = ComputerActionType.READ_SCREEN,
                        targetQuery = q,
                        text = q,
                        appName = lastApp,
                        expectedState = "search:$q",
                        humanExplanation = "Find \"$q\" in ${lastApp.ifBlank { "current app" }}."
                    )
                }
                READ_INFO.matches(clause) -> {
                    val topic = READ_INFO.matchEntire(clause)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                    ComputerActionRequest(
                        type = ComputerActionType.READ_SCREEN,
                        targetQuery = topic,
                        appName = lastApp,
                        expectedState = "read:$topic",
                        humanExplanation = "Read visible information about \"$topic\"."
                    )
                }
                READ_INFO_BN.matches(clause) -> {
                    val topic = READ_INFO_BN.matchEntire(clause)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                    ComputerActionRequest(
                        type = ComputerActionType.READ_SCREEN,
                        targetQuery = topic,
                        appName = lastApp,
                        expectedState = "read:$topic",
                        humanExplanation = "Read visible information about \"$topic\"."
                    )
                }
                else -> {
                    ComputerActionRequest(
                        type = ComputerActionType.READ_SCREEN,
                        targetQuery = clause,
                        appName = lastApp,
                        humanExplanation = clause
                    )
                }
            }
            val safetyTool = when (actionHint.type) {
                ComputerActionType.TAP, ComputerActionType.LONG_PRESS, ComputerActionType.SELECT_ELEMENT -> "tap_text"
                ComputerActionType.TYPE_TEXT -> "type_text"
                ComputerActionType.OPEN_SETTING -> "change_security_setting"
                else -> actionHint.type.name.lowercase()
            }
            val riskLabel = actionHint.targetQuery.ifBlank { actionHint.settingKey.ifBlank { clause } }
            val needsConfirm = SafetyFloorAndTaintGuard.requiresHumanConfirmation(safetyTool, riskLabel)
            val riskCategory = if (needsConfirm) "sensitive_confirm" else actionHint.riskCategory
            val fallbackHint = when (actionHint.type) {
                ComputerActionType.OPEN_APP -> "Re-observe launcher or open via app drawer search."
                ComputerActionType.TAP, ComputerActionType.SELECT_ELEMENT -> "Scroll or run OCR fallback if node is missing."
                ComputerActionType.READ_SCREEN -> "Retry with OCR / screen capture if authorized."
                ComputerActionType.TYPE_TEXT -> "Refocus editable field before retrying."
                else -> "Re-observe current screen and prompt user if unchanged."
            }
            steps.add(
                MultiAppStep(
                    index = idx,
                    description = clause,
                    targetApp = actionHint.appName.ifBlank { lastApp },
                    actionHint = actionHint,
                    dependsOnStepIndex = dep,
                    verificationGoal = when (actionHint.type) {
                        ComputerActionType.OPEN_APP -> "Confirm foreground app changed to ${actionHint.appName}."
                        ComputerActionType.OPEN_SETTING -> "Confirm Android Settings screen opened."
                        ComputerActionType.READ_SCREEN -> "Confirm readable screen evidence captured."
                        else -> "Confirm observable screen transition after ${actionHint.type}."
                    },
                    condition = condition,
                    riskCategory = riskCategory,
                    fallbackHint = fallbackHint,
                    requiresConfirmation = needsConfirm
                )
            )
        }
        return MultiAppPlan(goal = goal, steps = steps)
    }

    /**
     * Evaluates whether a step's optional natural-language condition is satisfied by the current screen.
     */
    fun isConditionMet(step: MultiAppStep, observation: ScreenObservation): Boolean {
        val cond = step.condition.trim().lowercase()
        if (cond.isEmpty()) return true
        val haystack = buildString {
            append(observation.packageName).append(' ')
            append(observation.screenTitle).append(' ')
            observation.visibleTexts.forEach { append(it).append(' ') }
            if (observation.dialogDetected) append("dialog popup modal ")
            if (observation.permissionDialogDetected) append("permission ")
            if (observation.loadingDetected) append("loading ")
        }.lowercase()
        // Extract simple visible-text cue (e.g. "visible 'Allow'" or "shows login" or direct phrase)
        val normalized = cond
            .removePrefix("screen shows ")
            .removePrefix("it shows ")
            .removePrefix("there is ")
            .removeSuffix(" is visible")
            .removeSuffix(" appears")
            .removeSuffix(" দেখা যায়")
            .removeSuffix(" থাকে")
            .trim('\'', '"', ' ')
        return normalized.isEmpty() || haystack.contains(normalized)
    }

    /**
     * Returns the next pending, non-invalidated step whose dependency (if any) is satisfied.
     */
    fun nextPendingStep(
        plan: MultiAppPlan,
        completedIndices: Set<Int>,
        invalidatedIndices: Set<Int> = emptySet()
    ): MultiAppStep? =
        plan.steps.firstOrNull { step ->
            step.index !in completedIndices &&
                step.index !in invalidatedIndices &&
                (step.dependsOnStepIndex == null || step.dependsOnStepIndex in completedIndices)
        }
}
