package edu.comp331;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import edu.comp331.tools.ToolRegistry;
import io.github.cdimascio.dotenv.Dotenv;

public class Main {

    private static final String DEFAULT_MODEL = "gemini-3.8-flash";

    public static void main(String[] args) throws Exception {
        CliOptions options;
        try {
            options = parseArgs(args);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            printUsage();
            return;
        }

        boolean verbose = options.verbose;
        String prompt = options.prompt;

        if (prompt.isBlank()) {
            printUsage();
            return;
        }

        String model = resolveModel(
                System.getenv("GEMINI_MODEL"),
                Dotenv.configure().ignoreIfMissing().load().get("GEMINI_MODEL"));
        if (verbose) {
            System.out.println("Model: " + model);
            System.out.println("Prompt: " + prompt);
        }
        String key = Dotenv.configure().ignoreIfMissing().load()
                .get("GEMINI_API_KEY", System.getenv("GEMINI_API_KEY"));

        if (key == null || key.isBlank()) {
            throw new IllegalStateException("GEMINI_API_KEY was not found.");
        }

        Path sandboxRoot = Path.of("workspace", "calculator");
        ToolRegistry tools = ToolRegistry.forSandbox(sandboxRoot);
        Instant startedAt = Instant.now();
        Map<String, String> beforeSnapshot = RunArtifactWriter.snapshot(sandboxRoot);
        ApprovalHandler approval = new ConsoleApprovalHandler(
                new BufferedReader(new InputStreamReader(System.in)),
                System.out);
        AgentLoop.Result result = new AgentLoop(
                new GeminiClient(key, model, verbose),
                tools,
                approval).run(prompt, options.maxIterations);
        Path artifact = RunArtifactWriter.record(
                Path.of("artifacts", "lab5-runs"),
                sandboxRoot,
                beforeSnapshot,
                prompt,
                key,
                startedAt,
                result);

        if (result.isCompleted()) {
            System.out.println(result.response());
        } else {
            System.out.println(result.stopReason());
        }
        System.out.println("Run artifact: " + artifact);
    }

    private static CliOptions parseArgs(String[] args) {
        boolean verbose = false;
        int maxIterations = AgentLoop.MAX_MODEL_REQUESTS;
        List<String> promptWords = new ArrayList<>();

        for (int i = 0; i < args.length; i++) {
            String argument = args[i];
            if ("--verbose".equals(argument)) {
                verbose = true;
            } else if ("--max-iterations".equals(argument)) {
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("--max-iterations requires a value.");
                }
                maxIterations = parseMaxIterations(args[++i]);
            } else if (argument.startsWith("--max-iterations=")) {
                maxIterations = parseMaxIterations(
                        argument.substring("--max-iterations=".length()));
            } else {
                promptWords.add(argument);
            }
        }

        return new CliOptions(
                verbose,
                String.join(" ", promptWords),
                maxIterations);
    }

    private static int parseMaxIterations(String value) {
        final int requested;
        try {
            requested = Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("--max-iterations must be an integer from 1 to 10.");
        }
        if (requested < 1) {
            throw new IllegalArgumentException("--max-iterations must be at least 1.");
        }
        return Math.min(requested, AgentLoop.MAX_MODEL_REQUESTS);
    }

    static String resolveModel(String environmentModel, String dotenvModel) {
        if (environmentModel != null && !environmentModel.isBlank()) {
            return environmentModel.trim();
        }
        if (dotenvModel != null && !dotenvModel.isBlank()) {
            return dotenvModel.trim();
        }
        return DEFAULT_MODEL;
    }

    private static void printUsage() {
        System.err.println(
                "Usage: mvn exec:java -Dexec.args=\"[--verbose] [--max-iterations 1-10] your prompt\"");
    }

    private static final class CliOptions {

        private final boolean verbose;
        private final String prompt;
        private final int maxIterations;

        private CliOptions(boolean verbose, String prompt, int maxIterations) {
            this.verbose = verbose;
            this.prompt = prompt;
            this.maxIterations = maxIterations;
        }
    }
}
