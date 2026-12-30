package ru.poker.infrastructure;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.testcontainers.containers.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;

/**
 * Изолированная PostgreSQL 17 для проверок миграций и привилегий.
 *
 * Стенд не поднимает HTTP-сервер: задача DB-01 проверяет настоящую схему,
 * ограничения и сервисную выдачу фишек через JDBC. Пароли генерируются
 * для каждого запуска и не попадают в исходники или отчёты.
 */
public final class DatabaseTestEnvironment implements AutoCloseable {
    private final PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres:17-alpine")
            .withDatabaseName("poker")
            .withUsername("postgres")
            .withPassword(UUID.randomUUID().toString())
            .withInitScript("database/init-test-roles.sql");
    private final String appPassword = UUID.randomUUID().toString();
    private final String migrationPassword = UUID.randomUUID().toString();

    /** Подготовка ролей выполняется администратором тестовой БД. */
    public void start() throws SQLException {
        db.start();
        try (Connection connection = adminConnection();
             var statement = connection.createStatement()) {
            statement.execute("ALTER ROLE poker_app PASSWORD '" + appPassword + "'");
            statement.execute("ALTER ROLE poker_flyway PASSWORD '" + migrationPassword + "'");
        }
    }

    /** Flyway запускается отдельной ролью, как и в реальном приложении. */
    public Flyway flyway() {
        return Flyway.configure()
                .dataSource(jdbcUrl(), "poker_flyway", migrationPassword)
                .locations("classpath:db/migration")
                .cleanDisabled(true)
                .load();
    }

    public MigrateResult migrate() {
        return flyway().migrate();
    }

    /** Администратор нужен только проверкам независимого состояния БД. */
    public Connection adminConnection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl(), db.getUsername(), db.getPassword());
    }

    /** Прикладная роль не имеет суперпользовательских и владельческих прав. */
    public Connection appConnection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl(), "poker_app", appPassword);
    }

    public String jdbcUrl() {
        return db.getJdbcUrl();
    }

    /** Пароль тестовой прикладной роли только для создания JdbcTemplate в тесте. */
    public String appPasswordForTests() {
        return appPassword;
    }

    /** Пароль роли миграций для Spring Boot-контекста интеграционных тестов. */
    public String migrationPasswordForTests() {
        return migrationPassword;
    }

    @Override
    public void close() {
        db.stop();
    }
}
