package ru.poker.exception;

/** Cookie сессии отсутствует, неизвестна, отозвана или истекла. */
public class UnauthenticatedException extends RuntimeException {
    public UnauthenticatedException(final String message) {
        super(message);
    }
}
