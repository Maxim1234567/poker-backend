package ru.poker.enums;

/**
 * Коды ошибок API из OpenAPI-контракта v1.
 *
 * Значение enum сериализуется в JSON строковым кодом контракта. Набор
 * объявлен полностью, чтобы обработчики и будущие сценарии не использовали
 * произвольные строковые литералы.
 */
public enum ApiErrorCode {
    INVALID_REQUEST,
    UNAUTHENTICATED,
    FORBIDDEN,
    TABLE_NOT_FOUND,
    VERSION_CONFLICT,
    KEY_REUSED,
    SEAT_UNAVAILABLE,
    ALREADY_SEATED,
    INSUFFICIENT_FUNDS,
    REFILL_DENIED,
    INVALID_STATE,
    NOT_YOUR_TURN,
    ILLEGAL_ACTION,
    INVALID_AMOUNT,
    INTERNAL_ERROR,
    UNAVAILABLE
}
