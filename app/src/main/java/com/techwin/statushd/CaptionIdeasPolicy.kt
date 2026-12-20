package com.techwin.statushd

object CaptionIdeasPolicy {

    private val allStyles = setOf(
        PhotoCaptionStyle.SIGNAL,
        PhotoCaptionStyle.JOURNAL,
        PhotoCaptionStyle.TERMINAL
    )

    private val techStyles = setOf(
        PhotoCaptionStyle.SIGNAL,
        PhotoCaptionStyle.TERMINAL
    )

    val IDEAS = listOf(
        // MOMENTS
        CaptionIdea("moments_1", "A moment worth keeping", CaptionIdeaCategory.MOMENTS, allStyles),
        CaptionIdea("moments_2", "The little things", CaptionIdeaCategory.MOMENTS, allStyles),
        CaptionIdea("moments_3", "Right here, right now", CaptionIdeaCategory.MOMENTS, allStyles),
        CaptionIdea("moments_4", "Made of memories", CaptionIdeaCategory.MOMENTS, allStyles),
        CaptionIdea("moments_5", "This one stays", CaptionIdeaCategory.MOMENTS, allStyles),
        CaptionIdea("moments_6", "Captured magic", CaptionIdeaCategory.MOMENTS, allStyles),
        CaptionIdea("moments_7", "Nothing but good vibes", CaptionIdeaCategory.MOMENTS, allStyles),
        CaptionIdea("moments_8", "Core memory", CaptionIdeaCategory.MOMENTS, allStyles),

        // TRAVEL
        CaptionIdea("travel_1", "Somewhere along the way", CaptionIdeaCategory.TRAVEL, allStyles),
        CaptionIdea("travel_2", "Another place, another story", CaptionIdeaCategory.TRAVEL, allStyles),
        CaptionIdea("travel_3", "Chasing new horizons", CaptionIdeaCategory.TRAVEL, allStyles),
        CaptionIdea("travel_4", "The journey continues", CaptionIdeaCategory.TRAVEL, allStyles),
        CaptionIdea("travel_5", "Miles and memories", CaptionIdeaCategory.TRAVEL, allStyles),
        CaptionIdea("travel_6", "Out of office", CaptionIdeaCategory.TRAVEL, allStyles),
        CaptionIdea("travel_7", "Wandering freely", CaptionIdeaCategory.TRAVEL, allStyles),
        CaptionIdea("travel_8", "New coordinates", CaptionIdeaCategory.TRAVEL, allStyles),

        // CELEBRATION
        CaptionIdea("celebration_1", "A day to remember", CaptionIdeaCategory.CELEBRATION, allStyles),
        CaptionIdea("celebration_2", "Here's to what comes next", CaptionIdeaCategory.CELEBRATION, allStyles),
        CaptionIdea("celebration_3", "We made it", CaptionIdeaCategory.CELEBRATION, allStyles),
        CaptionIdea("celebration_4", "Let the good times begin", CaptionIdeaCategory.CELEBRATION, allStyles),
        CaptionIdea("celebration_5", "Worth celebrating", CaptionIdeaCategory.CELEBRATION, allStyles),
        CaptionIdea("celebration_6", "Cheers to this", CaptionIdeaCategory.CELEBRATION, allStyles),
        CaptionIdea("celebration_7", "Best day ever", CaptionIdeaCategory.CELEBRATION, allStyles),
        CaptionIdea("celebration_8", "Unforgettable", CaptionIdeaCategory.CELEBRATION, allStyles),

        // MOTIVATION
        CaptionIdea("motivation_1", "Keep moving forward", CaptionIdeaCategory.MOTIVATION, allStyles),
        CaptionIdea("motivation_2", "Progress over perfection", CaptionIdeaCategory.MOTIVATION, allStyles),
        CaptionIdea("motivation_3", "One step at a time", CaptionIdeaCategory.MOTIVATION, allStyles),
        CaptionIdea("motivation_4", "Built through persistence", CaptionIdeaCategory.MOTIVATION, allStyles),
        CaptionIdea("motivation_5", "The next chapter starts now", CaptionIdeaCategory.MOTIVATION, allStyles),
        CaptionIdea("motivation_6", "Stay focused", CaptionIdeaCategory.MOTIVATION, allStyles),
        CaptionIdea("motivation_7", "Keep showing up", CaptionIdeaCategory.MOTIVATION, allStyles),
        CaptionIdea("motivation_8", "Believe in the process", CaptionIdeaCategory.MOTIVATION, allStyles),

        // TECH
        CaptionIdea("tech_1", "BUILD COMPLETE", CaptionIdeaCategory.TECH, techStyles),
        CaptionIdea("tech_2", "STATUS: READY", CaptionIdeaCategory.TECH, techStyles),
        CaptionIdea("tech_3", "NEXT STEP", CaptionIdeaCategory.TECH, techStyles),
        CaptionIdea("tech_4", "SYSTEM ONLINE", CaptionIdeaCategory.TECH, techStyles),
        CaptionIdea("tech_5", "EXPORT VERIFIED", CaptionIdeaCategory.TECH, techStyles),
        CaptionIdea("tech_6", "INITIALIZING", CaptionIdeaCategory.TECH, techStyles),
        CaptionIdea("tech_7", "TASK SUCCESSFUL", CaptionIdeaCategory.TECH, techStyles),
        CaptionIdea("tech_8", "CONNECTION ESTABLISHED", CaptionIdeaCategory.TECH, techStyles),

        // MINIMAL
        CaptionIdea("minimal_1", "Today", CaptionIdeaCategory.MINIMAL, allStyles),
        CaptionIdea("minimal_2", "Here", CaptionIdeaCategory.MINIMAL, allStyles),
        CaptionIdea("minimal_3", "Unwritten", CaptionIdeaCategory.MINIMAL, allStyles),
        CaptionIdea("minimal_4", "Still growing", CaptionIdeaCategory.MINIMAL, allStyles),
        CaptionIdea("minimal_5", "In progress", CaptionIdeaCategory.MINIMAL, allStyles),
        CaptionIdea("minimal_6", "Now", CaptionIdeaCategory.MINIMAL, allStyles),
        CaptionIdea("minimal_7", "Vibes", CaptionIdeaCategory.MINIMAL, allStyles),
        CaptionIdea("minimal_8", "Simply this", CaptionIdeaCategory.MINIMAL, allStyles)
    )

    fun getSuggestions(
        category: CaptionIdeaCategory,
        style: PhotoCaptionStyle,
        rotationOffset: Int = 0
    ): List<CaptionIdea> {
        val filtered = IDEAS.filter { it.category == category && it.supportedStyles.contains(style) }
        if (filtered.isEmpty()) return emptyList()

        val safeOffset = if (rotationOffset < 0) 0 else rotationOffset
        val startIndex = safeOffset % filtered.size

        val result = mutableListOf<CaptionIdea>()
        for (i in 0 until minOf(6, filtered.size)) {
            result.add(filtered[(startIndex + i) % filtered.size])
        }
        return result
    }
}
