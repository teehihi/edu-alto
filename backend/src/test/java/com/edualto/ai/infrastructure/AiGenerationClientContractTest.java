package com.edualto.ai.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edualto.ai.config.AiProperties;
import com.edualto.common.exception.BusinessException;
import java.io.ByteArrayOutputStream;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Flow;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

class AiGenerationClientContractTest {
    // In-memory header marker only. All outbound transport is mocked in this test.
    private static final String HEADER_MARKER = "mock-header-value";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void metaQuizUsesConfiguredModelStructuredSchemaAndBoundedOutput() throws Exception {
        HttpClient http = mock(HttpClient.class);
        stubResponse(http, response(200,
                "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"ok\\\":true}\"}}]}"));
        AiGenerationClient client = new AiGenerationClient(metaProperties(2), MAPPER, http);

        AiGenerationClient.Generation result = client.generate(
                "system prompt", "student aggregate", "{\"type\":\"object\"}", 40,
                AiGenerationClient.UseCase.QUIZ);

        assertThat(result.model()).isEqualTo("muse-spark-1.3");
        ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), any());
        HttpRequest sent = request.getValue();
        assertThat(sent.uri().toString()).isEqualTo("https://api.meta.ai/v1/chat/completions");
        assertThat(sent.headers().firstValue("Authorization")).contains("Bearer " + HEADER_MARKER);
        String body = requestBody(sent);
        assertThat(body).contains("\"model\":\"muse-spark-1.3\"");
        assertThat(body).contains("\"response_format\"", "\"role\":\"developer\"")
                .doesNotContain("web_search", "tools", HEADER_MARKER);
        assertThat(body).contains("\"max_completion_tokens\":40");
        assertThat(body).contains("\"reasoning_effort\":\"low\"");
    }

    @Test
    void geminiUsesGeminiEndpointAndConfiguredModel() throws Exception {
        HttpClient http = mock(HttpClient.class);
        stubResponse(http, response(200,
                "{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"parts\":[{\"text\":\"{}\"}]}}]}"));
        AiGenerationClient client = new AiGenerationClient(new AiProperties(
                true, HEADER_MARKER, "gemini-test", "none", 10, 18_000, 40_000, 60, 60, 40), MAPPER, http);

        client.generate("system", "prompt", null, 20, AiGenerationClient.UseCase.CHAT);

        ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), any());
        assertThat(request.getValue().uri().toString())
                .isEqualTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent");
        assertThat(request.getValue().headers().firstValue("x-goog-api-key")).contains(HEADER_MARKER);
        assertThat(requestBody(request.getValue())).contains("\"responseMimeType\":\"application/json\"");
    }

    @Test
    void metaRetries429OnlyWithinConfiguredBoundAndDoesNotSwitchModel() throws Exception {
        HttpClient http = mock(HttpClient.class);
        stubResponse(http, response(429, "{\"error\":{\"message\":\"quota\"}}"));
        AiGenerationClient client = new AiGenerationClient(metaProperties(1), MAPPER, http);

        assertThatThrownBy(() -> client.generate("system", "prompt", null, 20, AiGenerationClient.UseCase.CHAT))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("hết hạn mức");

        ArgumentCaptor<HttpRequest> requests = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http, times(2)).send(requests.capture(), any());
        assertThat(requests.getAllValues()).allSatisfy(sent ->
                assertThat(requestBody(sent)).contains("\"model\":\"muse-ember-1.1\"")
                        .doesNotContain("muse-spark"));
    }

    @Test
    void metaHonorsLongCooldownAndDoesNotRetrySchemaOrPermissionFailures() throws Exception {
        for (int status : new int[] {429, 400, 401, 403, 404}) {
            HttpClient http = mock(HttpClient.class);
            HttpResponse<byte[]> denied = response(status, "{}");
            if (status == 429) {
                when(denied.headers()).thenReturn(
                        HttpHeaders.of(Map.of("Retry-After", List.of("30")), (name, value) -> true));
            }
            stubResponse(http, denied);
            AiGenerationClient client = new AiGenerationClient(metaProperties(3), MAPPER, http);
            assertThatThrownBy(() -> client.generate(
                    "system", "prompt", "{\"type\":\"object\"}", 100, AiGenerationClient.UseCase.IMPORT))
                    .isInstanceOf(BusinessException.class);
            verify(http).send(any(), any());
        }
    }

    @Test
    void geminiFallbackSharesOneRetryBudgetWithSchemaCompatibility() throws Exception {
        HttpClient http = mock(HttpClient.class);
        HttpResponse<byte[]> schemaError = response(400, "{}");
        HttpResponse<byte[]> rateLimit = response(429, "{}");
        HttpResponse<byte[]> success = response(200,
                "{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"parts\":[{\"text\":\"{}\"}]}}]}");
        doAnswer(invocation -> schemaError).doAnswer(invocation -> rateLimit)
                .doAnswer(invocation -> success).when(http).send(any(), any());
        AiGenerationClient client = new AiGenerationClient(new AiProperties(
                true, HEADER_MARKER, "gemini-test", "gemini-secondary,gemini-last",
                10, 18_000, 40_000, 60, 60, 40), MAPPER, http);

        assertThat(client.generate("system", "prompt", "{\"type\":\"object\"}", 100,
                AiGenerationClient.UseCase.CHAT).model()).isEqualTo("gemini-secondary");
        ArgumentCaptor<HttpRequest> requests = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http, times(3)).send(requests.capture(), any());
        var sent = requests.getAllValues();
        assertThat(requestBody(sent.getFirst())).contains("\"responseFormat\"");
        assertThat(requestBody(sent.get(1))).contains("Return JSON matching this schema")
                .doesNotContain("\"responseFormat\"");
        assertThat(sent.get(1).uri()).isEqualTo(sent.getFirst().uri());
        assertThat(sent.getLast().uri().getPath()).contains("/gemini-secondary:");
    }

    @Test
    void metaUsesStrictSingleJsonObjectAndDoesNotExposeTheProviderBody() throws Exception {
        HttpClient http = mock(HttpClient.class);
        AiGenerationClient client = new AiGenerationClient(metaProperties(0), MAPPER, http);
        for (String content : List.of("{} {}", "[{}]", "bad content", "null")) {
            stubResponse(http, response(200,
                    "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"" + content + "\"}}]}"));
            assertThatThrownBy(() -> client.generate("system", "prompt", "{}", 100,
                    AiGenerationClient.UseCase.INSIGHTS))
                    .isInstanceOf(BusinessException.class).hasMessageNotContaining(content);
        }
    }

    @Test
    void maxRetriesZeroMeansSingleProviderAttempt() throws Exception {
        HttpClient http = mock(HttpClient.class);
        stubResponse(http, response(429, "{}"));
        AiGenerationClient client = new AiGenerationClient(metaProperties(0), MAPPER, http);

        assertThatThrownBy(() -> client.generate("system", "prompt", null, 20, AiGenerationClient.UseCase.CHAT))
                .isInstanceOf(BusinessException.class);
        verify(http).send(any(), any());
    }

    @Test
    void perMinuteBudgetBlocksRequestsBeforeTransport() throws Exception {
        HttpClient http = mock(HttpClient.class);
        stubResponse(http, response(200,
                "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{}\"}}]}"));
        AiGenerationClient client = new AiGenerationClient(metaProperties(0, 1), MAPPER, http);

        client.generate("system", "prompt", null, 20, AiGenerationClient.UseCase.CHAT);
        assertThatThrownBy(() -> client.generate("system", "prompt", null, 20, AiGenerationClient.UseCase.CHAT))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("giới hạn");
        verify(http).send(any(), any());
    }

    @Test
    void refusedAndTruncatedMetaResponsesNeverBecomeContent() throws Exception {
        HttpClient http = mock(HttpClient.class);
        AiGenerationClient client = new AiGenerationClient(metaProperties(0), MAPPER, http);

        stubResponse(http, response(200,
                "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"refusal\":\"no\",\"content\":\"\"}}]}"));
        assertThatThrownBy(() -> client.generate("system", "prompt", null, 20, AiGenerationClient.UseCase.CHAT))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("không thể tạo nội dung");

        stubResponse(http, response(200,
                "{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"content\":\"partial\"}}]}"));
        assertThatThrownBy(() -> client.generate("system", "prompt", null, 20, AiGenerationClient.UseCase.CHAT))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("chưa tạo được kết quả đầy đủ");
    }

    @Test
    void malformedResponseDoesNotExposeCredentialOrRawProviderBody() throws Exception {
        HttpClient http = mock(HttpClient.class);
        stubResponse(http, response(200, "not-json " + HEADER_MARKER + " private prompt"));
        AiGenerationClient client = new AiGenerationClient(metaProperties(0), MAPPER, http);

        assertThatThrownBy(() -> client.generate("private prompt", "private prompt", null, 20, AiGenerationClient.UseCase.CHAT))
                .isInstanceOf(BusinessException.class)
                .hasMessageNotContaining(HEADER_MARKER)
                .hasMessageNotContaining("private prompt");
    }

    private static AiProperties metaProperties(int retries) {
        return metaProperties(retries, 60);
    }

    private static AiProperties metaProperties(int retries, int requestsPerMinute) {
        return new AiProperties(
                true,
                "meta",
                "",
                "gemini-test",
                "",
                HEADER_MARKER,
                "https://api.meta.ai/v1",
                "muse-ember-1.1",
                "muse-spark-1.3",
                "muse-spark-1.3",
                false,
                "muse-ember-1.1",
                retries,
                10,
                18_000,
                40_000,
                60,
                requestsPerMinute,
                60);
    }

    private static HttpResponse<byte[]> response(int status, String body) {
        HttpResponse<byte[]> response = mock(HttpResponse.class);
        when(response.headers()).thenReturn(HttpHeaders.of(Map.of(), (name, value) -> true));
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body.getBytes(StandardCharsets.UTF_8));
        return response;
    }

    private static void stubResponse(HttpClient http, HttpResponse<byte[]> response) throws Exception {
        doAnswer(invocation -> response).when(http).send(any(), any());
    }

    private static String requestBody(HttpRequest request) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        request.bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<ByteBuffer>() {
            @Override
            public void onSubscribe(Flow.Subscription subscription) {
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(ByteBuffer item) {
                byte[] chunk = new byte[item.remaining()];
                item.get(chunk);
                bytes.writeBytes(chunk);
            }

            @Override
            public void onError(Throwable throwable) {
                throw new AssertionError(throwable);
            }

            @Override
            public void onComplete() {
            }
        });
        return bytes.toString(StandardCharsets.UTF_8);
    }
}
