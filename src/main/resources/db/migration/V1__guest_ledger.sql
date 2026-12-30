-- DB-01: гости, сессии, журнал команд и первая версия системы счетов.
-- Миграция применяется отдельной ролью poker_flyway. Роль poker_app получает
-- точечные права на операции, которые будут выполняться через JDBC сервиса.
-- В базе нет функций и триггеров: бизнес-правила проверяет Java-сервис,
-- а схема защищает только инварианты данных ограничениями и внешними ключами.

CREATE TABLE guest (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    nickname text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT guest_nickname_not_blank CHECK (btrim(nickname) <> '')
);

CREATE TABLE guest_session (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    guest_id uuid NOT NULL REFERENCES guest(id),
    sid_hash bytea NOT NULL UNIQUE,
    issued_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL,
    revoked_at timestamptz,
    CONSTRAINT guest_session_hash_length CHECK (octet_length(sid_hash) = 32),
    CONSTRAINT guest_session_lifetime CHECK (expires_at = issued_at + interval '24 hours'),
    CONSTRAINT guest_session_revocation_after_issue CHECK (revoked_at IS NULL OR revoked_at >= issued_at)
);
CREATE INDEX guest_session_by_guest ON guest_session(guest_id, issued_at DESC);

CREATE TABLE command_log (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_key text NOT NULL,
    request_key text NOT NULL,
    payload_hash bytea NOT NULL,
    table_id uuid,
    applied_version bigint,
    outcome jsonb NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT command_log_actor_not_blank CHECK (btrim(actor_key) <> ''),
    CONSTRAINT command_log_request_not_blank CHECK (btrim(request_key) <> ''),
    CONSTRAINT command_log_hash_length CHECK (octet_length(payload_hash) = 32),
    CONSTRAINT command_log_applied_version_nonnegative CHECK (applied_version IS NULL OR applied_version >= 0),
    CONSTRAINT command_log_outcome_shape CHECK (
        jsonb_typeof(outcome) = 'object'
        AND outcome ? 'state'
        AND outcome ->> 'state' IN ('RESERVED', 'COMPLETED')
    ),
    CONSTRAINT command_log_actor_request_unique UNIQUE (actor_key, request_key)
);
CREATE INDEX commands_by_table ON command_log(table_id, applied_version);
CREATE INDEX command_log_by_actor_created ON command_log(actor_key, created_at DESC);

CREATE TABLE account (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    kind text NOT NULL,
    guest_id uuid REFERENCES guest(id),
    seat_id uuid,
    hand_id uuid,
    balance bigint NOT NULL DEFAULT 0,
    CONSTRAINT account_kind_valid CHECK (kind IN ('ISSUE', 'WALLET', 'STACK', 'POT')),
    CONSTRAINT account_owner_matches_kind CHECK (
        (kind = 'ISSUE'  AND guest_id IS NULL AND seat_id IS NULL AND hand_id IS NULL)
        OR (kind = 'WALLET' AND guest_id IS NOT NULL AND seat_id IS NULL AND hand_id IS NULL)
        OR (kind = 'STACK'  AND guest_id IS NULL AND seat_id IS NOT NULL AND hand_id IS NULL)
        OR (kind = 'POT'    AND guest_id IS NULL AND seat_id IS NULL AND hand_id IS NOT NULL)
    ),
    CONSTRAINT account_only_issue_may_be_negative CHECK (kind = 'ISSUE' OR balance >= 0)
);

-- Один счёт каждого вида на владельца. Частичные индексы не требуют
-- дополнительных nullable-полей в физическом ключе для будущих STACK/POT.
CREATE UNIQUE INDEX account_one_issue ON account(kind) WHERE kind = 'ISSUE';
CREATE UNIQUE INDEX account_one_wallet ON account(guest_id) WHERE guest_id IS NOT NULL;
CREATE UNIQUE INDEX account_one_stack ON account(seat_id) WHERE seat_id IS NOT NULL;
CREATE UNIQUE INDEX account_one_pot ON account(hand_id) WHERE hand_id IS NOT NULL;
CREATE INDEX accounts_by_kind ON account(kind);

-- Единственный системный счёт эмиссии создаётся с нулевым балансом.
-- Стартовые фишки гостю выдаст сервис через проводку ISSUE -> WALLET.
INSERT INTO account (kind, balance) VALUES ('ISSUE', 0);

CREATE TABLE transfer (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    command_id uuid NOT NULL REFERENCES command_log(id),
    line_no integer NOT NULL,
    from_account_id uuid NOT NULL REFERENCES account(id),
    to_account_id uuid NOT NULL REFERENCES account(id),
    amount bigint NOT NULL,
    reason text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT transfer_line_positive CHECK (line_no > 0),
    CONSTRAINT transfer_amount_positive CHECK (amount > 0),
    CONSTRAINT transfer_accounts_differ CHECK (from_account_id <> to_account_id),
    CONSTRAINT transfer_reason_not_blank CHECK (btrim(reason) <> ''),
    CONSTRAINT transfer_command_line_unique UNIQUE (command_id, line_no)
);
CREATE INDEX outgoing ON transfer(from_account_id, created_at);
CREATE INDEX incoming ON transfer(to_account_id, created_at);
-- Новый гость получает стартовые фишки ровно один раз: ограничение защищает
-- от гонки двух сервисных попыток выдать стартовый баланс одному кошельку.
CREATE UNIQUE INDEX transfer_one_guest_issue
    ON transfer(to_account_id) WHERE reason = 'GUEST_ISSUE';

-- Приложению не выдаём лишних прав: оно добавляет и читает записи, меняет
-- только баланс счёта и итог команды. UUID генерируется Java-сущностью,
-- поэтому в INSERT перечислены конкретные столбцы сущностей.
-- Бизнес-проверки и вычисление новых балансов выполняет сервис на JDBC.
REVOKE ALL ON guest, guest_session, command_log, account, transfer FROM PUBLIC;
GRANT SELECT ON guest, guest_session, command_log, account, transfer TO poker_app;
GRANT INSERT (id, nickname, created_at) ON guest TO poker_app;
GRANT INSERT (id, guest_id, sid_hash, issued_at, expires_at, revoked_at) ON guest_session TO poker_app;
GRANT INSERT (id, actor_key, request_key, payload_hash, table_id, applied_version, outcome, created_at)
    ON command_log TO poker_app;
GRANT UPDATE (outcome, table_id, applied_version) ON command_log TO poker_app;
GRANT INSERT (id, kind, guest_id, seat_id, hand_id) ON account TO poker_app;
GRANT UPDATE (balance) ON account TO poker_app;
GRANT INSERT (id, command_id, line_no, from_account_id, to_account_id, amount, reason, created_at)
    ON transfer TO poker_app;
