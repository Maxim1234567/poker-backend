package ru.poker.dto;

import java.util.UUID;

/**
 * Внутреннее DTO текущего гостя для представления {@code Me}.
 *
 * {@code balance} — баланс кошелька без фишек на столе;
 * {@code tableId} равен {@code null}, пока гость не сидит ни за одним столом.
 */
public record MeDto(UUID playerId, String nick, long balance, UUID tableId) {
}
