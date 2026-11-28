package com.afterme.backend.handoverdocument.domain;

import com.afterme.backend.global.exception.BusinessException;
import com.afterme.backend.global.exception.ErrorCode;

public enum DocumentSectionType {
    OVERVIEW,
    PROCEDURE,
    TOOLS_ACCOUNTS,
    CONTACTS,
    EXCEPTIONS,
    REFERENCES;

    public static void requireValid(String value) {
        if (value == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        try {
            valueOf(value);
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
    }
}
