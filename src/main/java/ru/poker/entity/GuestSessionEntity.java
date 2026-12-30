package ru.poker.entity;

import java.time.Instant;
import java.util.UUID;

/**
 * Гостевая сессия с фиксированным сроком 24 часа.
 *
 * В таблице хранится только SHA-256 отпечаток идентификатора сессии; исходный
 * sid живёт только в cookie браузера и не попадает в базу данных.
 */
public class GuestSessionEntity {
    private final UUID id;
    private final UUID guestId;
    private final byte[] sidHash;
    private final Instant issuedAt;
    private final Instant expiresAt;
    private final Instant revokedAt;

    public GuestSessionEntity(final UUID id, final UUID guestId, final byte[] sidHash,
                              final Instant issuedAt, final Instant expiresAt, final Instant revokedAt) {
        this.id = id;
        this.guestId = guestId;
        this.sidHash = sidHash;
        this.issuedAt = issuedAt;
        this.expiresAt = expiresAt;
        this.revokedAt = revokedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getGuestId() {
        return guestId;
    }

    public byte[] getSidHash() {
        return sidHash;
    }

    public Instant getIssuedAt() {
        return issuedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }
}
