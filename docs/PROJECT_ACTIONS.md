# Project actions

A project's heading in the thread list carries its own menu (⋮): expand/collapse,
pin/unpin, icon and colour, and the rename/delete mutations below. The **Add project** button in the list
header opens the active machine's folder picker. Open a directory, enter a
project name, and confirm. To switch Windows drives, enter its root (for example
`E:/`) and open it. Trefoil registers the existing directory with the T3 server. The All filter
shows project headings even when the project has no active threads. Rename and
delete require a live, synchronized shell (`canWriteThreads`) for that environment.

- **Rename** opens a dialog seeded with the current title. Save sends
  `project.update {commandId, projectId, title}` with the trimmed, non-empty
  title and nothing else, so the server's other project fields stay as they are.
  The shell republishes `project.updated` and the heading, the filter menu and the
  new-thread picker all read the new name.
- **Delete** warns that the project and all its threads will be removed, then
  sends `project.delete {commandId, projectId, force: true}` once. `force` is
  deliberate: the user confirmed the cascade, and the server also deletes threads
  that still have runs. The app treats a local `project.removed` as taking the
  project's thread rows with it, and prunes any saved pin, icon, colour or fold
  for the missing project.

The commands carry a UUID `commandId` and are sent once. They are serialized
among themselves, require the environment to be writable, and follow the same
outcome rules as thread actions: a definite rejection leaves the session
connected with a message, an uncertain outcome disables writes until reconnect
reconciles server state, and nothing is ever replayed.

T3 Code 0.1.12 accepts both commands through `projects.mutate` and returns the
`Project` object. `project.update` accepts `title`,
`workspaceRoot`, `defaultModelSelection`, `autoPull`, `projectIcon`, tracked
folders and `pinned`/`archived`; `project.delete` accepts `projectId` and
`force`. Trefoil sends only the fields above.

Fixture coverage lives in `ProjectActionsTest` (wire shape), `ShellRefreshTest`
(project RPC, result and environment guard), and `ThreadActionsUiTest` (`ProjectMenu` items).
Tests use local fixtures.
Run from `android/`:

```sh
./gradlew :core:model:test :core:session:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```
