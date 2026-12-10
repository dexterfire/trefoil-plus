package com.tajchert.trefoil.ui

import com.tajchert.trefoil.core.model.ClientState
import com.tajchert.trefoil.core.model.ComposerTarget
import com.tajchert.trefoil.core.model.WorkspaceEntry
import com.tajchert.trefoil.core.model.composerProviders
import com.tajchert.trefoil.core.model.workspaceFileLink

internal enum class ComposerSuggestionKind { Command, Skill, Path }

internal data class ComposerSuggestion(
    val kind: ComposerSuggestionKind,
    /** The server command, skill name or workspace-relative path. */
    val name: String,
    val label: String,
    val detail: String?,
)

/**
 * The sigil token the caret sits in. [start] is the sigil's index in the text and [end] the caret, so replacing
 * `[start, end)` with a picked name is the whole edit.
 */
internal data class ComposerToken(val start: Int, val end: Int, val sigil: Char, val query: String)

/** Letters, digits and the characters a command or skill name may hold; a slash here means a path, not a command. */
private val NAME_CHARS = Regex("^[\\w.:-]*$")

/**
 * The token being typed at [caret], or null when there is none. Only the word touching the caret counts, so a `/` earlier
 * in the message never reopens the list, and a token with a slash after its sigil (`/usr/bin`) is a path and is ignored.
 */
internal fun composerToken(text: String, caret: Int): ComposerToken? {
    val at = caret.coerceIn(0, text.length)
    val start = text.lastIndexOfAny(charArrayOf(' ', '\n', '\t'), at - 1) + 1
    val token = text.substring(start, at)
    if (token.isEmpty()) return null
    val sigil = token[0]
    val query = token.substring(1)
    val valid = when (sigil) {
        '@' -> query.length <= 256 && query.none { it.isISOControl() }
        '/' -> NAME_CHARS.matches(query)
        '$' -> NAME_CHARS.matches(query) && query.firstOrNull()?.isDigit() != true
        else -> false
    }
    if (!valid) return null
    return ComposerToken(start, at, sigil, query)
}

/**
 * T3's slash picker lists provider commands and invocable skills in the editor's checkout. `$` searches skills directly.
 */
internal fun composerSuggestions(state: ClientState, token: ComposerToken?, target: ComposerTarget? = null, limit: Int = 8): List<ComposerSuggestion> {
    if (token == null || token.sigil == '@') return emptyList()
    val slash = token.sigil == '/'
    val query = token.query.lowercase()
    val skillQuery = if (slash) query.removePrefix("skill:") else query
    val providers = state.composerProviders(target)
    val commands = if (!slash || query.startsWith("skill:")) emptyList() else providers.flatMap { it.slashCommands }
        .filter { it.name.contains(query, ignoreCase = true) }
        .map { ComposerSuggestion(ComposerSuggestionKind.Command, it.name, "/${it.name}", it.description ?: it.inputHint) }
    val skills = providers.flatMap { it.skills }.filter { skill ->
        skill.invocable && (slash && "skill".startsWith(query) ||
            listOfNotNull(skill.name, skill.label, skill.description).any { it.contains(skillQuery, ignoreCase = true) })
    }.map { skill ->
        ComposerSuggestion(ComposerSuggestionKind.Skill, skill.name, (if (slash) "/skill:" else "$") + skill.name, skill.description)
    }
    return (commands + skills).distinctBy { it.kind to it.name.lowercase() }
        .sortedWith(compareBy({ it.kind }, { !it.name.startsWith(if (it.kind == ComposerSuggestionKind.Skill) skillQuery else query, ignoreCase = true) }, { it.name.lowercase() }))
        .take(limit)
}

internal fun pathSuggestion(entry: WorkspaceEntry): ComposerSuggestion = ComposerSuggestion(
    ComposerSuggestionKind.Path, entry.path, entry.path.substringAfterLast('/') + if (entry.directory) "/" else "",
    entry.path.substringBeforeLast('/', "").ifBlank { null },
)

/** Replace the active token and leave the caret ready for the next word. */
internal fun applyComposerSuggestion(text: String, token: ComposerToken, suggestion: ComposerSuggestion): Pair<String, Int> {
    val insert = when (suggestion.kind) {
        ComposerSuggestionKind.Command -> "/${suggestion.name}"
        ComposerSuggestionKind.Skill -> "\$${suggestion.name}"
        ComposerSuggestionKind.Path -> workspaceFileLink(suggestion.name)
    } + " "
    return text.substring(0, token.start) + insert + text.substring(token.end) to token.start + insert.length
}
