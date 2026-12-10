package com.tajchert.trefoil.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.tajchert.trefoil.core.model.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ThreadActionsUiTest {
    @get:Rule val compose = createComposeRule()
    private val environment = SavedEnvironment("env", "Fixture", "https://example.test", "fixture")
    @Test fun settleFromHeaderLeavesOnlySinglePaneConversation() {
        assertTrue(settleLeavesConversation(ThreadAction.Settle, twoPane = false))
        assertFalse(settleLeavesConversation(ThreadAction.Settle, twoPane = true))
        ThreadAction.entries.filter { it != ThreadAction.Settle }.forEach { assertFalse(settleLeavesConversation(it, twoPane = false)) }
    }
    @Test fun rowMenuMutatesItsOwnTargetWithoutSelectingIt() {
        var selected: String? = null
        var action: Pair<ThreadTarget, ThreadAction>? = null
        val row = ThreadSummary("row", "p", "Row")
        val state = ClientState(environment = environment, connection = ConnectionStatus.Connected, canWriteThreads = true, threadActionsConfigured = true,
            selectedThreadId = "different", projects = listOf(Project("p", "P")), threads = listOf(row))
        compose.setContent { MaterialTheme { ThreadList(state, { selected = it }, {}, { target, operation, _ -> action = target to operation }) } }
        compose.onNodeWithText("Row").performTouchInput { longClick() }
        compose.onNodeWithText("Settle").performClick()
        assertEquals(ThreadTarget("env", "row") to ThreadAction.Settle, action)
        assertNull(selected)
    }
    @Test fun rowMenuIsReachableAsAnAccessibilityAction() {
        var action: ThreadAction? = null
        val state = ClientState(environment = environment, connection = ConnectionStatus.Connected, canWriteThreads = true, threadActionsConfigured = true,
            projects = listOf(Project("p", "P")), threads = listOf(ThreadSummary("row", "p", "Row")))
        compose.setContent { MaterialTheme { ThreadList(state, {}, {}, { _, operation, _ -> action = operation }) } }
        val row = compose.onNode(hasText("Row") and hasClickAction())
        val custom = row.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.CustomActions]
        assertEquals(listOf("Действия для Row"), custom.map { it.label })
        compose.runOnUiThread { custom.single().action() }
        compose.onNodeWithText("Pin").performClick()
        assertEquals(ThreadAction.Pin, action)
    }
    @Test fun disconnectedMenuKeepsCopyAvailableAndDisablesMutations() {
        compose.setContent { MaterialTheme { ThreadActionsMenu(ClientState(environment = environment), ThreadSummary("row", "p", "Row")) { _, _, _ -> fail() } } }
        compose.onNodeWithContentDescription("Thread actions for Row").performClick()
        listOf("Settle", "Pin", "Rename", "Snooze…", "Archive", "Delete").forEach { compose.onNodeWithText(it).assertIsNotEnabled() }
        compose.onNodeWithText("Copy thread").assertIsEnabled()
        compose.onNodeWithText("Copy thread ID").assertIsEnabled()
    }
    @Test fun deleteAsksBeforeMutatingAndNamesTheThread() {
        var action: ThreadAction? = null
        val state = ClientState(environment = environment, connection = ConnectionStatus.Connected, canWriteThreads = true, threadActionsConfigured = true)
        compose.setContent { MaterialTheme { ThreadActionsMenu(state, ThreadSummary("row", "p", "Old task")) { _, operation, _ -> action = operation } } }
        compose.onNodeWithContentDescription("Thread actions for Old task").performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("Delete thread?").assertExists()
        compose.onNodeWithText("“Old task” and its entire history will be deleted permanently.").assertExists()
        assertNull("The menu only asks; it sends nothing before the confirmation", action)
        compose.onNodeWithText("Delete").performClick()
        assertEquals(ThreadAction.Delete, action)
    }
    @Test fun archivedRowOffersUnarchiveInsteadOfArchive() {
        var action: ThreadAction? = null
        val state = ClientState(environment = environment, connection = ConnectionStatus.Connected, canWriteThreads = true, threadActionsConfigured = true)
        val archived = ThreadSummary("row", "p", "Row", archivedAt = "2026-01-01T00:00:00Z")
        compose.setContent { MaterialTheme { ThreadActionsMenu(state, archived) { _, operation, _ -> action = operation } } }
        compose.onNodeWithContentDescription("Thread actions for Row").performClick()
        compose.onNodeWithText("Archive").assertDoesNotExist()
        compose.onNodeWithText("Delete").assertIsEnabled()
        compose.onNodeWithText("Unarchive").performClick()
        assertEquals(ThreadAction.Unarchive, action)
    }
    @Test fun projectMenuOffersRenameAndDelete() {
        var renamed = false
        var deleted = false
        compose.setContent { MaterialTheme {
            ProjectMenu(open = true, pinned = false, expanded = true, onExpandedChange = {}, onToggle = {}, onTogglePin = {}, onAppearance = {},
                onRenameProject = { renamed = true }, onDeleteProject = { deleted = true })
        } }
        compose.onNodeWithText("Rename project…").performClick()
        assertTrue(renamed)
        compose.onNodeWithText("Delete project…").performClick()
        assertTrue(deleted)
    }
    @Test fun wideSelectionAndReferenceAreEnvironmentScoped() {
        assertTrue(selectedThreadActionsVisible(true, false, null, "row"))
        assertFalse(selectedThreadActionsVisible(false, false, null, "row"))
        assertEquals("https://app.t3.codes/threads/env%20a/row%2F1", threadCopyReference(ThreadTarget("env a", "row/1")))
    }
    @Test fun snoozePresetsArePresented() {
        val state = ClientState(environment = environment, connection = ConnectionStatus.Connected, canWriteThreads = true, threadActionsConfigured = true)
        compose.setContent { MaterialTheme { ThreadActionsMenu(state, ThreadSummary("row", "p", "Row")) { _, _, _ -> } } }
        compose.onNodeWithContentDescription("Thread actions for Row").performClick()
        compose.onNodeWithText("Snooze…").performClick()
        listOf("For one hour", "Tomorrow at 9 AM", "In one week", "Custom date and time…").forEach { compose.onNodeWithText(it).assertExists() }
    }
    @Test fun missingServerConfigurationDisablesPinAndSnooze() {
        compose.setContent { MaterialTheme { ThreadActionsMenu(ClientState(environment = environment, connection = ConnectionStatus.Connected, canWriteThreads = true), ThreadSummary("row", "p", "Row")) { _, _, _ -> } } }
        compose.onNodeWithContentDescription("Thread actions for Row").performClick()
        compose.onNodeWithText("Settle").assertIsEnabled()
        compose.onNodeWithText("Pin").assertIsNotEnabled()
        compose.onNodeWithText("Snooze…").assertIsNotEnabled()
    }
    @Test fun archivedThreadsLiveInOneFoldAndKeepTheirActions() {
        var action: ThreadAction? = null
        val state = ClientState(environment = environment, connection = ConnectionStatus.Connected, canWriteThreads = true, threadActionsConfigured = true,
            projects = listOf(Project("p", "P")),
            threads = listOf(ThreadSummary("live", "p", "Live"), ThreadSummary("old", "p", "Old", archivedAt = "2026-01-01T00:00:00Z")))
        compose.setContent { MaterialTheme { ThreadList(state, {}, {}, { _, operation, _ -> action = operation }) } }
        // The active shelves do not list it; one folded section does, off by default.
        compose.onNodeWithText("Old").assertDoesNotExist()
        compose.onNodeWithText("ARCHIVE").assertExists()
        compose.onNodeWithText("ARCHIVE").performClick()
        compose.onNodeWithText("Old").assertExists()
        compose.onNodeWithText("Old").performTouchInput { longClick() }
        compose.onNodeWithText("Unarchive").performClick()
        assertEquals(ThreadAction.Unarchive, action)
    }
    @Test fun projectJumpChipListsEveryProjectWithoutNarrowingTheList() {
        val state = ClientState(environment = environment, projects = listOf(Project("a", "Alpha"), Project("b", "Beta")),
            threads = listOf(ThreadSummary("a", "a", "First"), ThreadSummary("b", "b", "Second")))
        compose.setContent { MaterialTheme { ThreadList(state, {}, {}) } }
        // The chip navigates to a project now: choosing one opens it and leaves the other project listed.
        compose.onNodeWithText("К проекту").performClick()
        compose.onNode(hasText("Alpha") and hasAnyAncestor(isPopup())).assertExists()
        compose.onNode(hasText("Beta") and hasAnyAncestor(isPopup())).assertExists()
        compose.onNode(hasText("Alpha") and hasAnyAncestor(isPopup())).performClick()
        compose.onNodeWithText("First").assertExists()
        compose.onNodeWithText("Second").assertExists()
    }
}
