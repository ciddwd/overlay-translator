package com.gameocr.app.data

internal object QuickPanelModes {
    const val VISIBLE_SLOT_COUNT = 6
    // A previous layout briefly expanded both saved sections to seven slots.
    private const val EXPANDED_AREA_SIZE = 7
    private val allModes = FloatingSkill.entries
    private val hiddenSlotCount = maxOf(VISIBLE_SLOT_COUNT, allModes.size - 1)
    val defaults = listOf(
        FloatingSkill.FULL_SCREEN,
        FloatingSkill.WORD_SELECT,
        FloatingSkill.LOOP,
        FloatingSkill.INPUT_TRANSLATE,
        FloatingSkill.GESTURE,
        FloatingSkill.SPEECH,
    )
    val defaultSlots: List<FloatingSkill?> = defaults + (allModes - defaults.toSet()) +
        List(hiddenSlotCount - (allModes.size - defaults.size)) { null }

    fun normalize(slots: List<FloatingSkill?>?): List<FloatingSkill?> {
        if (slots == null) return defaultSlots
        val savedVisibleCount = when (slots.size) {
            defaultSlots.size -> VISIBLE_SLOT_COUNT
            EXPANDED_AREA_SIZE * 2 -> EXPANDED_AREA_SIZE
            else -> return defaultSlots
        }
        val modes = slots.filterNotNull()
        if (modes.size != modes.toSet().size) return defaultSlots

        val visible = slots.take(VISIBLE_SLOT_COUNT).toMutableList()
        val extraVisible = slots.subList(VISIBLE_SLOT_COUNT, savedVisibleCount).firstOrNull()
        val freeVisibleSlot = visible.indexOf(null)
        if (extraVisible != null && freeVisibleSlot >= 0) visible[freeVisibleSlot] = extraVisible
        if (visible.all { it == null }) return defaultSlots

        val hidden = MutableList(hiddenSlotCount) { slots.getOrNull(savedVisibleCount + it) }
        val overflow = listOfNotNull(extraVisible).filterNot(visible::contains) +
            slots.drop(savedVisibleCount + hiddenSlotCount).filterNotNull()
        val unplaced = overflow + allModes.filterNot(modes::contains)
        for (mode in unplaced) hidden[hidden.indexOf(null)] = mode
        return visible + hidden
    }

    fun visible(slots: List<FloatingSkill?>?): List<FloatingSkill> =
        normalize(slots).take(VISIBLE_SLOT_COUNT).filterNotNull()
}
