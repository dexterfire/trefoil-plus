package com.tajchert.trefoil.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tajchert.trefoil.R
import com.tajchert.trefoil.core.model.ClientState
import com.tajchert.trefoil.core.model.ComposerTarget
import com.tajchert.trefoil.core.model.ConnectionStatus
import com.tajchert.trefoil.core.model.WorkspaceEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal class ComposerLookup(
    val refreshCatalog: suspend (ComposerTarget) -> Boolean,
    val searchPaths: suspend (ComposerTarget, String) -> List<WorkspaceEntry>,
)

internal val LocalComposerLookup = staticCompositionLocalOf<ComposerLookup?> { null }

/** Shares the same picker and key handling between the thread reply and the first-message editor. */
@Composable
internal fun ComposerAutocomplete(
    state: ClientState, target: ComposerTarget?, value: TextFieldValue, onEdit: (TextFieldValue) -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    val lookup = LocalComposerLookup.current
    val token = if (value.selection.collapsed) composerToken(value.text, value.selection.start) else null
    var dismissed by remember(target, token) { mutableStateOf(false) }
    val activeToken = token.takeUnless { dismissed }
    val liveTarget = target?.takeIf { state.connection == ConnectionStatus.Connected && lookup != null }
    val catalogOpen = activeToken != null && activeToken.sigil != '@'
    val searchQuery = activeToken?.takeIf { it.sigil == '@' && liveTarget != null }?.query
    var catalogLoading by remember(lookup, liveTarget, catalogOpen) { mutableStateOf(catalogOpen && liveTarget?.instanceId != null) }
    var catalogFailed by remember(lookup, liveTarget, catalogOpen) { mutableStateOf(false) }
    var paths by remember(lookup, liveTarget, searchQuery) { mutableStateOf<List<WorkspaceEntry>?>(null) }
    var searchFailed by remember(lookup, liveTarget, searchQuery) { mutableStateOf(false) }

    LaunchedEffect(lookup, liveTarget, catalogOpen) {
        if (lookup == null || liveTarget?.instanceId == null || !catalogOpen) return@LaunchedEffect
        delay(150)
        try {
            // Some providers enumerate slash commands after their first workspace scan.
            repeat(3) { attempt ->
                if (!lookup.refreshCatalog(liveTarget)) return@LaunchedEffect
                if (attempt < 2) delay(1000L * (attempt + 1))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            catalogFailed = true
        } finally {
            catalogLoading = false
        }
    }
    LaunchedEffect(lookup, liveTarget, searchQuery) {
        if (lookup == null || liveTarget == null || searchQuery == null) return@LaunchedEffect
        delay(150)
        try {
            paths = lookup.searchPaths(liveTarget, searchQuery)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            searchFailed = true
        }
    }

    val suggestions = if (searchQuery != null) paths.orEmpty().map(::pathSuggestion)
        else composerSuggestions(state, activeToken, target)
    val notice = when {
        searchFailed -> stringResource(R.string.composer_file_search_failed)
        searchQuery != null && paths == null -> stringResource(R.string.composer_file_search_progress)
        searchQuery != null && suggestions.isEmpty() -> stringResource(R.string.composer_file_search_empty)
        catalogLoading && suggestions.isEmpty() -> stringResource(R.string.composer_catalog_progress)
        catalogFailed && suggestions.isEmpty() -> stringResource(R.string.composer_catalog_failed)
        else -> null
    }
    var highlight by remember(target, activeToken) { mutableIntStateOf(0) }
    fun pick(suggestion: ComposerSuggestion) {
        val open = activeToken ?: return
        val (next, caret) = applyComposerSuggestion(value.text, open, suggestion)
        onEdit(TextFieldValue(next, TextRange(caret)))
    }
    val keys = if (suggestions.isEmpty() && notice == null) Modifier else Modifier.onPreviewKeyEvent { event ->
        when {
            event.type != KeyEventType.KeyDown -> false
            event.key == Key.Escape -> { dismissed = true; true }
            suggestions.isEmpty() -> false
            event.key == Key.DirectionDown -> { highlight = (highlight + 1).coerceIn(suggestions.indices); true }
            event.key == Key.DirectionUp -> { highlight = (highlight - 1).coerceIn(suggestions.indices); true }
            (event.key == Key.Enter || event.key == Key.NumPadEnter) && value.composition == null &&
                !event.isShiftPressed && !event.isAltPressed && !event.isCtrlPressed && !event.isMetaPressed -> {
                pick(suggestions[highlight.coerceIn(suggestions.indices)])
                true
            }
            else -> false
        }
    }
    if (suggestions.isNotEmpty()) ComposerSuggestionsRow(suggestions, highlight.coerceIn(suggestions.indices), ::pick)
    else if (notice != null) Text(notice, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = TrefoilType.meta, color = Tf.colors.muted)
    content(keys)
}

@Composable
private fun ComposerSuggestionsRow(suggestions: List<ComposerSuggestion>, highlight: Int, onPick: (ComposerSuggestion) -> Unit) {
    val c = Tf.colors
    val list = rememberLazyListState()
    LaunchedEffect(highlight) {
        val visible = list.layoutInfo.visibleItemsInfo
        if (visible.isNotEmpty() && visible.none { it.index == highlight }) list.scrollToItem(highlight)
    }
    LazyColumn(
        Modifier.fillMaxWidth().heightIn(max = 180.dp).testTag("composer-suggestions"), state = list,
        contentPadding = PaddingValues(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(suggestions) { index, suggestion ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (index == highlight) c.s3 else c.s2)
                    .clickable { onPick(suggestion) }.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(suggestion.label, Modifier.weight(1f, fill = false), style = TrefoilType.meta, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                suggestion.detail?.takeIf { it.isNotBlank() }?.let { detail ->
                    Text(detail, Modifier.weight(1f), style = TrefoilType.meta, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
