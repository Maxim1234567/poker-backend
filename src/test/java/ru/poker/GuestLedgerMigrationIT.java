package ru.poker;

import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import ru.poker.dto.GuestDto;
import ru.poker.exception.InvalidNicknameException;
import ru.poker.infrastructure.DatabaseTestEnvironment;
import ru.poker.service.GuestService;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Интеграционные проверки DB-01 на настоящей PostgreSQL 17.
 *
 * Проверяем: повторное применение миграций, ограничения и разграничение прав,
 * отсутствие функций и триггеров в БД, а также сервисную выдачу стартовых
 * фишек через JDBC: успешный путь, атомарность и запрет повторного выпуска.
 */
@SpringBootTest
class GuestLedgerMigrationIT {
    private static final DatabaseTestEnvironment ENV = new DatabaseTestEnvironment();
    private static MigrateResult firstMigration;

    @Autowired
    private GuestService guestService;

    static {
        // Схема должна существовать до старта Spring-контекста, так как
        // Flyway и JDBC-репозитории работают с реальными таблицами.
        try {
            ENV.start();
            firstMigration = ENV.migrate();
        } catch (Exception error) {
            throw new ExceptionInInitializerError(error);
        }
    }

    @DynamicPropertySource
    static void databaseProperties(final DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", ENV::jdbcUrl);
        registry.add("spring.datasource.username", () -> "poker_app");
        registry.add("spring.datasource.password", ENV::appPasswordForTests);
        registry.add("spring.flyway.url", ENV::jdbcUrl);
        registry.add("spring.flyway.user", () -> "poker_flyway");
        registry.add("spring.flyway.password", ENV::migrationPasswordForTests);
    }

    @AfterAll
    static void stopDatabase() {
        ENV.close();
    }

    @Test
    void appliesFlywayTwiceAndKeepsSingleIssueAccount() throws Exception {
        assertThat(firstMigration.success).isTrue();
        assertThat(firstMigration.migrationsExecuted).isEqualTo(1);

        MigrateResult secondMigration = ENV.migrate();
        assertThat(secondMigration.success).isTrue();
        assertThat(secondMigration.migrationsExecuted).isZero();
        ENV.flyway().validate();

        try (Connection connection = ENV.adminConnection();
             PreparedStatement count = connection.prepareStatement(
                     "SELECT count(*) FROM account WHERE kind = 'ISSUE'");
             PreparedStatement version = connection.prepareStatement(
                     "SELECT version, success FROM flyway_schema_history ORDER BY installed_rank");
             ResultSet rows = count.executeQuery();
             ResultSet history = version.executeQuery()) {
            assertThat(rows.next()).isTrue();
            assertThat(rows.getLong(1)).isEqualTo(1);
            assertThat(history.next()).isTrue();
            assertThat(history.getString(1)).isEqualTo("1");
            assertThat(history.getBoolean(2)).isTrue();
        }
    }

