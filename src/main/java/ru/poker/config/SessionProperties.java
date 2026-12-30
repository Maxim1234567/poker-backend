package ru.poker.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Настройки гостевых сессий.
 *
 * {@code trustedOrigin} — единственный Origin, от которого принимаются
 * изменяющие запросы браузера. По умолчанию это адрес из контракта v1;
 * в локальных тестах и других окружениях его можно переопределить
 * переменной окружения TRUSTED_ORIGIN. {@code cookieSecure} позволяет
 * отключить Secure только в изолированном HTTP-тесте; в рабочем контуре
 * cookie обязана быть Secure.
 */
@ConfigurationProperties(prefix = "poker.session")
public record SessionProperties(
        @DefaultValue("https://poker.test") String trustedOrigin,
        @DefaultValue("true") boolean cookieSecure) {
}
