package ru.poker.controller;

import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.poker.config.SessionProperties;
import ru.poker.dto.MeDto;
import ru.poker.dto.SessionResultDto;
import ru.poker.mapper.SessionMapper;
import ru.poker.request.CreateSessionRequest;
import ru.poker.response.MeResponse;
import ru.poker.service.SessionService;

/**
 * HTTP-граница гостевых сессий из OpenAPI v1.
 *
 * Контроллер только принимает запрос, делегирует сервису и формирует ответ:
 * никакой бизнес-логики и прямых обращений к репозиториям здесь нет.
 */
@RestController
@RequestMapping("/api/v1")
public class SessionController {
    private static final String SESSION_COOKIE = "sid";

    private final SessionService sessionService;
    private final SessionProperties sessionProperties;

    public SessionController(final SessionService sessionService,
                             final SessionProperties sessionProperties) {
        this.sessionService = sessionService;
        this.sessionProperties = sessionProperties;
    }

    /**
     * Создаёт гостя, кошелёк и сессию на 24 часа.
     *
     * {@code sid} выдаётся только в Set-Cookie с атрибутами
     * Secure/HttpOnly/SameSite=Lax/Path=/ и Max-Age=86400; в теле ответа его нет.
     */
    @PostMapping("/sessions")
    public ResponseEntity<MeResponse> createSession(@Valid @RequestBody final CreateSessionRequest request) {
        final SessionResultDto result = sessionService.createSession(request.nick());
        final ResponseCookie cookie = ResponseCookie.from(SESSION_COOKIE, result.sid())
                .httpOnly(true)
                .secure(sessionProperties.cookieSecure())
                .sameSite("Lax")
                .path("/")
                .maxAge(SessionService.SESSION_LIFETIME)
                .build();
        return ResponseEntity.status(201)
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .cacheControl(CacheControl.noStore())
                .body(SessionMapper.toMeResponse(result));
    }

    /** Возвращает профиль гостя по cookie sid; срок сессии проверяется сервисом. */
    @GetMapping("/me")
    public ResponseEntity<MeResponse> getMe(
            @CookieValue(name = SESSION_COOKIE, required = false) final String sid) {
        final MeDto me = sessionService.getCurrentGuest(sid);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(SessionMapper.toMeResponse(me));
    }
}
