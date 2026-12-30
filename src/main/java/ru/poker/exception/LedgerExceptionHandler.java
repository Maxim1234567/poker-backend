package ru.poker.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import ru.poker.enums.ApiErrorCode;
import ru.poker.response.ApiErrorResponse;

import java.time.Instant;

/** Глобальный обработчик ошибок приложения без раскрытия стека клиенту. */
@RestControllerAdvice
public class LedgerExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(LedgerExceptionHandler.class);

    @ExceptionHandler(InvalidNicknameException.class)
    public ResponseEntity<ApiErrorResponse> invalidNickname(final InvalidNicknameException exception) {
        LOG.warn("Отклонён некорректный запрос на регистрацию гостя: {}", exception.getMessage());
        return error(HttpStatus.BAD_REQUEST, ApiErrorCode.INVALID_REQUEST, exception.getMessage());
    }

    @ExceptionHandler({CommandNotReservedException.class, LedgerConflictException.class})
    public ResponseEntity<ApiErrorResponse> ledgerConflict(final RuntimeException exception) {
        LOG.warn("Отклонена денежная операция: {}", exception.getMessage());
        return error(HttpStatus.CONFLICT, ApiErrorCode.INVALID_STATE, exception.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> internalError(final Exception exception) {
        LOG.error("Необработанная ошибка сервера", exception);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, ApiErrorCode.INTERNAL_ERROR, "Внутренняя ошибка сервера");
    }

    private ResponseEntity<ApiErrorResponse> error(final HttpStatus status, final ApiErrorCode code,
                                                    final String message) {
        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(code, message, Instant.now()));
    }
}
