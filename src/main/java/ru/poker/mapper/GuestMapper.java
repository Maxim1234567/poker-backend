package ru.poker.mapper;

import ru.poker.dto.GuestDto;
import ru.poker.response.GuestResponse;

/** Явное преобразование DTO гостя в HTTP-ответ. */
public final class GuestMapper {
    private GuestMapper() {
    }

    public static GuestResponse toResponse(final GuestDto dto) {
        return new GuestResponse(dto.guestId(), dto.nickname(), dto.createdAt(),
                dto.walletAccountId(), dto.balance());
    }
}
