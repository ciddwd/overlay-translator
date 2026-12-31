package com.gameocr.app.overlay

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.gameocr.app.R
import com.gameocr.app.data.FloatingMenu
import com.gameocr.app.data.FloatingSkill
import com.gameocr.app.data.MenuItemId

data class MenuItem(
    @DrawableRes val iconRes: Int,
    @DrawableRes val bgRes: Int,
    @StringRes val labelRes: Int,
    val onTap: () -> Unit
)

data class MenuItemPresentation(
    @DrawableRes val iconRes: Int,
    @StringRes val labelRes: Int,
)

object MenuItemRegistry {

    fun targetSkill(id: MenuItemId, currentSkill: FloatingSkill): FloatingSkill? {
        val skill = id.skill ?: return null
        return when (skill) {
            FloatingSkill.LOOP -> if (currentSkill == skill) FloatingSkill.FULL_SCREEN else skill
            FloatingSkill.FULL_SCREEN -> if (
                currentSkill == FloatingSkill.FULL_SCREEN || currentSkill == FloatingSkill.LOOP
            ) FloatingSkill.WORD_SELECT else skill
            else -> if (currentSkill == skill) FloatingSkill.WORD_SELECT else skill
        }
    }

    /** Shared by the settings preview, arc menu and quick panel. */
    fun skillPresentation(skill: FloatingSkill): MenuItemPresentation = when (skill) {
        FloatingSkill.FULL_SCREEN -> MenuItemPresentation(R.drawable.ic_menu_full_screen, R.string.menu_full_screen_skill)
        FloatingSkill.WORD_SELECT -> MenuItemPresentation(R.drawable.ic_menu_word_select, R.string.menu_word_select)
        FloatingSkill.LOOP -> MenuItemPresentation(R.drawable.ic_menu_loop, R.string.menu_loop_translate)
        FloatingSkill.INPUT_TRANSLATE -> MenuItemPresentation(R.drawable.ic_menu_input_translate, R.string.menu_input_translate)
        FloatingSkill.GESTURE -> MenuItemPresentation(R.drawable.ic_gesture_ball, R.string.gesture_mode)
        FloatingSkill.SPEECH -> MenuItemPresentation(R.drawable.ic_menu_speech, R.string.menu_speech_recognition)
    }

    fun presentation(id: MenuItemId, currentSkill: FloatingSkill): MenuItemPresentation {
        targetSkill(id, currentSkill)?.let { return skillPresentation(it) }
        return when (id) {
            MenuItemId.REGION -> MenuItemPresentation(R.drawable.ic_menu_region, R.string.menu_pick_region)
            MenuItemId.LANGUAGE_PAIR -> MenuItemPresentation(R.drawable.ic_menu_language_pair, R.string.menu_language_pair)
            MenuItemId.PRESET_SWITCH -> MenuItemPresentation(R.drawable.ic_menu_preset, R.string.menu_preset_switch)
            MenuItemId.SETTINGS -> MenuItemPresentation(R.drawable.ic_menu_settings, R.string.menu_open_settings)
            MenuItemId.HOME -> MenuItemPresentation(R.drawable.ic_menu_home, R.string.menu_open_main)
            else -> error("Mode slot $id must have a target skill")
        }
    }

    fun buildNextPageItem(onTap: () -> Unit): MenuItem = MenuItem(
        iconRes = R.drawable.ic_menu_next_page,
        bgRes = R.drawable.bg_arc_menu_item,
        labelRes = R.string.menu_next_page,
        onTap = onTap
    )

    fun build(
        ids: List<MenuItemId>,
        currentSkill: FloatingSkill,
        callbacks: Callbacks
    ): List<MenuItem> = ids.map { id ->
        val target = targetSkill(id, currentSkill)
        if (target != null) {
            buildSkillItem(target, callbacks)
        } else {
            val presentation = presentation(id, currentSkill)
            MenuItem(
                iconRes = presentation.iconRes,
                bgRes = R.drawable.bg_arc_menu_item,
                labelRes = presentation.labelRes,
                onTap = when (id) {
                    MenuItemId.REGION -> callbacks.onRegion
                    MenuItemId.LANGUAGE_PAIR -> callbacks.onLanguagePair
                    MenuItemId.PRESET_SWITCH -> callbacks.onPresetSwitch
                    MenuItemId.SETTINGS -> callbacks.onOpenSettings
                    MenuItemId.HOME -> callbacks.onOpenMain
                    else -> error("Mode slot $id must have a target skill")
                },
            )
        }
    }

    internal fun buildSkillItem(
        targetSkill: FloatingSkill,
        callbacks: Callbacks,
    ): MenuItem {
        val presentation = skillPresentation(targetSkill)
        return MenuItem(
            iconRes = presentation.iconRes,
            bgRes = R.drawable.bg_arc_menu_item,
            labelRes = presentation.labelRes,
            onTap = when (targetSkill) {
                FloatingSkill.FULL_SCREEN -> callbacks.onSwitchToFullScreen
                FloatingSkill.WORD_SELECT -> callbacks.onSwitchToWordSelect
                FloatingSkill.LOOP -> callbacks.onSwitchToLoop
                FloatingSkill.INPUT_TRANSLATE -> callbacks.onSwitchToInputTranslate
                FloatingSkill.GESTURE -> callbacks.onSwitchToGesture
                FloatingSkill.SPEECH -> callbacks.onSwitchToSpeech
            },
        )
    }

    /**
     * pageSize is the total number of visible buttons, including the Next page button.
     * For example, pageSize=6 means up to 5 real actions plus 1 Next page button.
     * When pagination is needed, every page includes Next; the last page loops back to page 0.
     */
    fun paginate(
        items: List<MenuItem>,
        pageSize: Int = FloatingMenu.DEFAULT_PAGE_SIZE,
        onNextPage: (Int) -> Unit
    ): List<List<MenuItem>> {
        val normalizedPageSize = FloatingMenu.coercePageSize(pageSize)
        if (items.size <= normalizedPageSize) return listOf(items)

        val realItemsPerPage = normalizedPageSize - 1
        val pageCount = (items.size + realItemsPerPage - 1) / realItemsPerPage
        val pages = mutableListOf<List<MenuItem>>()
        for (pageIndex in 0 until pageCount) {
            val start = pageIndex * realItemsPerPage
            val end = minOf(start + realItemsPerPage, items.size)
            val chunk = items.subList(start, end).toMutableList()
            val targetPage = (pageIndex + 1) % pageCount
            chunk.add(buildNextPageItem { onNextPage(targetPage) })
            pages.add(chunk)
        }
        return pages
    }

    data class Callbacks(
        val onSwitchToLoop: () -> Unit,
        val onRegion: () -> Unit,
        val onLanguagePair: () -> Unit,
        val onOpenMain: () -> Unit,
        val onOpenSettings: () -> Unit,
        val onPresetSwitch: () -> Unit,
        val onSwitchToFullScreen: () -> Unit,
        val onSwitchToWordSelect: () -> Unit,
        val onSwitchToInputTranslate: () -> Unit,
        val onSwitchToGesture: () -> Unit,
        val onSwitchToSpeech: () -> Unit = {},
    )
}
