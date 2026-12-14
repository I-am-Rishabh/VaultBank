-- =============================================================================
-- V3: seed the first ADMIN. Registration only ever creates CUSTOMERs, so the
-- first admin has to come from a migration.
-- The password hash is a Flyway placeholder taken from ADMIN_PASSWORD_HASH.
-- The demo default (password: Admin@123) lives in application.yml; for any real
-- deployment, override the env var with your own BCrypt hash.
-- =============================================================================

INSERT INTO users (full_name, email, phone, pan, date_of_birth, monthly_income, password_hash, role)
VALUES ('VaultBank Admin',
        'admin@vaultbank.com',
        '9000000000',
        'VBADM0001A',
        DATE '1985-01-01',
        0.00,
        '${admin_password_hash}',
        'ADMIN');
