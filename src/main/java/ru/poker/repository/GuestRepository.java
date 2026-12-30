package ru.poker.repository;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import ru.poker.entity.GuestEntity;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Доступ к таблице {@code guest}.
 *
 * Репозиторий не содержит бизнес-логики: только параметризованный SQL
 * и явное отображение результата в POJO-сущность.
 */
@Repository
public class GuestRepository {
    private static final String INSERT_SQL = """
            INSERT INTO guest (id, nickname, created_at)
            VALUES (:id, :nickname, :createdAt)
            """;
    private static final String SELECT_BY_ID_SQL = "SELECT * FROM guest WHERE id = :id";
    private static final RowMapper<GuestEntity> ROW_MAPPER = GuestRepository::mapRow;

    private final NamedParameterJdbcTemplate jdbc;

    public GuestRepository(final NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int insertGuest(final UUID id, final String nickname, final Instant createdAt) {
        final MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("nickname", nickname)
                .addValue("createdAt", Timestamp.from(createdAt));
        return jdbc.update(INSERT_SQL, params);
    }

    public Optional<GuestEntity> findById(final UUID id) {
        final MapSqlParameterSource params = new MapSqlParameterSource("id", id);
        return jdbc.query(SELECT_BY_ID_SQL, params, ROW_MAPPER).stream().findFirst();
    }

    private static GuestEntity mapRow(final ResultSet rs, final int rowNum) throws SQLException {
        return new GuestEntity(
                rs.getObject("id", UUID.class),
                rs.getString("nickname"),
                rs.getTimestamp("created_at").toInstant());
    }
}
