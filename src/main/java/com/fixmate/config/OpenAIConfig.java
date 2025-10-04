package com.fixmate.config;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenAIConfig {

    @Bean
    public OpenAiEmbeddingModel embeddingModel(
            @Value("${app.openai.apiKey}") String apiKey,
            @Value("${app.openai.embeddingModel}") String embeddingModelName
    ) {
        return OpenAiEmbeddingModel.builder()
                .apiKey(req(apiKey, "OPENAI_API_KEY"))
                .modelName(embeddingModelName)
                .build();
    }

    @Bean
    public OpenAiChatModel chatModel(
            @Value("${app.openai.apiKey}") String apiKey,
            @Value("${app.openai.chatModel}") String chatModelName
    ) {
        return OpenAiChatModel.builder()
                .apiKey(req(apiKey, "OPENAI_API_KEY"))
                .modelName(chatModelName)
                .build();
    }

    private static String req(String v, String name) {
        if (v == null || v.isBlank()) throw new IllegalStateException("Missing " + name);
        return v;
    }
}
