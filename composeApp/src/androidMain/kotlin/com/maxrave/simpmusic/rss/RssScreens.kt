package com.maxrave.simpmusic.rss

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.maxrave.domain.data.entities.DownloadState
import com.maxrave.simpmusic.ui.icon.Add
import com.maxrave.simpmusic.ui.icon.ArrowBackIosNew
import com.maxrave.simpmusic.ui.icon.CheckCircle
import com.maxrave.simpmusic.ui.icon.DownloadForOffline
import com.maxrave.simpmusic.ui.icon.Downloading
import com.maxrave.simpmusic.ui.icon.MoreVert
import com.maxrave.simpmusic.ui.icon.Refresh
import com.maxrave.simpmusic.ui.icon.RssFeed
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.icon.Update
import com.maxrave.simpmusic.radio.SectionHeader
import com.maxrave.simpmusic.radio.radioSection
import com.maxrave.simpmusic.ui.navigation.destination.library.RssFeedDestination
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.cancel
import simpmusic.composeapp.generated.resources.download
import simpmusic.composeapp.generated.resources.ok
import simpmusic.composeapp.generated.resources.playback_speed
import simpmusic.composeapp.generated.resources.remove_download
import simpmusic.composeapp.generated.resources.rss_add_feed
import simpmusic.composeapp.generated.resources.rss_download_expiry
import simpmusic.composeapp.generated.resources.rss_feed_error
import simpmusic.composeapp.generated.resources.rss_feed_url
import simpmusic.composeapp.generated.resources.rss_feeds
import simpmusic.composeapp.generated.resources.rss_mark_played
import simpmusic.composeapp.generated.resources.rss_mark_unplayed
import simpmusic.composeapp.generated.resources.rss_no_episodes
import simpmusic.composeapp.generated.resources.rss_no_feeds
import simpmusic.composeapp.generated.resources.rss_refresh
import simpmusic.composeapp.generated.resources.rss_schedule
import simpmusic.composeapp.generated.resources.rss_settings_desc
import simpmusic.composeapp.generated.resources.rss_subscribe
import simpmusic.composeapp.generated.resources.rss_unsubscribe
import simpmusic.composeapp.generated.resources.rss_unsubscribe_confirm
import simpmusic.composeapp.generated.resources.rss_use_global
import java.text.DateFormat
import java.util.Date

private val Speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** The merged Radio/RSS chip's page: radio stations first, then the RSS feeds, as in Android Auto. */
@Composable
fun RssFeedsTabContent(
    navController: NavController,
    contentPadding: PaddingValues,
) {
    val radio = radioSection()
    val rss = rssFeedsSection(navController)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        radio()
        rss()
    }
}

