package ru.poker.enums;

/**
 * Вид счёта в системе виртуальных фишек.
 *
 * {@link #ISSUE} отражает эмиссию, {@link #WALLET} — кошелёк гостя.
 * {@link #STACK} и {@link #POT} появятся в следующих миграциях вместе
 * с посадками и раздачами. Значение enum совпадает с CHECK-ограничением
 * столбца {@code account.kind}.
 */
public enum AccountKind {
    ISSUE,
    WALLET,
    STACK,
    POT;

    /** Явное преобразование строки БД в типобезопасный enum. */
    public static AccountKind fromCode(final String code) {
        return AccountKind.valueOf(code);
    }

    /** Строковый код для записи в столбец {@code account.kind}. */
    public String code() {
        return name();
    }
}
