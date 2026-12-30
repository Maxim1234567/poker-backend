package ru.poker.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import ru.poker.enums.ApiErrorCode;
import ru.poker.response.ApiErrorResponse;

import java.nio.charset.StandardCharsets;

/**
 * Базовая конфигурация безопасности.
 *
 * Авторизация гостя выполняется по собственной cookie sid в сервисном слое,
 * а не стандартными механизмами Spring Security, поэтому сессии Spring
 * отключены. Защита браузерных изменяющих запросов строится на проверке
 * Origin в {@link TrustedOriginFilter} и атрибуте SameSite=Lax cookie.
 * Открыты только пробы, создание сессии и чтение профиля; остальные маршруты
 * закроются до реализации своих задач.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {
    @Bean
    SecurityFilterChain securityFilterChain(final HttpSecurity http,
                                            final SessionProperties sessionProperties,
                                            final ObjectMapper objectMapper) throws Exception {
        final TrustedOriginFilter originFilter = new TrustedOriginFilter(sessionProperties, objectMapper);
        return http
                .csrf(csrf -> csrf.disable())
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(originFilter, UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(routes -> routes
                        .requestMatchers(HttpMethod.GET, "/actuator/health/liveness",
                                "/actuator/health/readiness").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/sessions").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/me").permitAll()
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors
                        .accessDeniedHandler((request, response, exception) -> {
                            response.setStatus(403);
                            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
                            objectMapper.writeValue(response.getWriter(),
                                    new ApiErrorResponse(ApiErrorCode.FORBIDDEN, "Доступ запрещён"));
                        })
                        .authenticationEntryPoint((request, response, exception) -> {
                            // deniedAll для анонимного запроса трактуем как 403 FORBIDDEN:
                            // прикладные 401 выдаёт SessionController через UnauthenticatedException.
                            response.setStatus(403);
                            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
                            objectMapper.writeValue(response.getWriter(),
                                    new ApiErrorResponse(ApiErrorCode.FORBIDDEN, "Доступ запрещён"));
                        }))
                .build();
    }
}
