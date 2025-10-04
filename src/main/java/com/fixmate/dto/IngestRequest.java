package com.fixmate.dto;

import dev.langchain4j.data.segment.TextSegment;

import java.util.List;
public record IngestRequest(
        List<String> texts, String sourceId, String fileName, String url, String page, String heading) {}
