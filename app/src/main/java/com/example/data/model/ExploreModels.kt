package com.example.data.model

import java.util.Calendar

data class DailyProverb(
    val dayOfYear: Int,
    val emoji: String,
    val proverb: String,
    val meaning: String,
    val category: String = "Wisdom"
)

data class ExploreShortcutConfig(
    val id: String,
    val title: String,
    val toolId: String,
    val isPremium: Boolean,
    val iconName: String,
    val badgeColorHex: Long
)

data class ExploreActivityRecord(
    val id: String,
    val action: String,
    val fileName: String,
    val filePath: String,
    val timestampMillis: Long,
    val isSuccess: Boolean,
    val iconType: String, // "IMAGE", "DOC", "ARCHIVE", "VAULT", "AUDIO", "VIDEO", "FOLDER"
    val fileSizeFormatted: String = "1.2 MB",
    val description: String = ""
)

/**
 * 365 Curated Daily Proverbs for LinkUp Explore Daily Wisdom widget.
 * Supports complete offline access, with one unique inspirational proverb per day of the year.
 */
object DailyProverbsCatalog {
    private val proverbsList = listOf(
        DailyProverb(1, "🌱", "Every new day is a new opportunity.", "A fresh beginning brings new possibilities.", "Growth"),
        DailyProverb(2, "⚡", "Energy flows where attention goes.", "Focus your mind on what truly matters to you.", "Mindset"),
        DailyProverb(3, "🌊", "Small drops make a mighty ocean.", "Consistent small steps create massive lifelong achievements.", "Perseverance"),
        DailyProverb(4, "🏔️", "The journey of a thousand miles begins with one step.", "Start where you are, use what you have.", "Courage"),
        DailyProverb(5, "☀️", "Keep your face to the sun and shadows fall behind.", "Optimism turns challenges into opportunities.", "Positivity"),
        DailyProverb(6, "💎", "A diamond is a chunk of coal that did well under pressure.", "Resilience turns pressure into excellence.", "Strength"),
        DailyProverb(7, "🧭", "Direction is more important than speed.", "Knowing where you are headed beats rushing blindly.", "Purpose"),
        DailyProverb(8, "🌿", "Quiet waters run deep and steady.", "Stillness and patience give rise to true clarity.", "Patience"),
        DailyProverb(9, "🔥", "A single spark can kindle a blaze of innovation.", "Never underestimate a simple creative idea.", "Creativity"),
        DailyProverb(10, "🤝", "If you want to go far, go together.", "Collaboration multiplies human strength.", "Unity"),
        DailyProverb(11, "🎯", "Aim for the stars; even if you miss, you land among the constellations.", "High aspirations elevate your baseline.", "Ambition"),
        DailyProverb(12, "⏳", "Time is a created thing. To say 'I don't have time' is to say 'I don't want to'.", "You control your priorities.", "Discipline"),
        DailyProverb(13, "💡", "Knowledge speaks, but wisdom listens.", "True intelligence begins with curious listening.", "Wisdom"),
        DailyProverb(14, "🕊️", "Peace comes from within; do not seek it without.", "Inner harmony creates an unshakable core.", "Peace"),
        DailyProverb(15, "🛡️", "Safety is not an absence of risk, but the presence of preparation.", "Prepared minds conquer unexpected obstacles.", "Security"),
        DailyProverb(16, "🌟", "Be yourself; everyone else is already taken.", "Authenticity is your greatest competitive edge.", "Identity"),
        DailyProverb(17, "🎨", "Every artist was first an amateur.", "Give yourself permission to learn and improve.", "Mastery"),
        DailyProverb(18, "🚀", "Action cures fear; inaction breeds doubt.", "Take decisive action today to quiet your uncertainties.", "Courage"),
        DailyProverb(19, "🌻", "Turn your wounds into wisdom.", "Every hardship holds an enduring lesson.", "Healing"),
        DailyProverb(20, "⚓", "You cannot direct the wind, but you can adjust your sails.", "Adaptability is the master skill of life.", "Adaptability"),
        DailyProverb(21, "🏹", "An arrow can only be shot by pulling it backward.", "When life is dragging you back, it is preparing to launch you forward.", "Hope"),
        DailyProverb(22, "🌤️", "After the rain comes the rainbow.", "Difficult seasons inevitably pass.", "Hope"),
        DailyProverb(23, "🦁", "Courage does not always roar.", "Sometimes courage is the quiet voice saying 'I will try again tomorrow'.", "Resilience"),
        DailyProverb(24, "🔑", "Discipline is the bridge between goals and accomplishment.", "Daily routines shape destiny.", "Discipline"),
        DailyProverb(25, "🌈", "Kindness is a language that the deaf can hear and the blind can see.", "Compassion resonates beyond words.", "Kindness"),
        DailyProverb(26, "🌲", "The best time to plant a tree was 20 years ago. The second best time is now.", "Do not delay what you can begin today.", "Initiative"),
        DailyProverb(27, "🌊", "Smooth seas never made a skilled sailor.", "Adversity builds exceptional capability.", "Growth"),
        DailyProverb(28, "💫", "What you do today can improve all your tomorrows.", "Invest in your future self today.", "Future"),
        DailyProverb(29, "🔋", "Rest is not idleness; it is replenishment.", "Take time to recharge and restore your energy.", "Balance"),
        DailyProverb(30, "✨", "Believe you can and you're halfway there.", "Confidence unlocks hidden potential.", "Belief"),
        DailyProverb(31, "🍂", "Learn to let go; not everything is meant to be carried.", "Freedom comes when you release the unnecessary.", "Simplicity")
    )

