package ru.poker.infrastructure;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

import java.sql.SQLException;
import java.time.Duration;
import java.util.UUID;

/** Один стенд на класс: отдельная сеть, настоящая БД и HTTP-замена сервиса решений. */
public final class IntegrationTestEnvironment implements AutoCloseable {
    private final Network network = Network.newNetwork();
    private final PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres:17-alpine")
            .withNetwork(network).withNetworkAliases("postgres").withDatabaseName("poker")
            .withPassword(UUID.randomUUID().toString()).withInitScript("database/init-test-roles.sql");
    private final GenericContainer<?> bot = new GenericContainer<>("wiremock/wiremock:3.13.1")
            .withNetwork(network).withNetworkAliases("bot").withExposedPorts(8080)
            .waitingFor(Wait.forHttp("/__admin/mappings"));
    private final String runtimePassword = UUID.randomUUID().toString();
    private final String migrationPassword = UUID.randomUUID().toString();
    private final GenericContainer<?> server = backend(runtimePassword);

    /** Передаём JAR через Docker API, без доступа контейнера к рабочему дереву и Git. */
    public GenericContainer<?> backend(String password) {
        return new GenericContainer<>("gradle:8.14.3-jdk21")
                .withNetwork(network).withExposedPorts(8080)
                .withCopyFileToContainer(
                        MountableFile.forHostPath(System.getProperty("backend.jar")), "/tmp/backend.jar")
                .withCommand("java", "-jar", "/tmp/backend.jar")
                .withEnv("DB_URL", "jdbc:postgresql://postgres:5432/poker")
                .withEnv("DB_USERNAME", "poker_app").withEnv("DB_PASSWORD", password)
                .withEnv("FLYWAY_USERNAME", "poker_flyway").withEnv("FLYWAY_PASSWORD", migrationPassword)
                .withEnv("TRUSTED_ORIGIN", "https://poker.test")
                // Тестовый HTTP-контейнер работает без TLS; production-конфигурация оставляет Secure=true.
                .withEnv("COOKIE_SECURE", "false")
                .withEnv("BOT_URL", "http://bot:8080/internal/v1/decisions")
                .waitingFor(Wait.forHttp("/actuator/health/readiness").withStartupTimeout(Duration.ofSeconds(90)));
    }

    /** Сначала готовим полномочия, затем запускаем Flyway внутри самого сервера. */
    public void start() throws SQLException {
        db.start();
        execute("ALTER ROLE poker_app PASSWORD '" + runtimePassword + "'");
        execute("ALTER ROLE poker_flyway PASSWORD '" + migrationPassword + "'");
        bot.start();
        server.start();
    }

    public String baseUrl() {
        return "http://" + server.getHost() + ":" + server.getMappedPort(8080);
    }

    /** Подключение администратора тестовой БД для независимой проверки состояния. */
    public java.sql.Connection adminConnection() throws SQLException {
        return db.createConnection("");
    }

    /** Не полагаемся на логи Flyway: проверяем владельца реальной таблицы истории. */
    public String historyOwner() throws SQLException {
        final String query = "SELECT tableowner FROM pg_tables " +
                "WHERE schemaname='public' AND tablename='flyway_schema_history'";
        try (var connection = db.createConnection("");
             var statement = connection.createStatement();
             var rows = statement.executeQuery(query)) {
            return rows.next() ? rows.getString(1) : null;
        }
    }

    /** Разрываем действующие JDBC-сессии и запрещаем переподключение только приложению. */
    public void disconnectDatabase() throws SQLException {
        execute("ALTER ROLE poker_app NOLOGIN");
        execute("SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE usename='poker_app'");
    }

    public void restoreDatabase() throws SQLException {
        execute("ALTER ROLE poker_app LOGIN");
    }

    private void execute(String sql) throws SQLException {
        try (var connection = db.createConnection(""); var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    public void stopBot() {
        bot.stop();
    }

    /** Обратный порядок закрытия сохраняется и при частично поднятом стенде. */
    @Override
    public void close() {
        try (network; db; bot; server) {
            // Все ресурсы закрывает try-with-resources, даже если один из stop завершится ошибкой.
        }
    }
}
