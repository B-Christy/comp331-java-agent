package edu.comp331;

import java.util.Locale;

import org.json.JSONArray;
import org.json.JSONObject;

import edu.comp331.tools.ToolRegistry;

public class Message {

    private final String role;
    private final String content;
    private final JSONObject geminiContent;
    private final String toolName;
    private final JSONObject toolArguments;
    private final ApprovalDecision approvalDecision;
    private final boolean successful;

    public Message(String role, String content) {
        this.role = role;
        this.content = content;
        this.geminiContent = new JSONObject()
                .put("role", "assistant".equals(role) ? "model" : role)
                .put("parts", new JSONArray().put(new JSONObject().put("text", content)));
        this.toolName = null;
        this.toolArguments = null;
        this.approvalDecision = null;
        this.successful = true;
    }

    private Message(
            String role,
            String content,
            JSONObject geminiContent,
            String toolName,
            JSONObject toolArguments,
            ApprovalDecision approvalDecision,
            boolean successful) {
        this.role = role;
        this.content = content;
        this.geminiContent = new JSONObject(geminiContent.toString());
        this.toolName = toolName;
        this.toolArguments = toolArguments == null
                ? null
                : new JSONObject(toolArguments.toString());
        this.approvalDecision = approvalDecision;
        this.successful = successful;
    }

    public static Message user(String text) {
        JSONObject content = new JSONObject()
                .put("role", "user")
                .put("parts", new JSONArray().put(new JSONObject().put("text", text)));
        return new Message("user", text, content, null, null, null, true);
    }

    public static Message assistant(JSONObject modelContent) {
        JSONObject content = new JSONObject(modelContent.toString());
        if (!content.has("role")) {
            content.put("role", "model");
        }
        StringBuilder text = new StringBuilder();
        JSONArray parts = content.optJSONArray("parts");
        if (parts != null) {
            for (int i = 0; i < parts.length(); i++) {
                JSONObject part = parts.optJSONObject(i);
                Object value = part == null ? null : part.opt("text");
                if (value instanceof String) {
                    text.append((String) value);
                }
            }
        }
        return new Message("assistant", text.toString(), content, null, null, null, true);
    }

    public static Message tool(
            String name,
            JSONObject arguments,
            ToolRegistry.ToolResult result,
            ApprovalDecision approvalDecision) {
        String safeName = name == null || name.isBlank() ? "unknown_tool" : name;
        ApprovalDecision decision = approvalDecision == null
                ? ApprovalDecision.NOT_REQUIRED
                : approvalDecision;
        JSONObject response = new JSONObject()
                .put("result", result.content())
                .put("successful", result.isSuccessful())
                .put("approval", decision.name().toLowerCase(Locale.ROOT));
        JSONObject functionResponse = new JSONObject()
                .put("name", safeName)
                .put("response", response);
        JSONObject content = new JSONObject()
                .put("role", "user")
                .put("parts", new JSONArray().put(
                        new JSONObject().put("functionResponse", functionResponse)));
        return new Message(
                "tool",
                result.content(),
                content,
                safeName,
                arguments,
                decision,
                result.isSuccessful());
    }

    public String getRole() {
        return role;
    }

    public String getContent() {
        return content;
    }

    public JSONObject toGeminiContent() {
        return new JSONObject(geminiContent.toString());
    }

    JSONObject toGeminiToolPart() {
        return geminiContent.getJSONArray("parts").getJSONObject(0);
    }

    public String getToolName() {
        return toolName;
    }

    public JSONObject getToolArguments() {
        return toolArguments == null ? null : new JSONObject(toolArguments.toString());
    }

    public ApprovalDecision getApprovalDecision() {
        return approvalDecision;
    }

    public boolean isSuccessful() {
        return successful;
    }
}