@Composable
private fun rssFeedsSection(navController: NavController): LazyListScope.() -> Unit {
    val repository: RssRepository = koinInject()
    val scope = rememberCoroutineScope()
    val feeds by repository.db.feeds().collectAsState(initial = null)
    var showAdd by remember { mutableStateOf(false) }
    var showSchedule by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }

    if (showAdd) {
        AddFeedDialog(
            onDismiss = { showAdd = false },
            onAdded = { feedId ->
                showAdd = false
                navController.navigate(RssFeedDestination(feedId))
            },
        )
    }
    if (showSchedule) {
        ScheduleDialog(
            initial = repository.globalSchedule(),
            followsGlobal = null,
            description = stringResource(Res.string.rss_settings_desc),
            onDismiss = { showSchedule = false },
            onSave = { schedule, _ ->
                showSchedule = false
                scope.launch { repository.setGlobalSchedule(schedule) }
            },
        )
    }

    val noFeeds = stringResource(Res.string.rss_no_feeds)
    return {
        item(key = "rss_header") { SectionHeader(stringResource(Res.string.rss_feeds)) }
        item(key = "rss_actions") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = { showAdd = true }) {
                    Icon(SimpIcons.Add, null, Modifier.size(18.dp))
                    Text(stringResource(Res.string.rss_add_feed), Modifier.padding(start = 6.dp))
                }
                Box(Modifier.weight(1f))
                IconButton(onClick = { showSchedule = true }) { Icon(SimpIcons.Update, stringResource(Res.string.rss_schedule)) }
                IconButton(
                    enabled = !refreshing,
                    onClick = {
                        refreshing = true
                        scope.launch {
                            repository.refreshAll()
                            refreshing = false
                        }
                    },
                ) {
                    if (refreshing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(SimpIcons.Refresh, stringResource(Res.string.rss_refresh))
                }
            }
        }
        if (feeds?.isEmpty() == true) {
            item(key = "rss_empty") {
                Text(
                    noFeeds,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        items(feeds.orEmpty(), key = { it.id }) { feed ->
            ListItem(
                headlineContent = { Text(feed.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                supportingContent = feed.author?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                leadingContent = { Artwork(feed.imageUrl, 56) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
                modifier = Modifier.clickable { navController.navigate(RssFeedDestination(feed.id)) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RssFeedScreenContent(
    feedId: String,
    navController: NavController,
    innerPadding: PaddingValues,
) {
    val repository: RssRepository = koinInject()
    val scope = rememberCoroutineScope()
    val feed by repository.db.feed(feedId).collectAsState(initial = null)
    val episodes by repository.db.episodes(feedId).collectAsState(initial = emptyList())
    val downloads by repository.downloadStates(feedId).collectAsState(initial = emptyMap())
    var refreshing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    var speed by remember(feedId) { mutableStateOf(repository.feedSpeed(feedId)) }
    var showSchedule by remember { mutableStateOf(false) }
    var confirmUnsubscribe by remember { mutableStateOf(false) }

    fun refresh(force: Boolean) {
        refreshing = true
        scope.launch {
            failed = repository.refresh(feedId, force).isFailure
            refreshing = false
        }
    }
    LaunchedEffect(feedId) { refresh(force = false) }

    val current = feed
    if (showSchedule && current != null) {
        val own = repository.feedSchedule(feedId)
        ScheduleDialog(
            initial = own ?: repository.globalSchedule(),
            followsGlobal = own == null,
            description = null,
            onDismiss = { showSchedule = false },
            onSave = { schedule, global ->
                showSchedule = false
                scope.launch { repository.setFeedSchedule(feedId, if (global == true) null else schedule) }
            },
        )
    }
    if (confirmUnsubscribe && current != null) {
        AlertDialog(
            onDismissRequest = { confirmUnsubscribe = false },
            text = { Text(stringResource(Res.string.rss_unsubscribe_confirm, current.title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmUnsubscribe = false
                    scope.launch {
                        repository.unsubscribe(feedId)
                        navController.navigateUp()
                    }
                }) { Text(stringResource(Res.string.rss_unsubscribe)) }
            },
            dismissButton = { TextButton(onClick = { confirmUnsubscribe = false }) { Text(stringResource(Res.string.cancel)) } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(current?.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = { navController.navigateUp() }) { Icon(SimpIcons.ArrowBackIosNew, null) }
                },
                actions = {
                    IconButton(enabled = !refreshing, onClick = { refresh(force = true) }) {
                        if (refreshing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(SimpIcons.Refresh, stringResource(Res.string.rss_refresh))
                    }
                    Box {
                        TextButton(onClick = { speedMenu = true }) { Text("${speed}×") }
                        DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                            Text(
                                stringResource(Res.string.playback_speed),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                            Speeds.forEach { value ->
                                DropdownMenuItem(
                                    text = { Text("${value}×") },
                                    onClick = {
                                        speed = value
                                        repository.setFeedSpeed(feedId, value)
                                        speedMenu = false
                                    },
                                )
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(SimpIcons.MoreVert, null) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(Res.string.rss_schedule)) }, onClick = {
                                menu = false
                                showSchedule = true
                            })
                            DropdownMenuItem(text = { Text(stringResource(Res.string.rss_unsubscribe)) }, onClick = {
                                menu = false
                                confirmUnsubscribe = true
                            })
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = innerPadding.calculateBottomPadding() + 16.dp),
        ) {
            if (current != null) {
                item(key = "header") { FeedHeader(current) }
            }
            if (failed) {
                item(key = "error") {
                    Text(stringResource(Res.string.rss_feed_error), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                }
            }
            if (episodes.isEmpty() && !refreshing) {
                item(key = "empty") {
                    Text(stringResource(Res.string.rss_no_episodes), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                }
            }
            items(episodes, key = { it.id }) { episode ->
                EpisodeRow(
                    episode = episode,
                    downloadState = downloads[episode.id] ?: DownloadState.STATE_NOT_DOWNLOADED,
                    onPlay = { current?.let { scope.launch { repository.play(it, episodes, episodes.indexOf(episode)) } } },
                    onTogglePlayed = { scope.launch { repository.setPlayed(episode, !episode.played) } },
                    onDownload = { current?.let { scope.launch { repository.download(episode, it) } } },
                    onRemoveDownload = { repository.removeDownload(episode.id) },
                )
            }
        }
    }
}

@Composable
private fun FeedHeader(feed: RssFeed) {
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(feed.imageUrl, 120)
            Column(Modifier.weight(1f)) {
                Text(feed.title, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                feed.author?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        feed.description?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { expanded = !expanded },
            )
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: RssEpisode,
    downloadState: Int,
    onPlay: () -> Unit,
    onTogglePlayed: () -> Unit,
    onDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val details =
        listOfNotNull(
            episode.publishedAt.takeIf { it > 0 }?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) },
            episode.durationSec.takeIf { it > 0 }?.let { formatDuration(it) },
        ).joinToString(" · ")
    ListItem(
        headlineContent = { Text(episode.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                when (downloadState) {
                    DownloadState.STATE_DOWNLOADED -> Icon(SimpIcons.DownloadForOffline, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    DownloadState.STATE_DOWNLOADING, DownloadState.STATE_PREPARING -> Icon(SimpIcons.Downloading, null, Modifier.size(14.dp))
                }
                if (episode.played) Icon(SimpIcons.CheckCircle, null, Modifier.size(14.dp))
                Text(details, maxLines = 1)
            }
        },
        leadingContent = { Artwork(episode.imageUrl, 48) },
        trailingContent = {
            Box {
                IconButton(onClick = { menu = true }) { Icon(SimpIcons.MoreVert, null) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(if (episode.played) Res.string.rss_mark_unplayed else Res.string.rss_mark_played)) },
                        onClick = {
                            menu = false
                            onTogglePlayed()
                        },
                    )
                    if (downloadState == DownloadState.STATE_NOT_DOWNLOADED) {
                        DropdownMenuItem(text = { Text(stringResource(Res.string.download)) }, onClick = {
                            menu = false
                            onDownload()
                        })
                    } else {
                        DropdownMenuItem(text = { Text(stringResource(Res.string.remove_download)) }, onClick = {
                            menu = false
                            onRemoveDownload()
                        })
                    }
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
        modifier = Modifier.alpha(if (episode.played) 0.5f else 1f).clickable(onClick = onPlay),
    )
}

@Composable
private fun Artwork(
    url: String?,
    sizeDp: Int,
) {
    Box(Modifier.size(sizeDp.dp).clip(RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
        Icon(SimpIcons.RssFeed, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun AddFeedDialog(
    onDismiss: () -> Unit,
    onAdded: (String) -> Unit,
) {
    val repository: RssRepository = koinInject()
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.rss_add_feed)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        failed = false
                    },
                    label = { Text(stringResource(Res.string.rss_feed_url)) },
                    singleLine = true,
                    isError = failed,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                if (failed) Text(stringResource(Res.string.rss_feed_error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (loading) CircularProgressIndicator(Modifier.size(24.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = url.isNotBlank() && !loading, onClick = {
                loading = true
                scope.launch {
                    repository
                        .subscribe(url)
                        .onSuccess(onAdded)
                        .onFailure { failed = true }
                    loading = false
                }
            }) { Text(stringResource(Res.string.rss_subscribe)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** [followsGlobal] null hides the "use global settings" switch: the dialog then edits the global schedule itself. */
@Composable
private fun ScheduleDialog(
    initial: RssSchedule,
    followsGlobal: Boolean?,
    description: String?,
    onDismiss: () -> Unit,
    onSave: (RssSchedule, Boolean?) -> Unit,
) {
    var schedule by remember { mutableStateOf(initial) }
    var global by remember { mutableStateOf(followsGlobal) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.rss_schedule)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                description?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                global?.let { value ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(Res.string.rss_use_global), Modifier.weight(1f))
                        Switch(checked = value, onCheckedChange = { global = it })
                    }
                }
                if (global != true) RssScheduleEditor(schedule, onChange = { schedule = it })
                Text(
                    stringResource(Res.string.rss_download_expiry),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(schedule, global) }) { Text(stringResource(Res.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

private fun formatDuration(seconds: Int): String {
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
