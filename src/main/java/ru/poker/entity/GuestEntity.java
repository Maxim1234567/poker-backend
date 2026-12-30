package ru.poker.entity;

import java.time.Instant;
import java.util.UUID;

/**
 * Гость — владелец кошелька и будущих посадок за столами.
 *
 * Простой POJO, отображающий строку таблицы {@code guest}. Никаких ORM-аннотаций
 * нет: загрузку и сохранение выполняет репозиторий через JDBC, а бизнес-правила
 * находятся в сервисном слое.
 */
public class GuestEntity {
    private final UUID id;
    private final String nickname;
    private final Instant createdAt;

    public GuestEntity(final UUID id, final String nickname, final Instant createdAt) {
        this.id = id;
        this.nickname = nickname;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public String getNickname() {
        return nickname;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
