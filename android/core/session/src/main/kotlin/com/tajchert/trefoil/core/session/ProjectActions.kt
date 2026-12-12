/* Semantics adapted from T3 Code client-runtime (MIT).
 * Copyright (c) 2026 T3 Tools Inc. See licenses/T3-Code-MIT.txt.
 */
package com.tajchert.trefoil.core.session

import kotlinx.serialization.json.*

/** A project command: T3 requires the type, the `commandId` and the project it targets. */
private fun projectCommand(type: String, projectId: String, commandId: String, extra: JsonObjectBuilder.() -> Unit): JsonObject = buildJsonObject {
    put("type", type); put("commandId", commandId); put("projectId", projectId); extra()
}

internal fun projectCreateCommand(projectId: String, title: String, path: String, commandId: String): JsonObject =
    projectCommand("project.create", projectId, commandId) {
        put("title", title)
        put("workspaceRoot", path)
    }

/** `project.update {title}`, the only field Trefoil changes; other project fields stay as the server has them. */
internal fun projectUpdateCommand(projectId: String, title: String, commandId: String): JsonObject =
    projectCommand("project.update", projectId, commandId) { put("title", title) }

/** `project.delete {force: true}`: confirmed by the user, so the server also removes the project's threads. */
internal fun projectDeleteCommand(projectId: String, commandId: String): JsonObject =
    projectCommand("project.delete", projectId, commandId) { put("force", true) }
