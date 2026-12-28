package io.github.blackrelaxoo.foyarr.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.core.data.settings.HomeSection
import io.github.blackrelaxoo.foyarr.core.data.settings.HomeSections

/**
 * Choose and order the home screen's sections (PARITY). OK on a section opens a small menu: show
 * or hide it, move it up or down. The curated rows are one section, moved and switched as a whole.
 */
@Composable
fun HomeSectionsScreen(sections: HomeSections, change: ((HomeSections) -> HomeSections) -> Unit, liveTv: Boolean = false, requests: Boolean = false, onBack: () -> Unit) {
    var open by remember { mutableStateOf<HomeSection?>(null) }
    var focus by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val shown = stringResource(R.string.setting_on)
    val hidden = stringResource(R.string.setting_off)
    val all = sections.ordered()
    val order = all.filter { (it != HomeSection.LIVE_TV || liveTv) && (it != HomeSection.REQUESTS || requests) }
    SettingsList(
        title = stringResource(R.string.setting_home_sections),
        groups = listOf(
            SettingGroup(
                stringResource(R.string.home_sections_text),
                order.map { section ->
                    SettingLine(
                        label = sectionName(section),
                        value = if (section in sections.off) hidden else shown,
                        tag = "section-${section.name.lowercase()}",
                    ) { open = section }
                },
            ),
        ),
        onBack = onBack,
        focus = focus,
    )
    open?.let { section ->
        val index = order.indexOf(section)
        ItemMenu(
            title = sectionName(section),
            actions = buildList {
                add(
                    MenuAction(stringResource(if (section in sections.off) R.string.home_section_show else R.string.home_section_hide), "section-toggle") {
                        change { it.toggle(section) }
                    },
                )
                if (index > 0) add(MenuAction(stringResource(R.string.home_section_up), "section-up") { change { it.move(section, all.indexOf(order[index - 1]) - all.indexOf(section)) } })
                if (index < order.size - 1) add(MenuAction(stringResource(R.string.home_section_down), "section-down") { change { it.move(section, all.indexOf(order[index + 1]) - all.indexOf(section)) } })
            },
            onDismiss = {
                open = null
                // The focus stays with the section, also where it moved to.
                focus = "section-${section.name.lowercase()}" to (focus?.second ?: 0) + 1
            },
        )
    }
}

@Composable
private fun sectionName(section: HomeSection): String = stringResource(
    when (section) {
        HomeSection.CONTINUE -> R.string.row_continue
        HomeSection.NEXT_UP -> R.string.row_next_up
        HomeSection.REQUESTS -> R.string.row_requests
        HomeSection.NEW_EPISODES -> R.string.row_new_episodes_for_you
        HomeSection.RECENT_FILMS -> R.string.row_recent_films
        HomeSection.RECENT_SERIES -> R.string.row_recent_series
        HomeSection.LIVE_TV -> R.string.live_on_now
        HomeSection.SEASON_PREMIERES -> R.string.row_season_premieres
        HomeSection.CURATED -> R.string.home_section_curated
    },
)
