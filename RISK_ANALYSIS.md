# Lab 4: AI Risk Analysis and Production Readiness

> **Historical snapshot:** This document records the Lab 4 review. State
> descriptions and checklists below reflect the implementation at that time;
> current Lab 5 status is summarized at the end.

## Risk analysis

| Risk                                                                           | Tool/component                                      | Category                     | Likelihood                                   | Impact | Current control                                                                                                                                                                                                                                                                                                                              | Mitigation decision                                                                                                                                                                            |
| ------------------------------------------------------------------------------ | --------------------------------------------------- | ---------------------------- | -------------------------------------------- | ------ | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| A traversal or absolute-path request reaches outside the sandbox               | All file tools; `SandboxPaths`                      | Security                     | Low                                          | High   | `SandboxPaths` normalizes paths, checks containment, resolves existing paths, and rejects paths outside the root. Tests cover ordinary traversal and absolute paths. No unhandled ordinary traversal case was identified.                                                                                                                    | Keep the existing path checks and regression tests. No additional path-hardening work is selected for this coursework setup.                                                                   |
| A write replaces wanted content                                                | `WriteFileTool`, `SandboxFileStore`                 | Reliability, human oversight | Medium when called with an incorrect path    | High   | Writes stay under the configured root, but `TRUNCATE_EXISTING` intentionally replaces existing content. A test confirms overwrite behavior. The API has no approval mechanism.                                                                                                                                                               | Do not add a pretend confirmation flag: there is no human-approval UI or agent loop to enforce it. Keep overwrites as an explicit limitation; revisit before connecting tools to an agent.     |
| Maven executes project-controlled code                                         | `RunJavaTestsTool`                                  | Security                     | Medium if the selected project is untrusted  | High   | The command is fixed, the project must be in the sandbox and contain a `pom.xml`, and execution has a five-minute timeout. Maven plugins and tests still run with the current process's privileges.                                                                                                                                          | For this local coursework demo, run only the trusted calculator project. OS-level isolation and approval are production requirements, not a small Lab 4 code change.                           |
| A caller reads secret contents or discovers secret-like names inside the root  | `ReadFileTool`, `ListFilesTool`, `SandboxFileStore` | Security                     | Low with the current calculator root         | High   | Reads and listings are limited to the configured root, but there is no secret-file filter. The demo root is `workspace/calculator`; the repository-root `.env` is outside it. `list_files` returns entry names and metadata, while `read_file` returns contents. Risk increases if a future caller configures a root containing credentials. | Keep the sandbox root limited to the project being edited and outside credential directories. Do not add a filename denylist: it would be incomplete and could block legitimate project files. |
| A read silently returns only part of a file                                    | `ReadFileTool`, `SandboxFileStore`                  | Reliability                  | Medium for files over 10,000 characters      | Medium | Reads stop at 10,000 characters. The description discloses the cap, but the returned content does not say whether it was truncated.                                                                                                                                                                                                          | Select for Lab 4: signal truncation explicitly and add boundary tests.                                                                                                                         |
| Maven succeeds without running useful tests                                    | `RunJavaTestsTool`                                  | Reliability                  | Medium for arbitrary supplied Maven projects | High   | The tool reports the Maven process exit code; it does not confirm that tests ran or were not skipped. The unit test verifies command construction with an injected runner, not actual test discovery. The current calculator project has seven tests, and the recorded Maven run executed them.                                              | Not selected for this coursework change. Before accepting arbitrary projects, verify test counts from Maven/Surefire reports; exit-code tests alone do not prove tests ran.                    |
| Test execution may continue after interruption, or the tool may wait on output | `RunJavaTestsTool`                                  | Reliability                  | Low                                          | Medium | Timeout handling kills the process and observed descendants, then joins the output-reader thread. If the calling thread is interrupted, the process is not cleaned up by that path.                                                                                                                                                          | Record as a low-priority edge case. Revisit if the tool is used in a long-running or concurrent agent service; not selected for this coursework change.                                        |
| A long test log hides the final result                                         | `RunJavaTestsTool`                                  | Reliability                  | Low for the current calculator project       | Medium | Captured output is capped at 100,000 characters, but the result has no truncation marker.                                                                                                                                                                                                                                                    | Defer. The current calculator project has short test output; make truncation explicit if larger builds are supported.                                                                          |
| A status-string wording change breaks the demo check                           | `ToolDemo`, `RunJavaTestsTool`                      | Maintainability              | Low                                          | Low    | `ToolDemo` checks success with `startsWith` on a human-readable status string. A wording change could break the demo.                                                                                                                                                                                                                        | Defer a structured result type until a real tool-loop caller needs to consume statuses programmatically.                                                                                       |

### Not current risks (historical Lab 4 state)

