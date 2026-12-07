package edu.comp331;

import java.io.IOException;
import java.util.List;

import org.json.JSONObject;

public interface ModelClient {

    ModelResponse generate(Conversation conversation, List<JSONObject> toolDefinitions)
            throws IOException, InterruptedException;
}
