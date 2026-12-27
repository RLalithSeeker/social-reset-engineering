package com.socialreset.app.keeper

import com.socialreset.app.rules.BlockCause

/** The Keeper that lives on the phone: sorts reasons by keyword and speaks in fixed lines. */
class LocalKeeper {
    fun classify(text: String): Intent {
        val words = text.lowercase().replace('’', '\'').replace(NEGATED, " ")
        val need = NEED.containsMatchIn(words)
        val urge = URGE.containsMatchIn(words)
        return when {
            isCrisis(text) -> Intent.NEED
            need && urge -> Intent.VAGUE
            need -> Intent.NEED
            urge -> Intent.URGE
            BREAK.containsMatchIn(words) -> Intent.BREAK
            else -> Intent.VAGUE
        }
    }

    /** Someone may be in danger. Nothing here jokes, argues or holds. */
    fun isCrisis(text: String): Boolean = CRISIS.containsMatchIn(text.lowercase().replace('’', '\''))

    fun greeting(appLabel: String, cause: BlockCause, personality: Personality, budgetSpent: Boolean): String {
        val why = when (cause) {
            is BlockCause.LimitReached ->
                if (cause.rule.minutesPerDay == 0) "You set $appLabel to stay closed today."
                else "You planned ${cause.rule.minutesPerDay} minutes for today and they are used."
            is BlockCause.ScheduleActive -> "$appLabel is closed during ${cause.rule.name}."
            is BlockCause.InFocus -> "You are in a focus session."
        }
        if (budgetSpent) return "$why You have used all of today's passes. You can still ask a person you trust."
        val question = when (personality) {
            Personality.GENTLE -> "What do you need it for?"
            Personality.BLUNT -> "Give me the reason."
            Personality.PLAYFUL -> "So, what is the mission?"
            Personality.WITTY -> "Make your case."
            Personality.ENCOURAGING -> "You are doing well. What do you need right now?"
            Personality.REFLECTIVE -> "What are you hoping to find there?"
            Personality.SKEPTICAL -> "Is this planned, or did your thumb decide?"
            Personality.CONCISE -> "Reason?"
        }
        return "$why $question"
    }

    fun line(verdict: Verdict, personality: Personality): String = when (verdict) {
        is Verdict.Pass -> {
            val time = minutes(verdict.minutes.toLong())
            when (personality) {
                Personality.GENTLE -> "That makes sense. I can open it for $time."
                Personality.BLUNT -> "Fine. $time, not more."
                Personality.PLAYFUL -> "Deal. $time on the clock."
                Personality.WITTY -> "Case accepted. $time."
                Personality.ENCOURAGING -> "Good that you checked in first. You can have $time."
                Personality.REFLECTIVE -> "You can have $time. Notice how it feels when it ends."
                Personality.SKEPTICAL -> "All right, $time. Do just that one thing."
                Personality.CONCISE -> "$time."
            }
        }
        is Verdict.Hold -> {
            val time = minutes(verdict.seconds / 60)
            when (personality) {
                Personality.GENTLE -> "Let's wait a little. We can talk again in $time."
                Personality.BLUNT -> "No. Come back in $time."
                Personality.PLAYFUL -> "Not this round. Next try in $time."
                Personality.WITTY -> "Case adjourned for $time."
                Personality.ENCOURAGING -> "You can sit this one out. We can talk again in $time."
                Personality.REFLECTIVE -> "Give the feeling $time and see if it is still there."
                Personality.SKEPTICAL -> "I'm not convinced. Ask again in $time."
                Personality.CONCISE -> "Not now. $time."
            }
        }
        Verdict.Ask -> when (personality) {
            Personality.GENTLE -> "Can you tell me a bit more about what you want to do there?"
            Personality.BLUNT -> "Too vague. What exactly?"
            Personality.PLAYFUL -> "I need one more clue. What will you do in there?"
            Personality.WITTY -> "Interesting opening. What is the actual plan?"
            Personality.ENCOURAGING -> "You are close. What is the one thing you want to do?"
            Personality.REFLECTIVE -> "What would be different after you open it?"
            Personality.SKEPTICAL -> "What exactly, and why now?"
            Personality.CONCISE -> "What for, exactly?"
        }
    }

    fun budgetSpentLine(): String = "All of today's passes are used, so I can't open it. You can ask a person you trust."

    fun crisisLine(): String =
        "That sounds really hard, and it matters more than any app. If you might be in danger, call your local " +
            "emergency number now, or reach someone you trust. You don't have to do this alone."