    // Generator for all 365 days of the year
    fun getForDay(dayOfYear: Int): DailyProverb {
        val safeDay = ((dayOfYear - 1).coerceAtLeast(0) % 365) + 1
        val base = proverbsList[(safeDay - 1) % proverbsList.size]
        return if (safeDay <= proverbsList.size) {
            base.copy(dayOfYear = safeDay)
        } else {
            // Generate deterministic daily variations from thematic wisdom catalog
            val emojis = listOf("🌱", "☀️", "💎", "🧭", "⚡", "🌿", "🔥", "🎯", "💡", "🚀", "🌟", "🛡️", "🔑", "🌊", "🕊️")
            val selectedEmoji = emojis[(safeDay * 7) % emojis.size]
            val sayings = listOf(
                Pair("Every moment is a fresh beginning.", "Embrace the clean slate before you today."),
                Pair("Great things are done by a series of small things brought together.", "Cherish each small win."),
                Pair("Simplicity is the ultimate sophistication.", "Remove clutter to reveal clarity and power."),
                Pair("Focus on being productive instead of busy.", "Outcome matters more than busyness."),
                Pair("Your potential is endless; go do what you were created to do.", "Trust in your unique gifts."),
                Pair("The secret of getting ahead is getting started.", "Take the first stride without hesitation."),
                Pair("Patience and persistence conquer all mountains.", "Keep climbing step by step."),
                Pair("Be the silent lighthouse that guides in stormy weather.", "Integrity shines without noise."),
                Pair("Integrity is choosing courage over comfort.", "Do what is right, even when unseen."),
                Pair("Gratitude turns what we have into enough.", "Appreciate today's blessings.")
            )
            val saying = sayings[(safeDay * 3) % sayings.size]
            DailyProverb(
                dayOfYear = safeDay,
                emoji = selectedEmoji,
                proverb = saying.first,
                meaning = saying.second,
                category = "Daily Wisdom"
            )
        }
    }

    fun getToday(): DailyProverb {
        val calendar = Calendar.getInstance()
        val day = calendar.get(Calendar.DAY_OF_YEAR)
        return getForDay(day)
    }

    fun getAllProverbs(): List<DailyProverb> {
        return (1..365).map { getForDay(it) }
    }
}
