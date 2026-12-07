package edu.comp331;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;

public final class ModelResponse {

    private final JSONObject assistantContent;
    private final String text;
    private final List<FunctionCall> functionCalls;
    private final JSONObject usageMetadata;

    private ModelResponse(
            JSONObject assistantContent,
            String text,
            List<FunctionCall> functionCalls,
            JSONObject usageMetadata) {
        this.assistantContent = new JSONObject(assistantContent.toString());
        this.text = text;
        this.functionCalls = Collections.unmodifiableList(new ArrayList<>(functionCalls));
        this.usageMetadata = usageMetadata == null
                ? new JSONObject()
                : new JSONObject(usageMetadata.toString());
    }

    public static ModelResponse fromGemini(JSONObject response) {
        JSONArray candidates = response.optJSONArray("candidates");
        if (candidates == null || candidates.isEmpty()) {
            throw new IllegalArgumentException("Gemini response did not contain a candidate.");
        }

        JSONObject candidate = candidates.optJSONObject(0);
        JSONObject content = candidate == null ? null : candidate.optJSONObject("content");
        if (content == null) {
            throw new IllegalArgumentException("Gemini response did not contain candidate content.");
        }

        JSONArray parts = content.optJSONArray("parts");
        List<FunctionCall> calls = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        if (parts != null) {
            for (int i = 0; i < parts.length(); i++) {
                JSONObject part = parts.optJSONObject(i);
                if (part == null) {
                    continue;
                }
                Object textValue = part.opt("text");
                if (textValue instanceof String) {
                    text.append((String) textValue);
                }
                if (part.has("functionCall")) {
                    JSONObject functionCall = part.optJSONObject("functionCall");
                    if (functionCall == null) {
                        calls.add(new FunctionCall(null, null));
                    } else {
                        Object rawName = functionCall.opt("name");
                        Object rawArguments = functionCall.opt("args");
                        calls.add(new FunctionCall(
                                rawName instanceof String ? (String) rawName : null,
                                rawArguments instanceof JSONObject
                                        ? (JSONObject) rawArguments
                                        : null));
                    }
                }
            }
        }

        JSONObject usage = response.optJSONObject("usageMetadata");
        return new ModelResponse(content, text.toString(), calls, usage);
    }

    public JSONObject assistantContent() {
        return new JSONObject(assistantContent.toString());
    }

    public String text() {
        return text;
    }

    public List<FunctionCall> functionCalls() {
        return functionCalls;
    }

    public JSONObject usageMetadata() {
        return new JSONObject(usageMetadata.toString());
    }

    public static final class FunctionCall {

        private final String name;
        private final JSONObject arguments;

        private FunctionCall(String name, JSONObject arguments) {
            this.name = name;
            this.arguments = arguments == null
                    ? null
                    : new JSONObject(arguments.toString());
        }

        public String name() {
            return name;
        }

        public JSONObject arguments() {
            return arguments == null ? null : new JSONObject(arguments.toString());
        }
    }
}
