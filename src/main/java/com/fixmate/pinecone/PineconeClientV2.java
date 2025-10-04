package com.fixmate.pinecone;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@Component
public class PineconeClientV2 {

    private final String host;
    private final String apiKey;
    private final OkHttpClient http = new OkHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();
    private static final MediaType JSON = MediaType.get("application/json");

    public PineconeClientV2(
            @Value("${app.pinecone.host}") String host,
            @Value("${app.pinecone.apiKey}") String apiKey
    ) {
        this.host = req(host, "PINECONE_INDEX_HOST");
        this.apiKey = req(apiKey, "PINECONE_API_KEY");
    }

    // ---- DTOs ----
    public record Vector(@JsonProperty("id") String id,
                         @JsonProperty("values") List<Float> values,
                         @JsonProperty("metadata") Map<String, Object> metadata) {}

    public record UpsertRequest(@JsonProperty("vectors") List<Vector> vectors) {}


    public record QueryRequest(@JsonProperty("vector") List<Float> vector,
                               @JsonProperty("topK") int topK,
                               @JsonProperty("includeMetadata") boolean includeMetadata,
                               @JsonProperty("includeValues") boolean includeValues) {

        public QueryRequest(List<Float> vector, int topK, boolean includeMetadata) {
            this(vector, topK, includeMetadata, false); // 👈 force includeValues = false
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Match(
            @JsonProperty("id") String id,
            @JsonProperty("score") double score,
            @JsonProperty("metadata") Map<String, Object> metadata
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record QueryResult(
            @JsonProperty("matches") List<Match> matches
    ) {}

    // Accept BOTH shapes: either "matches" (single) or "results" (batch)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record QueryResponse(
            @JsonProperty("matches") List<Match> matches,
            @JsonProperty("results") List<QueryResult> results
    ) {
        public List<Match> normalizedMatches() {
            if (matches != null && !matches.isEmpty()) return matches;
            if (results != null && !results.isEmpty() && results.get(0) != null) {
                List<Match> m = results.get(0).matches();
                return (m != null) ? m : java.util.List.of();
            }
            return java.util.List.of();
        }
    }

    public void upsert(List<Vector> vectors) throws IOException {
        String url = host + "/vectors/upsert";
        String body = mapper.writeValueAsString(new UpsertRequest(vectors));
        Request req = new Request.Builder()
                .url(url)
                .addHeader("Api-Key", apiKey)
                .addHeader("Accept", "application/json")
                .addHeader("Content-Type", "application/json")
                .post(RequestBody.create(body, JSON))
                .build();
        try (okhttp3.Response resp = http.newCall(req).execute()) {
            if (!resp.isSuccessful()) throw new IOException("Pinecone upsert failed: " + resp);
        }
    }

    public QueryResponse query(List<Float> vector, int topK) throws IOException {
        String url = host + "/query";
        String body = mapper.writeValueAsString(new QueryRequest(vector, topK, true));

        Request req = new Request.Builder()
                .url(url)
                .addHeader("Api-Key", apiKey)
                .addHeader("Accept", "application/json")
                .addHeader("Content-Type", "application/json")
                .post(RequestBody.create(body, JSON))
                .build();

        try (okhttp3.Response resp = http.newCall(req).execute()) {
            if (!resp.isSuccessful()) throw new IOException("Pinecone query failed: " + resp);

            var responseBody = resp.body();
            if (responseBody == null) throw new IOException("Pinecone query failed: empty body");

            String json = responseBody.string();
            System.out.println("🔎 Pinecone query raw response:\n" + json);

            return mapper.readValue(json, QueryResponse.class);
        }
    }

    private static String req(String v, String name) {
        if (v == null || v.isBlank()) throw new IllegalStateException("Missing " + name);
        return v;
    }

}
