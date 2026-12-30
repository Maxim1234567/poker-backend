package ru.poker.service.impl;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.poker.config.LedgerProperties;
import ru.poker.dto.GuestDto;
import ru.poker.dto.MeDto;
import ru.poker.dto.SessionResultDto;
import ru.poker.entity.AccountEntity;
import ru.poker.entity.GuestEntity;
import ru.poker.entity.GuestSessionEntity;
import ru.poker.enums.AccountKind;
import ru.poker.exception.InvalidNicknameException;
import ru.poker.exception.SessionDataException;
import ru.poker.exception.UnauthenticatedException;
import ru.poker.repository.AccountRepository;
import ru.poker.repository.GuestRepository;
import ru.poker.repository.GuestSessionRepository;
import ru.poker.service.GuestService;
import ru.poker.service.SessionService;
import ru.poker.util.HashingUtil;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

/**
 * Сервис гостевых сессий.
 *
 * Создаёт гостя вместе с кошельком, выпускает криптографически стойкий sid,
 * хранит только его SHA-256 отпечаток и проверяет срок действия при каждом
 * обращении. Срок ровно 24 часа и не продлевается действиями гостя.
 */
@Service
public class SessionServiceImpl implements SessionService {
    /** 256 случайных битов: требование контракта — не менее 32 байт. */
    private static final int SID_BYTES = 32;
    private static final int NICK_MIN_CODE_POINTS = 3;
    private static final int NICK_MAX_CODE_POINTS = 20;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final GuestService guestService;
    private final GuestRepository guestRepository;
    private final GuestSessionRepository guestSessionRepository;
    private final AccountRepository accountRepository;
    private final LedgerProperties ledgerProperties;

    public SessionServiceImpl(final GuestService guestService,
                              final GuestRepository guestRepository,
                              final GuestSessionRepository guestSessionRepository,
                              final AccountRepository accountRepository,
                              final LedgerProperties ledgerProperties) {
        this.guestService = guestService;
        this.guestRepository = guestRepository;
        this.guestSessionRepository = guestSessionRepository;
        this.accountRepository = accountRepository;
        this.ledgerProperties = ledgerProperties;
    }

    @Override
    @Transactional
    public SessionResultDto createSession(final String rawNick) {
        final String nick = normalizeNick(rawNick);
        // Регистрация гостя, кошелька и выпуска фишек присоединяется к этой же
        // транзакции: при сбое выпуска сессия не создастся частично.
        final GuestDto guest = guestService.registerGuest(nick);
        final String sid = generateSid();
        final Instant issuedAt = Instant.now();
        final Instant expiresAt = issuedAt.plus(SESSION_LIFETIME);
        guestSessionRepository.insertSession(UUID.randomUUID(), guest.guestId(),
                HashingUtil.sha256(sid), issuedAt, expiresAt, null);
        return new SessionResultDto(guest.guestId(), guest.nickname(), guest.balance(), null,
                sid, expiresAt);
    }

    @Override
    @Transactional(readOnly = true)
    public MeDto getCurrentGuest(final String sid) {
        final GuestSessionEntity session = findActiveSession(sid);
        final GuestEntity guest = guestRepository.findById(session.getGuestId())
                .orElseThrow(() -> new SessionDataException("Гость активной сессии не найден"));
        final AccountEntity wallet = accountRepository.findWalletByGuestId(guest.getId())
                .orElseThrow(() -> new SessionDataException("Кошелёк гостя не найден"));
        return new MeDto(guest.getId(), guest.getNickname(), wallet.getBalance(), null);
    }

    private GuestSessionEntity findActiveSession(final String sid) {
        if (sid == null || sid.isBlank()) {
            throw new UnauthenticatedException("Требуется вход");
        }
        final GuestSessionEntity session = guestSessionRepository.findBySidHash(HashingUtil.sha256(sid))
                .orElseThrow(() -> new UnauthenticatedException("Сессия недействительна"));
        final Instant now = Instant.now();
        if (session.getRevokedAt() != null || now.isBefore(session.getIssuedAt())
                || !now.isBefore(session.getExpiresAt())) {
            throw new UnauthenticatedException("Сессия истекла или отозвана");
        }
        return session;
    }

    private String normalizeNick(final String rawNick) {
        final String nick = rawNick == null ? "" : rawNick.strip();
        final int length = nick.codePointCount(0, nick.length());
        if (length < NICK_MIN_CODE_POINTS || length > NICK_MAX_CODE_POINTS) {
            throw new InvalidNicknameException("Ник должен содержать от 3 до 20 символов");
        }
        return nick;
    }

    private String generateSid() {
        // SecureRandom — криптостойкий источник; URL-safe Base64 без паддинга
        // даёт непрозрачную строку, пригодную для значения cookie.
        final byte[] bytes = new byte[SID_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
