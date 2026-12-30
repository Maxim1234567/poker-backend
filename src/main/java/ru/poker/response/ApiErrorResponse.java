package ru.poker.response;

import ru.poker.enums.ApiErrorCode;

import java.time.Instant;

/** Единый формат ошибки: код из перечисления, сообщение и время возникновения в UTC. */
public record ApiErrorResponse(ApiErrorCode code, String message, Instant timestamp) {
}
