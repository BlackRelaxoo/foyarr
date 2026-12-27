package io.github.blackrelaxoo.foyarr.core.designsystem

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.relocation.BringIntoViewModifierNode

/**
 * For the topmost row a page can focus: with the focus there, the page is scrolled fully to its
 * top. Compose alone moves the focused item to 30 % of the height on a TV, which leaves a tall
 * title block above it cut off (device test of 0.4.0-alpha.1). [state] is the page's own scroll
 * state, vertical.
 */
fun Modifier.pageTop(state: ScrollableState): Modifier = this then PageTopElement(state)

private data class PageTopElement(val state: ScrollableState) : ModifierNodeElement<PageTopNode>() {
    override fun create() = PageTopNode(state)

    override fun update(node: PageTopNode) {
        node.state = state
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "pageTop"
    }
}

private class PageTopNode(var state: ScrollableState) : Modifier.Node(), BringIntoViewModifierNode {
    // Instead of passing the request on to the page, which would place the item itself.
    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) {
        when (val page = state) {
            is ScrollState -> page.animateScrollTo(0)
            is LazyListState -> page.animateScrollToItem(0)
            is LazyGridState -> page.animateScrollToItem(0)
        }
    }
}
