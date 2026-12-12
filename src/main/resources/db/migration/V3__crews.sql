-- V3: moving crews, and which crew does which move on which day.
CREATE TABLE crew (
  id          uuid PRIMARY KEY,
  name        text NOT NULL UNIQUE,
  size        integer NOT NULL CHECK (size BETWEEN 2 AND 8),
  truck       text NOT NULL,
  active      boolean NOT NULL DEFAULT true,
  created_at  timestamptz NOT NULL DEFAULT now()
);

-- One booking per order (the primary key), and one move per crew per day (the UNIQUE).
-- Two dispatchers who book the same crew for the same day race on this constraint:
-- the second INSERT fails with 23505 and becomes 409 CREW_BUSY, one row stays.
CREATE TABLE crew_booking (
  move_order_id  uuid PRIMARY KEY REFERENCES move_order (id),
  crew_id        uuid NOT NULL REFERENCES crew (id),
  move_date      date NOT NULL,
  CONSTRAINT crew_booking_one_move_per_day UNIQUE (crew_id, move_date)
);
