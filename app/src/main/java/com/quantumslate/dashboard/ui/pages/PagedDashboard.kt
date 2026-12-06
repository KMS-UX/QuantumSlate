package com.quantumslate.dashboard.ui.pages

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.quantumslate.dashboard.domain.display.PageRotation
import com.quantumslate.dashboard.ui.presence.LocalIdleTracker
import com.quantumslate.dashboard.ui.presence.displayEntryPoint
import kotlinx.coroutines.delay

/** Where a section sits when the screen is wide enough for two columns. */
enum class Side { LEFT, RIGHT, FULL }

class PageSection(val side: Side, val content: @Composable () -> Unit)

class DashboardPage(val title: String, val sections: List<PageSection>)

/** Builder so each theme reads as a list of sections rather than nested layout code. */
class PageBuilder {
    internal val sections = mutableListOf<PageSection>()
    fun left(content: @Composable () -> Unit) { sections += PageSection(Side.LEFT, content) }
    fun right(content: @Composable () -> Unit) { sections += PageSection(Side.RIGHT, content) }
    fun full(content: @Composable () -> Unit) { sections += PageSection(Side.FULL, content) }
}

fun page(title: String, build: PageBuilder.() -> Unit) = DashboardPage(title, PageBuilder().apply(build).sections)

/** Below this width a single column reads better; above it a phone-width column wastes the screen. */
val TWO_COLUMN_MIN_WIDTH = 720.dp

/**
 * The three pages every theme is laid out on, stacked vertically.
 *
 * Swipe up and down between pages (left and right still changes theme). When untouched, pages
 * advance on their own at the interval set in Settings — the burn-in protection — and each
 * page starts from its top again when it comes round.
 *
 * On a wide screen, consecutive left/right sections pair into two columns; full-width sections
 * span both. On a narrow screen everything stacks in the order given.
 */
@Composable
fun PagedDashboard(
    pages: List<DashboardPage>,
    header: @Composable (pageIndex: Int) -> Unit,
    contentPadding: PaddingValues,
    spacing: Dp,
    indicatorActive: Color,
    indicatorInactive: Color,
    modifier: Modifier = Modifier
) {
    // Not VerticalPager: foundation 1.6.0's pager crashed in its own measure pass on launch
    // (ArrayIndexOutOfBounds in PagerMeasure.getAndMeasure), with or without keys.
    var current by rememberSaveable { mutableIntStateOf(0) }
    var direction by remember { mutableIntStateOf(1) }
    val tracker = LocalIdleTracker.current
    val context = LocalContext.current
    val go: (Int) -> Unit = { target ->
        val clamped = target.coerceIn(0, pages.lastIndex)
        if (clamped != current) {
            direction = if (clamped > current) 1 else -1
            current = clamped
        }
    }
    val swipe = remember { PageSwipe() }
    swipe.canGoBack = current > 0
    swipe.canGoForward = current < pages.lastIndex
    swipe.onPage = { step -> go(current + step) }

    LaunchedEffect(pages.size) {
        val preferences = displayEntryPoint(context).preferences()
        var lastAdvance = System.currentTimeMillis()
        while (true) {
            delay(ROTATION_CHECK_MS)
            val now = System.currentTimeMillis()
            val interval = preferences.getPageRotationMinutes() * 60_000L
            if (preferences.isPageRotation() &&
                PageRotation.shouldAdvance(now, tracker.lastInteraction, lastAdvance, interval, tracker.isBlocked)
            ) {
                val next = PageRotation.next(current, pages.size)
                direction = if (next > current) 1 else -1
                current = next
                lastAdvance = now
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = current,
            transitionSpec = {
                (slideInVertically { h -> direction * h / 3 } + fadeIn()) togetherWith
                    (slideOutVertically { h -> -direction * h / 3 } + fadeOut())
            },
            modifier = Modifier.fillMaxSize().nestedScroll(swipe),
            label = "page"
        ) { index ->
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth >= TWO_COLUMN_MIN_WIDTH
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(contentPadding),
                    verticalArrangement = Arrangement.spacedBy(spacing)
                ) {
                    header(index)
                    PageBody(pages[index].sections, wide, spacing)
                    // Clearance for the theme dots pinned at the bottom of the screen.
                    Spacer(Modifier.height(56.dp))
                }
            }
        }

        // Page dots on the right edge; each is a tall, narrow touch target.
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .safeDrawingPadding()
                .padding(end = 2.dp)
        ) {
            pages.forEachIndexed { index, p ->
                val selected = current == index
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .height(40.dp)
                        .clickable(role = Role.Tab) { go(index) }
                        .semantics {
                            contentDescription = "Page ${index + 1} of ${pages.size}: ${p.title}" +
                                if (selected) ", selected" else ""
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .size(if (selected) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (selected) indicatorActive else indicatorInactive)
                    )
                }
            }
        }
    }
}

/**
 * Turns overscroll at a page's ends into a page change: keep dragging up past the bottom for the
 * next page, down past the top for the previous one. On the first page a downward pull is left
 * alone, so pull-to-refresh above still receives it.
 */
private class PageSwipe : NestedScrollConnection {
    var canGoBack = false
    var canGoForward = false
    var onPage: (Int) -> Unit = {}
    private var overscroll = 0f

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.Drag) return Offset.Zero
        val y = available.y
        return when {
            y < 0 && canGoForward -> { overscroll += y; Offset(0f, y) }
            y > 0 && canGoBack -> { overscroll += y; Offset(0f, y) }
            else -> Offset.Zero
        }
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        val step = when {
            overscroll <= -SWIPE_DISTANCE_PX && canGoForward -> 1
            overscroll >= SWIPE_DISTANCE_PX && canGoBack -> -1
            else -> 0
        }
        overscroll = 0f
        if (step != 0) {
            onPage(step)
            return available // the gesture turned the page; do not also fling the new page
        }
        return Velocity.Zero
    }
}

private const val SWIPE_DISTANCE_PX = 160f

@Composable
private fun PageBody(sections: List<PageSection>, wide: Boolean, spacing: Dp) {
    if (!wide) {
        sections.forEach { it.content() }
    } else {
        groupForColumns(sections).forEach { group -> WideGroup(group, spacing) }
    }
}

/** Consecutive left/right sections become one two-column group; each full section is its own. */
internal fun groupForColumns(sections: List<PageSection>): List<List<PageSection>> {
    val groups = mutableListOf<List<PageSection>>()
    var run = mutableListOf<PageSection>()
    sections.forEach { s ->
        if (s.side == Side.FULL) {
            if (run.isNotEmpty()) { groups += run; run = mutableListOf() }
            groups += listOf(s)
        } else {
            run += s
        }
    }
    if (run.isNotEmpty()) groups += run
    return groups
}

@Composable
private fun WideGroup(run: List<PageSection>, spacing: Dp) {
    if (run.size == 1 && run[0].side == Side.FULL) {
        run[0].content()
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing)) {
                run.filter { it.side == Side.LEFT }.forEach { it.content() }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing)) {
                run.filter { it.side == Side.RIGHT }.forEach { it.content() }
            }
        }
    }
}

private const val ROTATION_CHECK_MS = 5_000L
