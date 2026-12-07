package edu.comp331;

import java.io.IOException;

import org.json.JSONObject;

@FunctionalInterface
public interface ApprovalHandler {

    ApprovalDecision requestApproval(String toolName, JSONObject arguments) throws IOException;
}
