package ru.poker.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.util.UUID;

/**
 * Ответ схемы {@code Me} из OpenAPI v1.
 *
 * Ровно четыре поля: {@code playerId}, {@code nick}, {@code balance},
 * {@code tableId}. Поле {@code tableId} всегда присутствует и сериализуется
 * как {@code null}, пока у гостя нет активного стола.
 */
@JsonPropertyOrder({"playerId", "nick", "balance", "tableId"})
@JsonInclude(JsonInclude.Include.ALWAYS)
public record MeResponse(UUID playerId, String nick, long balance, UUID tableId) {
}
