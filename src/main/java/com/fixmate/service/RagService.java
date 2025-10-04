package com.fixmate.service;

import com.fixmate.dto.AskResponse;
import com.fixmate.dto.Source;
import com.fixmate.pinecone.PineconeClientV2;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import dev.langchain4j.model.output.Response;
import org.springframework.stereotype.Service;

import dev.langchain4j.data.message.*;

import java.io.IOException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

@Service
public class RagService {

    private final OpenAiEmbeddingModel embeddingModel;
    private final OpenAiChatModel chatModel;
    private final PineconeClientV2 pinecone;

    public RagService(OpenAiEmbeddingModel embeddingModel,
                      OpenAiChatModel chatModel,
                      PineconeClientV2 pinecone) {
        this.embeddingModel = embeddingModel;
        this.chatModel = chatModel;
        this.pinecone = pinecone;
    }

    /** Ingest raw texts — in real apps, chunk + richer metadata */
    public void ingest(List<TextSegment> texts, List<String> metadata) throws IOException {
        Response<List<Embedding>> resp = embeddingModel.embedAll(texts);
        List<Embedding> embs = resp.content();

        String sourceId = metadata.get(0);// choose something stable per “document”
        String fileName = metadata.get(1);

        var vectors = java.util.stream.IntStream.range(0, texts.size())
                .mapToObj(i -> new PineconeClientV2.Vector(
                        hashId(sourceId, i, texts.get(i).text()),   // <<--- stable/idempotent
                        embs.get(i).vectorAsList(),
                        Map.of(
                                "text", texts.get(i).text(),
                                "sourceId", sourceId,
                                "fileName", fileName,
                                "chunkIndex", i,
                                "version", 1
                        )
                ))
                .toList();

        pinecone.upsert(vectors);
    }

    /** End-to-end: embed question -> Pinecone query -> build context -> call LLM */
    public AskResponse ask(String question, int topK) throws IOException {
        // 1) Embed the question
        Embedding q = embeddingModel.embed(question).content();

        // 2) Retrieve matches from Pinecone
        var qr = pinecone.query(q.vectorAsList(), topK);

        // 3) Build sources from Pinecone matches
        List<Source> sources = buildSourcesFromMatches(qr);

        // 4) Build context from metadata stored during ingest (metadata "text")
        String context = buildContextFromMatches(qr);

        // Optional guardrail: if no context, say we don't know (prevents hallucination)
        if (context.isBlank()) {
            return new AskResponse("I don't know based on the provided docs.", sources);
        }

        // 5) Compose messages
        String system = """
        You are an internal knowledge assistant.
        Answer ONLY using the provided Context. 
        If the answer is not in the context, reply exactly: "I don't know based on the provided docs."
        """;

        String user = """
        Context:
        %s

        Question: %s
        """.formatted(context, question);

        var messages = java.util.List.of(
                SystemMessage.from(system),
                UserMessage.from(user)
        );

        // 6) LangChain4j 1.4.x: ChatModel -> ChatRequest -> ChatResponse
        ChatRequest req = ChatRequest.builder()
                .messages(messages)
                .build();

        ChatResponse resp = chatModel.chat(req);
        String answer = resp.aiMessage().text();
        
        return new AskResponse(answer, sources);
    }

    /** Build sources from Pinecone matches for citations */
    private List<Source> buildSourcesFromMatches(PineconeClientV2.QueryResponse qr) {
        if (qr == null || qr.normalizedMatches() == null || qr.normalizedMatches().isEmpty()) {
            return java.util.List.of();
        }

        return qr.normalizedMatches().stream()
                .map(match -> {
                    Map<String, Object> metadata = match.metadata();
                    String text = String.valueOf(metadata.getOrDefault("text", ""));
                    
                    // Truncate snippet to 200 chars for readability
                    String snippet = text.length() > 200 ? text.substring(0, 200) + "..." : text;
                    
                    return new Source(
                            match.id(),
                            match.score(),
                            snippet,
                            (String) metadata.getOrDefault("filename", null),
                            (String) metadata.getOrDefault("url", null),
                            metadata.get("page") instanceof Number n ? n.intValue() : null,
                            (String) metadata.getOrDefault("heading", null)
                    );
                })
                .toList();
    }

    /** Turn Pinecone matches into a newline-bulleted context block */
    private String buildContextFromMatches(PineconeClientV2.QueryResponse qr) {
        if (qr == null || qr.matches() == null || qr.matches().isEmpty()) return "";

        return qr.normalizedMatches().stream()
                .map(m -> String.valueOf(m.metadata().getOrDefault("text", "")))
                .filter(s -> s != null && !s.isBlank())
                .distinct()
                .map(s -> "- " + s)
                .collect(java.util.stream.Collectors.joining("\n"));
    }


    static String hashId(String sourceId, int chunkIndex, String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            // normalize a bit to avoid trivial diffs
            String payload = sourceId + "|" + chunkIndex + "|" + text.trim().replaceAll("\\s+", " ");
            byte[] digest = md.digest(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            // shorten if you like; 16 bytes is usually plenty
            return "doc-" + HexFormat.of().formatHex(digest, 0, 16);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

}
