package ru.poker.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestCookieException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import ru.poker.enums.ApiErrorCode;
import ru.poker.response.ApiErrorResponse;

/**
 * Глобальный обработчик ошибок приложения.
 *
 * Формат ответа соответствует схеме Error из OpenAPI v1: только code и message
 * (и currentVersion для конфликтов версии). Стек исключений клиенту не
 * передаётся, подробности остаются в журнале сервера.
 */
@RestControllerAdvice
public class LedgerExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(LedgerExceptionHandler.class);

    @ExceptionHandler(InvalidNicknameException.class)
    public ResponseEntity<ApiErrorResponse> invalidNickname(final InvalidNicknameException exception) {
        LOG.warn("Отклонён некорректный запрос на регистрацию гостя: {}", exception.getMessage());
        return error(HttpStatus.BAD_REQUEST, ApiErrorCode.INVALID_REQUEST, exception.getMessage());
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
            MissingRequestCookieException.class})
    public ResponseEntity<ApiErrorResponse> invalidRequest(final Exception exception) {
        LOG.warn("Отклонён запрос с некорректным форматом: {}", exception.getClass().getSimpleName());
        return error(HttpStatus.BAD_REQUEST, ApiErrorCode.INVALID_REQUEST, "Некорректный формат запроса");
    }

    @ExceptionHandler(UnauthenticatedException.class)
    public ResponseEntity<ApiErrorResponse> unauthenticated(final UnauthenticatedException exception) {
        LOG.debug("Запрос без действующей сессии: {}", exception.getMessage());
        return error(HttpStatus.UNAUTHORIZED, ApiErrorCode.UNAUTHENTICATED, exception.getMessage());
    }

    @ExceptionHandler(ForbiddenOriginException.class)
    public ResponseEntity<ApiErrorResponse> forbiddenOrigin(final ForbiddenOriginException exception) {
        LOG.warn("Отклонён запрос с недопустимым Origin: {}", exception.getMessage());
        return error(HttpStatus.FORBIDDEN, ApiErrorCode.FORBIDDEN, exception.getMessage());
    }

    @ExceptionHandler({CommandNotReservedException.class, LedgerConflictException.class})
    public ResponseEntity<ApiErrorResponse> ledgerConflict(final RuntimeException exception) {
        LOG.warn("Отклонена денежная операция: {}", exception.getMessage());
        return error(HttpStatus.CONFLICT, ApiErrorCode.INVALID_STATE, exception.getMessage());
    }

    @ExceptionHandler(SessionDataException.class)
    public ResponseEntity<ApiErrorResponse> sessionData(final SessionDataException exception) {
        LOG.error("Нарушена целостность данных сессии: {}", exception.getMessage());
        return error(HttpStatus.INTERNAL_SERVER_ERROR, ApiErrorCode.INTERNAL_ERROR, "Внутренняя ошибка сервера");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> internalError(final Exception exception) {
        LOG.error("Необработанная ошибка сервера", exception);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, ApiErrorCode.INTERNAL_ERROR, "Внутренняя ошибка сервера");
    }

    private ResponseEntity<ApiErrorResponse> error(final HttpStatus status, final ApiErrorCode code,
                                                    final String message) {
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .body(new ApiErrorResponse(code, message));
    }
}
