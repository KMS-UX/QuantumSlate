package com.quantumslate.dashboard.ui.news

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.quantumslate.dashboard.data.local.NewsArticleEntity
import com.quantumslate.dashboard.data.local.PreferencesManager.UiMode
import com.quantumslate.dashboard.ui.screens.settings.settingsStyleFor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Which part of the reader is showing. Hoisted above the dashboards so any mode can open it
 * and the overlay can cover the whole pager, mode indicator included.
 */
@Stable
class NewsReaderState {
    var isOpen by mutableStateOf(false)
        private set

    /** The article being read, or null for the headline list. */
    var article by mutableStateOf<NewsArticleEntity?>(null)
        private set

    /** Whether "back" from an article returns to the list or closes the reader. */
    private var openedFromList = false

    /**
     * A set of stories other than the RSS headlines (the Galactic Wire), with its own title.
     * Null means the reader shows the dashboard's news.
     */
    var customStories by mutableStateOf<Pair<String, List<NewsArticleEntity>>?>(null)
        private set

    fun openList() {
        customStories = null
        article = null
        openedFromList = true
        isOpen = true
    }

    /** Opens [stories] under [title]: the list, or straight into [selected] when given. */
    fun openStories(title: String, stories: List<NewsArticleEntity>, selected: NewsArticleEntity? = null) {
        customStories = title to stories
        article = selected
        // Back from a story goes to its edition's list, which is the natural way to browse the rest.
        openedFromList = true
        isOpen = true
    }

    fun openArticle(selected: NewsArticleEntity) {
        if (!isOpen) {
            openedFromList = false
            customStories = null
        }
        article = selected
        isOpen = true
    }

    fun back() {
        if (article != null && openedFromList) article = null else close()
    }

    fun close() {
        isOpen = false
        article = null
        openedFromList = false
        customStories = null
    }
}

/** Null outside the dashboard pager, where there is nothing to open the reader over. */
val LocalNewsReader = staticCompositionLocalOf<NewsReaderState?> { null }

/**
 * The in-app news reader: a scrollable list of every cached headline, and a reading view for
 * one article with its picture and the text the feed carries.
 *
 * Styled by the current mode's theme, so it reads as part of that dashboard. The full article
 * opens in a Custom Tab — an in-app browser sheet that returns here on back — because feeds
 * often carry only a teaser and publishers' pages cannot be reliably re-rendered.
 */
@Composable
fun NewsReaderOverlay(
    state: NewsReaderState,
    mode: UiMode,
    title: String,
    articles: List<NewsArticleEntity>,
    onRefresh: () -> Unit
) {
    AnimatedVisibility(
        visible = state.isOpen,
        enter = slideInVertically { it / 6 } + fadeIn(),
        exit = slideOutVertically { it / 6 } + fadeOut()
    ) {
        BackHandler(enabled = state.isOpen) { state.back() }

        // A Surface consumes touches, so swipes here never reach the pager beneath.
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                val article = state.article
                val custom = state.customStories
                val shownTitle = custom?.first ?: title
                val shown = custom?.second ?: articles
                ReaderTopBar(
                    mode = mode,
                    title = shownTitle,
                    showBack = article != null,
                    onBack = state::back,
                    onClose = state::close,
                    onRefresh = onRefresh.takeIf { article == null && custom == null }
                )
                AnimatedContent(
                    targetState = article,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "reader"
                ) { current ->
                    if (current == null) {
                        HeadlineList(mode = mode, articles = shown, onOpen = state::openArticle)
                    } else {
                        val index = shown.indexOfFirst { it.guid == current.guid }
                        ArticleView(
                            mode = mode,
                            article = current,
                            previous = shown.getOrNull(index - 1).takeIf { index > 0 },
                            next = shown.getOrNull(index + 1).takeIf { index >= 0 },
                            onOpen = state::openArticle
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderTopBar(
    mode: UiMode,
    title: String,
    showBack: Boolean,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onRefresh: (() -> Unit)?
) {
    val style = settingsStyleFor(mode)
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showBack) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to headlines", tint = style.accent)
                }
            } else {
                Spacer(Modifier.size(12.dp))
            }
            Text(
                text = if (style.uppercaseTitles) title.uppercase() else title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            onRefresh?.let {
                IconButton(onClick = it) {
                    Icon(Icons.Default.Refresh, "Refresh headlines", tint = style.accent)
                }
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, "Close reader", tint = style.accent)
            }
        }
        HorizontalDivider(
            thickness = if (mode == UiMode.QUANTUM_DAILY) 2.dp else 1.dp,
            color = if (mode == UiMode.QUANTUM_DAILY) MaterialTheme.colorScheme.onBackground else style.accent.copy(alpha = 0.5f)
        )
    }
}

