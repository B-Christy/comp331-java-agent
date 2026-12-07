package edu.comp331;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import edu.comp331.tools.ToolRegistry;
import io.github.cdimascio.dotenv.Dotenv;

public class Main {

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
        String model = "gemini-3.8-flash";

        if (prompt.isBlank()) {
            printUsage();
            return;
        }

        if (verbose) {
            System.out.println("Model: " + model);
            System.out.println("Prompt: " + prompt);
        }
        String key = Dotenv.configure().ignoreIfMissing().load()
                .get("GEMINI_API_KEY", System.getenv("GEMINI_API_KEY"));

        if (key == null || key.isBlank()) {
            throw new IllegalStateException("GEMINI_API_KEY was not found.");
        }

        ToolRegistry tools = ToolRegistry.forSandbox(Path.of("workspace", "calculator"));
        ApprovalHandler approval = new ConsoleApprovalHandler(
                new BufferedReader(new InputStreamReader(System.in)),
                System.out);
        AgentLoop.Result result = new AgentLoop(
                new GeminiClient(key, model, verbose),
                tools,
                approval).run(prompt, options.maxIterations);

        if (result.isCompleted()) {
            System.out.println(result.response());
        } else {
            System.out.println(result.stopReason());
        }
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
