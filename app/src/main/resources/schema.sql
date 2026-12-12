-- Operational schema. Works on H2 (local) and PostgreSQL (for example Databricks Lakebase).

CREATE TABLE IF NOT EXISTS restaurants (
    id          VARCHAR(40) PRIMARY KEY,
    name        VARCHAR(120) NOT NULL,
    city        VARCHAR(80)  NOT NULL,
    cuisine     VARCHAR(80)  NOT NULL,
    capacity    INTEGER      NOT NULL,
    avg_spend   NUMERIC(10, 2) NOT NULL,
    opens_at    TIME         NOT NULL,
    closes_at   TIME         NOT NULL,
    address     VARCHAR(200),
    phone       VARCHAR(40),
    keywords    VARCHAR(400)
);

CREATE TABLE IF NOT EXISTS reservations (
    id                   VARCHAR(40) PRIMARY KEY,
    restaurant_id        VARCHAR(40)  NOT NULL REFERENCES restaurants (id),
    guest_id             VARCHAR(40)  NOT NULL,
    guest_name           VARCHAR(120) NOT NULL,
    guest_email          VARCHAR(200),
    party_size           INTEGER      NOT NULL,
    reservation_time     TIMESTAMP    NOT NULL,
    status               VARCHAR(20)  NOT NULL,
    channel              VARCHAR(20)  NOT NULL,
    special_requests     VARCHAR(1000),
    risk_score           DOUBLE PRECISION,
    confirmation_message VARCHAR(4000),
    created_at           TIMESTAMP    NOT NULL,
    updated_at           TIMESTAMP    NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_reservations_restaurant_time ON reservations (restaurant_id, reservation_time);
CREATE INDEX IF NOT EXISTS idx_reservations_guest ON reservations (guest_id);

CREATE TABLE IF NOT EXISTS reviews (
    id              VARCHAR(40) PRIMARY KEY,
    restaurant_id   VARCHAR(40)  NOT NULL REFERENCES restaurants (id),
    reservation_id  VARCHAR(40),
    guest_name      VARCHAR(120),
    rating          INTEGER      NOT NULL,
    review_text     VARCHAR(4000) NOT NULL,
    sentiment       VARCHAR(20),
    sentiment_score DOUBLE PRECISION,
    summary         VARCHAR(1000),
    topics          VARCHAR(400),
    analyzed_by     VARCHAR(20),
    created_at      TIMESTAMP    NOT NULL
);

-- Transactional outbox: events wait here until they are shipped to the landing volume.
CREATE TABLE IF NOT EXISTS outbox_events (
    id           VARCHAR(40) PRIMARY KEY,
    stream       VARCHAR(40)   NOT NULL,
    payload      VARCHAR(8000) NOT NULL,
    created_at   TIMESTAMP     NOT NULL,
    published_at TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_outbox_unpublished ON outbox_events (published_at, created_at);

-- Written by the local forecast job (the Databricks job writes its own table of the same shape).
CREATE TABLE IF NOT EXISTS demand_forecast (
    restaurant_id   VARCHAR(40) NOT NULL,
    forecast_date   DATE        NOT NULL,
    expected_covers DOUBLE PRECISION NOT NULL,
    lower_covers    DOUBLE PRECISION NOT NULL,
    upper_covers    DOUBLE PRECISION NOT NULL,
    generated_at    TIMESTAMP   NOT NULL,
    PRIMARY KEY (restaurant_id, forecast_date)
);
