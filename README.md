# COMP331 Java Agent

A Java Maven command-line project for sending prompts to an LLM, with a small utility feature developed first from an informal request and then from a structured task specification.

## Setup

You’ll need a JDK and Maven. From the project folder (the one with `pom.xml`), check that they’re installed:

```powershell
java -version
mvn -version
```

Put your Gemini API key in a `.env` file next to `pom.xml`:

```text
GEMINI_API_KEY=your_api_key_here
GEMINI_MODEL=gemini-3.8-flash
```

Make sure `.env` is in `.gitignore` so the key doesn’t get committed.
`GEMINI_MODEL` is optional; the default is `gemini-3.8-flash`. You can set it in
`.env` or in the environment. The environment value takes precedence when both
are set.

## Running the program

From the project folder, run the program with a prompt:

```powershell
mvn compile exec:java "-Dexec.args=Explain this Java method"
```

Add `--verbose` to see extra information, such as the model, prompt, and token counts if the API returns them:

```powershell
mvn compile exec:java "-Dexec.args=--verbose Explain this Java method"
```

## Word counter

### Task specification

- **Goal:** Count the words in a string.
- **Input:** A Java `String`.
- **Output:** The number of words as an integer.
- **What counts as a word:** A group of non-whitespace characters. Punctuation stays attached to the word.
- **Constraints:** Put the method in a small utility class. Don’t change the Gemini API code.
- **Edge cases:** `null`, empty text, and whitespace-only text return `0`. Spaces, tabs, and line breaks separate words.
- **Examples:** `"hello world"` returns `2`; `"  hello   world "` returns `2`; `"one\ntwo"` returns `2`; `null` returns `0`.

### First attempt

![Copilot prompt and response](Screenshots/Naive-Prompt.PNG)

**Prompt:**  
"Write a Java method that counts words in a string"

**What it returned:**  
Code was renamed and saved as TextUtilsOld.java

### Structured attempt

![Copilot prompt and response](Screenshots/Structured-Prompt.PNG)

Task specifications were used to make this structured prompt:

**Prompt:**
"Create a `TextUtils` utility class in the `edu.comp331` package with a static method `countWords(String text)`. Count words as non-empty sequences separated by one or more whitespace characters. Return `0` for `null`, an empty string, or whitespace-only input. Ignore leading and trailing whitespace, and treat repeated whitespace as a single separator. Don’t count punctuation separately. Add a few simple tests or examples for normal text, repeated spaces, and the empty-input cases. Keep things small and don’t change other project files."

**What it returned:**
It created TextUtils.java as well as multiple tests inside AppTest.java

### Comparison

The code created using the naive prompt did surprisingly well in covering fail cases, but it fails to return 0 for an empty string. It also used a completely different approach using the Pattern class.

## Lab 3: Sandbox Tools

### Architecture

- `AgentTool` defines the common interface.
- `SandboxFileStore` provides list/read/write operations.
- `SandboxPaths` validates paths.
- `RunJavaTestsTool` runs tests for a maven project.
- `workspace/calculator` is the sandbox root.

## Running Tests and the demo

```powershell
mvn test
mvn compile
java -cp target/classes edu.comp331.ToolDemo
```

The demo creates `workspace/calculator/tool-demo-output.txt` and leaves it there.

## JUnit tests passed

![](Screenshots/tests-passed.PNG)

## Demo Output

![](Screenshots/demorun1.PNG)

## Demo Output tests passed

![](Screenshots/demorun2.PNG)

## Limitations

- Path checks only block ordinary traversal and symlink.
- The demo leaves `workspace/calculator/tool-demo-output.txt` behind.
- Maven can execute project code/plugins.

## Lab 4: Risk Analysis and Production Readiness

See [RISK_ANALYSIS.md](./RISK_ANALYSIS.md) for the risk table, readiness
checklist, Copilot analysis notes, and baseline test results.

### AI Usage

#### Accepted

I accepted a proposal to inject a process runner so the command restriction could be tested without launching Maven. The test verifies that the runner receives only the fixed Maven test command. The tool tests passed.

#### Revised

The original path-traversal test name `../outside.txt` but did not create that file. I revised it by creating an existing file oustide the sandbox for testing.

## Lab 5: Controlled Tool Workflow

A controlled agent workflow should proceed through these stages:

1. **Intake:** Accept a nonblank user request; report invalid input before contacting the model.
2. **Model request:** Send the conversation and available tool descriptions to the model.
3. **Tool-call detection:** Inspect the structured response and resolve only exact registered tool names; unknown tools are rejected.
4. **Approval:** Request explicit approval before actions such as writing files or running tests. A rejected request is not executed.
5. **Tool execution:** Validate required arguments and run existing tools, keeping file access and Maven execution within their sandbox restrictions.
6. **Tool-result message:** Return the tool output, or an explicit failure for invalid arguments, unsafe paths, rejected approval, or tool errors.
7. **Evaluation:** Let the model evaluate the result and continue or finish, with a maximum of 10 model iterations.
8. **Final response:** Return the model’s final answer without implying a rejected or failed operation succeeded.

