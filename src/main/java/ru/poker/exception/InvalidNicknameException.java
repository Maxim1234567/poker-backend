package ru.poker.exception;

/** Ник гостя пустой после удаления крайних пробелов. */
public class InvalidNicknameException extends RuntimeException {
    public InvalidNicknameException(final String message) {
        super(message);
    }
}
