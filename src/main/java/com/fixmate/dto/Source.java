package com.fixmate.dto;

public record Source(
        String id,
        Double score,
        String snippet,
        String filename,
        String url,
        Integer page,
        String heading
) {}