### Tool arguments and approvals

| Tool | Required arguments | Approval required |
| --- | --- | --- |
| `list_files` | `relative_directory` | No |
| `read_file` | `relative_path` | No |
| `write_file` | `relative_path`, `content` | Yes |
| `run_java_tests` | `relative_project_directory` | Yes |

### Clean-checkout setup and reproduction

From a clean checkout, install JDK 17 or newer and Maven, then run these commands
from the repository root. JDK 17 is required by the calculator sandbox project:

```powershell
java -version
mvn -version
mvn test
```

Create a root-level `.env` file containing your own Gemini key, or set
`GEMINI_API_KEY` in the environment. Never commit or paste the key into a prompt.
The successful run used `gemini-3.6-flash`; set `GEMINI_MODEL=gemini-3.6-flash`
in `.env` to request that model. The CLI uses `workspace/calculator` as its sandbox. To reproduce the
controlled calculator workflow, run:

```powershell
mvn compile exec:java "-Dexec.args=--verbose --max-iterations 10 Read src/main/java/calculator/Calculator.java and src/test/java/calculator/CalculatorTest.java directly using read_file. If dividesByNegativeDenominator is absent, request approval to call write_file to add a test asserting calculator.divide(5.0, -2.0) equals -2.5, and wait for approval before writing. Then request separate approval to call run_java_tests for project directory . and wait for the decision, whether or not the test already exists. Finish with the actual test result."
```

The model may list/read files without prompting. Before `write_file` or
`run_java_tests`, the CLI displays the exact tool name and arguments. Enter
`y` to approve or `n` to reject; other input is not accepted. EOF rejects the
call. Unknown tools and invalid arguments are returned as failed tool results.
The maximum is 10 model requests; a tool call on the final request is not run.

After a run ends with a final response or the iteration limit, a JSON artifact is
written under `artifacts/lab5-runs/` with a unique `run-*.json` name. It records
the prompt, assistant/model messages, tool calls and outputs, approval
decisions, successful write paths, changed sandbox paths, test/evaluation
results, and final response or stop reason. Tool-call inputs and outputs are
included and can contain file contents. The changed-file summary stores paths
and change status; snapshot hashes are used internally and are not saved in the
artifact. The active API key,
credential-named fields, and common token/bearer formats are redacted; review
artifacts before sharing them. This directory remains git-ignored. The
successful original artifact is unchanged and ignored; a reviewed, sanitized
submission copy is included at
[submission/lab5-run-a86246d8-7b71-401a-9a6d-d633f76762df.sanitized.json](./submission/lab5-run-a86246d8-7b71-401a-9a6d-d633f76762df.sanitized.json).
Runs that fail before the loop returns a terminal result do not produce an
artifact.

The root `mvn test` does not run the calculator sandbox tests; those are run by
the approved sandbox tool.

### Lab 5 workflow demonstration

The Java coding agent completed a controlled run using `gemini-3.6-flash`. It inspected `Calculator.java` and `CalculatorTest.java`, identified missing regression coverage for division with a negative numerator, and proposed `dividesNegativeNumbers`. After separate human approvals, it wrote the test and ran the calculator sandbox tests.

**Result:** 9 tests passed; 0 failures or errors. The run used 4 model requests and changed only `workspace/calculator/src/test/java/calculator/CalculatorTest.java`.

**Run artifact:** `artifacts/lab5-runs/run-a86246d8-7b71-401a-9a6d-d633f76762df.json`. This successful artifact is git-ignored, so it is available only in the working checkout.
A sanitized copy for clean-checkout review is included at
[submission/lab5-run-a86246d8-7b71-401a-9a6d-d633f76762df.sanitized.json](./submission/lab5-run-a86246d8-7b71-401a-9a6d-d633f76762df.sanitized.json);
it preserves the run results while removing local path details and thought-signature
metadata.

Inline Copilot was also used separately to add the `rejectsDivisionByNegativeZero` regression test and run the calculator tests. That was a Copilot-assisted sandbox interaction, not a Gemini-backed Java-agent run.

### Lab 5 limitations

- The sandbox constrains file paths, but Maven and project code still run with
  the current process's privileges. Do not run untrusted projects.
- Reads and listings can access any file inside the configured sandbox; there
  is no secret-file filter.
- The test tool reports Maven's process result and does not independently
  verify that useful tests ran.

See [RISK_ANALYSIS.md](./RISK_ANALYSIS.md) for the detailed risk analysis.

## AI Assistance

Copilot was used to brainstorm ideas for the loop stages before implementation as well as to generate pseudocode for the initial implementation.
