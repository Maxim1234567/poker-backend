package ru.poker.service;

import ru.poker.dto.GuestDto;

import java.util.UUID;

/** Контракт сервиса регистрации гостя и выпуска стартовых фишек. */
public interface GuestService {
    GuestDto registerGuest(String rawNickname);

    long issueStartingChips(UUID commandId, UUID walletId);
}
