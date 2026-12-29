package ai.orbitdrive.agent.computeruse

/**
 * Decomposes multi-app Android user goals into ordered [MultiAppStep]s with explicit
 * app transitions, dependencies, and verification goals (English & Bangla).
 */
object MultiAppTaskPlanner {

    private val CLAUSE_SPLIT = Regex("""(?i)\s*(?:,\s*then\s+|\s+then\s+|,\s*and then\s+|\s+and then\s+|,\s*তারপর\s+|\s+তারপর\s+|,\s*এরপর\s+|\s+এরপর\s+|,\s*)\s*""")
    private val SEARCH_FIND = Regex("""(?i)^(?:find|search(?: for)?|look up)\s+(.+)$""")
    private val READ_INFO = Regex("""(?i)^(?:read|summarize|check|explain)\s+(?:the\s+)?(.+)$""")

    fun decompose(rawGoal: String): MultiAppPlan? {
        val goal = rawGoal.trim()
        if (goal.isEmpty()) return null
        val rawClauses = CLAUSE_SPLIT.split(goal).map { it.trim().trimEnd('.', '।') }.filter { it.length >= 3 }
        val clauses = ArrayList<String>(rawClauses.size)
        for (c in rawClauses) {
            if (clauses.lastOrNull()?.equals(c, ignoreCase = true) != true) {
                clauses.add(c)
            }
        }
        if (clauses.size < 2) return null

        val steps = ArrayList<MultiAppStep>(clauses.size)
        var lastApp = ""

        for ((idx, clause) in clauses.withIndex()) {
            val dep = if (idx == 0) null else idx - 1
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
                else -> {
                    ComputerActionRequest(
                        type = ComputerActionType.READ_SCREEN,
                        targetQuery = clause,
                        appName = lastApp,
                        humanExplanation = clause
                    )
                }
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
                    }
                )
            )
        }
        return MultiAppPlan(goal = goal, steps = steps)
    }

    /**
     * Returns the next step whose dependency (if any) is satisfied and which has not completed yet.
     */
    fun nextPendingStep(plan: MultiAppPlan, completedIndices: Set<Int>): MultiAppStep? =
        plan.steps.firstOrNull { step ->
            step.index !in completedIndices &&
                (step.dependsOnStepIndex == null || step.dependsOnStepIndex in completedIndices)
        }
}
