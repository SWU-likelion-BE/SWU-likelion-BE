package com.afterme.backend.ai.prompt;

import com.afterme.backend.ai.client.*;
import com.afterme.backend.quiz.domain.QuizQuestion.Category;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

class QuizPromptTest {
    @Test void generatedCategorySurvivesParsing() {
        var result = new OpenAiClient.Result(JsonMapper.shared().readTree("""
                {"questions":[{"stem":"Q","options":["A","B"],"correctOption":0,"explanation":"E",
                 "sectionId":1,"category":"KNOWLEDGE"}]}
                """), "test-model");
        assertThat(QuizPrompt.toOutput(result).questions().get(0).category()).isEqualTo(Category.KNOWLEDGE);
    }
    @Test void missingCategoryAndQuestionArrayAreInvalidAiOutput() {
        for (String json : new String[]{"{}", "{\"questions\":[null]}",
                "{\"questions\":[{\"stem\":\"Q\",\"options\":[\"A\",\"B\"],\"correctOption\":0,\"explanation\":\"E\",\"sectionId\":1}]}"}) {
            var result = new OpenAiClient.Result(JsonMapper.shared().readTree(json), "test-model");
            assertThatThrownBy(() -> QuizPrompt.toOutput(result)).isInstanceOfSatisfying(AiCallException.class,
                    error -> assertThat(error.getCode()).isEqualTo("AI_OUTPUT_INVALID"));
        }
    }
}
