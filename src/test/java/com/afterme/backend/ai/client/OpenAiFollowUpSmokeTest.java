package com.afterme.backend.ai.client;

import com.afterme.backend.ai.config.AiProperties;
import com.afterme.backend.ai.prompt.FollowUpPrompt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.time.Duration;
import java.util.List;

/**
 * 실제 OpenAI로 추가 질문 판단을 확인한다. OPENAI_API_KEY가 있을 때만 실행된다.
 * AI 판단은 매번 조금씩 달라서 needed 값은 검사하지 않고, 스키마 통과 여부와 출력 품질만 본다.
 */
@EnabledIfEnvironmentVariable(named = "OPENAI_API_KEY", matches = ".+")
class OpenAiFollowUpSmokeTest {

    @Test
    void realOpenAiJudgesVagueAndDetailedAnswers() {
        var client = new OpenAiClient(new AiProperties(new AiProperties.OpenAi(
                System.getenv("OPENAI_API_KEY"), "https://api.openai.com/v1", "gpt-4o-mini", Duration.ofSeconds(60)), null));

        var vague = new FollowUpPrompt.Input("PROCEDURE", "업무를 처음부터 끝까지 어떤 순서로 진행하나요?",
                "영수증 모아서 보고서 써서 냅니다.", List.of());
        var detailed = new FollowUpPrompt.Input("PROCEDURE", "업무를 처음부터 끝까지 어떤 순서로 진행하나요?",
                "매달 20일까지 총무에게 영수증을 받아 구글 시트 '회계장부'에 입력하고, 25일까지 학생처 포털에 PDF로 제출합니다. "
                        + "영수증이 빠지면 지출 사유서를 쓰고 회장 서명을 받아 함께 냅니다.",
                List.of(new FollowUpPrompt.Exchange("이 업무는 언제, 얼마나 자주 하나요?", "매달 한 번입니다.")));

        for (var input : List.of(vague, detailed)) {
            var decision = FollowUpPrompt.toDecision(client.request(FollowUpPrompt.SYSTEM, FollowUpPrompt.user(input),
                    FollowUpPrompt.SCHEMA_NAME, FollowUpPrompt.SCHEMA));
            System.out.printf("[답변] %s%n → needed=%s, question=%s%n", input.answer(), decision.needed(), decision.question());
        }
    }
}