package ru.poker.enums;

/**
 * Коды ошибок API, используемые в текущей версии backend.
 *
 * Значение enum сериализуется в JSON строковым кодом контракта. По мере
 * реализации остальных задач сюда будут добавляться коды из OpenAPI-схемы.
 */
public enum ApiErrorCode {
    INVALID_REQUEST,
    INVALID_STATE,
    INTERNAL_ERROR
}
