package ru.poker.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;
import ru.poker.enums.ApiErrorCode;
import ru.poker.response.ApiErrorResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Проверяет Origin запросов браузера до обработки контроллерами.
 *
 * Правило контракта v1: изменяющие запросы (POST/PUT/PATCH/DELETE) должны
 * прийти с доверенным Origin, любой другой Origin отклоняется с 403 FORBIDDEN.
 * Запрос без Origin к изменяющему маршруту не приходит из браузера,
 * поэтому также отклоняется. GET-запросы без Origin (curl, health-probe)
 * пропускаются, но если Origin передан и он чужой — тоже отклоняется.
 *
 * Экземпляр создаётся в {@link SecurityConfiguration} и встраивается только
 * в цепочку Spring Security, чтобы фильтр не выполнялся дважды.
 */
public class TrustedOriginFilter extends OncePerRequestFilter {
    private static final Set<String> MUTATING_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");
    private static final String FORBIDDEN_MESSAGE = "Недопустимый Origin запроса";

    private final SessionProperties sessionProperties;
    private final ObjectMapper objectMapper;

    public TrustedOriginFilter(final SessionProperties sessionProperties, final ObjectMapper objectMapper) {
        this.sessionProperties = sessionProperties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(final HttpServletRequest request, final HttpServletResponse response,
                                    final FilterChain filterChain) throws ServletException, IOException {
        final String origin = request.getHeader(HttpHeaders.ORIGIN);
        final boolean mutating = MUTATING_METHODS.contains(request.getMethod());
        if (mutating && origin == null) {
            reject(response);
            return;
        }
        if (origin != null && !sessionProperties.trustedOrigin().equals(origin)) {
            reject(response);
            return;
        }
        filterChain.doFilter(request, response);
    }

    private void reject(final HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        objectMapper.writeValue(response.getWriter(),
                new ApiErrorResponse(ApiErrorCode.FORBIDDEN, FORBIDDEN_MESSAGE));
    }
}
