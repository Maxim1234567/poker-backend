package ru.poker.enums;

/**
 * Причина денежной проводки.
 *
 * {@link #GUEST_ISSUE} — единственная причина, поддерживаемая в DB-01:
 * первичный выпуск стартовых фишек новому гостю. Следующие причины
 * (пополнение, ставка, выигрыш, возврат) добавятся отдельными версиями
 * миграций вместе с новыми денежными операциями.
 */
public enum TransferReason {
    GUEST_ISSUE;

    /** Явное преобразование строки БД в типобезопасный enum. */
    public static TransferReason fromCode(final String code) {
        return TransferReason.valueOf(code);
    }

    /** Строковый код для записи в столбец {@code transfer.reason}. */
    public String code() {
        return name();
    }
}
