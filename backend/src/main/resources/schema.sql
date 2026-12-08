CREATE TABLE IF NOT EXISTS events (
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(150) NOT NULL,
    event_date  TIMESTAMPTZ  NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL
);

CREATE TABLE IF NOT EXISTS seats (
    id            BIGSERIAL      PRIMARY KEY,
    event_id      BIGINT         NOT NULL REFERENCES events(id) ON DELETE CASCADE,
    seat_number   VARCHAR(10)    NOT NULL,
    price         NUMERIC(10, 2) NOT NULL,
    status        VARCHAR(20)    NOT NULL,
    locked_by     VARCHAR(100),
    locked_until  TIMESTAMPTZ,
    version       BIGINT         NOT NULL DEFAULT 0,
    CONSTRAINT uq_seats_event_seat_number UNIQUE (event_id, seat_number)
);

CREATE INDEX IF NOT EXISTS idx_seats_status_locked_until
    ON seats (status, locked_until);

CREATE TABLE IF NOT EXISTS bookings (
    id                       BIGSERIAL    PRIMARY KEY,
    seat_id                  BIGINT       NOT NULL REFERENCES seats(id) ON DELETE CASCADE,
    user_id                  VARCHAR(100) NOT NULL,
    status                   VARCHAR(20)  NOT NULL,
    idempotency_key          VARCHAR(100) NOT NULL UNIQUE,
    confirm_idempotency_key  VARCHAR(100) UNIQUE,
    created_at               TIMESTAMPTZ  NOT NULL,
    confirmed_at             TIMESTAMPTZ
);

ALTER TABLE bookings
    ADD COLUMN IF NOT EXISTS confirm_idempotency_key VARCHAR(100);

CREATE UNIQUE INDEX IF NOT EXISTS uq_bookings_confirm_idempotency_key
    ON bookings (confirm_idempotency_key);

CREATE INDEX IF NOT EXISTS idx_bookings_seat_id
    ON bookings (seat_id);
