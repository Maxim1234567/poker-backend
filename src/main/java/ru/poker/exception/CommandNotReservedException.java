package ru.poker.exception;

/** Команда отсутствует или уже завершена и не может выполнить денежный перевод. */
public class CommandNotReservedException extends RuntimeException {
    public CommandNotReservedException(final String message) {
        super(message);
    }
}
