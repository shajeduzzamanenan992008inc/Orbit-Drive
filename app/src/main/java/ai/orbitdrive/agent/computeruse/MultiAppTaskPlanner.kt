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
    private val ARROW_SPLIT = Regex("""\s*(?:->|→)\s*""")
    private val COMPOUND_MSG_EN = Regex(
        """(?is)^(?:please\s+)?open\s+(whatsapp|messenger|facebook\s+messenger|telegram|sms|messages)\s*(?:,?\s*(?:and|then)?\s*)?(?:go\s+to|open|find|message|chat\s+with)\s+(.+?)(?:'s\s+chat|\s+chat)?\s*(?:,\s*(?:and|then)\s+|\s+(?:and|then)\s+)(?:(type|write|draft|paste|send)\s+(?:this\s+message|a\s+message|message|text)?\s*[:,-]?\s*["']?(.+?)["']?)$"""
    )
    private val COMPOUND_MSG_BN = Regex(
        """(?s)^(হোয়াটসঅ্যাপ|হোয়াটসঅ্যাপ|মেসেঞ্জার|টেলিগ্রাম|এসএমএস|whatsapp|messenger|telegram|sms)\s*(?:খোলো|খুলুন|ওপেন\s+করো|open)\s*[,\s]+(?:এবং|তারপর|আর)?\s*(.+?)(?:ের\s+চ্যাটে\s+যাও|এর\s+চ্যাটে\s+যাও|ের\s+চ্যাট\s+খোলো|এর\s+চ্যাট\s+খোলো|র\s+চ্যাটে\s+যাও|চ্যাটে\s+যাও|ের\s+সাথে\s+চ্যাট\s+খোলো|এর\s+সাথে\s+চ্যাট\s+খোলো|কে)\s*[,\s]*(?:এবং|তারপর|আর)?\s*(?:এই\s+মেসেজ(?:টা)?|মেসেজ(?:টা)?|বার্তা)?\s*[:,-]?\s*["']?(.+?)["']?\s*(টাইপ\s+করো|লিখো|লেখো|পেস্ট\s+করো|পাঠাও|সেন্ড\s+করো)\s*[।.!]*$"""
    )
    private val COMPOUND_MSG_BN_COLON = Regex(
        """(?s)^(হোয়াটসঅ্যাপ|হোয়াটসঅ্যাপ|মেসেঞ্জার|টেলিগ্রাম|এসএমএস|whatsapp|messenger|telegram|sms)\s*(?:খোলো|খুলুন|ওপেন\s+করো|open)\s*[,\s]+(?:এবং|তারপর|আর)?\s*(.+?)(?:ের\s+চ্যাটে\s+যাও|এর\s+চ্যাটে\s+যাও|ের\s+চ্যাট\s+খোলো|এর\s+চ্যাট\s+খোলো|র\s+চ্যাটে\s+যাও|চ্যাটে\s+যাও|ের\s+সাথে\s+চ্যাট\s+খোলো|এর\s+সাথে\s+চ্যাট\s+খোলো|কে)\s*[,\s]*(?:এবং|তারপর|আর)?\s*(?:এই\s+মেসেজ(?:টা)?|মেসেজ(?:টা)?|বার্তা)?\s*(টাইপ\s+করো|লিখো|লেখো|পেস্ট\s+করো|পাঠাও|সেন্ড\s+করো)\s*[:,-]\s*["']?(.+?)["']?\s*[।.!]*$"""
    )
    private val EXPLICIT_SEND_BN = Regex("""(?:পাঠাও|সেন্ড)""")

    fun buildDisambiguationPrompt(
        query: String,
        candidates: List<String>,
        preferBangla: Boolean = false
    ): String {
        val clean = candidates.map { it.trim() }.filter { it.isNotEmpty() }.take(4)
        val numbered = clean.mapIndexed { idx, name -> "${idx + 1}) $name" }.joinToString(", ")
        return if (preferBangla) {
            "'$query' নামে একাধিক চ্যাট পাওয়া গেছে: $numbered। কোনটি খুলব?"
        } else {
            "Multiple chats match '$query': $numbered. Which one should I open?"
        }
    }

    /**
     * Parses compound English, arrow-notation, or Bengali messaging commands into a structured
     * draft-first [MultiAppPlan] with explicit preconditions, post-action verification, and
     * confirmation gates for any outbound send step.
     */
    fun parseCompoundMessagingPlan(rawGoal: String): MultiAppPlan? {
        val goal = rawGoal.trim().trimEnd('.', '।')
        if (goal.isEmpty()) return null

        var appRaw = ""
        var recipient = ""
        var messageText = ""
        var explicitSend = false
        var isBangla = false

        COMPOUND_MSG_EN.matchEntire(goal)?.let { m ->
            appRaw = m.groupValues[1].trim()
            recipient = m.groupValues[2].trim().trimEnd('\'', ' ')
                .removeSuffix("'s")
                .removeSuffix(" chat")
                .trim()
            val verb = m.groupValues[3].trim().lowercase()
            messageText = m.groupValues[4].trim().trim('"', '\'')
            explicitSend = verb == "send"
        }

        if (appRaw.isEmpty()) {
            COMPOUND_MSG_BN_COLON.matchEntire(goal)?.let { m ->
                appRaw = m.groupValues[1].trim()
                recipient = m.groupValues[2].trim().trimEnd(',', ' ')
                val bnVerb = m.groupValues[3].trim()
                messageText = m.groupValues[4].trim().trim('"', '\'')
                explicitSend = EXPLICIT_SEND_BN.containsMatchIn(bnVerb)
                isBangla = true
            }
        }

        if (appRaw.isEmpty()) {
            COMPOUND_MSG_BN.matchEntire(goal)?.let { m ->
                appRaw = m.groupValues[1].trim()
                recipient = m.groupValues[2].trim().trimEnd(',', ' ')
                messageText = m.groupValues[3].trim().trim('"', '\'')
                val bnVerb = m.groupValues[4].trim()
                explicitSend = EXPLICIT_SEND_BN.containsMatchIn(bnVerb)
                isBangla = true
            }
        }

        if (appRaw.isEmpty() && ARROW_SPLIT.containsMatchIn(goal)) {
            val parts = ARROW_SPLIT.split(goal).map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.size >= 3) {
                val first = parts[0].replace(Regex("""(?i)^open\s+"""), "").trim()
                if (AppNavigationAdapters.forAppName(first) != null) {
                    appRaw = first
                    recipient = parts[1].replace(Regex("""(?i)^(?:go\s+to|chat\s+with|open)\s+"""), "")
                        .removeSuffix("'s chat")
                        .removeSuffix(" chat")
                        .trim()
                    val tail = parts.drop(2).joinToString(" -> ")
                    val tailMatch = Regex("""(?i)^(?:(type|write|draft|paste|send)\s+(?:draft\s+|message\s+)?[:,-]?\s*)?(.+)$""")
                        .matchEntire(tail)
                    val verb = tailMatch?.groupValues?.getOrNull(1)?.lowercase().orEmpty()
                    messageText = tailMatch?.groupValues?.getOrNull(2)?.trim()?.trim('"', '\'').orEmpty()
                    explicitSend = verb == "send"
                }
            }
        }

        if (appRaw.isEmpty() || recipient.isEmpty()) return null
        val adapter = AppNavigationAdapters.forAppName(appRaw) ?: return null
        val appLabel = adapter.displayName
        val cleanMsg = messageText.trim()

        val steps = mutableListOf(
            MultiAppStep(
                index = 0,
                description = if (isBangla) "$appLabel খোলো" else "Open $appLabel",
                targetApp = appLabel,
                actionHint = ComputerActionRequest(
                    type = ComputerActionType.OPEN_APP,
                    appName = appLabel,
                    expectedState = "foreground:${adapter.packages.first()}",
                    humanExplanation = "Launch $appLabel."
                ),
                dependsOnStepIndex = null,
                verificationGoal = "Confirm foreground package matches $appLabel.",
                riskCategory = "standard",
                fallbackHint = "Re-observe launcher or open via app drawer search."
            ),
            MultiAppStep(
                index = 1,
                description = if (isBangla) "$recipient এর চ্যাটে যাও" else "Open $recipient's chat",
                targetApp = appLabel,
                actionHint = ComputerActionRequest(
                    type = ComputerActionType.TAP,
                    targetQuery = recipient,
                    appName = appLabel,
                    expectedState = "chat:$recipient",
                    humanExplanation = "Search and open chat with $recipient."
                ),
                dependsOnStepIndex = 0,
                verificationGoal = "Confirm single chat match for $recipient and message composer visible.",
                riskCategory = "standard",
                fallbackHint = "Use search bar; if multiple chats match, prompt user for disambiguation."
            )
        )

        if (cleanMsg.isNotEmpty()) {
            steps.add(
                MultiAppStep(
                    index = 2,
                    description = if (isBangla) "ড্রাফট মেসেজ টাইপ করো" else "Type draft message",
                    targetApp = appLabel,
                    actionHint = ComputerActionRequest(
                        type = ComputerActionType.TYPE_TEXT,
                        text = cleanMsg,
                        appName = appLabel,
                        submitAfterType = false,
                        expectedState = "draft_ready",
                        humanExplanation = "Type draft message into composer without auto-sending."
                    ),
                    dependsOnStepIndex = 1,
                    verificationGoal = "Confirm exact draft text appears in the message box.",
                    riskCategory = "draft_only",
                    fallbackHint = "Focus composer field or use clipboard paste fallback.",
                    requiresConfirmation = false
                )
            )
        }

        if (explicitSend && cleanMsg.isNotEmpty()) {
            steps.add(
                MultiAppStep(
                    index = 3,
                    description = if (isBangla) "পাঠানোর আগে নিশ্চিত করুন" else "Confirm & send message",
                    targetApp = appLabel,
                    actionHint = ComputerActionRequest(
                        type = ComputerActionType.TAP,
                        targetQuery = "Send",
                        appName = appLabel,
                        expectedState = "message_sent",
                        humanExplanation = "Wait for explicit user confirmation before tapping Send."
                    ),
                    dependsOnStepIndex = 2,
                    verificationGoal = "Confirm user approved sending the verified draft.",
                    riskCategory = "outbound_send",
                    fallbackHint = "Leave draft staged for manual send.",
                    requiresConfirmation = true
                )
            )
        }

        return MultiAppPlan(goal = rawGoal.trim(), steps = steps)
    }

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
        parseCompoundMessagingPlan(goal)?.let { return it }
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
