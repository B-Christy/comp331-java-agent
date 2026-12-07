package edu.comp331;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.json.JSONArray;
import org.json.JSONObject;

public final class RunArtifactWriter {

    private static final Pattern SECRET_PROPERTY = Pattern.compile(
            "(?i).*(api[-_]?key|secret|password|credential|access[-_]?token"
                    + "|refresh[-_]?token|authorization).*");
    private static final Pattern SECRET_ASSIGNMENT = Pattern.compile(
            "(?i)(\\b(?:api[-_]?key|secret|password|credential|access[-_]?token"
                    + "|refresh[-_]?token)\\b\\s*[:=]\\s*[\"']?)[^\\r\\n,;\"'}]+");
    private static final Pattern TOKEN_PATTERN = Pattern.compile(
            "(?i)\\b(?:AIza[0-9A-Za-z_-]{20,}|AKIA[0-9A-Z]{16}|gh[pousr]_[0-9A-Za-z_]{20,}"
                    + "|github_pat_[0-9A-Za-z_]{20,}|sk-[0-9A-Za-z_-]{20,})\\b");
    private static final Pattern BEARER_PATTERN = Pattern.compile(
            "(?i)\\bBearer\\s+[^\\s,;\"']+");
    private static final Pattern PRIVATE_KEY_PATTERN = Pattern.compile(
            "-----BEGIN [^-]*PRIVATE KEY-----[\\s\\S]*?-----END [^-]*PRIVATE KEY-----");

    private RunArtifactWriter() {
    }

