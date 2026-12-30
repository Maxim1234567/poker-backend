package ru.poker.mapper;

import ru.poker.dto.MeDto;
import ru.poker.dto.SessionResultDto;
import ru.poker.response.MeResponse;

/**
 * Явное преобразование DTO сессии и профиля гостя в HTTP-ответы.
 *
 * Маппер не возвращает сущности наружу: контроллер работает только с DTO
 * и response-типами.
 */
public final class SessionMapper {
    private SessionMapper() {
    }

    public static MeResponse toMeResponse(final MeDto dto) {
        return new MeResponse(dto.playerId(), dto.nick(), dto.balance(), dto.tableId());
    }

    public static MeResponse toMeResponse(final SessionResultDto dto) {
        return new MeResponse(dto.playerId(), dto.nick(), dto.balance(), dto.tableId());
    }
}
