package edu.comp331;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;

import org.json.JSONObject;
import org.junit.Test;

public class ConsoleApprovalHandlerTest {

    @Test
    public void displaysCallAndAcceptsOnlyYOrN() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ConsoleApprovalHandler handler = new ConsoleApprovalHandler(
                new BufferedReader(new StringReader("yes\nY\n")),
                new PrintStream(output, true, StandardCharsets.UTF_8.name()));

        ApprovalDecision decision = handler.requestApproval(
                "write_file",
                new JSONObject().put("relative_path", "sample.txt"));

        assertEquals(ApprovalDecision.APPROVED, decision);
        String prompt = output.toString(StandardCharsets.UTF_8.name());
        assertTrue(prompt.contains("write_file"));
        assertTrue(prompt.contains("sample.txt"));
        assertTrue(prompt.contains("Please enter y or n."));
    }

    @Test
    public void rejectsNAndEndOfInput() throws Exception {
        ConsoleApprovalHandler rejectHandler = new ConsoleApprovalHandler(
                new BufferedReader(new StringReader("n\n")),
                new PrintStream(new ByteArrayOutputStream()));
        ConsoleApprovalHandler eofHandler = new ConsoleApprovalHandler(
                new BufferedReader(new StringReader("")),
                new PrintStream(new ByteArrayOutputStream()));

        assertEquals(
                ApprovalDecision.REJECTED,
                rejectHandler.requestApproval("run_java_tests", new JSONObject()));
        assertEquals(
                ApprovalDecision.REJECTED,
                eofHandler.requestApproval("run_java_tests", new JSONObject()));
    }
}
