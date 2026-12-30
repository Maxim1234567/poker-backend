package ru.poker.response;

import java.time.Instant;
import java.util.UUID;

/** Ответ с созданным гостем и его стартовым кошельком. */
public record GuestResponse(UUID guestId, String nickname, Instant createdAt,
                            UUID walletAccountId, long balance) {
}
