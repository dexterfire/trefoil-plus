package com.tajchert.trefoil.core.session

import com.tajchert.trefoil.core.protocol.string
import org.junit.Assert.*
import org.junit.Test

class ProjectActionsTest {
    @Test fun renameSendsTitleAndTargetOnly() {
        val command = projectUpdateCommand("p", "New name", "c")
        assertEquals("project.update", command.string("type"))
        assertEquals("c", command.string("commandId"))
        assertEquals("p", command.string("projectId"))
        assertEquals("New name", command.string("title"))
    }

    @Test fun deleteForcesRemovalOfTheProjectsThreads() {
        val command = projectDeleteCommand("p", "c")
        assertEquals("project.delete", command.string("type"))
        assertEquals("c", command.string("commandId"))
        assertEquals("p", command.string("projectId"))
        assertEquals("true", command["force"].toString())
    }
}
