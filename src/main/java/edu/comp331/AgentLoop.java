package edu.comp331;

import java.io.IOException;
import java.util.List;

import org.json.JSONObject;

import edu.comp331.tools.ToolRegistry;
import edu.comp331.tools.ToolRegistry.ToolResult;
import edu.comp331.tools.ToolRegistry.ValidationResult;

public final class AgentLoop {

    public static final int MAX_MODEL_REQUESTS = 10;

    private final ModelClient modelClient;
    private final ToolRegistry toolRegistry;
    private final ApprovalHandler approvalHandler;

    public AgentLoop(
            ModelClient modelClient,
            ToolRegistry toolRegistry,
            ApprovalHandler approvalHandler) {
        this.modelClient = modelClient;
        this.toolRegistry = toolRegistry;
        this.approvalHandler = approvalHandler;
    }

    public Result run(String prompt, int requestedMaxIterations)
            throws IOException, InterruptedException {
        if (requestedMaxIterations < 1) {
            throw new IllegalArgumentException("Maximum iterations must be at least 1.");
        }
        int maxIterations = Math.min(requestedMaxIterations, MAX_MODEL_REQUESTS);

        Conversation conversation = new Conversation();
        conversation.addUserMessage(prompt);

        for (int requestNumber = 1; requestNumber <= maxIterations; requestNumber++) {
            ModelResponse response = modelClient.generate(
                    conversation,
                    toolRegistry.definitions());
            conversation.addAssistantMessage(response.assistantContent());

            List<ModelResponse.FunctionCall> functionCalls = response.functionCalls();
            if (functionCalls.isEmpty()) {
                if (response.text().isBlank()) {
                    throw new IllegalStateException(
                            "Gemini response contained neither final text nor tool calls.");
                }
                return Result.completed(response.text(), requestNumber, conversation);
            }

            if (requestNumber == maxIterations) {
                for (ModelResponse.FunctionCall functionCall : functionCalls) {
                    conversation.addToolMessage(
                            functionCall.name(),
                            functionCall.arguments(),
                            ToolResult.failure(
                                    "Iteration limit reached; tool was not executed."),
                            ApprovalDecision.NOT_REQUIRED);
                }
                return Result.stopped(
                        "Stopped after " + maxIterations
                        + " model requests: iteration limit reached before a final response.",
                        requestNumber,
                        conversation);
            }

            for (ModelResponse.FunctionCall functionCall : functionCalls) {
                String name = functionCall.name();
                JSONObject arguments = functionCall.arguments();
                ValidationResult validation = toolRegistry.validateCall(name, arguments);
                ToolResult toolResult;
                ApprovalDecision approvalDecision = ApprovalDecision.NOT_REQUIRED;

                if (!validation.isValid()) {
                    toolResult = ToolResult.failure(validation.error());
                } else if (requiresApproval(name)) {
                    approvalDecision = approvalHandler.requestApproval(name, arguments);
                    if (approvalDecision != ApprovalDecision.APPROVED) {
                        approvalDecision = ApprovalDecision.REJECTED;
                        toolResult = ToolResult.failure(
                                "Approval rejected; tool was not executed.");
                    } else {
                        toolResult = toolRegistry.dispatch(name, arguments);
                    }
                } else {
                    toolResult = toolRegistry.dispatch(name, arguments);
                }

                conversation.addToolMessage(name, arguments, toolResult, approvalDecision);
            }
        }

        throw new IllegalStateException("Agent loop ended without a final response or stop reason.");
    }

    private static boolean requiresApproval(String name) {
        return "write_file".equals(name) || "run_java_tests".equals(name);
    }

    public static final class Result {

        private final boolean completed;
        private final String response;
        private final String stopReason;
        private final int modelRequests;
        private final Conversation conversation;

        private Result(
                boolean completed,
                String response,
                String stopReason,
                int modelRequests,
                Conversation conversation) {
            this.completed = completed;
            this.response = response;
            this.stopReason = stopReason;
            this.modelRequests = modelRequests;
            this.conversation = conversation;
        }

        private static Result completed(
                String response,
                int modelRequests,
                Conversation conversation) {
            return new Result(true, response, null, modelRequests, conversation);
        }

        private static Result stopped(
                String reason,
                int modelRequests,
                Conversation conversation) {
            return new Result(false, null, reason, modelRequests, conversation);
        }

        public boolean isCompleted() {
            return completed;
        }

        public String response() {
            return response;
        }

        public String stopReason() {
            return stopReason;
        }

        public int modelRequests() {
            return modelRequests;
        }

        public Conversation conversation() {
            return conversation;
        }
    }
}
