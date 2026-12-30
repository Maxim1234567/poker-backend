package ru.poker.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Настраиваемые параметры гостевого кошелька.
 *
 * Значения приходят из {@code application.yaml} (раздел {@code poker.ledger})
 * и могут быть переопределены переменными окружения. Это позволяет менять
 * размер стартовых фишек и системный идентификатор актёра без пересборки
 * исходного кода. Правила, защищающие инварианты (например, проверка
 * неотрицательности баланса), остаются в схеме БД и сервисном слое.
 *
 * @param guestInitialChips количество фишек, начисляемое новому гостю
 * @param systemIssueActor  логическое имя системного актёра для команды выпуска
 */
@ConfigurationProperties(prefix = "poker.ledger")
public record LedgerProperties(
        @DefaultValue("10000") long guestInitialChips,
        @DefaultValue("system:guest-issue") String systemIssueActor) {
}
