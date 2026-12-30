package ru.poker.repository;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import ru.poker.entity.AccountEntity;
import ru.poker.enums.AccountKind;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

/**
 * Доступ к счетам виртуальных фишек.
 *
 * Блокировка и изменение баланса — часть денежной транзакции сервиса.
 * Репозиторий только выполняет параметризованные запросы и не принимает
 * решений о допустимости перевода.
 */
@Repository
public class AccountRepository {
    /**
     * Открывает новый счёт. Столбец balance намеренно не передаётся: его
     * значение задаёт DEFAULT 0 схемы, поэтому приложение не может открыть
     * счёт с ненулевым балансом.
     */
    private static final String INSERT_SQL = """
            INSERT INTO account (id, kind, guest_id, seat_id, hand_id)
            VALUES (:id, :kind, :guestId, :seatId, :handId)
            """;
    private static final String LOCK_BY_ID_SQL = "SELECT * FROM account WHERE id = :id FOR UPDATE";
    private static final String SELECT_BY_KIND_SQL = "SELECT * FROM account WHERE kind = :kind";
    private static final String SELECT_WALLET_BY_GUEST_SQL =
            "SELECT * FROM account WHERE kind = 'WALLET' AND guest_id = :guestId";
    private static final String UPDATE_BALANCE_SQL = """
            UPDATE account SET balance = :newBalance
             WHERE id = :id AND balance = :expectedBalance
            """;
    private static final RowMapper<AccountEntity> ROW_MAPPER = AccountRepository::mapRow;

    private final NamedParameterJdbcTemplate jdbc;

    public AccountRepository(final NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int insertAccount(final UUID id, final AccountKind kind, final UUID guestId,
                             final UUID seatId, final UUID handId) {
        final MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("kind", kind.code())
                .addValue("guestId", guestId)
                .addValue("seatId", seatId)
                .addValue("handId", handId);
        return jdbc.update(INSERT_SQL, params);
    }

    public Optional<AccountEntity> lockById(final UUID id) {
        final MapSqlParameterSource params = new MapSqlParameterSource("id", id);
        return jdbc.query(LOCK_BY_ID_SQL, params, ROW_MAPPER).stream().findFirst();
    }

    public Optional<AccountEntity> findByKind(final AccountKind kind) {
        final MapSqlParameterSource params = new MapSqlParameterSource("kind", kind.code());
        return jdbc.query(SELECT_BY_KIND_SQL, params, ROW_MAPPER).stream().findFirst();
    }

    public Optional<AccountEntity> findWalletByGuestId(final UUID guestId) {
        final MapSqlParameterSource params = new MapSqlParameterSource("guestId", guestId);
        return jdbc.query(SELECT_WALLET_BY_GUEST_SQL, params, ROW_MAPPER).stream().findFirst();
    }

    public int updateBalance(final UUID id, final long newBalance, final long expectedBalance) {
        final MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("newBalance", newBalance)
                .addValue("expectedBalance", expectedBalance);
        return jdbc.update(UPDATE_BALANCE_SQL, params);
    }

    private static AccountEntity mapRow(final ResultSet rs, final int rowNum) throws SQLException {
        return new AccountEntity(
                rs.getObject("id", UUID.class),
                AccountKind.fromCode(rs.getString("kind")),
                rs.getObject("guest_id", UUID.class),
                rs.getObject("seat_id", UUID.class),
                rs.getObject("hand_id", UUID.class),
                rs.getLong("balance"));
    }
}
