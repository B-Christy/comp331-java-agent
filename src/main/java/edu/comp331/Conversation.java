package edu.comp331;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;

public final class Conversation {

    private final List<Message> messages = new ArrayList<>();

    public void addUserMessage(String text) {
        messages.add(Message.user(text));
    }

    public void addAssistantMessage(JSONObject content) {
        messages.add(Message.assistant(content));
    }

    public void addToolMessage(
            String name,
            JSONObject arguments,
            edu.comp331.tools.ToolRegistry.ToolResult result,
            ApprovalDecision approvalDecision) {
        messages.add(Message.tool(name, arguments, result, approvalDecision));
    }

    public List<Message> messages() {
        return Collections.unmodifiableList(new ArrayList<>(messages));
    }

    public JSONArray toGeminiContents() {
        JSONArray contents = new JSONArray();
        boolean previousWasTool = false;
        JSONObject lastToolContent = null;
        for (Message message : messages) {
            if ("tool".equals(message.getRole())) {
                if (!previousWasTool) {
                    lastToolContent = message.toGeminiContent();
                    contents.put(lastToolContent);
                } else {
                    lastToolContent.getJSONArray("parts").put(message.toGeminiToolPart());
                }
                previousWasTool = true;
            } else {
                contents.put(message.toGeminiContent());
                previousWasTool = false;
                lastToolContent = null;
            }
        }
        return contents;
    }
}