@Composable
private fun HeadlineList(
    mode: UiMode,
    articles: List<NewsArticleEntity>,
    onOpen: (NewsArticleEntity) -> Unit
) {
    if (articles.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                "No headlines yet. Add a feed in Settings, then refresh.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
            )
        }
        return
    }
    val style = settingsStyleFor(mode)
    LazyColumn(
        state = rememberLazyListState(),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        itemsIndexed(articles, key = { _, a -> a.guid }) { index, article ->
            Column(modifier = Modifier.widthIn(max = READING_WIDTH).fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClickLabel = "Read this article", role = Role.Button) { onOpen(article) }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = byline(article),
                            style = MaterialTheme.typography.labelSmall,
                            color = style.accent
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = article.title,
                            // titleMedium is tracked wide for section heads; a headline reads tighter.
                            style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 0.sp, lineHeight = 24.sp),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        article.description?.let {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = it.replace('\n', ' '),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    article.imageUrl?.let {
                        Spacer(Modifier.size(14.dp))
                        ArticleImage(mode, it, Modifier.size(84.dp))
                    }
                }
                if (index < articles.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ArticleView(
    mode: UiMode,
    article: NewsArticleEntity,
    previous: NewsArticleEntity?,
    next: NewsArticleEntity?,
    onOpen: (NewsArticleEntity) -> Unit
) {
    val context = LocalContext.current
    val style = settingsStyleFor(mode)
    val colors = MaterialTheme.colorScheme
    // A new article starts at the top, not at the previous one's scroll position.
    val scroll = remember(article.guid) { androidx.compose.foundation.ScrollState(0) }

    Box(Modifier.fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = READING_WIDTH).fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(byline(article), style = MaterialTheme.typography.labelSmall, color = style.accent)
            Text(
                text = article.title,
                style = MaterialTheme.typography.headlineLarge.copy(fontSize = 28.sp, lineHeight = 34.sp),
                color = colors.onBackground
            )
            article.imageUrl?.let {
                ArticleImage(mode, it, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            }
            val body = article.description
            if (body.isNullOrBlank()) {
                Text(
                    "This feed shares headlines only.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onBackground.copy(alpha = 0.7f)
                )
            } else {
                body.split("\n\n").filter { it.isNotBlank() }.forEach { paragraph ->
                    Text(
                        text = paragraph,
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp),
                        color = colors.onBackground
                    )
                }
                if (body.length < SUMMARY_ONLY_CHARS && article.link.startsWith("http")) {
                    Text(
                        "This feed shares a summary. The full story is on the publisher’s site.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onBackground.copy(alpha = 0.6f)
                    )
                }
            }
            if (article.link.startsWith("http")) {
                OutlinedButton(
                    onClick = { openInCustomTab(context, article.link, colors.background.toArgb()) },
                    border = BorderStroke(1.dp, style.accent)
                ) {
                    Text("Read full article", color = style.accent)
                }
            }
            HorizontalDivider(color = colors.onBackground.copy(alpha = 0.15f))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (previous != null) {
                    TextButton(onClick = { onOpen(previous) }, modifier = Modifier.weight(1f)) {
                        Text("‹ ${previous.title}", color = style.accent, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.size(12.dp))
                if (next != null) {
                    TextButton(onClick = { onOpen(next) }, modifier = Modifier.weight(1f)) {
                        Text("${next.title} ›", color = style.accent, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Newsprint grey in Quantum Daily, as the Now Playing art is; full colour elsewhere. */
@Composable
private fun ArticleImage(mode: UiMode, url: String, modifier: Modifier) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        colorFilter = if (mode == UiMode.QUANTUM_DAILY) {
            ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
        } else null,
        modifier = modifier.background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f))
    )
}

private fun byline(article: NewsArticleEntity): String =
    "${publisherName(article.source).uppercase()} · ${relativeTime(article.pubDate)}"

/** "rss.nytimes.com" → "nytimes.com": feed hosts carry prefixes a reader does not care about. */
internal fun publisherName(host: String): String =
    host.removePrefix("www.").removePrefix("rss.").removePrefix("feeds.").removePrefix("feed.")

/** "Just now", "12 min ago", "3 h ago", "Yesterday", then a date. */
internal fun relativeTime(timestamp: Long, now: Long = System.currentTimeMillis()): String {
    val diff = (now - timestamp).coerceAtLeast(0)
    return when {
        diff < TimeUnit.MINUTES.toMillis(1) -> "Just now"
        diff < TimeUnit.HOURS.toMillis(1) -> "${TimeUnit.MILLISECONDS.toMinutes(diff)} min ago"
        diff < TimeUnit.DAYS.toMillis(1) -> "${TimeUnit.MILLISECONDS.toHours(diff)} h ago"
        diff < TimeUnit.DAYS.toMillis(2) -> "Yesterday"
        else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(timestamp))
    }
}

/**
 * Opens the article in a Custom Tab — the user's browser, drawn over this app, returning here
 * on back. Falls back to a plain browser if no browser supports Custom Tabs.
 */
private fun openInCustomTab(context: Context, url: String, toolbarColor: Int) {
    val uri = Uri.parse(url)
    try {
        CustomTabsIntent.Builder()
            .setShowTitle(true)
            .setDefaultColorSchemeParams(CustomTabColorSchemeParams.Builder().setToolbarColor(toolbarColor).build())
            .build()
            .launchUrl(context, uri)
    } catch (e: ActivityNotFoundException) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

private val READING_WIDTH = 720.dp
private const val SUMMARY_ONLY_CHARS = 600
