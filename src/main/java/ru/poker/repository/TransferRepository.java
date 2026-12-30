package ru.poker.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import ru.poker.enums.TransferReason;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

/**
 * Доступ к неизменяемому журналу проводок.
 *
 * Вставка и проверка дубля выполняются параметризованными запросами.
 * Обновление и удаление проводок приложению не требуются.
 */
@Repository
public class TransferRepository {
    private static final String INSERT_SQL = """
            INSERT INTO transfer
                (id, command_id, line_no, from_account_id, to_account_id, amount, reason, created_at)
            VALUES
                (:id, :commandId, :lineNo, :fromAccountId, :toAccountId, :amount,
                 :reason, :createdAt)
            """;
    private static final String COUNT_SQL = """
            SELECT count(*) FROM transfer
             WHERE to_account_id = :walletId AND reason = :reason
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public TransferRepository(final NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int insertTransfer(final UUID id, final UUID commandId, final int lineNo,
                              final UUID fromAccountId, final UUID toAccountId,
                              final long amount, final TransferReason reason, final Instant createdAt) {
        final MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("commandId", commandId)
                .addValue("lineNo", lineNo)
                .addValue("fromAccountId", fromAccountId)
                .addValue("toAccountId", toAccountId)
                .addValue("amount", amount)
                .addValue("reason", reason.code())
                .addValue("createdAt", Timestamp.from(createdAt));
        return jdbc.update(INSERT_SQL, params);
    }

    public long countByDestinationAndReason(final UUID walletId, final TransferReason reason) {
        final MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("walletId", walletId)
                .addValue("reason", reason.code());
        final Long count = jdbc.queryForObject(COUNT_SQL, params, Long.class);
        return count == null ? 0L : count;
    }
}
