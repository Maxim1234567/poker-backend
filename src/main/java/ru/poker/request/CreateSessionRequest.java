package ru.poker.request;

import jakarta.validation.constraints.NotBlank;

/**
 * Тело запроса {@code POST /api/v1/sessions}.
 *
 * Поле {@code nick} после удаления крайних пробелов должно содержать
 * от 3 до 20 кодовых точек — это проверяет сервис сессий.
 */
public record CreateSessionRequest(@NotBlank String nick) {
}
