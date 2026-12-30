-- Одноразовая БД Testcontainers. Пароли генерирует тестовый процесс.
-- Администратор нужен только для подготовки ролей и имитации отказа.
CREATE ROLE poker_app LOGIN;
CREATE ROLE poker_flyway LOGIN;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO poker_app;
GRANT USAGE, CREATE ON SCHEMA public TO poker_flyway;
-- Отдельная роль миграций владеет создаваемой схемой, но не приложением.
GRANT CREATE ON DATABASE poker TO poker_flyway;
ALTER SCHEMA public OWNER TO poker_flyway;
