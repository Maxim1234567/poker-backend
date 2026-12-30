package ru.poker.exception;

/** Нарушена целостность данных сессии, гостя или его кошелька. */
public class SessionDataException extends RuntimeException {
    public SessionDataException(final String message) {
        super(message);
    }
}