At the time of this Lab 4 review, the tools were not connected to Main, so an AI could not choose file paths or summarize tool results. That statement describes the historical Lab 4 state; the Lab 5 loop now connects Main to the registered tools. I left misleading AI output out of the risk table for now. I would revisit it if I add a tool loop.
I also decided not to include hard links or concurrent path changes as current risks. They may matter in a shared or hostile environment, but that is not how I am using this local coursework demo.
These statements and decisions describe the historical Lab 4 assessment, not the current Lab 5 implementation.

## Safeguards and tests

### Existing controls

Some protections were already in the project before this lab. SandboxPaths.java rejects absolute paths and ordinary traversal. Reads and Maven output also have size limits, and a test checks that the Maven command is fixed.

### Selected for this project

1. Make a file-read truncation explicit and test behavior below, at, and above
   the character limit.
2. Add `RunJavaTestsToolTest` cases proving nonzero exit and timeout results
   are reported as failures/timeouts rather than successful test runs.

### Mitigations not selected for this coursework change

I decided not to block every file named .env. That rule could miss secrets with other names and might block a file a project legitimately needs. For this demo, keeping the sandbox root at workspace/calculator keeps the repository’s .env outside it. A real human approval flow and OS-level process isolation also seem beyond this small demo; I would revisit them before connecting the tools to an agent or running untrusted projects.

## Production-readiness checklist

### For this coursework demo

- [x] `SandboxPaths.java` rejects absolute paths and ordinary traversal outside the sandbox.
- [x] Reads cap at 10,000 characters.
- [x] Maven is run with a fixed command.
- [x] Existing tests passed.
- [x] File reads say when they are incomplete.
- [x] Tests cover nonzero exits and timeouts.
- [x] The demo uses `workspace/calculator` as its sandbox.

### Before letting an agent use the tools (Lab 4 checklist; historical)

- [ ] Add a real approval step before overwriting files or running tests.
- [ ] Keep project files separate from credentials and unrelated files.
- [ ] Make it clear whether tests actually ran, not just whether Maven exited
      successfully.
- [ ] Limit how many tool calls the agent can make, and show the user the actual
      tool results.

### Before running projects I do not trust

- [ ] Isolate Maven and project code from my other files, credentials, and
      network access.
- [x] Make sure timeout or interruption does not leave a process running.
- [ ] Make sure a long test log does not hide the final result.

## Lab 5 and final-project priorities (Lab 4 planning snapshot)

1. Implement explicit read-truncation reporting and test the boundary cases.
2. Add failure and timeout status tests for `RunJavaTestsTool`.
3. Before adding an agent loop, design human approval for destructive writes
   and test execution, and bound the number of tool calls.
4. Before running untrusted projects, isolate Maven from host resources.

## Copilot-assisted analysis notes

Copilot initially made path traversal sound like an open issue. I checked `SandboxPaths.java` and the existing tests. The code already rejects ordinary `../` traversal and absolute paths, so I changed that from an active bug to something the existing checks cover.

The review also pointed out that `read_file` can read any regular file inside its sandbox. That depends on the configured root: my demo uses `workspace/calculator`, so the repository’s .env is outside it. This is worth remembering if I change the root later.

## Verification

Baseline results recorded before this document was added (2026-11-22):

| Command                                             | Result                                                     |
| --------------------------------------------------- | ---------------------------------------------------------- |
| `mvn test` from the repository root                 | `BUILD SUCCESS`; 26 tests, 0 failures, 0 errors, 0 skipped |
| `mvn test "-Dtest=*Tool*"` from the repository root | `BUILD SUCCESS`; 23 tests, 0 failures, 0 errors, 0 skipped |
| `mvn test` from `workspace/calculator`              | `BUILD SUCCESS`; 7 tests, 0 failures, 0 errors, 0 skipped  |

## Lab 5 implementation status

The current CLI uses `AgentLoop` and `ToolRegistry` with the `workspace/calculator`
sandbox. Gemini receives the registered tool definitions on each request; the
loop is capped at 10 model requests. File reads and listings are non-interactive,
while `write_file` and `run_java_tests` require separate `y`/`n` approval.

The Maven tool requires a sandbox-contained project with a `pom.xml`, uses a
fixed `mvn test` command, and has a five-minute timeout. Maven still runs with
the current process's privileges, and the tool reports the process result
rather than verifying test discovery. File reads remain unrestricted within the
configured sandbox root, so that root should stay separate from credentials.

Run artifacts are written under the git-ignored `artifacts/lab5-runs/` folder.
The successful run recorded four model requests, separate approvals for the
write and test run, and nine passing calculator tests. A sanitized copy is
included in the submission; the original artifact remains unchanged.
