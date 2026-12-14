-- =============================================================================
-- V1: baseline.
-- Schema conventions used by every later migration:
--   * BIGINT identity primary keys
--   * money columns are NUMERIC(19,2), mirroring BigDecimal scale 2 in Java
--   * timestamps are TIMESTAMPTZ, stored in UTC (hibernate.jdbc.time_zone=UTC)
--   * business rules that must never break are also enforced as DB constraints
-- Feature tables arrive in their own phase: V2 auth/users, V3 accounts & ledger, ...
-- =============================================================================

-- Account numbers are generated from a DB sequence rather than random numbers:
-- guaranteed unique without retry loops, and safe across multiple app instances.
-- Starts at a 10-digit value so formatted numbers have a fixed width.
CREATE SEQUENCE account_number_seq
    AS BIGINT
    START WITH 1000000001
    INCREMENT BY 1
    NO CYCLE;
