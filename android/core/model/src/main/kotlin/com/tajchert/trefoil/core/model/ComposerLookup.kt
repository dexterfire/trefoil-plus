package com.tajchert.trefoil.core.model

import java.net.URI

/** A composer lookup is bound to the environment, checkout and provider shown in the editor. */
data class ComposerTarget(
    val environmentId: String,
    val projectId: String,
    val threadId: String?,
    val cwd: String,
    val instanceId: String?,
)

data class ProviderComposerCatalog(
    val slashCommands: List<ProviderSlashCommand>,
    val skills: List<ProviderSkill>,
    val slashCommandsPending: Boolean = false,
)

data class WorkspaceEntry(val path: String, val directory: Boolean)

fun ClientState.composerTarget(projectId: String? = null, instanceId: String? = null): ComposerTarget? {
    val environmentId = environment?.id ?: return null
    val thread = if (projectId == null) threads.firstOrNull { it.id == selectedThreadId } ?: return null else null
    val project = projects.firstOrNull { it.id == (thread?.projectId ?: projectId) } ?: return null
    val cwd = (if (thread != null) selectedWorktreePath ?: project.path else project.path).takeIf { it.isNotBlank() } ?: return null
    val provider = if (thread != null) selectedModel?.instanceId ?: thread.modelInstanceId ?: thread.providerInstanceId else instanceId
    return ComposerTarget(environmentId, project.id, thread?.id, cwd, provider)
}

fun ClientState.composerProviders(target: ComposerTarget?, instanceId: String? = target?.instanceId ?: selectedModel?.instanceId): List<ProviderInstance> =
    providers.filter { it.enabled && (instanceId == null || it.instanceId == instanceId) }.map { provider ->
        target?.cwd?.let(provider.composerWorkspaces::get)
            ?.let { provider.copy(slashCommands = it.slashCommands, skills = it.skills) } ?: provider
    }

/* Workspace reference format adapted from T3 Code (MIT).
 * Copyright (c) 2026 T3 Tools Inc. See licenses/T3-Code-MIT.txt.
 */
fun workspaceFileLink(path: String): String {
    val label = path.substringAfterLast('/').replace(Regex("[\\\\\\[\\]*_&]")) { "\\${it.value}" }
    val encoded = URI(null, null, "/$path", null).toASCIIString().removePrefix("/")
        .replace("(", "%28").replace(")", "%29").replace("&", "%26")
    val destination = if ('/' in path) encoded else "./$encoded"
    return "[$label]($destination)"
}
