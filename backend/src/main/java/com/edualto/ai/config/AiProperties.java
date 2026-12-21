package com.edualto.ai.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "edualto.ai")
public record AiProperties(
        boolean enabled,
        String provider,
        String apiKey,
        String model,
        String fallbackModels,
        String metaApiKey,
        String metaBaseUrl,
        String metaChatModel,
        String metaQuizModel,
        String metaImportModel,
        boolean insightsEnabled,
        String metaInsightsModel,
        int maxRetries,
        int requestTimeoutSeconds,
        int maxContextChars,
        int maxImportChars,
        int maxImportPages,
        int requestsPerMinute,
        int dailyRequestLimit
) {
    @ConstructorBinding
    public AiProperties {
        provider = provider == null || provider.isBlank() ? "gemini" : provider.trim().toLowerCase(Locale.ROOT);
        if (!provider.equals("gemini") && !provider.equals("meta")) {
            throw new IllegalArgumentException("AI provider must be gemini or meta");
        }
        apiKey = apiKey == null ? "" : apiKey.trim();
        model = model == null || model.isBlank() ? "gemini-3.8-flash" : model.trim();
        fallbackModels = fallbackModels == null ? "" : fallbackModels.trim();
        metaApiKey = metaApiKey == null ? "" : metaApiKey.trim();
        metaBaseUrl = metaBaseUrl == null || metaBaseUrl.isBlank() ? "https://api.meta.ai/v1" : metaBaseUrl.trim();
        metaChatModel = metaChatModel == null || metaChatModel.isBlank() ? "muse-ember-1.1" : metaChatModel.trim();
        metaQuizModel = metaQuizModel == null || metaQuizModel.isBlank() ? "muse-spark-1.3" : metaQuizModel.trim();
        metaImportModel = metaImportModel == null || metaImportModel.isBlank() ? "muse-spark-1.3" : metaImportModel.trim();
        metaInsightsModel = metaInsightsModel == null || metaInsightsModel.isBlank()
                ? "muse-ember-1.1" : metaInsightsModel.trim();
        metaBaseUrl = metaBaseUrl.replaceFirst("/+$", "");
        if (!metaBaseUrl.equals("https://api.meta.ai/v1")) {
            throw new IllegalArgumentException("Meta base URL must be https://api.meta.ai/v1");
        }
        if (fallbackModels.equalsIgnoreCase("none")) fallbackModels = "";
        if (!model.matches("[a-zA-Z0-9._-]{1,120}")) {
            throw new IllegalArgumentException("Invalid Gemini model identifier");
        }
        validateModel(metaChatModel, "Meta chat model");
        validateModel(metaQuizModel, "Meta quiz model");
        validateModel(metaImportModel, "Meta import model");
        validateModel(metaInsightsModel, "Meta insights model");
        maxRetries = clampNonNegative(maxRetries, 3, 2);
        for (String fallbackModel : fallbackModels.split(",")) {
            String normalizedModel = fallbackModel.trim();
            if (!normalizedModel.isEmpty() && !normalizedModel.matches("[a-zA-Z0-9._-]{1,120}")) {
                throw new IllegalArgumentException("Invalid Gemini fallback model identifier");
            }
        }
        requestTimeoutSeconds = clamp(requestTimeoutSeconds, 10, 180, 90);
        maxContextChars = clamp(maxContextChars, 1000, 40000, 18000);
        maxImportChars = clamp(maxImportChars, 1000, 100000, 40000);
        maxImportPages = clamp(maxImportPages, 1, 100, 60);
        requestsPerMinute = clamp(requestsPerMinute, 1, 60, 6);
        dailyRequestLimit = clamp(dailyRequestLimit, 1, 10000, 40);
    }

    @Override
    public String toString() {
        return "AiProperties[provider=" + provider + ", enabled=" + enabled + "]";
    }

    private static void validateModel(String value, String label) {
        if (!value.matches("[a-zA-Z0-9._-]{1,120}")) {
            throw new IllegalArgumentException("Invalid " + label + " identifier");
        }
    }

    public List<String> modelFallbackChain() {
        List<String> chain = new ArrayList<>();
        chain.add(model);
        Arrays.stream(fallbackModels.split(","))
                .map(String::trim)
                .filter(candidate -> !candidate.isEmpty() && !candidate.equals(model))
                .filter(candidate -> !chain.contains(candidate))
                .forEach(chain::add);
        return List.copyOf(chain);
    }

    private static int clamp(int value, int minimum, int maximum, int fallback) {
        return value <= 0 ? fallback : Math.clamp(value, minimum, maximum);
    }

    private static int clampNonNegative(int value, int maximum, int fallback) {
        return value < 0 ? fallback : Math.min(value, maximum);
    }

    public AiProperties(
            boolean enabled,
            String apiKey,
            String model,
            String fallbackModels,
            int requestTimeoutSeconds,
            int maxContextChars,
            int maxImportChars,
            int maxImportPages,
            int requestsPerMinute,
            int dailyRequestLimit
    ) {
        this(enabled, "gemini", apiKey, model, fallbackModels, "", "https://api.meta.ai/v1",
                "muse-ember-1.1", "muse-spark-1.3", "muse-spark-1.3", false, "muse-ember-1.1", 2,
                requestTimeoutSeconds, maxContextChars, maxImportChars, maxImportPages,
                requestsPerMinute, dailyRequestLimit);
    }
}
