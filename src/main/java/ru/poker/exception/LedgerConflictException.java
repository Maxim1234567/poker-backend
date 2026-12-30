package ru.poker.exception;

/** Состояние счетов или проводок не позволяет выполнить денежную операцию. */
public class LedgerConflictException extends RuntimeException {
    public LedgerConflictException(final String message) {
        super(message);
    }
}
