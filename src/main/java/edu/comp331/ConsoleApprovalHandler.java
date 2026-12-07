package edu.comp331;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;

import org.json.JSONObject;

public final class ConsoleApprovalHandler implements ApprovalHandler {

    private final BufferedReader input;
    private final PrintStream output;

    public ConsoleApprovalHandler(BufferedReader input, PrintStream output) {
        this.input = input;
        this.output = output;
    }

    @Override
    public ApprovalDecision requestApproval(String toolName, JSONObject arguments) throws IOException {
        output.println("Approval required for tool: " + toolName);
        output.println("Arguments: " + arguments.toString(2));
        output.print("Approve? (y/n): ");
        output.flush();

        String answer;
        while ((answer = input.readLine()) != null) {
            String normalized = answer.trim();
            if ("y".equalsIgnoreCase(normalized)) {
                return ApprovalDecision.APPROVED;
            }
            if ("n".equalsIgnoreCase(normalized)) {
                return ApprovalDecision.REJECTED;
            }
            output.println("Please enter y or n.");
            output.print("Approve? (y/n): ");
            output.flush();
        }
        output.println();
        output.println("No approval response; rejecting tool call.");
        return ApprovalDecision.REJECTED;
    }
}
