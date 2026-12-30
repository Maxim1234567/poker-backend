package ru.poker;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ru.poker.infrastructure.IntegrationTestEnvironment;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Проверяем внешний HTTP-контракт именно того JAR, который получаем при сборке. */
class ApplicationStartupIT {
    private static final IntegrationTestEnvironment ENV = new IntegrationTestEnvironment();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final String LIVE = "/actuator/health/liveness";
    private static final String READY = "/actuator/health/readiness";

    @BeforeAll
    static void start() throws Exception {
        ENV.start();
    }

    @AfterAll
    static void stop() {
        ENV.close();
    }

    @Test
    void flywayOwnsHistory_runtimeRoleSeparated_success() throws Exception {
        assertThat(ENV.historyOwner()).isEqualTo("poker_flyway");
    }

    @Test
    void probes_requestStatusOnly_returnsMinimalBody() throws Exception {
        // Точное тело исключает раскрытие компонентов, адреса БД и текста исключения.
        probe(LIVE, 200, "UP");
        probe(READY, 200, "UP");
        assertThat(get("/actuator/env").statusCode()).isEqualTo(403);
        // С BE-02 открытый /me без cookie отвечает контрактным 401 UNAUTHENTICATED.
        assertThat(get("/api/v1/me").statusCode()).isEqualTo(401);
    }

    @Test
    void jdbcAccessLost_readinessDown_livenessStaysUpAndRecovers() throws Exception {
        // Срок восстановления ограничен; сервер не перезапускаем и не очищаем БД.
        try {
            ENV.disconnectDatabase();
            await().atMost(Duration.ofSeconds(25)).untilAsserted(() -> probe(READY, 503, "DOWN"));
            probe(LIVE, 200, "UP");
        } finally {
            ENV.restoreDatabase();
        }
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> probe(READY, 200, "UP"));
    }

    @Test
    void strategyStopped_readinessStaysUp() throws Exception {
        ENV.stopBot();
        probe(READY, 200, "UP");
    }

    @Test
    void startWithInvalidRuntimePassword_invalidSchemaValidation_failsToBecomeReady() {
        // Второй экземпляр изолирован от рабочего кластера. Ошибочный пароль только у runtime.
        // Spring Boot не может открыть прикладной пул к БД, поэтому при
        // недоступной прикладной роли приложение не становится ready.
        try (var broken = ENV.backend("invalid")) {
            org.assertj.core.api.Assertions.assertThatThrownBy(broken::start)
                    .isInstanceOf(org.testcontainers.containers.ContainerLaunchException.class);
            assertThat(broken.getLogs()).doesNotContain("Started PokerApplication");
        }
    }

    private static void probe(String path, int status, String body) throws Exception {
        var response = get(path);
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.body()).isEqualTo("{\"status\":\"" + body + "\"}");
    }

    private static HttpResponse<String> get(String path) throws Exception {
        return get(ENV.baseUrl(), path);
    }

    private static HttpResponse<String> get(String baseUrl, String path) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(10)).build();
        return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
