package com.edualto.ai.infrastructure;

import com.edualto.ai.config.AiProperties;
import com.edualto.common.exception.BusinessException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class AiGenerationClient {
    private static final Logger log = LoggerFactory.getLogger(AiGenerationClient.class);
    private static final int MAX_RESPONSE_BYTES = 1_000_000;
    private final AiProperties properties;
    private final ObjectMapper mapper;
    private final HttpClient http;
    private final Semaphore concurrent = new Semaphore(1);
    private final ArrayDeque<Instant> requests = new ArrayDeque<>();
    private LocalDate budgetDate = LocalDate.now(ZoneOffset.UTC);
    private int dailyRequests;

    @Autowired
    public AiGenerationClient(AiProperties properties, ObjectMapper mapper) {
        this(properties, mapper, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER).build());
    }

    AiGenerationClient(AiProperties properties, ObjectMapper mapper, HttpClient http) {
        this.properties = properties;
        this.mapper = mapper;
        this.http = http;
    }

    public boolean isAvailable() {
        return properties.enabled()
                && (properties.provider().equals("meta")
                        ? !properties.metaApiKey().isBlank()
                        : !properties.apiKey().isBlank());
    }

    public Generation generate(String systemInstruction, String prompt, String jsonSchema) {
        return generate(systemInstruction, prompt, jsonSchema, 16000, UseCase.CHAT);
    }

    public Generation generate(String systemInstruction, String prompt, String jsonSchema, int maxOutputTokens) {
        return generate(systemInstruction, prompt, jsonSchema, maxOutputTokens, UseCase.CHAT);
    }

    public Generation generate(
            String systemInstruction,
            String prompt,
            String jsonSchema,
            int maxOutputTokens,
            UseCase useCase
    ) {
        if (!isAvailable()) {
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, "AI_NOT_CONFIGURED",
                    "Trợ lý AI chưa được bật. Vui lòng liên hệ quản trị viên để cấu hình nhà cung cấp AI.");
        }
        if (!concurrent.tryAcquire()) {
            throw failure(HttpStatus.TOO_MANY_REQUESTS, "AI_BUSY",
                    "Trợ lý đang xử lý một yêu cầu khác. Vui lòng thử lại sau một lát.");
        }
        try {
            boolean meta = properties.provider().equals("meta");
            List<String> models = meta ? List.of(modelFor(useCase)) : properties.modelFallbackChain();
            int modelIndex = 0;
            String responseModel;
            String schema = jsonSchema;
            String instruction = systemInstruction;
            HttpResponse<byte[]> response;
            for (int attempt = 0; ; attempt++) {
                responseModel = models.get(modelIndex);
                HttpRequest request = meta
                        ? buildMetaRequest(responseModel, instruction, prompt, schema, maxOutputTokens)
                        : buildGeminiRequest(responseModel, instruction, prompt, schema, maxOutputTokens);
                // Charge every outbound call, including retries and provider-specific fallbacks.
                claimBudget();
                response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
                int status = response.statusCode();
                if (attempt >= properties.maxRetries()) break;
                if (!meta && status == 400 && schema != null) {
                    // Legacy Gemini models can lack schema decoding. Validate JSON locally as usual.
                    instruction = systemInstruction + "\n\nReturn JSON matching this schema:\n" + schema;
                    schema = null;
                    continue;
                }
                if (status != 429 && status != 502 && status != 503 && status != 504) break;
                long delay = backoff(response, attempt);
                if (delay < 0) break;
                if (status == 429 && modelIndex + 1 < models.size()) modelIndex++;
                log.warn("Retrying AI provider={}, model={}, status={}, delayMs={}",
                        properties.provider(), responseModel, status, delay);
                Thread.sleep(delay);
            }
            byte[] bytes = response.body();
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("AI request failed: provider={}, model={}, httpStatus={}",
                        properties.provider(), responseModel, response.statusCode());
            }
            if (response.statusCode() == 429) {
                throw failure(HttpStatus.TOO_MANY_REQUESTS, "AI_PROVIDER_RATE_LIMIT",
                        "Các model AI đã cấu hình đều hết hạn mức tạm thời. Vui lòng thử lại sau hoặc kiểm tra quota API.");
            }
            if (response.statusCode() == 400) {
                throw failure(HttpStatus.BAD_GATEWAY, "AI_PROVIDER_REQUEST_INVALID",
                        "Nhà cung cấp AI từ chối định dạng yêu cầu. Vui lòng kiểm tra model và cấu hình JSON trong log backend.");
            }
            if (response.statusCode() == 401 || response.statusCode() == 403 || response.statusCode() == 404) {
                throw failure(HttpStatus.SERVICE_UNAVAILABLE, "AI_PROVIDER_CONFIGURATION",
                        "Nhà cung cấp AI chưa truy cập được model đã cấu hình. Vui lòng kiểm tra API key và tên model.");
            }
            if (response.statusCode() == 503) {
                throw failure(HttpStatus.BAD_GATEWAY, "AI_PROVIDER_UNAVAILABLE",
                        "Nhà cung cấp AI đang quá tải tạm thời. Vui lòng thử lại sau.");
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300 || bytes.length > MAX_RESPONSE_BYTES) {
                throw failure(HttpStatus.BAD_GATEWAY, "AI_PROVIDER_UNAVAILABLE",
                        "Nhà cung cấp AI chưa phản hồi được. Vui lòng thử lại sau.");
            }
            JsonNode root = mapper.readTree(bytes);
            String resultText;
            if (properties.provider().equals("meta")) {
                JsonNode choice = root.path("choices").path(0);
                String finishReason = choice.path("finish_reason").asString("");
                if (!"stop".equals(finishReason)) {
                    throw failure(HttpStatus.BAD_GATEWAY, "AI_RESPONSE_INCOMPLETE",
                            "AI chưa tạo được kết quả đầy đủ. Vui lòng thử lại.");
                }
                JsonNode message = choice.path("message");
                if (message.hasNonNull("refusal") && !message.path("refusal").asString("").isBlank()) {
                    throw failure(HttpStatus.BAD_GATEWAY, "AI_RESPONSE_REFUSED",
                            "AI không thể tạo nội dung cho yêu cầu này. Vui lòng thử lại.");
                }
                resultText = message.path("content").isString() ? message.path("content").asString() : "";
            } else {
                JsonNode candidate = root.path("candidates").path(0);
                if (!"STOP".equals(candidate.path("finishReason").asString())) {
                    throw failure(HttpStatus.BAD_GATEWAY, "AI_RESPONSE_INCOMPLETE",
                            "AI chưa tạo được kết quả đầy đủ. Vui lòng chia nhỏ tài liệu hoặc đổi câu hỏi.");
                }
                StringBuilder geminiResult = new StringBuilder();
                for (JsonNode part : candidate.path("content").path("parts")) {
                    if (!part.path("thought").asBoolean(false)) {
                        geminiResult.append(part.path("text").asString(""));
                    }
                }
                resultText = geminiResult.toString();
            }
            if (resultText.isBlank()) {
                throw failure(HttpStatus.BAD_GATEWAY, "AI_RESPONSE_INCOMPLETE",
                        "AI chưa tạo được kết quả đầy đủ. Vui lòng thử lại.");
            }
            JsonNode payload = mapper.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readTree(resultText);
            if (payload == null || !payload.isObject()) {
                throw failure(HttpStatus.BAD_GATEWAY, "AI_INVALID_RESPONSE",
                        "AI trả về dữ liệu chưa hợp lệ. Vui lòng thử lại.");
            }
            return new Generation(resultText, responseModel);
        } catch (BusinessException exception) {
            throw exception;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, "AI_REQUEST_INTERRUPTED", "Yêu cầu AI đã bị gián đoạn. Vui lòng thử lại.");
        } catch (IOException exception) {
            throw failure(HttpStatus.GATEWAY_TIMEOUT, "AI_NETWORK_ERROR", "Kết nối đến nhà cung cấp AI bị gián đoạn hoặc quá thời gian chờ. Vui lòng thử lại.");
        } catch (RuntimeException exception) {
            throw failure(HttpStatus.BAD_GATEWAY, "AI_INVALID_RESPONSE", "AI trả về dữ liệu chưa hợp lệ. Vui lòng thử lại.");
        } finally {
            concurrent.release();
        }
    }

    private HttpRequest buildGeminiRequest(String model, String systemInstruction, String prompt, String jsonSchema, int maxOutputTokens)
            throws IOException {
        Map<String, Object> generation = jsonSchema == null
                ? Map.of("maxOutputTokens", maxOutputTokens, "responseMimeType", "application/json",
                        "thinkingConfig", Map.of("thinkingLevel", "low"))
                : Map.of("maxOutputTokens", maxOutputTokens,
                        "thinkingConfig", Map.of("thinkingLevel", "low"),
                        "responseFormat", Map.of("text", Map.of("mimeType", "APPLICATION_JSON",
                                "schema", mapper.readTree(jsonSchema))));
        String body = mapper.writeValueAsString(Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", systemInstruction))),
                "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", prompt)))),
                "generationConfig", generation));
        return HttpRequest.newBuilder(URI.create(
                        "https://generativelanguage.googleapis.com/v1beta/models/"
                                + model + ":generateContent"))
                .timeout(Duration.ofSeconds(properties.requestTimeoutSeconds()))
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", properties.apiKey())
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build();
    }

    private HttpRequest buildMetaRequest(
            String model,
            String systemInstruction,
            String prompt,
            String jsonSchema,
            int maxOutputTokens
    ) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", List.of(
                Map.of("role", "developer", "content", systemInstruction),
                Map.of("role", "user", "content", prompt)));
        body.put("max_completion_tokens", Math.min(maxOutputTokens, 16_000));
        body.put("reasoning_effort", "low");
        if (jsonSchema != null) {
            body.put("response_format", Map.of(
                    "type", "json_schema",
                    "json_schema", Map.of(
                            "name", "edualto_response",
                            "strict", true,
                            "schema", mapper.readTree(jsonSchema))));
        }
        return HttpRequest.newBuilder(URI.create(properties.metaBaseUrl() + "/chat/completions"))
                .timeout(Duration.ofSeconds(properties.requestTimeoutSeconds()))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + properties.metaApiKey())
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body), StandardCharsets.UTF_8))
                .build();
    }

    private long backoff(HttpResponse<?> response, int attempt) {
        long delay = (500L << attempt) + ThreadLocalRandom.current().nextLong(250);
        String hint = response.headers().firstValue("Retry-After").orElse("").strip();
        if (hint.isEmpty()) return delay;
        // Do not retry early or block a request thread for a long provider cooldown.
        if (!hint.matches("[0-4]")) return -1;
        return Math.max(delay, Long.parseLong(hint) * 1_000L);
    }

    private synchronized void claimBudget() {
        Instant now = Instant.now();
        while (!requests.isEmpty() && requests.peekFirst().isBefore(now.minusSeconds(60))) {
            requests.removeFirst();
        }
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        if (!today.equals(budgetDate)) {
            budgetDate = today;
            dailyRequests = 0;
        }
        if (requests.size() >= properties.requestsPerMinute() || dailyRequests >= properties.dailyRequestLimit()) {
            throw failure(HttpStatus.TOO_MANY_REQUESTS, "AI_BUDGET_EXCEEDED",
                    "Trợ lý đã đạt giới hạn sử dụng của bản thử nghiệm. Vui lòng thử lại sau hoặc liên hệ quản trị viên.");
        }
        requests.addLast(now);
        dailyRequests++;
    }

    private static BusinessException failure(HttpStatus status, String code, String message) {
        return new BusinessException(status, code, message);
    }

    public record Generation(String text, String model) {}

    public enum UseCase {
        CHAT,
        QUIZ,
        IMPORT,
        INSIGHTS
    }

    private String modelFor(UseCase useCase) {
        if (properties.provider().equals("gemini")) return properties.model();
        return switch (useCase == null ? UseCase.CHAT : useCase) {
            case CHAT -> properties.metaChatModel();
            case QUIZ -> properties.metaQuizModel();
            case IMPORT -> properties.metaImportModel();
            case INSIGHTS -> properties.metaInsightsModel();
        };
    }
}
