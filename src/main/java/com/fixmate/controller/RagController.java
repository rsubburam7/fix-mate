package com.fixmate.controller;

import com.fixmate.dto.AskRequest;
import com.fixmate.dto.AskResponse;
import com.fixmate.dto.IngestRequest;
import com.fixmate.service.RagService;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.segment.TextSegment;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

@RestController
@RequestMapping("/api")
public class RagController {

    private final RagService ragService;

    public RagController(RagService ragService) {
        this.ragService = ragService;
    }

    @PostMapping("/ingest")
    public ResponseEntity<?> ingest(@RequestBody IngestRequest req) throws IOException {

        List<TextSegment> texts = req.texts().stream()
                .map(TextSegment::from)     // If 1.4.0 doesn’t have `from`, use `TextSegment.text(...)`
                .toList();

        List<String> metaList = new ArrayList<>();
        metaList.add(req.sourceId());
        metaList.add(req.fileName());
        metaList.add(req.page());
        metaList.add(req.url());
        metaList.add(req.heading());

        ragService.ingest(texts, metaList);
        return ResponseEntity.ok(Map.of("ingested", texts.size()));
    }

    @PostMapping("/ask")
    public ResponseEntity<AskResponse> ask(@RequestBody AskRequest req) {
        try {
            int topK = (req.topK() == null) ? 5 : req.topK(); // keep it int
            AskResponse response = ragService.ask(req.question(), topK); // <- now returns AskResponse
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(new AskResponse("Error: " + e.getMessage(), java.util.List.of()));
        }
    }

}
