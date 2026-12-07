package edu.comp331;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import edu.comp331.tools.ToolRegistry;

public class RunArtifactWriterTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void recordsMessagesApprovalsWritesEvaluationAndRedactsSecrets() throws Exception {
        Path sandbox = temporaryFolder.newFolder("sandbox").toPath();
        Path artifacts = temporaryFolder.newFolder("artifacts").toPath();
        String apiKey = "test-api-key-secret";
        AtomicInteger requests = new AtomicInteger();
        ModelClient model = (conversation, definitions) -> requests.getAndIncrement() == 0
                ? functionCall("write_file", new JSONObject()
                        .put("relative_path", "result.txt")
                        .put("content", "payload " + apiKey))
                : text("Finished with " + apiKey + " password=my secret");
        AgentLoop loop = new AgentLoop(
                model,
                ToolRegistry.forSandbox(sandbox),
                (name, arguments) -> ApprovalDecision.APPROVED);
        Map<String, String> before = RunArtifactWriter.snapshot(sandbox);
        AgentLoop.Result result = loop.run("Use " + apiKey, 10);

        Path artifactFile = RunArtifactWriter.record(
                artifacts,
                sandbox,
                before,
                "Use " + apiKey,
                apiKey,
                Instant.parse("2026-12-06T00:00:00Z"),
                result);
        String json = Files.readString(artifactFile);
        JSONObject artifact = new JSONObject(json);

        assertTrue(Files.exists(sandbox.resolve("result.txt")));
        assertFalse(json.contains(apiKey));
        assertTrue(artifact.getString("userPrompt").contains("[REDACTED]"));
        assertEquals(2, artifact.getJSONArray("modelResponses").length());
        assertEquals(1, artifact.getJSONArray("toolCalls").length());
        JSONObject toolCall = artifact.getJSONArray("toolCalls").getJSONObject(0);
        assertEquals("write_file", toolCall.getString("name"));
        assertEquals("approved", toolCall.getString("approval"));
        assertTrue(toolCall.getJSONObject("arguments").getString("content").contains("[REDACTED]"));
        assertEquals("not_run", artifact.getJSONObject("evaluation").getString("status"));
        assertEquals(1, artifact.getJSONArray("successfulWritePaths").length());
        assertEquals("result.txt", artifact.getJSONArray("successfulWritePaths").getString(0));
        assertTrue(hasChangedPath(artifact.getJSONArray("changedFiles"), "result.txt"));
        assertEquals(
                "Finished with [REDACTED] password=[REDACTED]",
                artifact.getString("finalResponse"));
    }

    @Test
    public void rejectedTestApprovalIsRecordedWithoutRunningMaven() throws Exception {
        Path sandbox = temporaryFolder.newFolder("sandbox").toPath();
        Path artifacts = temporaryFolder.newFolder("artifacts").toPath();
        ModelResponse[] responses = {
            functionCall("run_java_tests", new JSONObject()
                    .put("relative_project_directory", ".")),
            text("The run was rejected.")
        };
        AtomicInteger requests = new AtomicInteger();
        ModelClient model = (conversation, definitions) -> responses[requests.getAndIncrement()];
        AgentLoop loop = new AgentLoop(
                model,
                ToolRegistry.forSandbox(sandbox),
                (name, arguments) -> ApprovalDecision.REJECTED);
        Map<String, String> before = RunArtifactWriter.snapshot(sandbox);
        AgentLoop.Result result = loop.run("Run tests", 10);

        Path artifactFile = RunArtifactWriter.record(
                artifacts,
                sandbox,
                before,
                "Run tests",
                "not-a-real-key",
                Instant.now(),
                result);
        JSONObject evaluation = new JSONObject(Files.readString(artifactFile))
                .getJSONObject("evaluation");

        assertEquals("rejected_before_execution", evaluation.getString("status"));
        assertEquals(
                "rejected_before_execution",
                evaluation.getJSONArray("testRuns")
                        .getJSONObject(0)
                        .getString("status"));
    }

    @Test
    public void recordsIterationStopReasonInsteadOfAnUnreturnedFinalAnswer() throws Exception {
        Path sandbox = temporaryFolder.newFolder("sandbox").toPath();
        Path artifacts = temporaryFolder.newFolder("artifacts").toPath();
        ModelClient model = (conversation, definitions) -> functionCall(
                "list_files",
                new JSONObject().put("relative_directory", "."));
        AgentLoop loop = new AgentLoop(
                model,
                ToolRegistry.forSandbox(sandbox),
                (name, arguments) -> {
                    throw new AssertionError("Listing does not need approval.");
                });
        Map<String, String> before = RunArtifactWriter.snapshot(sandbox);
        AgentLoop.Result result = loop.run("List until stopped", 1);
        Path artifactFile = RunArtifactWriter.record(
                artifacts,
                sandbox,
                before,
                "List until stopped",
                null,
                Instant.now(),
                result);

        JSONObject artifact = new JSONObject(Files.readString(artifactFile));
        assertFalse(artifact.getBoolean("completed"));
        assertTrue(artifact.isNull("finalResponse"));
        assertTrue(artifact.getString("stopReason").contains("iteration limit"));
    }

    private static boolean hasChangedPath(JSONArray changedFiles, String expected) {
        for (int i = 0; i < changedFiles.length(); i++) {
            if (expected.equals(changedFiles.getJSONObject(i).getString("path"))) {
                return true;
            }
        }
        return false;
    }

    private static ModelResponse text(String text) {
        return ModelResponse.fromGemini(response(new JSONObject().put("text", text)));
    }

    private static ModelResponse functionCall(String name, JSONObject arguments) {
        return ModelResponse.fromGemini(response(new JSONObject()
                .put("functionCall", new JSONObject()
                        .put("name", name)
                        .put("args", arguments))));
    }

    private static JSONObject response(JSONObject part) {
        return new JSONObject().put("candidates", new JSONArray().put(new JSONObject()
                .put("content", new JSONObject()
                        .put("role", "model")
                        .put("parts", new JSONArray().put(part)))));
    }
}
