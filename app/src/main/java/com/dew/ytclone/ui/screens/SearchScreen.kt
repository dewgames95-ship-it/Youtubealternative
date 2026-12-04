package com.dew.ytclone.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NorthWest
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dew.ytclone.data.Repository
import com.dew.ytclone.ui.LocalNavigator
import com.dew.ytclone.ui.components.ChipRow
import com.dew.ytclone.ui.components.PagedColumn
import com.dew.ytclone.ui.components.rememberPaged
import com.dew.ytclone.ui.screens.search.RecentSearches
import com.dew.ytclone.ui.screens.search.SearchFilters
import com.dew.ytclone.ui.screens.search.SearchRowView
import com.dew.ytclone.ui.screens.search.loadSearchPage
import com.dew.ytclone.ui.theme.YT
import kotlinx.coroutines.delay

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(initialQuery: String?) {
    val nav = LocalNavigator.current
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    var query by rememberSaveable { mutableStateOf(initialQuery.orEmpty()) }
    var submitted by rememberSaveable { mutableStateOf(initialQuery?.takeIf { it.isNotBlank() }) }
    var editing by rememberSaveable { mutableStateOf(submitted == null) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var recents by remember { mutableStateOf(RecentSearches.load(ctx)) }

    fun submit(q: String) {
        val t = q.trim()
        if (t.isEmpty()) return
        recents = RecentSearches.add(ctx, t)
        query = t; submitted = t; editing = false; filter = 0
        suggestions = emptyList()
        focus.clearFocus(); keyboard?.hide()
    }

    LaunchedEffect(Unit) {
        if (submitted != null) RecentSearches.add(ctx, submitted!!).also { recents = it }
        if (editing) { delay(100); runCatching { focusRequester.requestFocus() } }
    }

    // debounced suggestions
    LaunchedEffect(query, editing) {
        if (!editing || query.isBlank()) { suggestions = emptyList(); return@LaunchedEffect }
        delay(250)
        suggestions = Repository.suggestions(query.trim())
    }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val text = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!text.isNullOrBlank()) submit(text)
        }
    }

    fun goBack() {
        if (editing && submitted != null) { editing = false; query = submitted!!; focus.clearFocus(); keyboard?.hide() }
        else nav.back()
    }
    BackHandler(enabled = editing && submitted != null) { goBack() }

    // remember which video was opened from this search (thumbnail next to the history entry)
    val watching by com.dew.ytclone.player.Watch.current.collectAsState()
    val alreadyPlaying = remember { com.dew.ytclone.player.Watch.current.value?.id }
    LaunchedEffect(watching?.id) {
        val q = submitted ?: return@LaunchedEffect
        val v = watching?.takeIf { it.id != alreadyPlaying } ?: return@LaunchedEffect
        if (!editing) RecentSearches.setThumb(ctx, q, v.thumbnail)
    }
    var confirmRemove by remember { mutableStateOf<String?>(null) }

    fun startVoice() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Search YouTube")
        try { voice.launch(i) } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, "Voice search is not available", Toast.LENGTH_SHORT).show()
        }
    }

    Column(Modifier.fillMaxSize().background(YT.Bg)) {
        // ---- top bar (real app: mic outside while typing, inside the box on the results page)
        val typing = editing || submitted == null
        Row(Modifier.fillMaxWidth().height(64.dp).padding(end = if (typing) 10.dp else 2.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { goBack() }, modifier = Modifier.padding(start = 4.dp)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = YT.Text, modifier = Modifier.size(28.dp))
            }
            Row(
                Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(50)).background(YT.Chip).padding(start = 18.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text("Search YouTube", color = YT.TextSecondary, fontSize = 18.sp, maxLines = 1)
                    BasicTextField(
                        value = query, onValueChange = { query = it; editing = true },
                        singleLine = true,
                        textStyle = TextStyle(color = YT.Text, fontSize = 18.sp),
                        cursorBrush = SolidColor(YT.Blue),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit(query) }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).onFocusChanged { if (it.isFocused) editing = true },
                    )
                }
                if (typing && query.isNotEmpty()) IconButton(onClick = { query = ""; editing = true; runCatching { focusRequester.requestFocus() } }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.Close, "Clear", tint = YT.Text, modifier = Modifier.size(22.dp))
                }
                if (!typing) IconButton(onClick = { startVoice() }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.Mic, "Voice search", tint = YT.Text, modifier = Modifier.size(24.dp))
                }
            }
            if (typing) {
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.size(46.dp).clip(CircleShape).background(YT.Chip).combinedClickable(onClick = { startVoice() }),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.Mic, "Voice search", tint = YT.Text, modifier = Modifier.size(24.dp)) }
            } else {
                IconButton(onClick = {}) { Icon(Icons.Outlined.MoreVert, "More", tint = YT.Text) }
            }
        }

        if (confirmRemove != null) {
            val s = confirmRemove!!
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { confirmRemove = null },
                containerColor = YT.Surface, shape = RoundedCornerShape(4.dp),
                title = { Text(s, color = YT.Text, fontSize = 22.sp) },
                text = { Text("Remove from search history?", color = YT.Text, fontSize = 17.sp) },
                dismissButton = { androidx.compose.material3.TextButton({ confirmRemove = null }) { Text("Cancel", color = YT.Text, fontSize = 16.sp) } },
                confirmButton = {
                    androidx.compose.material3.TextButton({ recents = RecentSearches.remove(ctx, s); confirmRemove = null }) {
                        Text("Remove", color = YT.Text, fontSize = 16.sp)
                    }
                },
            )
        }

        if (typing) {
            // ---- suggestions / history
            // real app: matching history entries (clock icon + watched thumbnail) first, then live suggestions
            val q0 = query.trim()
            val list: List<Pair<String, Boolean>> = if (q0.isEmpty()) recents.map { it to true } else {
                val hist = recents.filter { it.startsWith(q0, ignoreCase = true) && !it.equals(q0, true) }.take(3)
                hist.map { it to true } + suggestions.filter { sug -> hist.none { it.equals(sug, true) } }.map { it to false }
            }
            LazyColumn(Modifier.fillMaxSize().imePadding()) {
                items(list, key = { (if (it.second) "r:" else "s:") + it.first }) { (s, isRecent) ->
                    val thumb = if (isRecent) remember(s) { RecentSearches.thumb(ctx, s) } else null
                    val hapticView = androidx.compose.ui.platform.LocalView.current
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).animateItem()
                            .combinedClickable(
                                onClick = { submit(s) },
                                onLongClick = if (isRecent) ({ com.dew.ytclone.ui.components.Haptics.long(hapticView); confirmRemove = s }) else null,
                            ).padding(start = 18.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(if (isRecent) Icons.Outlined.History else Icons.Outlined.Search, null, tint = YT.Text, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(22.dp))
                        Text(s, color = YT.Text, fontSize = 18.sp, lineHeight = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (thumb != null) {
                            Spacer(Modifier.width(10.dp))
                            coil3.compose.AsyncImage(thumb, null,
                                Modifier.width(88.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(YT.Chip),
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                        }
                        IconButton(onClick = { query = s; runCatching { focusRequester.requestFocus() } }) {
                            Icon(Icons.Outlined.NorthWest, "Fill", tint = YT.Text, modifier = Modifier.size(24.dp))
                        }
                    }
                }
                if (q0.isEmpty() && recents.isNotEmpty()) item(key = "clear") {
                    Text("Clear search history", color = YT.Blue, fontSize = 15.sp,
                        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = {
                            RecentSearches.clear(ctx); recents = emptyList()
                        }).padding(horizontal = 18.dp, vertical = 16.dp))
                }
            }
        } else {
            // ---- results
            val q = submitted!!
            val f = SearchFilters[filter]
            ChipRow(SearchFilters, filter, { filter = it })
            val state = rememberPaged(q, f) { next -> loadSearchPage(q, f, next) }
            val listState = remember(q, f) { androidx.compose.foundation.lazy.LazyListState() }
            PagedColumn(state, Modifier.fillMaxSize(), listState = listState, emptyText = "No results found") { row ->
                SearchRowView(row)
            }
        }
    }
}
