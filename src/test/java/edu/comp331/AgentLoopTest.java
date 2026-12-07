package edu.comp331;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import edu.comp331.tools.ToolRegistry;

public class AgentLoopTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void stopsImmediatelyWhenModelReturnsFinalText() throws Exception {
        FakeModel model = new FakeModel(text("Done."));
        AgentLoop.Result result = loop(model, temporaryFolder.newFolder("sandbox").toPath(),
                (name, arguments) -> {
                    throw new AssertionError("Approval should not be requested.");
                }).run("Hi", 10);

        assertTrue(result.isCompleted());
        assertEquals("Done.", result.response());
        assertEquals(1, model.requests);
    }

    @Test
    public void dispatchesToolCallAndContinuesWithResult() throws Exception {
        FakeModel model = new FakeModel(
                functionCall("list_files", new JSONObject().put("relative_directory", ".")),
                text("Listed the sandbox."));
        AgentLoop.Result result = loop(model, temporaryFolder.newFolder("sandbox").toPath(),
                (name, arguments) -> {
                    throw new AssertionError("Read-only tools do not require approval.");
                }).run("List files", 10);

        assertTrue(result.isCompleted());
        assertEquals(2, model.requests);
        assertEquals("Listed the sandbox.", result.response());
        Message toolMessage = result.conversation().messages().get(2);
        assertEquals("tool", toolMessage.getRole());
        assertEquals("list_files", toolMessage.getToolName());
        assertTrue(toolMessage.isSuccessful());
        assertEquals(4, model.receivedDefinitions.get(0).size());
        assertEquals(4, model.receivedDefinitions.get(1).size());
    }

    @Test
    public void rejectedApprovalIsRecordedAndDoesNotWriteFile() throws Exception {
        Path sandbox = temporaryFolder.newFolder("sandbox").toPath();
        FakeModel model = new FakeModel(
                functionCall("write_file", new JSONObject()
                        .put("relative_path", "new.txt")
                        .put("content", "must not be written")),
                text("The write was rejected."));
        AgentLoop.Result result = loop(model, sandbox,
                (name, arguments) -> ApprovalDecision.REJECTED)
                .run("Write a file", 10);

        assertFalse(Files.exists(sandbox.resolve("new.txt")));
        Message toolMessage = result.conversation().messages().get(2);
        assertFalse(toolMessage.isSuccessful());
        assertEquals(ApprovalDecision.REJECTED, toolMessage.getApprovalDecision());
        assertTrue(toolMessage.getContent().contains("Approval rejected"));
    }

    @Test
    public void runTestsRequiresApprovalAndCanBeRejectedWithoutLaunchingMaven() throws Exception {
        FakeModel model = new FakeModel(
                functionCall("run_java_tests", new JSONObject()
                        .put("relative_project_directory", ".")),
                text("The test run was rejected."));
        String[] approvedTool = {null};
        AgentLoop.Result result = loop(
                model,
                temporaryFolder.newFolder("sandbox").toPath(),
                (name, arguments) -> {
                    approvedTool[0] = name;
                    return ApprovalDecision.REJECTED;
                }).run("Run tests", 10);

        assertEquals("run_java_tests", approvedTool[0]);
        Message toolMessage = result.conversation().messages().get(2);
        assertFalse(toolMessage.isSuccessful());
        assertEquals(ApprovalDecision.REJECTED, toolMessage.getApprovalDecision());
    }

    @Test
    public void unknownToolIsReturnedAsFailureWithoutApproval() throws Exception {
        FakeModel model = new FakeModel(
                functionCall("not_registered", new JSONObject()),
                text("The call was rejected."));
        AgentLoop.Result result = loop(model, temporaryFolder.newFolder("sandbox").toPath(),
                (name, arguments) -> {
                    throw new AssertionError("Unknown tools do not require approval.");
                }).run("Use a tool", 10);

        Message toolMessage = result.conversation().messages().get(2);
        assertFalse(toolMessage.isSuccessful());
        assertTrue(toolMessage.getContent().startsWith("Unknown tool:"));
    }

    @Test
    public void invalidToolArgumentsAreRejectedBeforeApproval() throws Exception {
        FakeModel model = new FakeModel(
                functionCall("write_file", new JSONObject().put("relative_path", "missing.txt")),
                text("The call was invalid."));
        AgentLoop.Result result = loop(model, temporaryFolder.newFolder("sandbox").toPath(),
                (name, arguments) -> {
                    throw new AssertionError("Invalid calls must not request approval.");
                }).run("Write a file", 10);

        Message toolMessage = result.conversation().messages().get(2);
        assertFalse(toolMessage.isSuccessful());
        assertEquals(ApprovalDecision.NOT_REQUIRED, toolMessage.getApprovalDecision());
        assertTrue(toolMessage.getContent().startsWith("Invalid arguments:"));
    }

    @Test
    public void clampsIterationsAndDoesNotExecuteCallsFromLastResponse() throws Exception {
        Path sandbox = temporaryFolder.newFolder("sandbox").toPath();
        List<ModelResponse> responses = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            responses.add(functionCall("write_file", new JSONObject()
                    .put("relative_path", "limited.txt")
                    .put("content", "iteration " + i)));
        }
        FakeModel model = new FakeModel(responses);
        int[] approvals = {0};
        AgentLoop.Result result = loop(model, sandbox, (name, arguments) -> {
            approvals[0]++;
            return ApprovalDecision.APPROVED;
        }).run("Keep writing", 20);

        assertFalse(result.isCompleted());
        assertEquals(10, model.requests);
        assertEquals(9, approvals[0]);
        assertTrue(Files.exists(sandbox.resolve("limited.txt")));
        assertTrue(result.stopReason().contains("iteration limit"));
        Message lastToolMessage = result.conversation().messages()
                .get(result.conversation().messages().size() - 1);
        assertFalse(lastToolMessage.isSuccessful());
        assertTrue(lastToolMessage.getContent().contains("was not executed"));
    }

    @Test
    public void toolMessagesSerializeAsGeminiFunctionResponsesWithApprovalState() throws Exception {
        FakeModel model = new FakeModel(
                functionCall("write_file", new JSONObject()
                        .put("relative_path", "x.txt")
                        .put("content", "x")),
                text("Done."));
        AgentLoop.Result result = loop(model, temporaryFolder.newFolder("sandbox").toPath(),
                (name, arguments) -> ApprovalDecision.REJECTED)
                .run("Write file", 10);

        JSONArray contents = result.conversation().toGeminiContents();
        JSONObject toolContent = contents.getJSONObject(2);
        assertEquals("user", toolContent.getString("role"));
        JSONObject functionResponse = toolContent.getJSONArray("parts")
                .getJSONObject(0)
                .getJSONObject("functionResponse");
        assertEquals("write_file", functionResponse.getString("name"));
        assertEquals(
                "rejected",
                functionResponse.getJSONObject("response").getString("approval"));
        assertNotNull(result.conversation().messages().get(2).getToolArguments());
    }

    private AgentLoop loop(
            FakeModel model,
            Path sandbox,
            ApprovalHandler approvalHandler) throws Exception {
        return new AgentLoop(
                model,
                ToolRegistry.forSandbox(sandbox),
                approvalHandler);
    }

    private static ModelResponse text(String text) {
        return ModelResponse.fromGemini(response(
                new JSONObject().put("text", text)));
    }

    private static ModelResponse functionCall(String name, JSONObject arguments) {
        return ModelResponse.fromGemini(response(
                new JSONObject().put("functionCall", new JSONObject()
                        .put("name", name)
                        .put("args", arguments))));
    }

    private static JSONObject response(JSONObject part) {
        return new JSONObject().put("candidates", new JSONArray().put(new JSONObject()
                .put("content", new JSONObject()
                        .put("role", "model")
                        .put("parts", new JSONArray().put(part)))));
    }

    private static final class FakeModel implements ModelClient {

        private final List<ModelResponse> responses;
        private final List<List<JSONObject>> receivedDefinitions = new ArrayList<>();
        private int requests;

        private FakeModel(ModelResponse... responses) {
            this(Arrays.asList(responses));
        }

        private FakeModel(List<ModelResponse> responses) {
            this.responses = new ArrayList<>(responses);
        }

        @Override
        public ModelResponse generate(
                Conversation conversation,
                List<JSONObject> toolDefinitions) {
            assertTrue("Every request must include the registered tools.", !toolDefinitions.isEmpty());
            receivedDefinitions.add(toolDefinitions);
            assertTrue("Unexpected model request.", requests < responses.size());
            return responses.get(requests++);
        }
    }
}
