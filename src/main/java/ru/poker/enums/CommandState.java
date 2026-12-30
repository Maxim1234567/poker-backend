package ru.poker.enums;

/**
 * Состояние команды в журнале идемпотентности.
 *
 * {@link #RESERVED} — команда зарезервирована, но ещё не завершена;
 * {@link #COMPLETED} — итог зафиксирован и повторный запрос вернёт квитанцию.
 * Значение enum совпадает с допустимыми состояниями {@code command_log.outcome}.
 */
public enum CommandState {
    RESERVED,
    COMPLETED;

    /** Явное преобразование строки БД в типобезопасный enum. */
    public static CommandState fromCode(final String code) {
        return CommandState.valueOf(code);
    }

    /** Строковый код для записи в столбец {@code command_log.outcome}. */
    public String code() {
        return name();
    }

    /**
     * Формирует jsonb-значение итога команды.
     *
     * Ключ {@code state} — структурная часть формата хранения, поэтому
     * находится в одном месте рядом с перечислением допустимых состояний.
     */
    public String outcomeJson() {
        return "{\"state\":\"" + code() + "\"}";
    }
}
