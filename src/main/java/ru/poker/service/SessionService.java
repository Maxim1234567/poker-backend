package ru.poker.service;

import ru.poker.dto.MeDto;
import ru.poker.dto.SessionResultDto;

import java.time.Duration;

/**
 * Контракт сервиса гостевых сессий.
 *
 * {@link #SESSION_LIFETIME} — инвариант контракта и схемы БД (ровно 24 часа),
 * а не настраиваемый параметр: CHECK-ограничение guest_session фиксирует
 * expires_at = issued_at + interval '24 hours'.
 */
public interface SessionService {
    Duration SESSION_LIFETIME = Duration.ofHours(24);

    SessionResultDto createSession(String rawNick);

    MeDto getCurrentGuest(String sid);
}
