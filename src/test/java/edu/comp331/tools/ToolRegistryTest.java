package edu.comp331.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ToolRegistryTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void dispatchUsesExactToolName() throws Exception {
        ToolRegistry registry = ToolRegistry.forSandbox(
                temporaryFolder.newFolder("sandbox").toPath());

        ToolRegistry.ToolResult result = registry.dispatch(
                "list_files",
                new JSONObject().put("relative_directory", "."));
        ToolRegistry.ToolResult wrongCase = registry.dispatch(
                "LIST_FILES",
                new JSONObject().put("relative_directory", "."));

        assertTrue(result.isSuccessful());
        assertFalse(wrongCase.isSuccessful());
        assertTrue(wrongCase.content().startsWith("Unknown tool:"));
    }

    @Test
    public void unknownToolReturnsFailure() throws Exception {
        ToolRegistry registry = ToolRegistry.forSandbox(
                temporaryFolder.newFolder("sandbox").toPath());

        ToolRegistry.ToolResult result = registry.dispatch("delete_file", new JSONObject());

        assertFalse(result.isSuccessful());
        assertEquals("Unknown tool: delete_file", result.content());
    }

    @Test
    public void registersExistingToolsWithNamesDescriptionsAndRequiredArguments() throws Exception {
        ToolRegistry registry = ToolRegistry.forSandbox(
                temporaryFolder.newFolder("sandbox").toPath());
        Set<String> names = new HashSet<>();

        for (JSONObject definition : registry.definitions()) {
            assertFalse(definition.getString("description").isBlank());
            names.add(definition.getString("name"));
            JSONObject parameters = definition.getJSONObject("parameters");
            JSONArray required = parameters.getJSONArray("required");
            JSONObject properties = parameters.getJSONObject("properties");
            assertEquals(properties.keySet(), new HashSet<>(required.toList()));
        }

        assertEquals(
                new HashSet<>(Arrays.asList("list_files", "read_file", "write_file", "run_java_tests")),
                names);
    }

    @Test
    public void invalidArgumentsAndUnsafePathsReturnFailures() throws Exception {
        Path sandbox = temporaryFolder.newFolder("sandbox").toPath();
        temporaryFolder.newFolder("outside");
        ToolRegistry registry = ToolRegistry.forSandbox(sandbox);

        ToolRegistry.ToolResult invalid = registry.dispatch("read_file", new JSONObject());
        ToolRegistry.ToolResult unsafe = registry.dispatch(
                "list_files",
                new JSONObject().put("relative_directory", "../outside"));

        assertFalse(invalid.isSuccessful());
        assertTrue(invalid.content().startsWith("Invalid arguments:"));
        assertFalse(unsafe.isSuccessful());
        assertTrue(unsafe.content().startsWith("Tool execution failed:"));
    }
}
