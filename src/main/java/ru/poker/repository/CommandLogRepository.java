package ru.poker.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import ru.poker.enums.CommandState;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Доступ к журналу команд.
 *
 * Блокировка команды и смена её итога выполняются отдельными SQL-запросами
 * репозитория, чтобы сервис мог выстроить единый порядок блокировок.
 */
@Repository
public class CommandLogRepository {
    private static final String INSERT_SQL = """
            INSERT INTO command_log
                (id, actor_key, request_key, payload_hash, table_id, applied_version, outcome, created_at)
            VALUES
                (:id, :actorKey, :requestKey, :payloadHash, :tableId, :appliedVersion,
                 CAST(:outcome AS jsonb), :createdAt)
            """;
    private static final String LOCK_STATE_SQL =
            "SELECT outcome ->> 'state' FROM command_log WHERE id = :id FOR UPDATE";
    private static final String COMPLETE_SQL = """
            UPDATE command_log
               SET outcome = CAST(:outcome AS jsonb)
             WHERE id = :id AND outcome ->> 'state' = 'RESERVED'
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public CommandLogRepository(final NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int insertCommand(final UUID id, final String actorKey, final String requestKey,
                             final byte[] payloadHash, final UUID tableId, final Long appliedVersion,
                             final String outcome, final Instant createdAt) {
        final MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("actorKey", actorKey)
                .addValue("requestKey", requestKey)
                .addValue("payloadHash", payloadHash)
                .addValue("tableId", tableId)
                .addValue("appliedVersion", appliedVersion)
                .addValue("outcome", outcome)
                .addValue("createdAt", Timestamp.from(createdAt));
        return jdbc.update(INSERT_SQL, params);
    }

    /** Возвращает разобранное состояние команды; неизвестный код — ошибка данных. */
    public Optional<CommandState> lockAndGetState(final UUID id) {
        final MapSqlParameterSource params = new MapSqlParameterSource("id", id);
        return jdbc.query(LOCK_STATE_SQL, params, (rs, rowNum) -> rs.getString(1))
                .stream().map(CommandState::fromCode).findFirst();
    }

    public int completeReservedCommand(final UUID id, final String outcomeJson) {
        final MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("outcome", outcomeJson);
        return jdbc.update(COMPLETE_SQL, params);
    }
}
