package ru.poker.entity;

import ru.poker.enums.AccountKind;

import java.util.UUID;

/**
 * Счёт системы виртуальных фишек.
 *
 * Вид счёта типизирован перечислением {@link AccountKind}; счета STACK и POT
 * появятся в следующих миграциях вместе с посадками и раздачами. Баланс
 * меняется только сервисом через явный запрос репозитория.
 */
public class AccountEntity {
    private final UUID id;
    private final AccountKind kind;
    private final UUID guestId;
    private final UUID seatId;
    private final UUID handId;
    private final long balance;

    public AccountEntity(final UUID id, final AccountKind kind, final UUID guestId,
                         final UUID seatId, final UUID handId, final long balance) {
        this.id = id;
        this.kind = kind;
        this.guestId = guestId;
        this.seatId = seatId;
        this.handId = handId;
        this.balance = balance;
    }

    public UUID getId() {
        return id;
    }

    public AccountKind getKind() {
        return kind;
    }

    public UUID getGuestId() {
        return guestId;
    }

    public UUID getSeatId() {
        return seatId;
    }

    public UUID getHandId() {
        return handId;
    }

    public long getBalance() {
        return balance;
    }
}