    @Test
    void freshMigrationStartsWithZeroIssueAndRepeatsWithoutChanges() throws Exception {
        try (var fresh = new DatabaseTestEnvironment()) {
            fresh.start();
            MigrateResult first = fresh.migrate();
            MigrateResult second = fresh.migrate();
            assertThat(first.migrationsExecuted).isEqualTo(1);
            assertThat(second.migrationsExecuted).isZero();
            fresh.flyway().validate();
            try (Connection connection = fresh.adminConnection();
                 PreparedStatement count = connection.prepareStatement(
                         "SELECT count(*), sum(balance) FROM account WHERE kind = 'ISSUE'");
                 PreparedStatement total = connection.prepareStatement("SELECT sum(balance) FROM account");
                 ResultSet rows = count.executeQuery();
                 ResultSet balances = total.executeQuery()) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getLong(1)).isEqualTo(1);
                assertThat(rows.getLong(2)).isZero();
                assertThat(balances.next()).isTrue();
                assertThat(balances.getLong(1)).isZero();
            }
        }
    }

    @Test
    void schemaContainsNoDatabaseFunctionsOrTriggers() throws Exception {
        // Вся бизнес-логика — в Java-сервисах; в БД не должно остаться
        // ни PL/pgSQL-функций, ни триггеров, ни служебных схем.
        try (Connection connection = ENV.adminConnection();
             PreparedStatement functions = connection.prepareStatement(
                     "SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace " +
                             "WHERE n.nspname NOT IN ('pg_catalog', 'information_schema') AND p.prokind = 'f'");
             PreparedStatement triggers = connection.prepareStatement(
                     "SELECT count(*) FROM pg_trigger WHERE NOT tgisinternal");
             PreparedStatement schemas = connection.prepareStatement(
                     "SELECT count(*) FROM pg_namespace WHERE nspname = 'poker'");
             ResultSet funcRows = functions.executeQuery();
             ResultSet triggerRows = triggers.executeQuery();
             ResultSet schemaRows = schemas.executeQuery()) {
            assertThat(funcRows.next()).isTrue();
            assertThat(funcRows.getLong(1)).isZero();
            assertThat(triggerRows.next()).isTrue();
            assertThat(triggerRows.getLong(1)).isZero();
            assertThat(schemaRows.next()).isTrue();
            assertThat(schemaRows.getLong(1)).isZero();
        }
    }

    @Test
    void guestNicknameCannotBeBlank() throws Exception {
        try (Connection connection = ENV.adminConnection()) {
            SQLException error = sqlError(connection, "INSERT INTO guest (nickname) VALUES (?)", "   ");
            assertThat(error.getSQLState()).isEqualTo("23514");
        }
    }

    @Test
    void onlyIssueMayBeNegativeAndCannotBeDuplicated() throws Exception {
        try (Connection connection = ENV.adminConnection()) {
            UUID guest = insertGuest(connection);
            execute(connection, "INSERT INTO account (kind, guest_id) VALUES ('WALLET', ?)", guest);
            UUID wallet = accountId(connection, "WALLET", guest);
            SQLException error = sqlError(connection,
                    "UPDATE account SET balance = -1 WHERE id = ?", wallet);
            assertThat(error.getSQLState()).isEqualTo("23514");

            SQLException duplicateIssue = sqlError(connection,
                    "INSERT INTO account (kind, balance) VALUES ('ISSUE', 0)");
            assertThat(duplicateIssue.getSQLState()).isEqualTo("23505");
        }
    }

    @Test
    void accountOwnershipMatchesTheKindAndIsUnique() throws Exception {
        try (Connection connection = ENV.adminConnection()) {
            UUID guest = insertGuest(connection);

            assertThat(sqlError(connection,
                    "INSERT INTO account (kind, guest_id) VALUES ('ISSUE', ?)", guest).getSQLState())
                    .isEqualTo("23514");
            assertThat(sqlError(connection,
                    "INSERT INTO account (kind) VALUES ('WALLET')").getSQLState())
                    .isEqualTo("23514");
            assertThat(sqlError(connection,
                    "INSERT INTO account (kind) VALUES ('STACK')").getSQLState())
                    .isEqualTo("23514");
            assertThat(sqlError(connection,
                    "INSERT INTO account (kind) VALUES ('POT')").getSQLState())
                    .isEqualTo("23514");
            assertThat(sqlError(connection,
                    "INSERT INTO account (kind, guest_id, seat_id) VALUES ('WALLET', ?, ?)",
                    guest, UUID.randomUUID()).getSQLState()).isEqualTo("23514");

            execute(connection, "INSERT INTO account (kind, guest_id) VALUES ('WALLET', ?)", guest);
            SQLException duplicate = sqlError(connection,
                    "INSERT INTO account (kind, guest_id) VALUES ('WALLET', ?)", guest);
            assertThat(duplicate.getSQLState()).isEqualTo("23505");
        }
    }

    @Test
    void sessionHasExactlyTwentyFourHourLifetimeAndUniqueFingerprint() throws Exception {
        try (Connection connection = ENV.adminConnection()) {
            UUID guest = insertGuest(connection);
            OffsetDateTime issued = OffsetDateTime.of(2026, 12, 30, 10, 0, 0, 0, ZoneOffset.UTC);
            byte[] fingerprint = new byte[32];
            fingerprint[0] = 1;
            byte[] secondFingerprint = new byte[32];
            secondFingerprint[0] = 2;
            execute(connection,
                    "INSERT INTO guest_session (guest_id, sid_hash, issued_at, expires_at) VALUES (?, ?, ?, ?)",
                    guest, fingerprint, issued, issued.plusHours(24));

            SQLException tooShort = sqlError(connection,
                    "INSERT INTO guest_session (guest_id, sid_hash, issued_at, expires_at) VALUES (?, ?, ?, ?)",
                    guest, secondFingerprint, issued, issued.plusHours(23));
            assertThat(tooShort.getSQLState()).isEqualTo("23514");

            SQLException duplicateFingerprint = sqlError(connection,
                    "INSERT INTO guest_session (guest_id, sid_hash, issued_at, expires_at) VALUES (?, ?, ?, ?)",
                    guest, fingerprint, issued, issued.plusHours(24));
            assertThat(duplicateFingerprint.getSQLState()).isEqualTo("23505");
        }
    }

    @Test
    void commandKeyIsUniqueWithinActorButNotAcrossActors() throws Exception {
        try (Connection connection = ENV.adminConnection()) {
            UUID firstGuest = insertGuest(connection);
            UUID secondGuest = insertGuest(connection);
            String actor = "guest:" + firstGuest;
            String otherActor = "guest:" + secondGuest;
            String request = UUID.randomUUID().toString();

            reserveCommand(connection, actor, request);
            SQLException duplicate = sqlError(connection,
                    "INSERT INTO command_log (actor_key, request_key, payload_hash, outcome) " +
                            "VALUES (?, ?, ?, cast(? as jsonb))",
                    actor, request, new byte[32], "{\"state\":\"RESERVED\"}");
            assertThat(duplicate.getSQLState()).isEqualTo("23505");

            reserveCommand(connection, otherActor, request);
        }
    }

    @Test
    void applicationCanOpenOnlyZeroWalletAndCannotTamperWithLedger() throws Exception {
        try (Connection app = ENV.appConnection(); Connection admin = ENV.adminConnection()) {
            UUID guest = insertGuest(app);
            UUID wallet;
            try (PreparedStatement statement = app.prepareStatement(
                    "INSERT INTO account (kind, guest_id) VALUES ('WALLET', ?) RETURNING id")) {
                statement.setObject(1, guest);
                try (ResultSet rows = statement.executeQuery()) {
                    assertThat(rows.next()).isTrue();
                    wallet = rows.getObject(1, UUID.class);
                }
            }
            assertThat(balance(admin, wallet)).isZero();

            UUID otherGuest = insertGuest(app);
            SQLException positiveWallet = sqlError(app,
                    "INSERT INTO account (kind, guest_id, balance) VALUES ('WALLET', ?, 100)", otherGuest);
            assertThat(positiveWallet.getSQLState()).isEqualTo("42501");
            assertThat(sqlError(app, "DELETE FROM account WHERE id = ?", wallet)
                    .getSQLState()).isEqualTo("42501");
            assertThat(sqlError(app, "UPDATE transfer SET amount = 1 WHERE id = ?", UUID.randomUUID())
                    .getSQLState()).isEqualTo("42501");
            assertThat(sqlError(app, "DELETE FROM transfer WHERE id = ?", UUID.randomUUID())
                    .getSQLState()).isEqualTo("42501");
            assertThat(sqlError(app,
                    "INSERT INTO transfer (command_id, line_no, from_account_id, to_account_id, amount, reason) " +
                            "VALUES (?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(), 1, wallet, wallet, 1L, "BET").getSQLState()).isEqualTo("23514");
            assertThat(sqlError(app, "UPDATE account SET balance = -1 WHERE id = ?", wallet)
                    .getSQLState()).isEqualTo("23514");

            assertThat(balance(admin, wallet)).isZero();
        }
    }

    @Test
    void serviceRegistersGuestAndIssuesStartingChipsThroughJdbc() throws Exception {
        final GuestDto account = guestService.registerGuest("  Ира  ");

        assertThat(account.nickname()).isEqualTo("Ира");
        assertThat(account.balance()).isEqualTo(10_000L);
        assertThat(account.walletAccountId()).isNotNull();
        try (Connection admin = ENV.adminConnection()) {
            assertThat(balance(admin, account.walletAccountId())).isEqualTo(10_000L);
            assertThat(sumAllBalances(admin)).isZero();
            assertThat(balanceByKind(admin, "ISSUE")).isEqualTo(-10_000L * guestWithIssueCount(admin));
            assertThat(countIssuedTransfers(admin, (UUID) account.walletAccountId())).isEqualTo(1L);
            assertThat(ledgerMismatchCount(admin)).isZero();
            assertThat(completedCommandCount(admin, "system:guest-issue", account.guestId().toString()))
                    .isEqualTo(1L);
        }
    }

    @Test
    void serviceRefusesRepeatedIssueOnTheSameWallet() throws Exception {
        final GuestDto account = guestService.registerGuest("Гость");
        try (Connection app = ENV.appConnection()) {
            UUID secondCommand;
            try (PreparedStatement statement = app.prepareStatement(
                    "INSERT INTO command_log(actor_key, request_key, payload_hash, outcome) " +
                            "VALUES ('test', ?, ?, cast(? as jsonb)) RETURNING id")) {
                statement.setString(1, UUID.randomUUID().toString());
                statement.setBytes(2, new byte[32]);
                statement.setString(3, "{\"state\":\"RESERVED\"}");
                try (ResultSet rows = statement.executeQuery()) {
                    assertThat(rows.next()).isTrue();
                    secondCommand = rows.getObject(1, UUID.class);
                }
            }

            org.assertj.core.api.Assertions.assertThatThrownBy(
                            () -> guestService.issueStartingChips(secondCommand, account.walletAccountId()))
                    .isInstanceOf(RuntimeException.class);
        }

        try (Connection admin = ENV.adminConnection()) {
            assertThat(balance(admin, account.walletAccountId())).isEqualTo(10_000L);
            assertThat(countIssuedTransfers(admin, (UUID) account.walletAccountId())).isEqualTo(1L);
            assertThat(balanceByKind(admin, "ISSUE")).isEqualTo(-10_000L * guestWithIssueCount(admin));
            assertThat(ledgerMismatchCount(admin)).isZero();
        }
    }

    @Test
    void serviceRejectsEmptyNicknameBeforeTouchingDatabase() {
        assertThatThrownBy(() -> guestService.registerGuest("   ")).isInstanceOf(InvalidNicknameException.class);
    }

    private static void reserveCommand(Connection connection, String actor, String request) throws SQLException {
        connection.setAutoCommit(false);
        try {
            execute(connection,
                    "INSERT INTO command_log (actor_key, request_key, payload_hash, outcome) " +
                            "VALUES (?, ?, ?, cast(? as jsonb))",
                    actor, request, new byte[32], "{\"state\":\"RESERVED\"}");
            connection.commit();
        } catch (SQLException error) {
            connection.rollback();
            throw error;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    private static long guestWithIssueCount(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT count(*) FROM transfer WHERE reason = 'GUEST_ISSUE'");
             ResultSet rows = statement.executeQuery()) {
            assertThat(rows.next()).isTrue();
            return rows.getLong(1);
        }
    }

    private static UUID insertGuest(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO guest (nickname) VALUES (?) RETURNING id")) {
            statement.setString(1, "guest-" + UUID.randomUUID());
            try (ResultSet rows = statement.executeQuery()) {
                assertThat(rows.next()).isTrue();
                return rows.getObject(1, UUID.class);
            }
        }
    }

    private static void execute(Connection connection, String sql, Object... params) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, params);
            statement.execute();
        }
    }

    private static SQLException sqlError(Connection connection, String sql, Object... params) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            try {
                bind(statement, params);
                statement.execute();
            } catch (SQLException error) {
                return error;
            }
        } catch (SQLException setupError) {
            throw new AssertionError("Не удалось выполнить проверочный SQL", setupError);
        }
        throw new AssertionError("Ожидалась ошибка PostgreSQL для запроса: " + sql);
    }

    private static void bind(PreparedStatement statement, Object... params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            if (params[i] instanceof byte[] bytes) {
                statement.setBytes(i + 1, bytes);
            } else if (params[i] instanceof OffsetDateTime time) {
                statement.setTimestamp(i + 1, Timestamp.from(time.toInstant()));
            } else {
                statement.setObject(i + 1, params[i]);
            }
        }
    }

    private static long balance(Connection connection, UUID accountId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT balance FROM account WHERE id = ?")) {
            statement.setObject(1, accountId);
            try (ResultSet rows = statement.executeQuery()) {
                assertThat(rows.next()).isTrue();
                return rows.getLong(1);
            }
        }
    }

    private static long balanceByKind(Connection connection, String kind) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT balance FROM account WHERE kind = ?")) {
            statement.setString(1, kind);
            try (ResultSet rows = statement.executeQuery()) {
                assertThat(rows.next()).isTrue();
                return rows.getLong(1);
            }
        }
    }

    private static long sumAllBalances(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT sum(balance) FROM account");
             ResultSet rows = statement.executeQuery()) {
            assertThat(rows.next()).isTrue();
            return rows.getLong(1);
        }
    }

    private static long countIssuedTransfers(Connection connection, UUID walletId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT count(*) FROM transfer WHERE to_account_id = ? AND reason = 'GUEST_ISSUE'")) {
            statement.setObject(1, walletId);
            try (ResultSet rows = statement.executeQuery()) {
                assertThat(rows.next()).isTrue();
                return rows.getLong(1);
            }
        }
    }

    private static long countIssuedTransfers(Connection admin, Object walletId) {
        try {
            return countIssuedTransfers(admin, (UUID) walletId);
        } catch (SQLException e) {
            throw new AssertionError(e);
        }
    }

    private static long ledgerMismatchCount(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                WITH movement AS (
                  SELECT from_account_id AS id, -amount AS delta FROM transfer
                  UNION ALL
                  SELECT to_account_id, amount FROM transfer
                )
                SELECT count(*)
                FROM (
                  SELECT a.id FROM account a LEFT JOIN movement m USING (id)
                  GROUP BY a.id, a.balance
                  HAVING a.balance <> COALESCE(sum(m.delta), 0)
                ) mismatches
                """);
             ResultSet rows = statement.executeQuery()) {
            assertThat(rows.next()).isTrue();
            return rows.getLong(1);
        }
    }

    private static long completedCommandCount(Connection connection, String actor, String request) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT count(*) FROM command_log WHERE actor_key = ? AND request_key = ? " +
                        "AND outcome ->> 'state' = 'COMPLETED'")) {
            statement.setString(1, actor);
            statement.setString(2, request);
            try (ResultSet rows = statement.executeQuery()) {
                assertThat(rows.next()).isTrue();
                return rows.getLong(1);
            }
        }
    }

    private static UUID accountId(Connection connection, String kind, UUID guestId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id FROM account WHERE kind = ? AND guest_id = ?")) {
            statement.setString(1, kind);
            statement.setObject(2, guestId);
            try (ResultSet rows = statement.executeQuery()) {
                assertThat(rows.next()).isTrue();
                return rows.getObject(1, UUID.class);
            }
        }
    }
}