    public static Map<String, String> snapshot(Path sandboxRoot) throws IOException {
        Path root = sandboxRoot.toRealPath();
        Map<String, String> snapshot = new TreeMap<>();

        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : (Iterable<Path>) paths::iterator) {
                if (path.equals(root) || isGeneratedTarget(root, path)
                        || Files.isSymbolicLink(path)
                        || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                String relativePath = root.relativize(path).toString().replace('\\', '/');
                snapshot.put(relativePath, sha256(path));
            }
        }
        return Collections.unmodifiableMap(snapshot);
    }

    public static Path record(
            Path artifactDirectory,
            Path sandboxRoot,
            Map<String, String> beforeSnapshot,
            String prompt,
            String apiKey,
            Instant startedAt,
            AgentLoop.Result result) throws IOException {
        Map<String, String> afterSnapshot = snapshot(sandboxRoot);
        JSONArray modelResponses = new JSONArray();
        JSONArray toolCalls = new JSONArray();
        JSONArray successfulWritePaths = new JSONArray();
        JSONArray testRuns = new JSONArray();
        Set<String> successfulWrites = new TreeSet<>();

        for (Message message : result.conversation().messages()) {
            if ("assistant".equals(message.getRole())) {
                modelResponses.put(redact(message.toGeminiContent(), apiKey));
            } else if ("tool".equals(message.getRole())) {
                JSONObject call = new JSONObject()
                        .put("name", redact(message.getToolName(), apiKey))
                        .put("arguments", redact(
                                message.getToolArguments() == null
                                        ? JSONObject.NULL
                                        : message.getToolArguments(),
                                apiKey))
                        .put("result", redact(message.getContent(), apiKey))
                        .put("successful", message.isSuccessful())
                        .put("approval", message.getApprovalDecision().name().toLowerCase(
                                java.util.Locale.ROOT));
                toolCalls.put(call);

                if ("write_file".equals(message.getToolName()) && message.isSuccessful()) {
                    JSONObject arguments = message.getToolArguments();
                    if (arguments != null && arguments.opt("relative_path") instanceof String) {
                        Path writtenPath = Path.of(arguments.getString("relative_path")).normalize();
                        if (!writtenPath.isAbsolute() && !writtenPath.startsWith("..")) {
                            successfulWrites.add(redact(
                                    writtenPath.toString().replace('\\', '/'),
                                    apiKey));
                        }
                    }
                }

                if ("run_java_tests".equals(message.getToolName())) {
                    String status = classifyTestRun(message);
                    testRuns.put(new JSONObject()
                            .put("status", status)
                            .put("successfulToolExecution", message.isSuccessful())
                            .put("approval", message.getApprovalDecision().name()
                                    .toLowerCase(java.util.Locale.ROOT))
                            .put("output", redact(message.getContent(), apiKey)));
                }
            }
        }

        for (String path : successfulWrites) {
            successfulWritePaths.put(path);
        }

        JSONArray changedFiles = changedFiles(beforeSnapshot, afterSnapshot, successfulWrites, apiKey);
        JSONObject evaluation = new JSONObject()
                .put("status", overallTestStatus(testRuns))
                .put("testRuns", testRuns);
        JSONObject artifact = new JSONObject()
                .put("formatVersion", 1)
                .put("startedAt", startedAt.toString())
                .put("recordedAt", Instant.now().toString())
                .put("userPrompt", redact(prompt, apiKey))
                .put("modelResponses", modelResponses)
                .put("toolCalls", toolCalls)
                .put("successfulWritePaths", successfulWritePaths)
                .put("changedFiles", changedFiles)
                .put("evaluation", evaluation)
                .put("modelRequests", result.modelRequests())
                .put("completed", result.isCompleted())
                .put("finalResponse", result.isCompleted()
                        ? redact(result.response(), apiKey)
                        : JSONObject.NULL)
                .put("stopReason", result.isCompleted()
                        ? JSONObject.NULL
                        : redact(result.stopReason(), apiKey));

        Files.createDirectories(artifactDirectory);
        Path artifactPath = artifactDirectory.resolve("run-" + UUID.randomUUID() + ".json");
        Files.writeString(
                artifactPath,
                artifact.toString(2) + System.lineSeparator(),
                java.nio.charset.StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE);
        return artifactPath;
    }

    private static JSONArray changedFiles(
            Map<String, String> before,
            Map<String, String> after,
            Set<String> successfulWrites,
            String apiKey) {
        Set<String> paths = new TreeSet<>();
        paths.addAll(before.keySet());
        paths.addAll(after.keySet());
        paths.addAll(successfulWrites);

        JSONArray changed = new JSONArray();
        for (String path : paths) {
            String previousHash = before.get(path);
            String currentHash = after.get(path);
            if (Objects.equals(previousHash, currentHash) && !successfulWrites.contains(path)) {
                continue;
            }
            String status = previousHash == null
                    ? "created"
                    : currentHash == null
                            ? "deleted"
                            : Objects.equals(previousHash, currentHash)
                                    ? "written"
                                    : "modified";
            changed.put(new JSONObject()
                    .put("path", redact(path, apiKey))
                    .put("change", status));
        }
        return changed;
    }

    private static String classifyTestRun(Message message) {
        if (message.getApprovalDecision() == ApprovalDecision.REJECTED) {
            return "rejected_before_execution";
        }
        if (!message.isSuccessful()) {
            return "tool_error";
        }
        String output = message.getContent();
        if (output.startsWith("Maven tests exited with code 0.")) {
            return "passed";
        }
        if (output.startsWith("Maven tests failed with exit code ")) {
            return "failed";
        }
        if (output.startsWith("Maven tests timed out")) {
            return "timed_out";
        }
        return "completed_unclassified";
    }

    private static String overallTestStatus(JSONArray testRuns) {
        if (testRuns.isEmpty()) {
            return "not_run";
        }
        boolean allPassed = true;
        boolean allRejected = true;
        for (int i = 0; i < testRuns.length(); i++) {
            String status = testRuns.getJSONObject(i).getString("status");
            allPassed &= "passed".equals(status);
            allRejected &= "rejected_before_execution".equals(status);
        }
        if (allPassed) {
            return "passed";
        }
        if (allRejected) {
            return "rejected_before_execution";
        }
        return "not_passed";
    }

    private static boolean isGeneratedTarget(Path root, Path path) {
        Path relative = root.relativize(path);
        return relative.getNameCount() > 0 && "target".equals(relative.getName(0).toString());
    }

    private static String sha256(Path path) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = Files.newInputStream(path)) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    digest.update(buffer, 0, count);
                }
            }
            StringBuilder result = new StringBuilder();
            for (byte value : digest.digest()) {
                result.append(String.format("%02x", value & 0xff));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable.", e);
        }
    }

    private static Object redact(Object value, String apiKey) {
        if (value instanceof JSONObject) {
            JSONObject source = (JSONObject) value;
            JSONObject sanitized = new JSONObject();
            for (String key : source.keySet()) {
                Object member = source.get(key);
                sanitized.put(
                        key,
                        SECRET_PROPERTY.matcher(key).matches()
                                ? "[REDACTED]"
                                : redact(member, apiKey));
            }
            return sanitized;
        }
        if (value instanceof JSONArray) {
            JSONArray source = (JSONArray) value;
            JSONArray sanitized = new JSONArray();
            for (int i = 0; i < source.length(); i++) {
                sanitized.put(redact(source.get(i), apiKey));
            }
            return sanitized;
        }
        if (value instanceof String) {
            return redact((String) value, apiKey);
        }
        return value;
    }

    private static String redact(String value, String apiKey) {
        if (value == null) {
            return null;
        }
        String result = value;
        if (apiKey != null && !apiKey.isBlank()) {
            result = result.replace(apiKey, "[REDACTED]");
        }
        result = SECRET_ASSIGNMENT.matcher(result)
                .replaceAll("$1[REDACTED]");
        result = TOKEN_PATTERN.matcher(result).replaceAll("[REDACTED]");
        result = BEARER_PATTERN.matcher(result).replaceAll("Bearer [REDACTED]");
        return PRIVATE_KEY_PATTERN.matcher(result).replaceAll("[REDACTED PRIVATE KEY]");
    }
}
