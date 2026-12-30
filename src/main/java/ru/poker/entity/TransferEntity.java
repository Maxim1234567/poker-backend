package ru.poker.entity;

import ru.poker.enums.TransferReason;

import java.time.Instant;
import java.util.UUID;

/**
 * Неизменяемая проводка между двумя счетами.
 *
 * Одна строка описывает и списание, и равное ему начисление. Причина проводки
 * типизирована перечислением {@link TransferReason}; положительная сумма и
 * разные счета гарантируются CHECK-ограничениями таблицы.
 */
public class TransferEntity {
    private final UUID id;
    private final UUID commandId;
    private final int lineNo;
    private final UUID fromAccountId;
    private final UUID toAccountId;
    private final long amount;
    private final TransferReason reason;
    private final Instant createdAt;

    public TransferEntity(final UUID id, final UUID commandId, final int lineNo,
                          final UUID fromAccountId, final UUID toAccountId,
                          final long amount, final TransferReason reason, final Instant createdAt) {
        this.id = id;
        this.commandId = commandId;
        this.lineNo = lineNo;
        this.fromAccountId = fromAccountId;
        this.toAccountId = toAccountId;
        this.amount = amount;
        this.reason = reason;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCommandId() {
        return commandId;
    }

    public int getLineNo() {
        return lineNo;
    }

    public UUID getFromAccountId() {
        return fromAccountId;
    }

    public UUID getToAccountId() {
        return toAccountId;
    }

    public long getAmount() {
        return amount;
    }

    public TransferReason getReason() {
        return reason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
