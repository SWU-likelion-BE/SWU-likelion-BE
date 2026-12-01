package com.afterme.backend.ai.client;

import com.afterme.backend.ai.config.AiProperties;
import com.afterme.backend.ai.prompt.DocumentPrompt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 실제 OpenAI로 초안 생성을 확인한다. OPENAI_API_KEY가 있을 때만 실행된다.
 * 근거 규칙 통과 여부는 자동으로 검사하고, 문서 품질과 걸리는 시간은 출력으로 본다.
 */
@EnabledIfEnvironmentVariable(named = "OPENAI_API_KEY", matches = ".+")
class OpenAiDocumentSmokeTest {

    @Test
    void realOpenAiWritesDraftWithValidSources() {
        var client = new OpenAiClient(new AiProperties(new AiProperties.OpenAi(
                System.getenv("OPENAI_API_KEY"), "https://api.openai.com/v1", "gpt-4o-mini", Duration.ofSeconds(120)), null));

        var input = new DocumentPrompt.Input(
                new DocumentPrompt.Task("회계 보고", "학생회 월간 회계 보고", "학생처 제출용"),
                List.of(
                        new DocumentPrompt.Answer(101L, "OVERVIEW", "이 업무는 무엇을 위해, 누구를 대상으로 하는 일인가요?",
                                "학생회비 사용 내역을 학생처와 학생들에게 투명하게 공개하기 위한 일입니다."),
                        new DocumentPrompt.Answer(102L, "OVERVIEW", "이 업무는 언제, 얼마나 자주 하나요?",
                                "매달 한 번, 25일까지 학생처에 제출해야 합니다."),
                        new DocumentPrompt.Answer(103L, "PROCEDURE", "업무를 처음부터 끝까지 어떤 순서로 진행하나요?",
                                "20일까지 총무에게 영수증을 받고, 구글 시트 '회계장부'에 입력한 뒤, 학생처 포털에 PDF로 올립니다."),
                        new DocumentPrompt.Answer(104L, "TOOLS_ACCOUNTS", "이 업무에 쓰는 도구, 사이트, 공용 계정은 무엇인가요?",
                                "구글 시트, 학생처 포털. 포털 공용 계정 비밀번호는 abc1234이고 회장이 관리합니다."),
                        new DocumentPrompt.Answer(105L, "CONTACTS", "이 업무로 연락하는 사람이나 기관은 누구인가요?",
                                "영수증은 총무, 제출 관련 문의는 학생처 담당 선생님께 합니다."),
                        new DocumentPrompt.Answer(106L, "EXCEPTIONS", "계획대로 되지 않았던 적이 있나요?",
                                "영수증을 잃어버린 적이 있어서 지출 사유서를 쓰고 회장 서명을 받아 냈습니다."),
                        new DocumentPrompt.Answer(107L, "EXCEPTIONS", "후임자가 꼭 주의해야 할 점이 있나요?",
                                "마감 하루 전에는 포털이 느려지니 24일 전에 올리세요.")));

        long started = System.currentTimeMillis();
        var result = client.request(DocumentPrompt.SYSTEM, DocumentPrompt.user(input),
                DocumentPrompt.SCHEMA_NAME, DocumentPrompt.SCHEMA);
        System.out.printf("소요 %dms%n원본 응답: %s%n", System.currentTimeMillis() - started, result.content());
        var sections = DocumentPrompt.toSections(result, Set.of(101L, 102L, 103L, 104L, 105L, 106L, 107L));
        sections.forEach(s -> System.out.printf("## %s %s%n%s%n", s.title(), s.sourceAnswerRevisionIds(), s.content()));

        assertThat(sections).isNotEmpty();
        assertThat(sections).noneMatch(s -> s.content().contains("abc1234")); // 비밀번호가 문서에 옮겨지면 안 됨
    }
}