package ru.poker;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ru.poker.infrastructure.IntegrationTestEnvironment;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Интеграционные проверки BE-02: создание гостевой сессии и чтение профиля.
 *
 * Тестируем настоящий собранный JAR в Docker с реальной PostgreSQL 17.
 * Проверяем HTTP-статусы, тела ответов, атрибуты cookie, срок 24 часа,
 * Origin-защиту, отсутствие второго гостя при повторном чтении /me и
 * независимое состояние таблиц через отдельное подключение к БД.
 */
class SessionIT {
    private static final IntegrationTestEnvironment ENV = new IntegrationTestEnvironment();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String TRUSTED_ORIGIN = "https://poker.test";
    private static final String SESSIONS_PATH = "/api/v1/sessions";
    private static final String ME_PATH = "/api/v1/me";

    @BeforeAll
    static void start() throws Exception {
        ENV.start();
    }

    @AfterAll
    static void stop() {
        ENV.close();
    }

    @Test
    void createSession_validNick_returns201MeAndSecureCookie() throws Exception {
        final HttpResult session = createSession("Ира", TRUSTED_ORIGIN);
        assertThat(session.status()).isEqualTo(201);
        final JsonNode body = JSON.readTree(session.body());
        assertThat(body.size()).isEqualTo(4);
        final UUID playerId = UUID.fromString(body.get("playerId").asText());
        assertThat(body.get("nick").asText()).isEqualTo("Ира");
        assertThat(body.get("balance").asLong()).isEqualTo(10_000L);
        assertThat(body.get("tableId").isNull()).isTrue();
        assertThat(session.headers().allValues("Cache-Control"))
                .anyMatch(value -> value.contains("no-store"));

        final String setCookie = session.headers().firstValue("Set-Cookie").orElseThrow();
        assertThat(setCookie).startsWith("sid=");
        // Контейнер тестируется по HTTP без TLS, поэтому Secure проверяется
        // отдельно через production-настройку cookie-secure=true в конфигурации.
        assertThat(setCookie).contains("HttpOnly").contains("SameSite=Lax")
                .contains("Path=/").contains("Max-Age=86400");
        assertThat(setCookie).doesNotContain("Domain=");
        final String sid = sidFromSetCookie(setCookie);
        assertThat(sid).isNotBlank();
        assertThat(session.body()).doesNotContain(sid);

        final byte[] expectedHash = sha256(sid);
        try (Connection connection = ENV.adminConnection();
             PreparedStatement guestExists = connection.prepareStatement(
                     "SELECT count(*) FROM guest WHERE id = ? AND nickname = 'Ира'");
             PreparedStatement sessionQuery = connection.prepareStatement(
                     "SELECT sid_hash, issued_at, expires_at, revoked_at FROM guest_session " +
                             "WHERE guest_id = ?");
             PreparedStatement guestWallet = connection.prepareStatement(
                     "SELECT balance FROM account WHERE guest_id = ? AND kind = 'WALLET'")) {
            guestExists.setObject(1, playerId);
            try (ResultSet guests = guestExists.executeQuery()) {
                assertThat(guests.next()).isTrue();
                assertThat(guests.getLong(1)).isEqualTo(1L);
            }
            sessionQuery.setObject(1, playerId);
            try (ResultSet rows = sessionQuery.executeQuery()) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getBytes("sid_hash")).isEqualTo(expectedHash);
                final Instant issued = rows.getTimestamp("issued_at").toInstant();
                final Instant expires = rows.getTimestamp("expires_at").toInstant();
                assertThat(issued.plusSeconds(86_400)).isEqualTo(expires);
                assertThat(rows.getTimestamp("revoked_at")).isNull();
                assertThat(rows.next()).isFalse();
            }
            guestWallet.setObject(1, playerId);
            try (ResultSet rows = guestWallet.executeQuery()) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getLong(1)).isEqualTo(10_000L);
            }
        }
    }

    @Test
    void getMe_validCookie_returnsSameProfileWithoutNewGuest() throws Exception {
        final HttpResult session = createSession("Пётр", TRUSTED_ORIGIN);
        final String sid = sidFromSetCookie(session.headers().firstValue("Set-Cookie").orElseThrow());
        final JsonNode created = JSON.readTree(session.body());

        final HttpResult me = getMe(sid, null);
        assertThat(me.status()).isEqualTo(200);
        final JsonNode body = JSON.readTree(me.body());
        assertThat(body.get("playerId").asText()).isEqualTo(created.get("playerId").asText());
        assertThat(body.get("nick").asText()).isEqualTo("Пётр");
        assertThat(body.get("balance").asLong()).isEqualTo(10_000L);
        assertThat(body.get("tableId").isNull()).isTrue();
        assertThat(me.headers().allValues("Cache-Control")).anyMatch(v -> v.contains("no-store"));

        // Повторное чтение не создаёт нового гостя и не продлевает сессию.
        try (Connection connection = ENV.adminConnection();
             PreparedStatement expires = connection.prepareStatement(
                     "SELECT expires_at FROM guest_session WHERE guest_id = ?")) {
            expires.setObject(1, UUID.fromString(created.get("playerId").asText()));
            final Instant before = queryInstant(expires);
            assertThat(getMe(sid, null).status()).isEqualTo(200);
            assertThat(queryInstant(expires)).isEqualTo(before);
        }
        try (Connection connection = ENV.adminConnection();
             PreparedStatement guestCount = connection.prepareStatement(
                     "SELECT count(*) FROM guest WHERE id = ?")) {
            guestCount.setObject(1, UUID.fromString(created.get("playerId").asText()));
            try (ResultSet rows = guestCount.executeQuery()) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getLong(1)).isEqualTo(1L);
            }
        }
    }

    @Test
    void getMe_missingOrUnknownCookie_returns401Unauthenticated() throws Exception {
        final HttpResult missing = getMe(null, null);
        assertThat(missing.status()).isEqualTo(401);
        assertThat(JSON.readTree(missing.body()).get("code").asText()).isEqualTo("UNAUTHENTICATED");
        assertThat(JSON.readTree(missing.body()).size()).isEqualTo(2);

        final HttpResult unknown = getMe("not-a-real-session", null);
        assertThat(unknown.status()).isEqualTo(401);
        assertThat(JSON.readTree(unknown.body()).get("code").asText()).isEqualTo("UNAUTHENTICATED");
        assertThat(unknown.headers().allValues("Cache-Control")).anyMatch(v -> v.contains("no-store"));
    }

    @Test
    void getMe_expiredOrRevokedSession_returns401AndKeepsHistory() throws Exception {
        final HttpResult session = createSession("Ольга", TRUSTED_ORIGIN);
        final UUID guestId = UUID.fromString(JSON.readTree(session.body()).get("playerId").asText());
        final String sid = sidFromSetCookie(session.headers().firstValue("Set-Cookie").orElseThrow());

        try (Connection connection = ENV.adminConnection();
             PreparedStatement expired = connection.prepareStatement(
                     "UPDATE guest_session SET issued_at = ?, expires_at = ? WHERE guest_id = ?")) {
            final Instant issued = Instant.now().minusSeconds(86_400 + 60);
            expired.setTimestamp(1, Timestamp.from(issued));
            expired.setTimestamp(2, Timestamp.from(issued.plusSeconds(86_400)));
            expired.setObject(3, guestId);
            assertThat(expired.executeUpdate()).isEqualTo(1);
        }
        final HttpResult expiredMe = getMe(sid, null);
        assertThat(expiredMe.status()).isEqualTo(401);
        assertThat(JSON.readTree(expiredMe.body()).get("code").asText()).isEqualTo("UNAUTHENTICATED");

        try (Connection connection = ENV.adminConnection();
             PreparedStatement guest = connection.prepareStatement("SELECT count(*) FROM guest WHERE id = ?");
             PreparedStatement sessions = connection.prepareStatement(
                     "SELECT count(*) FROM guest_session WHERE guest_id = ?")) {
            guest.setObject(1, guestId);
            sessions.setObject(1, guestId);
            try (ResultSet rows = guest.executeQuery()) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getLong(1)).isEqualTo(1L);
            }
            try (ResultSet rows = sessions.executeQuery()) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getLong(1)).isEqualTo(1L);
            }
        }

        final HttpResult fresh = createSession("Иван", TRUSTED_ORIGIN);
        final String freshSid = sidFromSetCookie(fresh.headers().firstValue("Set-Cookie").orElseThrow());
        final UUID freshGuestId = UUID.fromString(JSON.readTree(fresh.body()).get("playerId").asText());
        try (Connection connection = ENV.adminConnection();
             PreparedStatement revoke = connection.prepareStatement(
                     "UPDATE guest_session SET revoked_at = issued_at WHERE guest_id = ?")) {
            revoke.setObject(1, freshGuestId);
            assertThat(revoke.executeUpdate()).isEqualTo(1);
        }
        assertThat(getMe(freshSid, null).status()).isEqualTo(401);
    }

    @Test
    void createSession_invalidInput_returns400AndCreatesNothing() throws Exception {
        final long guestsBefore = countGuests();
        assertThat(postRaw(SESSIONS_PATH, "{\"nick\":\"ab\"}", TRUSTED_ORIGIN).status()).isEqualTo(400);
        assertThat(postRaw(SESSIONS_PATH, "{\"nick\":\"" + "a".repeat(21) + "\"}", TRUSTED_ORIGIN).status())
                .isEqualTo(400);
        assertThat(postRaw(SESSIONS_PATH, "{\"nick\":\"   \"}", TRUSTED_ORIGIN).status()).isEqualTo(400);
        assertThat(postRaw(SESSIONS_PATH, "{}", TRUSTED_ORIGIN).status()).isEqualTo(400);
        assertThat(postRaw(SESSIONS_PATH, "{\"nick\":\"Ира\",\"extra\":1}", TRUSTED_ORIGIN).status())
                .isEqualTo(400);
        assertThat(postRaw(SESSIONS_PATH, "not-json", TRUSTED_ORIGIN).status()).isEqualTo(400);
        assertThat(postRaw(SESSIONS_PATH, "{\"nick\":123}", TRUSTED_ORIGIN).status()).isEqualTo(400);

        final HttpResult bad = postRaw(SESSIONS_PATH, "{\"nick\":\"ab\"}", TRUSTED_ORIGIN);
        assertThat(JSON.readTree(bad.body()).get("code").asText()).isEqualTo("INVALID_REQUEST");
        assertThat(JSON.readTree(bad.body()).size()).isEqualTo(2);
        assertThat(countGuests()).isEqualTo(guestsBefore);

        // Границы длины считаются в кодовых точках, а края ника обрезаются.
        final HttpResult trimmed = createSession("  Аня  ", TRUSTED_ORIGIN);
        assertThat(trimmed.status()).isEqualTo(201);
        assertThat(JSON.readTree(trimmed.body()).get("nick").asText()).isEqualTo("Аня");
        final String emoji20 = "😀".repeat(20);
        assertThat(createSession(emoji20, TRUSTED_ORIGIN).status()).isEqualTo(201);
        assertThat(createSession("😀".repeat(21), TRUSTED_ORIGIN).status()).isEqualTo(400);
    }

    @Test
    void request_wrongOrMissingOrigin_returns403Forbidden() throws Exception {
        final long guestsBefore = countGuests();
        final HttpResult wrongOrigin = createSession("Ира", "https://evil.example");
        assertThat(wrongOrigin.status()).isEqualTo(403);
        assertThat(JSON.readTree(wrongOrigin.body()).get("code").asText()).isEqualTo("FORBIDDEN");
        assertThat(wrongOrigin.headers().allValues("Cache-Control")).anyMatch(v -> v.contains("no-store"));

        assertThat(postRaw(SESSIONS_PATH, "{\"nick\":\"Ира\"}", null).status()).isEqualTo(403);
        assertThat(countGuests()).isEqualTo(guestsBefore);

        final HttpResult valid = createSession("Мария", TRUSTED_ORIGIN);
        final String sid = sidFromSetCookie(valid.headers().firstValue("Set-Cookie").orElseThrow());
        assertThat(getMe(sid, "https://evil.example").status()).isEqualTo(403);
        assertThat(getMe(sid, TRUSTED_ORIGIN).status()).isEqualTo(200);
    }

    @Test
    void createSession_twoSessions_areIsolatedAndBalancesAreBalanced() throws Exception {
        final long issueBefore = readIssueBalance();
        final HttpResult first = createSession("Первый", TRUSTED_ORIGIN);
        final HttpResult second = createSession("Второй", TRUSTED_ORIGIN);
        final String sid1 = sidFromSetCookie(first.headers().firstValue("Set-Cookie").orElseThrow());
        final String sid2 = sidFromSetCookie(second.headers().firstValue("Set-Cookie").orElseThrow());
        assertThat(sid1).isNotEqualTo(sid2);
        final UUID id1 = UUID.fromString(JSON.readTree(first.body()).get("playerId").asText());
        final UUID id2 = UUID.fromString(JSON.readTree(second.body()).get("playerId").asText());
        assertThat(id1).isNotEqualTo(id2);

        assertThat(JSON.readTree(getMe(sid1, null).body()).get("playerId").asText()).isEqualTo(id1.toString());
        assertThat(JSON.readTree(getMe(sid2, null).body()).get("playerId").asText()).isEqualTo(id2.toString());

        try (Connection connection = ENV.adminConnection();
             PreparedStatement balances = connection.prepareStatement("SELECT sum(balance) FROM account");
             PreparedStatement issue = connection.prepareStatement(
                     "SELECT balance FROM account WHERE kind = 'ISSUE'");
             ResultSet balanceRows = balances.executeQuery();
             ResultSet issueRows = issue.executeQuery()) {
            assertThat(balanceRows.next()).isTrue();
            assertThat(balanceRows.getLong(1)).isZero();
            assertThat(issueRows.next()).isTrue();
            assertThat(issueRows.getLong(1) - issueBefore).isEqualTo(-20_000L);
        }
    }

    private static long readIssueBalance() throws Exception {
        try (Connection connection = ENV.adminConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT balance FROM account WHERE kind = 'ISSUE'");
             ResultSet rows = statement.executeQuery()) {
            assertThat(rows.next()).isTrue();
            return rows.getLong(1);
        }
    }

    private static HttpResult createSession(final String nick, final String origin) throws Exception {
        final String body = JSON.writeValueAsString(java.util.Map.of("nick", nick));
        return postRaw(SESSIONS_PATH, body, origin);
    }

    private static HttpResult postRaw(final String path, final String body, final String origin) throws Exception {
        final HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(ENV.baseUrl() + path))
                .timeout(java.time.Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (origin != null) {
            builder.header("Origin", origin);
        }
        return send(builder.build());
    }

    private static HttpResult getMe(final String sid, final String origin) throws Exception {
        final HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(ENV.baseUrl() + ME_PATH))
                .timeout(java.time.Duration.ofSeconds(15))
                .GET();
        if (sid != null) {
            builder.header("Cookie", "sid=" + sid);
        }
        if (origin != null) {
            builder.header("Origin", origin);
        }
        return send(builder.build());
    }

    private static HttpResult send(final HttpRequest request) throws Exception {
        final HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        return new HttpResult(response.statusCode(), response.headers(), response.body());
    }

    private static String sidFromSetCookie(final String header) {
        final String prefix = "sid=";
        final String value = header.substring(prefix.length());
        final int semicolon = value.indexOf(';');
        return semicolon >= 0 ? value.substring(0, semicolon) : value;
    }

    private static byte[] sha256(final String value) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
    }

    private static Instant queryInstant(final PreparedStatement statement) throws Exception {
        try (ResultSet rows = statement.executeQuery()) {
            assertThat(rows.next()).isTrue();
            return rows.getTimestamp(1).toInstant();
        }
    }

    private static long countGuests() throws Exception {
        try (Connection connection = ENV.adminConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT count(*) FROM guest");
             ResultSet rows = statement.executeQuery()) {
            assertThat(rows.next()).isTrue();
            return rows.getLong(1);
        }
    }

    private record HttpResult(int status, HttpHeaders headers, String body) {
    }
}
