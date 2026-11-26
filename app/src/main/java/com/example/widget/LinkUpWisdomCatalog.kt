package com.example.widget

import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan

data class WisdomQuoteEntry(
    val text: String,
    val theme: String,
    val highlightWord: String
)

object LinkUpWisdomCatalog {

    private val highlightCyanColor = Color.parseColor("#FF5CE1FF")

    val quotes: List<WisdomQuoteEntry> = listOf(
        // Discipline (11)
        WisdomQuoteEntry("Great things are done by small steps.", "Discipline", "small steps"),
        WisdomQuoteEntry("Discipline turns daily choices into lasting strength.", "Discipline", "Discipline"),
        WisdomQuoteEntry("Consistency quietly outperforms occasional bursts of effort.", "Discipline", "Consistency"),
        WisdomQuoteEntry("Show up on ordinary days and extraordinary results follow.", "Discipline", "ordinary days"),
        WisdomQuoteEntry("Master your morning routine and the day obeys.", "Discipline", "morning"),
        WisdomQuoteEntry("Small promises kept to yourself build unshakable trust.", "Discipline", "unshakable trust"),
        WisdomQuoteEntry("Order in your habits creates freedom in your mind.", "Discipline", "freedom"),
        WisdomQuoteEntry("Effort compounds long after motivation fades.", "Discipline", "compounds"),
        WisdomQuoteEntry("Stay faithful to the process even when applause is absent.", "Discipline", "process"),
        WisdomQuoteEntry("Steady discipline bridges dreams and reality.", "Discipline", "discipline"),
        WisdomQuoteEntry("Finish what you start with quiet pride.", "Discipline", "Finish"),

        // Patience (11)
        WisdomQuoteEntry("Patience gives every seed time to reach the light.", "Patience", "Patience"),
        WisdomQuoteEntry("Quiet waters run deep and steady.", "Patience", "steady"),
        WisdomQuoteEntry("Trust slow progress; strong roots grow unseen.", "Patience", "strong roots"),
        WisdomQuoteEntry("Calm persistence opens doors that haste keeps shut.", "Patience", "persistence"),
        WisdomQuoteEntry("Give good work the time it deserves to mature.", "Patience", "time"),
        WisdomQuoteEntry("Wait with purpose, never with passivity.", "Patience", "purpose"),
        WisdomQuoteEntry("A calm mind hears answers that worry drowns out.", "Patience", "calm mind"),
        WisdomQuoteEntry("Even the tallest mountain is climbed one breath at a time.", "Patience", "one breath"),
        WisdomQuoteEntry("Delay is often preparation in disguise.", "Patience", "preparation"),
        WisdomQuoteEntry("Breathe deeply; rushing rarely improves the path ahead.", "Patience", "deeply"),
        WisdomQuoteEntry("Steady patience outlasts every passing storm.", "Patience", "patience"),

        // Learning (11)
        WisdomQuoteEntry("Curiosity keeps the mind young and open.", "Learning", "Curiosity"),
        WisdomQuoteEntry("Every mistake carries a lesson waiting to be noticed.", "Learning", "lesson"),
        WisdomQuoteEntry("Listen closely; wisdom often speaks in quiet voices.", "Learning", "wisdom"),
        WisdomQuoteEntry("Learn something honest each day and you never stand still.", "Learning", "Learn"),
        WisdomQuoteEntry("Questions are the keys that unlock deeper understanding.", "Learning", "Questions"),
        WisdomQuoteEntry("Humility invites knowledge; pride closes the door.", "Learning", "Humility"),
        WisdomQuoteEntry("Read widely, reflect deeply, apply wisely.", "Learning", "wisely"),
        WisdomQuoteEntry("Skill grows wherever attention and practice meet.", "Learning", "practice"),
        WisdomQuoteEntry("Every expert once began with a single honest question.", "Learning", "began"),
        WisdomQuoteEntry("Understanding outlives memorized answers.", "Learning", "Understanding"),
        WisdomQuoteEntry("Keep refining your craft with patient curiosity.", "Learning", "craft"),

        // Courage (11)
        WisdomQuoteEntry("Courage begins the moment you take the first honest step.", "Courage", "Courage"),
        WisdomQuoteEntry("Act with clarity even when certainty is incomplete.", "Courage", "clarity"),
        WisdomQuoteEntry("Fear shrinks each time you face it directly.", "Courage", "face it"),
        WisdomQuoteEntry("Bravery is choosing what is right over what is easy.", "Courage", "right"),
        WisdomQuoteEntry("Step forward softly if you must, yet keep moving.", "Courage", "forward"),
        WisdomQuoteEntry("Calm resolve is stronger than loud confidence.", "Courage", "resolve"),
        WisdomQuoteEntry("Stand steady in your values when the crowd shifts.", "Courage", "steady"),
        WisdomQuoteEntry("Begin before everything looks perfect.", "Courage", "Begin"),
        WisdomQuoteEntry("Resilience turns setbacks into fresh starting lines.", "Courage", "Resilience"),
        WisdomQuoteEntry("Speak the truth kindly and carry no regret.", "Courage", "truth"),
        WisdomQuoteEntry("New horizons appear only after leaving familiar shores.", "Courage", "horizons"),

        // Focus (11)
        WisdomQuoteEntry("Energy flows where your attention settles.", "Focus", "attention"),
        WisdomQuoteEntry("Protect your focus as closely as your time.", "Focus", "focus"),
        WisdomQuoteEntry("Simplicity removes noise so purpose shines through.", "Focus", "Simplicity"),
        WisdomQuoteEntry("Do one meaningful task well before chasing ten.", "Focus", "meaningful"),
        WisdomQuoteEntry("Clarity comes from subtracting what no longer matters.", "Focus", "Clarity"),
        WisdomQuoteEntry("A quiet workspace nurtures sharp thinking.", "Focus", "sharp thinking"),
        WisdomQuoteEntry("Guard your mornings for the work that defines you.", "Focus", "mornings"),
        WisdomQuoteEntry("Presence turns ordinary minutes into solid achievement.", "Focus", "Presence"),
        WisdomQuoteEntry("Direction matters far more than constant speed.", "Focus", "Direction"),
        WisdomQuoteEntry("Clear priorities make difficult decisions effortless.", "Focus", "priorities"),
        WisdomQuoteEntry("Give this exact moment your undivided care.", "Focus", "moment"),

        // Growth (11)
        WisdomQuoteEntry("Every sunrise offers room to grow wiser.", "Growth", "grow"),
        WisdomQuoteEntry("Stretch beyond comfort gently every single week.", "Growth", "Stretch"),
        WisdomQuoteEntry("Real progress feels subtle until you look back a year.", "Growth", "progress"),
        WisdomQuoteEntry("Adapt like water; keep your purpose while shaping your path.", "Growth", "Adapt"),
        WisdomQuoteEntry("Challenges reveal strengths you have not met yet.", "Growth", "strengths"),
        WisdomQuoteEntry("Compete gently with yesterday's version of yourself.", "Growth", "yesterday's"),
        WisdomQuoteEntry("Bloom where discipline meets sincere effort.", "Growth", "Bloom"),
        WisdomQuoteEntry("Character is forged in quiet choices no one applauds.", "Growth", "Character"),
        WisdomQuoteEntry("Keep evolving without losing your kindness.", "Growth", "kindness"),
        WisdomQuoteEntry("Small improvements every day create remarkable change.", "Growth", "remarkable"),
        WisdomQuoteEntry("Nurture habits worthy of the future you want.", "Growth", "future"),

        // Time (11)
        WisdomQuoteEntry("Time spent wisely never feels wasted.", "Time", "wisely"),
        WisdomQuoteEntry("Invest today's hours where tomorrow will thank you.", "Time", "tomorrow"),
        WisdomQuoteEntry("Every second is a quiet invitation to choose well.", "Time", "second"),
        WisdomQuoteEntry("Respect your hours; they are the fabric of life.", "Time", "hours"),
        WisdomQuoteEntry("Slow down enough to notice what truly deserves your time.", "Time", "notice"),
        WisdomQuoteEntry("The right moment is shaped by what you prepare now.", "Time", "prepare"),
        WisdomQuoteEntry("Never trade long-term peace for short-term haste.", "Time", "peace"),
        WisdomQuoteEntry("Even five focused minutes can shift the whole day.", "Time", "focused"),
        WisdomQuoteEntry("Let yesterday teach you without anchoring your feet.", "Time", "teach"),
        WisdomQuoteEntry("Balance effort with rest so every season lasts.", "Time", "Balance"),
        WisdomQuoteEntry("Make each hour count toward something kind or useful.", "Time", "kind"),

        // Friendship (11)
        WisdomQuoteEntry("True friendship doubles joy and divides every burden.", "Friendship", "friendship"),
        WisdomQuoteEntry("Kind words leave warm echoes long after they are spoken.", "Friendship", "Kind words"),
        WisdomQuoteEntry("Check in gently on the people who brighten your life.", "Friendship", "brighten"),
        WisdomQuoteEntry("Loyalty shows in small acts of presence.", "Friendship", "Loyalty"),
        WisdomQuoteEntry("Listen to understand before rushing to reply.", "Friendship", "understand"),
        WisdomQuoteEntry("Walk alongside people who make honesty feel safe.", "Friendship", "honesty"),
        WisdomQuoteEntry("Gratitude turns good company into lasting treasure.", "Friendship", "Gratitude"),
        WisdomQuoteEntry("Generosity of spirit enriches giver and friend alike.", "Friendship", "Generosity"),
        WisdomQuoteEntry("Shared laughter heals what long speeches cannot.", "Friendship", "laughter"),
        WisdomQuoteEntry("Remember names, keep promises, and show up on time.", "Friendship", "promises"),
        WisdomQuoteEntry("Together, steady steps carry farther than solitary haste.", "Friendship", "Together"),

        // Success (11)
        WisdomQuoteEntry("Lasting success grows from usefulness and integrity.", "Success", "integrity"),
        WisdomQuoteEntry("Excellence is care repeated until it becomes second nature.", "Success", "Excellence"),
        WisdomQuoteEntry("Deliver quality even in details nobody checks.", "Success", "quality"),
        WisdomQuoteEntry("Preparation meets opportunity with quiet confidence.", "Success", "Preparation"),
        WisdomQuoteEntry("Stay grateful in victory and steady in defeat.", "Success", "steady"),
        WisdomQuoteEntry("True achievement leaves both craft and people better.", "Success", "better"),
        WisdomQuoteEntry("Build value steadily; recognition follows naturally.", "Success", "value"),
        WisdomQuoteEntry("Focus on serving well rather than impressing quickly.", "Success", "serving"),
        WisdomQuoteEntry("Clear goals paired with calm execution win the long race.", "Success", "execution"),
        WisdomQuoteEntry("Keep your standards high and your ego light.", "Success", "standards"),
        WisdomQuoteEntry("Reliability is one of the rarest forms of brilliance.", "Success", "Reliability"),

        // Self-improvement (11)
        WisdomQuoteEntry("Refine your thoughts; actions naturally follow.", "Self-improvement", "thoughts"),
        WisdomQuoteEntry("Replace harsh self-doubt with honest daily practice.", "Self-improvement", "practice"),
        WisdomQuoteEntry("Rest well so tomorrow's mind meets life clearly.", "Self-improvement", "Rest well"),
        WisdomQuoteEntry("Tidy spaces invite calm, creative work.", "Self-improvement", "calm"),
        WisdomQuoteEntry("Speak gently to yourself while holding firm standards.", "Self-improvement", "gently"),
        WisdomQuoteEntry("Replace excuses with one concrete step forward.", "Self-improvement", "step forward"),
        WisdomQuoteEntry("Mindfulness keeps the heart steady amidst busy days.", "Self-improvement", "Mindfulness"),
        WisdomQuoteEntry("Keep promises to your health as seriously as work.", "Self-improvement", "health"),
        WisdomQuoteEntry("Choose progress over perfection every single morning.", "Self-improvement", "progress"),
        WisdomQuoteEntry("Quiet reflection turns experience into wisdom.", "Self-improvement", "reflection"),
        WisdomQuoteEntry("Become someone your future self deeply respects.", "Self-improvement", "respects")
    )

    fun formatHighlightedQuote(entry: WisdomQuoteEntry): CharSequence {
        val display = "\u201C${entry.text}\u201D"
        val spannable = SpannableString(display)
        spannable.setSpan(
            ForegroundColorSpan(highlightCyanColor),
            0,
            1,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        spannable.setSpan(
            ForegroundColorSpan(highlightCyanColor),
            display.length - 1,
            display.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        val wordIdx = display.indexOf(entry.highlightWord, ignoreCase = true)
        if (wordIdx >= 0) {
            spannable.setSpan(
                ForegroundColorSpan(highlightCyanColor),
                wordIdx,
                wordIdx + entry.highlightWord.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return spannable
    }
}
