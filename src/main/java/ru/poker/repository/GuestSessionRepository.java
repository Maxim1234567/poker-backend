package ru.poker.repository;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import ru.poker.entity.GuestSessionEntity;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Доступ к таблице {@code guest_session}.
 *
 * Хранит только отпечаток sid и срок сессии; проверку срока и отзыв
 * сессии выполняет сервисный слой.
 */
@Repository
public class GuestSessionRepository {
    private static final String INSERT_SQL = """
            INSERT INTO guest_session (id, guest_id, sid_hash, issued_at, expires_at, revoked_at)
            VALUES (:id, :guestId, :sidHash, :issuedAt, :expiresAt, :revokedAt)
            """;
    private static final String SELECT_BY_HASH_SQL = "SELECT * FROM guest_session WHERE sid_hash = :sidHash";
    private static final RowMapper<GuestSessionEntity> ROW_MAPPER = GuestSessionRepository::mapRow;

    private final NamedParameterJdbcTemplate jdbc;

    public GuestSessionRepository(final NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int insertSession(final UUID id, final UUID guestId, final byte[] sidHash,
                             final Instant issuedAt, final Instant expiresAt, final Instant revokedAt) {
        final MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("guestId", guestId)
                .addValue("sidHash", sidHash)
                .addValue("issuedAt", Timestamp.from(issuedAt))
                .addValue("expiresAt", Timestamp.from(expiresAt))
                .addValue("revokedAt", revokedAt == null ? null : Timestamp.from(revokedAt));
        return jdbc.update(INSERT_SQL, params);
    }

    public Optional<GuestSessionEntity> findBySidHash(final byte[] sidHash) {
        final MapSqlParameterSource params = new MapSqlParameterSource("sidHash", sidHash);
        return jdbc.query(SELECT_BY_HASH_SQL, params, ROW_MAPPER).stream().findFirst();
    }

    private static GuestSessionEntity mapRow(final ResultSet rs, final int rowNum) throws SQLException {
        final Timestamp revoked = rs.getTimestamp("revoked_at");
        return new GuestSessionEntity(
                rs.getObject("id", UUID.class),
                rs.getObject("guest_id", UUID.class),
                rs.getBytes("sid_hash"),
                rs.getTimestamp("issued_at").toInstant(),
                rs.getTimestamp("expires_at").toInstant(),
                revoked == null ? null : revoked.toInstant());
    }
}
