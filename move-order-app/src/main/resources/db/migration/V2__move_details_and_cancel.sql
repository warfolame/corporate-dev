-- V2: what the move is (customer, addresses, size) and its price, plus the fifth status CANCELLED.
-- Expand only: every new column is nullable, so a row written by API v1 (number + title only)
-- stays valid and v1 keeps working. Nothing is renamed or dropped.
ALTER TABLE move_order
  ADD COLUMN customer_name  text,
  ADD COLUMN customer_phone text,
  ADD COLUMN from_address   text,
  ADD COLUMN to_address     text,
  ADD COLUMN rooms          integer,
  ADD COLUMN distance_km    integer,
  ADD COLUMN floor          integer,
  ADD COLUMN has_elevator   boolean,
  ADD COLUMN price_kzt      bigint,
  ADD COLUMN deposit_kzt    bigint,
  ADD COLUMN cancel_reason  text,
  ADD COLUMN updated_at     timestamptz NOT NULL DEFAULT now(),
  ADD CONSTRAINT move_order_rooms_range    CHECK (rooms BETWEEN 1 AND 10),
  ADD CONSTRAINT move_order_distance_range CHECK (distance_km BETWEEN 0 AND 2000),
  ADD CONSTRAINT move_order_floor_range    CHECK (floor BETWEEN 1 AND 40),
  ADD CONSTRAINT move_order_price_positive CHECK (price_kzt > 0 AND deposit_kzt >= 0);

-- a CHECK cannot be altered in place: drop it and add it again with CANCELLED
ALTER TABLE move_order DROP CONSTRAINT move_order_status_known;
ALTER TABLE move_order ADD CONSTRAINT move_order_status_known
  CHECK (status IN ('REQUESTED', 'SCHEDULED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED'));

-- a cancelled order says why
ALTER TABLE move_order ADD CONSTRAINT move_order_cancel_has_reason
  CHECK (status <> 'CANCELLED' OR cancel_reason IS NOT NULL);

-- the orders list: filter by status, newest first
CREATE INDEX move_order_status_created ON move_order (status, created_at DESC);
