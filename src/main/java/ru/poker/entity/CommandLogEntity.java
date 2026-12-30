package ru.poker.entity;

import java.time.Instant;
import java.util.UUID;

/**
 * Запись журнала команд для идемпотентности и восстановления результатов.
 *
 * {@code outcome} хранится как jsonb-строка. Допустимые состояния описаны
 * перечислением {@link ru.poker.enums.CommandState}, а формирование и разбор
 * значения выполняет сервисный слой, не БД.
 */
public class CommandLogEntity {
    private final UUID id;
    private final String actorKey;
    private final String requestKey;
    private final byte[] payloadHash;
    private final UUID tableId;
    private final Long appliedVersion;
    private final String outcome;
    private final Instant createdAt;

    public CommandLogEntity(final UUID id, final String actorKey, final String requestKey,
                            final byte[] payloadHash, final UUID tableId, final Long appliedVersion,
                            final String outcome, final Instant createdAt) {
        this.id = id;
        this.actorKey = actorKey;
        this.requestKey = requestKey;
        this.payloadHash = payloadHash;
        this.tableId = tableId;
        this.appliedVersion = appliedVersion;
        this.outcome = outcome;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public String getActorKey() {
        return actorKey;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public byte[] getPayloadHash() {
        return payloadHash;
    }

    public UUID getTableId() {
        return tableId;
    }

    public Long getAppliedVersion() {
        return appliedVersion;
    }

    public String getOutcome() {
        return outcome;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
