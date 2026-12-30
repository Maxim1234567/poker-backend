package ru.poker.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import ru.poker.enums.ApiErrorCode;

/**
 * Единый формат ошибки из OpenAPI-контракта: {@code code}, {@code message}
 * и необязательный {@code currentVersion} только при конфликте версии.
 *
 * Поля времени здесь нет намеренно: схема Error имеет additionalProperties=false,
 * поэтому лишние поля нарушили бы контракт с frontend.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiErrorResponse(ApiErrorCode code, String message, Long currentVersion) {
    public ApiErrorResponse(final ApiErrorCode code, final String message) {
        this(code, message, null);
    }
}
