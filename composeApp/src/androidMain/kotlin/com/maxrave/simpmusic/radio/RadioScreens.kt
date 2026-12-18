package com.maxrave.simpmusic.radio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.simpmusic.ui.icon.Add
import com.maxrave.simpmusic.ui.icon.ArrowBackIosNew
import com.maxrave.simpmusic.ui.icon.Check
import com.maxrave.simpmusic.ui.icon.Delete
import com.maxrave.simpmusic.ui.icon.Radio
import com.maxrave.simpmusic.ui.icon.Search
import com.maxrave.simpmusic.ui.icon.SimpIcons
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.cancel
import simpmusic.composeapp.generated.resources.radio_add_stream
import simpmusic.composeapp.generated.resources.radio_directory_credit
import simpmusic.composeapp.generated.resources.radio_find
import simpmusic.composeapp.generated.resources.radio_genre_chill
import simpmusic.composeapp.generated.resources.radio_genre_classical
import simpmusic.composeapp.generated.resources.radio_genre_dance
import simpmusic.composeapp.generated.resources.radio_genre_jazz
import simpmusic.composeapp.generated.resources.radio_genre_news
import simpmusic.composeapp.generated.resources.radio_genre_rock
import simpmusic.composeapp.generated.resources.radio_internet
import simpmusic.composeapp.generated.resources.radio_invalid_url
import simpmusic.composeapp.generated.resources.radio_no_stations
import simpmusic.composeapp.generated.resources.radio_remove
import simpmusic.composeapp.generated.resources.radio_results
import simpmusic.composeapp.generated.resources.radio_save
import simpmusic.composeapp.generated.resources.radio_saved
import simpmusic.composeapp.generated.resources.radio_search_error
import simpmusic.composeapp.generated.resources.radio_search_hint
import simpmusic.composeapp.generated.resources.radio_stream_name
import simpmusic.composeapp.generated.resources.radio_stream_url
import simpmusic.composeapp.generated.resources.radio_top_in
import simpmusic.composeapp.generated.resources.radio_your_stations
import java.util.Locale

/** Directory tags behind the genre chips; the directory's tags are English words, not UI text. */
private val Genres: List<Pair<String, StringResource>> =
    listOf(
        "news" to Res.string.radio_genre_news,
        "rock" to Res.string.radio_genre_rock,
        "jazz" to Res.string.radio_genre_jazz,
        "chillout" to Res.string.radio_genre_chill,
        "classical" to Res.string.radio_genre_classical,
        "dance" to Res.string.radio_genre_dance,
    )

