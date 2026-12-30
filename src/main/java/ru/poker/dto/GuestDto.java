package ru.poker.dto;

import java.time.Instant;
import java.util.UUID;

/** Внутреннее DTO результата регистрации гостя, не связанное с сущностями хранения. */
public record GuestDto(UUID guestId, String nickname, Instant createdAt,
                       UUID walletAccountId, long balance) {
}
