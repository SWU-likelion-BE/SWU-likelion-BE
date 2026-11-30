package com.afterme.backend.ai.prompt;

import java.util.regex.Pattern;

/**
 * 비밀번호·계좌번호 같은 값을 AI에 보내기 전에 가린다.
 * "비밀번호는 abc1234" → "비밀번호는 [비공개]". 키워드 뒤에 영문·숫자 값이 올 때만 가리므로
 * "비밀번호는 회장이 관리" 같은 일반 문장은 그대로 둔다.
 */
public final class SensitiveText {

    public static final String MASK = "[비공개]";

    private static final Pattern SECRET = Pattern.compile(
            "(비밀번호|패스워드|암호|password|passwd|pw|인증\\s*번호|otp|계좌\\s*번호|카드\\s*번호)"
                    + "(\\s*(?:은|는|이|가|:|=)?\\s*)"
                    + "([A-Za-z0-9!@#$%^&*_\\-.]{3,})",
            Pattern.CASE_INSENSITIVE);

    private SensitiveText() {
    }

    public static String mask(String text) {
        if (text == null) return null;
        return SECRET.matcher(text).replaceAll("$1$2" + MASK);
    }
}