@Composable
internal fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** Radio in the Radio/RSS page: find or add stations, then the saved ones, each playable with one tap. */
@Composable
internal fun radioSection(): LazyListScope.() -> Unit {
    val repository: RadioRepository = koinInject()
    val mediaPlayerHandler: MediaPlayerHandler = koinInject()
    val scope = rememberCoroutineScope()
    val stations by repository.db.stations().collectAsState(initial = emptyList())
    val nowPlaying by mediaPlayerHandler.nowPlayingState.collectAsState()
    var showFind by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }

    if (showFind) FindStationsDialog { showFind = false }
    if (showAdd) AddStreamDialog { showAdd = false }

    val title = stringResource(Res.string.radio_internet)
    val yourStations = stringResource(Res.string.radio_your_stations)
    val noStations = stringResource(Res.string.radio_no_stations)
    val removeLabel = stringResource(Res.string.radio_remove)
    return {
        item(key = "radio_header") { SectionHeader(title) }
        item(key = "radio_actions") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = { showFind = true }) {
                    Icon(SimpIcons.Search, null, Modifier.size(18.dp))
                    Text(stringResource(Res.string.radio_find), Modifier.padding(start = 6.dp))
                }
                OutlinedButton(onClick = { showAdd = true }) {
                    Icon(SimpIcons.Add, null, Modifier.size(18.dp))
                    Text(stringResource(Res.string.radio_add_stream), Modifier.padding(start = 6.dp))
                }
            }
        }
        if (stations.isNotEmpty()) item(key = "radio_saved_header") {
            Text(
                yourStations,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
            )
        }
        if (stations.isEmpty()) {
            item(key = "radio_empty") {
                Text(
                    noStations,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        items(stations, key = { "radio_${it.id}" }) { station ->
            StationRow(
                station = station,
                playing = nowPlaying.mediaItem.mediaId == RadioIds.of(station.id),
                // Saved stations form the queue, so next and previous switch stations.
                onClick = { scope.launch { repository.play(stations, stations.indexOf(station)) } },
                trailing = {
                    IconButton(onClick = { scope.launch { repository.remove(station.id) } }) {
                        Icon(SimpIcons.Delete, removeLabel)
                    }
                },
            )
        }
    }
}

@Composable
private fun StationRow(
    station: RadioStation,
    playing: Boolean,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit,
) {
    ListItem(
        headlineContent = {
            Text(
                station.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        },
        supportingContent = station.summary().takeIf(String::isNotEmpty)?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        leadingContent = {
            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.size(52.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(SimpIcons.Radio, null)
                    AsyncImage(
                        model = station.favicon,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(52.dp).clip(RoundedCornerShape(6.dp)),
                    )
                }
            }
        },
        trailingContent = trailing,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** Full-screen directory search: the device's country by default, narrowed by a genre or a query. */
@Composable
private fun FindStationsDialog(onDismiss: () -> Unit) {
    val repository: RadioRepository = koinInject()
    val scope = rememberCoroutineScope()
    val country = remember { Locale.getDefault().country }
    val countryName = remember(country) { Locale("", country).displayCountry.ifEmpty { country } }
    val savedIds by repository.db.savedIds().collectAsState(initial = emptySet())
    var query by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var countryOnly by remember { mutableStateOf(country.isNotEmpty()) }
    var tag by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<RadioStation>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(submitted, countryOnly, tag) {
        loading = true
        repository
            .search(name = submitted, countryCode = country.takeIf { countryOnly }, tag = tag)
            .onSuccess {
                results = it
                failed = false
            }.onFailure { failed = true }
        loading = false
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(SimpIcons.ArrowBackIosNew, null) }
                    Text(stringResource(Res.string.radio_find), style = MaterialTheme.typography.titleLarge)
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(Res.string.radio_search_hint)) },
                    leadingIcon = { Icon(SimpIcons.Search, null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submitted = query }),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (country.isNotEmpty()) {
                        item { FilterChip(selected = countryOnly, onClick = { countryOnly = !countryOnly }, label = { Text(countryName) }) }
                    }
                    items(Genres, key = { it.first }) { (value, label) ->
                        FilterChip(selected = tag == value, onClick = { tag = if (tag == value) null else value }, label = { Text(stringResource(label)) })
                    }
                }
                Text(
                    if (submitted.isBlank() && tag == null && countryOnly) {
                        stringResource(Res.string.radio_top_in, countryName)
                    } else {
                        stringResource(Res.string.radio_results)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp),
                )
                Text(
                    stringResource(Res.string.radio_directory_credit),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Box(Modifier.fillMaxSize()) {
                    when {
                        loading && results.isEmpty() -> {
                            CircularProgressIndicator(Modifier.align(Alignment.Center))
                        }

                        failed && results.isEmpty() -> {
                            Text(
                                stringResource(Res.string.radio_search_error),
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                            )
                        }

                        else -> {
                            LazyColumn(
                                Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = WindowInsets.systemBars.asPaddingValues().calculateBottomPadding() + 16.dp),
                            ) {
                                items(results, key = { it.id }) { station ->
                                    val saved = station.id in savedIds
                                    StationRow(
                                        station = station,
                                        playing = false,
                                        onClick = { scope.launch { repository.play(listOf(station), 0) } },
                                        trailing = {
                                            IconButton(onClick = {
                                                scope.launch { if (saved) repository.remove(station.id) else repository.save(station) }
                                            }) {
                                                if (saved) {
                                                    Icon(SimpIcons.Check, stringResource(Res.string.radio_saved), tint = MaterialTheme.colorScheme.primary)
                                                } else {
                                                    Icon(SimpIcons.Add, stringResource(Res.string.radio_save))
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddStreamDialog(onDismiss: () -> Unit) {
    val repository: RadioRepository = koinInject()
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.radio_add_stream)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.radio_stream_name)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        invalid = false
                    },
                    label = { Text(stringResource(Res.string.radio_stream_url)) },
                    singleLine = true,
                    isError = invalid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                if (invalid) {
                    Text(
                        stringResource(Res.string.radio_invalid_url),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = url.isNotBlank(), onClick = {
                scope.launch {
                    runCatching { repository.addStream(name, url) }
                        .onSuccess { onDismiss() }
                        .onFailure { invalid = true }
                }
            }) { Text(stringResource(Res.string.radio_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