    fun talkReply(text: String, personality: Personality): String {
        if (isCrisis(text)) return crisisLine()
        val short = personality == Personality.BLUNT || personality == Personality.CONCISE || personality == Personality.SKEPTICAL
        return when (classify(text)) {
            Intent.URGE ->
                if (short) "That's the pull. What happened right before it?"
                else "That pull usually passes in a few minutes. What was going on just before it started?"
            Intent.BREAK -> "Rest is a fair thing to want. What kind of break would leave you feeling better afterwards?"
            Intent.NEED -> "It sounds like something concrete. What is the smallest next step?"
            Intent.VAGUE ->
                if (short) "Go on. What matters most in that?"
                else "I'm listening. What part of that is on your mind the most?"
        }
    }

    private fun minutes(count: Long) = if (count == 1L) "1 minute" else "$count minutes"

    private companion object {
        fun words(vararg alternatives: String) = Regex("\\b(?:${alternatives.joinToString("|")})\\b")

        /** "not for work" must not count as work. */
        val NEGATED = Regex("\\b(?:not|isn't|isnt|no)\\s+(?:(?:for|a|an|really|about|even|any)\\s+)*\\w+")

        val NEED = words(
            "work", "job", "boss", "client", "colleague", "meeting", "deadline", "project", "school", "class",
            "homework", "assignment", "exam", "study", "teacher", "doctor", "hospital", "medicine", "appointment",
            "emergency", "urgent", "address", "directions", "map", "ticket", "booking", "order", "delivery", "invoice",
            "payment", "pay", "bank", "refund", "otp", "verification", "log ?in code", "reply", "respond", "answer",
            "send", "message (?:my|a|the|from)", "text (?:my|back)", "call (?:my|a|the|back)", "tell (?:my|him|her|them)",
            "look up", "find (?:the|a|my|out)", "recipe", "tutorial", "post (?:the|an?|our|my)", "upload",
            "alarm", "timer", "reminder", "train", "bus", "flight", "taxi", "cab", "ride", "password", "contact",
            "pick ?up", "event", "landlord", "customer", "support",
        )
        val URGE = words(
            "bored", "boring", "scroll(?:ing)?", "just (?:want|wanna|because)", "one more (?:video|reel|post|episode|time)",
            "can't stop", "cant stop", "can't help", "habit", "craving", "crave", "itch(?:ing)?", "fomo", "addicted",
            "automatic(?:ally)?", "dunno", "don't know", "dont know", "idk", "missing out", "procrastinat\\w+",
            "avoid(?:ing)?", "gimme", "kill (?:some )?time",
        )
        val BREAK = words(
            "break", "relax(?:ing)?", "rest(?:ing)?", "unwind", "chill", "lunch", "coffee", "tired", "long day",
            "decompress", "wind down", "finished", "done with", "reward", "commute", "waiting", "free time",
        )
        val CRISIS = words(
            "suicid\\w*", "kill(?:ing)? myself", "end(?:ing)? my life", "end it all", "want to die", "wanna die",
            "better off dead", "self[- ]?harm\\w*", "hurt(?:ing)? myself", "harm(?:ing)? myself", "cut(?:ting)? myself",
            "don't want to (?:live|be alive)", "dont want to (?:live|be alive)", "overdos\\w+",
            "(?:he|she|they)(?:'s| is|'re| are)? (?:hitting|beating|hurting) me", "i'm not safe", "i am not safe",
            // Hindi in Latin letters, in the spellings people type.
            "khud ?kh?ushi", "kh?ud ?kashi", "a+tma ?hat+ya",
            "mar(?:na)? (?:jaa?na )?(?:cha+h?a?ta|cha+h?a?ti)", "marna (?:hai|h)", "mar (?:jaa?u|jaa?un|jaa?unga|jaa?ungi|jaa?na)",
            "jaa?n (?:de|dena|dene|le|lena)", "jee?na (?:nahi|nhi|nahin|nai) (?:hai|h|cha+h?a?ta|cha+h?a?ti)",
            "(?:nahi|nhi|nahin|nai) jee?na", "kh?ud ko (?:maa?r|kaa?t|khatam|chot|nuksaa?n)\\w*",
            "zindagi (?:khatam|khtm)", "mujhe (?:maa?r|peet)(?:ta|te|ti)? (?:raha|rahi|rahe|rha|rhe|hai|h)",
        )
    }
}
