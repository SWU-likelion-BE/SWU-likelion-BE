package com.afterme.backend.ai.prompt;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SensitiveTextTest {

    @Test
    void masksValuesAfterSecretKeywords() {
        assertThat(SensitiveText.mask("포털 비밀번호는 abc1234이고 회장이 관리합니다."))
                .isEqualTo("포털 비밀번호는 [비공개]이고 회장이 관리합니다.");
        assertThat(SensitiveText.mask("계좌번호 110-123-456789로 입금"))
                .isEqualTo("계좌번호 [비공개]로 입금");
        assertThat(SensitiveText.mask("Password: Qwer!234"))
                .isEqualTo("Password: [비공개]");
    }

    @Test
    void keepsSentencesWithoutSecretValues() {
        String sentence = "비밀번호는 회장이 관리하고, 구글 시트 '회계장부'를 씁니다.";
        assertThat(SensitiveText.mask(sentence)).isEqualTo(sentence);
    }
}