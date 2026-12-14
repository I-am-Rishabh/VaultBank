-- =============================================================================
-- V2: users and refresh tokens (phase 2: auth).
-- The app validates input, but the DB is the last line of defence:
-- uniqueness and formats are enforced here as well, so a bug or a race
-- between two concurrent registrations cannot store bad data.
-- =============================================================================

CREATE TABLE users (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    full_name       VARCHAR(100)  NOT NULL,
    email           VARCHAR(255)  NOT NULL,
    phone           VARCHAR(10)   NOT NULL,
    pan             VARCHAR(10)   NOT NULL,
    date_of_birth   DATE          NOT NULL,
    monthly_income  NUMERIC(19,2) NOT NULL,
    password_hash   VARCHAR(100)  NOT NULL,
    role            VARCHAR(20)   NOT NULL,
    enabled         BOOLEAN       NOT NULL DEFAULT TRUE,
    version         BIGINT        NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT uk_users_email       UNIQUE (email),
    CONSTRAINT uk_users_phone       UNIQUE (phone),
    CONSTRAINT uk_users_pan         UNIQUE (pan),
    CONSTRAINT ck_users_email_lower CHECK (email = lower(email)),
    CONSTRAINT ck_users_pan_format  CHECK (pan ~ '^[A-Z]{5}[0-9]{4}[A-Z]$'),
    CONSTRAINT ck_users_phone       CHECK (phone ~ '^[6-9][0-9]{9}$'),
    CONSTRAINT ck_users_income      CHECK (monthly_income >= 0),
    CONSTRAINT ck_users_role        CHECK (role IN ('CUSTOMER', 'ADMIN'))
);

COMMENT ON COLUMN users.password_hash IS 'BCrypt hash; the raw password is never stored';

-- Refresh tokens are opaque random strings. Only their SHA-256 hash is stored, so a
-- leaked DB dump contains no usable tokens. family_id groups one login session's chain
-- of rotated tokens: replaying an already-rotated token revokes the whole family.
CREATE TABLE refresh_tokens (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash  VARCHAR(64)  NOT NULL,
    family_id   UUID         NOT NULL,
    expires_at  TIMESTAMPTZ  NOT NULL,
    revoked_at  TIMESTAMPTZ,
    ip_address  VARCHAR(45),
    user_agent  VARCHAR(255),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT uk_refresh_tokens_hash UNIQUE (token_hash)
);

CREATE INDEX idx_refresh_tokens_user    ON refresh_tokens (user_id);
CREATE INDEX idx_refresh_tokens_family  ON refresh_tokens (family_id);
CREATE INDEX idx_refresh_tokens_expires ON refresh_tokens (expires_at);
