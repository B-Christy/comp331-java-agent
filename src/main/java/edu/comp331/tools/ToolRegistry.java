package edu.comp331.tools;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;

public final class ToolRegistry {

    private final Map<String, RegisteredTool> tools = new LinkedHashMap<>();

    private ToolRegistry() {
    }

    public static ToolRegistry forSandbox(Path sandboxRoot) throws IOException {
        SandboxFiles files = new SandboxFileStore(sandboxRoot);
        ToolRegistry registry = new ToolRegistry();

        ListFilesTool listFiles = new ListFilesTool(files);
        registry.register(
                listFiles.name(),
                listFiles.description(),
                parameters(property("relative_directory", "Sandbox-relative directory to list.")),
                arguments -> listFiles.execute(requiredString(arguments, "relative_directory")));

        ReadFileTool readFile = new ReadFileTool(files);
        registry.register(
                readFile.name(),
                readFile.description(),
                parameters(property("relative_path", "Sandbox-relative file path to read.")),
                arguments -> readFile.execute(requiredString(arguments, "relative_path")));

        WriteFileTool writeFile = new WriteFileTool(files);
        registry.register(
                writeFile.name(),
                writeFile.description(),
                parameters(
                        property("relative_path", "Sandbox-relative file path to create or overwrite."),
                        property("content", "Complete text content to write.")),
                arguments -> writeFile.execute(new WriteFileTool.Request(
                        requiredString(arguments, "relative_path"),
                        requiredString(arguments, "content"))));

        RunJavaTestsTool runJavaTests = new RunJavaTestsTool(sandboxRoot);
        registry.register(
                runJavaTests.name(),
                runJavaTests.description(),
                parameters(property(
                        "relative_project_directory",
                        "Sandbox-relative Maven project directory containing pom.xml.")),
                arguments -> runJavaTests.execute(
                        requiredString(arguments, "relative_project_directory")));

        return registry;
    }

    public List<JSONObject> definitions() {
        List<JSONObject> result = new ArrayList<>();
        for (RegisteredTool tool : tools.values()) {
            result.add(new JSONObject(tool.definition.toString()));
        }
        return result;
    }

    public ToolResult dispatch(String name, JSONObject arguments) {
        RegisteredTool tool = tools.get(name);
        if (tool == null) {
            return ToolResult.failure("Unknown tool: " + (name == null ? "(missing name)" : name));
        }

        ValidationResult validation = validateCall(name, arguments);
        if (!validation.isValid()) {
            return ToolResult.failure(validation.error());
        }

        try {
            return ToolResult.success(formatResult(tool.invoker.invoke(arguments)));
        } catch (ToolException e) {
            return ToolResult.failure("Tool execution failed: " + e.getMessage());
        }
    }

    public ValidationResult validateCall(String name, JSONObject arguments) {
        RegisteredTool tool = tools.get(name);
        if (tool == null) {
            return ValidationResult.invalid(
                    "Unknown tool: " + (name == null ? "(missing name)" : name));
        }

        String validationError = validateArguments(arguments, tool);
        if (validationError != null) {
            return ValidationResult.invalid("Invalid arguments: " + validationError);
        }
        return ValidationResult.valid();
    }

    private void register(
            String name,
            String description,
            JSONObject parameters,
            ToolInvoker invoker) {
        JSONObject definition = new JSONObject()
                .put("name", name)
                .put("description", description)
                .put("parameters", parameters);
        tools.put(name, new RegisteredTool(definition, invoker));
    }

    private static String validateArguments(JSONObject arguments, RegisteredTool tool) {
        if (arguments == null) {
            return "an arguments object is required.";
        }

        JSONObject properties = tool.definition.getJSONObject("parameters").getJSONObject("properties");
        for (String key : arguments.keySet()) {
            if (!properties.has(key)) {
                return "unexpected field '" + key + "'.";
            }
        }

        for (String key : properties.keySet()) {
            Object value = arguments.opt(key);
            if (!(value instanceof String) || ((String) value).isBlank()) {
                return "'" + key + "' must be a non-empty string.";
            }
        }
        return null;
    }

    private static String requiredString(JSONObject arguments, String name) {
        return arguments.getString(name);
    }

    private static JSONObject parameters(JSONObject... properties) {
        JSONObject propertyMap = new JSONObject();
        JSONArray required = new JSONArray();
        for (JSONObject property : properties) {
            String name = property.getString("name");
            JSONObject schema = new JSONObject(property.toString());
            schema.remove("name");
            propertyMap.put(name, schema);
            required.put(name);
        }
        return new JSONObject()
                .put("type", "OBJECT")
                .put("properties", propertyMap)
                .put("required", required);
    }

    private static JSONObject property(String name, String description) {
        return new JSONObject()
                .put("name", name)
                .put("type", "STRING")
                .put("description", description);
    }

    private static String formatResult(Object result) {
        if (result instanceof List<?>) {
            JSONArray entries = new JSONArray();
            for (Object entry : (List<?>) result) {
                if (entry instanceof FileInfo) {
                    FileInfo file = (FileInfo) entry;
                    entries.put(new JSONObject()
                            .put("relativePath", file.relativePath().toString())
                            .put("size", file.size())
                            .put("directory", file.isDirectory()));
                } else {
                    entries.put(entry);
                }
            }
            return entries.toString();
        }
        return String.valueOf(result);
    }

    private interface ToolInvoker {

        Object invoke(JSONObject arguments) throws ToolException;
    }

    private static final class RegisteredTool {

        private final JSONObject definition;
        private final ToolInvoker invoker;

        private RegisteredTool(JSONObject definition, ToolInvoker invoker) {
            this.definition = definition;
            this.invoker = invoker;
        }
    }

    public static final class ToolResult {

        private final boolean successful;
        private final String content;

        private ToolResult(boolean successful, String content) {
            this.successful = successful;
            this.content = content;
        }

        private static ToolResult success(String content) {
            return new ToolResult(true, content);
        }

        public static ToolResult failure(String content) {
            return new ToolResult(false, content);
        }

        public boolean isSuccessful() {
            return successful;
        }

        public String content() {
            return content;
        }
    }

    public static final class ValidationResult {

        private final boolean valid;
        private final String error;

        private ValidationResult(boolean valid, String error) {
            this.valid = valid;
            this.error = error;
        }

        private static ValidationResult valid() {
            return new ValidationResult(true, null);
        }

        private static ValidationResult invalid(String error) {
            return new ValidationResult(false, error);
        }

        public boolean isValid() {
            return valid;
        }

        public String error() {
            return error;
        }
    }
}
