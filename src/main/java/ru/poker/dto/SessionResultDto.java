package ru.poker.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Результат создания гостевой сессии.
 *
 * Содержит открытый идентификатор сессии {@code sid} и срок действия.
 * {@code sid} передаётся только в Set-Cookie и никогда не попадает в тело
 * ответа, журналы или базу данных (в БД хранится его SHA-256 отпечаток).
 */
public record SessionResultDto(UUID playerId, String nick, long balance, UUID tableId,
                               String sid, Instant expiresAt) {
}
