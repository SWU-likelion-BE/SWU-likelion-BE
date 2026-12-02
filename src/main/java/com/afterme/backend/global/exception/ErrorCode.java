package com.afterme.backend.global.exception;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    QUIZ_RETRY_WAIT(HttpStatus.CONFLICT, "QUIZ_RETRY_WAIT", "재응시 대기시간이 남아 있습니다."),
    QUIZ_ATTEMPTS_EXHAUSTED(HttpStatus.CONFLICT, "QUIZ_ATTEMPTS_EXHAUSTED", "최대 3회 응시를 모두 사용했습니다."),
    QUIZ_GENERATION_PENDING(HttpStatus.CONFLICT, "QUIZ_GENERATION_PENDING", "재시험 문항을 생성하고 있습니다."),
    QUIZ_GENERATION_FAILED(HttpStatus.CONFLICT, "QUIZ_GENERATION_FAILED", "문항 생성에 실패했습니다. 생성 작업을 재시도해주세요."),
    INVALID_INPUT(
            HttpStatus.BAD_REQUEST,
            "INVALID_INPUT",
            "입력값을 확인해주세요."
    ),
    UNAUTHORIZED(
            HttpStatus.UNAUTHORIZED,
            "UNAUTHORIZED",
            "로그인이 필요합니다."
    ),
    FORBIDDEN(
            HttpStatus.FORBIDDEN,
            "FORBIDDEN",
            "접근 권한이 없습니다."
    ),
    RESOURCE_NOT_FOUND(
            HttpStatus.NOT_FOUND,
            "RESOURCE_NOT_FOUND",
            "요청한 대상을 찾을 수 없습니다."
    ),
    CONFLICT(
            HttpStatus.CONFLICT,
            "CONFLICT",
            "현재 상태에서는 요청을 처리할 수 없습니다."
    ),

    ALREADY_JOINED(HttpStatus.CONFLICT, "ALREADY_JOINED", "이미 참여한 후임자입니다."),
    HANDOVER_COMPLETED(HttpStatus.CONFLICT, "HANDOVER_COMPLETED", "완료된 인수인계에는 초대할 수 없습니다."),
    PREDECESSOR_CANNOT_BE_INVITED(HttpStatus.BAD_REQUEST, "PREDECESSOR_CANNOT_BE_INVITED", "전임자는 초대할 수 없습니다."),
    INVITATION_EXPIRED(HttpStatus.GONE, "INVITATION_EXPIRED", "만료된 초대 코드입니다."),

    HANDOVER_DELETED(HttpStatus.NOT_FOUND, "HANDOVER_DELETED", "삭제된 인수인계입니다."),

    // 인증
    DUPLICATE_EMAIL(
            HttpStatus.CONFLICT,
            "DUPLICATE_EMAIL",
            "이미 가입된 이메일입니다."
    ),
    INVALID_CREDENTIALS(
            HttpStatus.UNAUTHORIZED,
            "INVALID_CREDENTIALS",
            "이메일 또는 비밀번호가 올바르지 않습니다."
    ),
    INVALID_ACCESS_TOKEN(
            HttpStatus.UNAUTHORIZED,
            "INVALID_ACCESS_TOKEN",
            "액세스 토큰이 없거나 유효하지 않습니다."
    ),
    ACCOUNT_LOCKED(
            HttpStatus.LOCKED,
            "ACCOUNT_LOCKED",
            "로그인 실패 횟수를 초과하여 계정이 잠겼습니다. 잠시 후 다시 시도해주세요."
    ),

    // 회원
    USER_NOT_FOUND(
            HttpStatus.NOT_FOUND,
            "USER_NOT_FOUND",
            "회원 정보를 찾을 수 없습니다."
    ),

    INTERNAL_SERVER_ERROR(
            HttpStatus.INTERNAL_SERVER_ERROR,
            "INTERNAL_SERVER_ERROR",
            "서버 오류가 발생했습니다."
    ),

    INVALID_REFRESH_TOKEN(
            HttpStatus.UNAUTHORIZED,
            "INVALID_REFRESH_TOKEN",
            "유효하지 않은 리프레시 토큰입니다."
    );

    private final HttpStatus status;
    private final String code;
    private final String message;

    ErrorCode(HttpStatus status, String code, String message){
        this.status = status;
        this.code = code;
        this.message = message;
    }

    public HttpStatus getStatus(){
        return status;
    }

    public String getCode(){
        return code;
    }

    public String getMessage(){
        return message;
    }

}
