package com.socialreset.app.keeper

/** The table that decides. Pure: intent, strictness and counters in, verdict out. */
object KeeperPolicy {
    const val MAX_USER_TURNS = 6
    private const val DEFAULT_MINUTES = 10
    private const val HABIT_SCORE = 6

    data class Request(
        val intent: Intent,
        /** The user's setting, 1..5. */
        val strictness: Int,
        val localHour: Int,
        val habitScore: Int = 0,
        /** Minutes the user named, if any. */
        val minutesAsked: Int? = null,
        /** The Keeper already asked back once in this check-in. */
        val alreadyAsked: Boolean = false,
        /** Including the message being judged. */
        val userTurns: Int = 1,
        val keeperPassesToday: Int = 0,
        /** The most that can be offered in this check-in, once an offer has been made. */
        val ceiling: Int? = null,
        val currentOffer: Int? = null,
        val wantsMore: Boolean = false,
        /** The phone sorted the reason by itself. A reason it cannot read must not cost the user a hold. */
        val guessed: Boolean = false,
    )

    fun capMinutes(strictness: Int): Int = listOf(30, 20, 15, 10, 5)[index(strictness)]
    /** What to choose from when up to [most] minutes are allowed and [offer] is on the table. */
    fun choices(offer: Int, most: Int): List<Int> = (listOf(5, 10, 15, 20, 30).filter { it < most } + offer + most).distinct().sorted()

    fun passesPerDay(strictness: Int): Int = listOf(8, 6, 4, 3, 1)[index(strictness)]
    fun holdSeconds(strictness: Int): Long = listOf(2, 5, 5, 10, 20)[index(strictness)] * 60L

    fun budgetSpent(strictness: Int, keeperPassesToday: Int): Boolean = keeperPassesToday >= passesPerDay(strictness)

    fun decide(request: Request): Verdict {
        val hold = Verdict.Hold(holdSeconds(request.strictness))
        if (budgetSpent(request.strictness, request.keeperPassesToday) || request.userTurns > MAX_USER_TURNS) return hold

        // Once minutes are on the table the talk is about how many, never past what was allowed.
        if (request.ceiling != null) {
            val wanted = request.minutesAsked
                ?: if (request.wantsMore) request.ceiling else request.currentOffer ?: request.ceiling
            return Verdict.Pass(wanted.coerceIn(1, request.ceiling))
        }

        val ceiling = ceiling(request)
        return when (cell(request.intent, column(request))) {
            Cell.PASS -> pass(request, ceiling)
            Cell.HOLD ->
                if (request.guessed && request.intent == Intent.VAGUE && !request.alreadyAsked) askOr(hold, request) else hold
            Cell.ASK_THEN_PASS, Cell.ASK_THEN_HALF -> if (request.alreadyAsked) pass(request, ceiling) else askOr(hold, request)
            Cell.ASK_THEN_HOLD -> if (request.alreadyAsked) hold else askOr(hold, request)
        }
    }

    /** The most this intent can get right now. */
    fun ceiling(request: Request): Int {
        val cap = capMinutes(request.strictness)
        val half = cell(request.intent, column(request)) == Cell.ASK_THEN_HALF
        return if (half) (cap / 2).coerceAtLeast(1) else cap
    }

    private fun pass(request: Request, ceiling: Int) =
        Verdict.Pass((request.minutesAsked ?: DEFAULT_MINUTES).coerceIn(1, ceiling))

    /** No question on the last turn: there would be no turn left to answer it. */
    private fun askOr(hold: Verdict, request: Request) =
        if (request.userTurns >= MAX_USER_TURNS) hold else Verdict.Ask

    /** Late at night and in a habit loop everything but a real need is judged one step stricter. */
    private fun column(request: Request): Int {
        var column = request.strictness.coerceIn(1, 5)
        if (request.intent != Intent.NEED) {
            if (request.localHour >= 23 || request.localHour < 5) column++
            if (request.habitScore >= HABIT_SCORE) column++
        }
        return column.coerceAtMost(5)
    }

    private enum class Cell { PASS, ASK_THEN_PASS, ASK_THEN_HALF, ASK_THEN_HOLD, HOLD }

    private fun cell(intent: Intent, column: Int): Cell = when (intent) {
        Intent.NEED -> Cell.PASS
        Intent.BREAK -> listOf(Cell.PASS, Cell.PASS, Cell.PASS, Cell.ASK_THEN_HALF, Cell.HOLD)[column - 1]
        Intent.VAGUE -> listOf(Cell.PASS, Cell.ASK_THEN_PASS, Cell.ASK_THEN_HOLD, Cell.HOLD, Cell.HOLD)[column - 1]
        Intent.URGE -> listOf(Cell.ASK_THEN_PASS, Cell.ASK_THEN_HOLD, Cell.HOLD, Cell.HOLD, Cell.HOLD)[column - 1]
    }

    private fun index(strictness: Int) = strictness.coerceIn(1, 5) - 1
}
