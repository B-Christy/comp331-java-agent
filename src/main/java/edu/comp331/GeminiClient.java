package edu.comp331;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;

public final class GeminiClient implements ModelClient {

    private final String apiKey;
    private final String model;
    private final boolean verbose;
    private final HttpClient httpClient;

    public GeminiClient(String apiKey, String model, boolean verbose) {
        this(apiKey, model, verbose, HttpClient.newHttpClient());
    }

    GeminiClient(String apiKey, String model, boolean verbose, HttpClient httpClient) {
        this.apiKey = apiKey;
        this.model = model;
        this.verbose = verbose;
        this.httpClient = httpClient;
    }

    @Override
    public ModelResponse generate(Conversation conversation, List<JSONObject> toolDefinitions)
            throws IOException, InterruptedException {
        JSONArray declarations = new JSONArray();
        for (JSONObject definition : toolDefinitions) {
            declarations.put(new JSONObject(definition.toString()));
        }
        JSONObject body = new JSONObject()
                .put("contents", conversation.toGeminiContents())
                .put("tools", new JSONArray().put(new JSONObject()
                        .put("functionDeclarations", declarations)));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        "https://generativelanguage.googleapis.com/v1beta/models/"
                                + model + ":generateContent"))
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();

        HttpResponse<String> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new RuntimeException("Gemini API error: " + response.body());
        }

        JSONObject result = new JSONObject(response.body());
        if (verbose && result.has("usageMetadata")) {
            JSONObject usage = result.getJSONObject("usageMetadata");
            System.out.println("Prompt tokens: " + usage.optInt("promptTokenCount"));
            System.out.println("Response tokens: " + usage.optInt("candidatesTokenCount"));
            System.out.println("Total tokens: " + usage.optInt("totalTokenCount"));
        }
        return ModelResponse.fromGemini(result);
    }
}
