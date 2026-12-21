package com.edualto.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edualto.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class QuizGenerationContractTest {
    private static final String QUIZ = """
            {"questions":[{"prompt":"Chọn số chẵn","options":[
               {"label":"2","correct":true},{"label":"3","correct":false}
            ]}]}
            """;
    private final ObjectMapper mapper = new ObjectMapper();
    private final QuizQuestionGenerationService service = new QuizQuestionGenerationService(
            null, null, null, null, mapper, null, null, null, null, null);

    @Test
    void productionSchemaUsesStrictJsonSchemaObjectsAndBooleanAnswers() {
        JsonNode schema = mapper.readTree(QuizQuestionGenerationService.RESPONSE_SCHEMA);
        JsonNode question = schema.at("/properties/questions/items");
        JsonNode option = question.at("/properties/options/items");
        for (JsonNode node : new JsonNode[]{schema, question, option}) {
            assertThat(node.path("type").asString()).isEqualTo("object");
            assertThat(node.path("additionalProperties").asBoolean(true)).isFalse();
            assertThat(node.path("required").size()).isEqualTo(node.path("properties").size());
        }
        assertThat(option.at("/properties/correct/type").asString()).isEqualTo("boolean");
        assertThat(service.parseResponse(QUIZ, 1).questions()).hasSize(1);
    }

    @Test
    void rejectsAmbiguousOrMalformedDraftsBeforeTheyReachTheTeacher() {
        for (String invalid : new String[]{
                QUIZ.replace("false", "true"), QUIZ.replace("true", "false"),
                QUIZ.replace("true", "\"true\""), QUIZ.replace("\"3\"", "\" 2 \""),
                QUIZ.replace("\"prompt\"", "\"extra\":1,\"prompt\""),
                QUIZ.replace("Chọn số chẵn", " "), "invalid"
        }) {
            assertThatThrownBy(() -> service.parseResponse(invalid, 1)).isInstanceOf(BusinessException.class);
        }
        assertThatThrownBy(() -> service.parseResponse(QUIZ, 2)).isInstanceOf(BusinessException.class);
    }
}
