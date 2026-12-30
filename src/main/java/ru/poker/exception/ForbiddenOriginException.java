package ru.poker.exception;

/** Origin запроса не совпадает с доверенным адресом браузера. */
public class ForbiddenOriginException extends RuntimeException {
    public ForbiddenOriginException(final String message) {
        super(message);
    }
}
