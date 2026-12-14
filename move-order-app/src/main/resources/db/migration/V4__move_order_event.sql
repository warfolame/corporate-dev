-- V4: the history of an order. One row per thing that happened, never updated, never deleted
-- by the application. actor is the token's sub; correlation_id ties the row to the request log.
CREATE TABLE move_order_event (
  id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  move_order_id   uuid NOT NULL REFERENCES move_order (id),
  type            text NOT NULL CHECK (type IN
                    ('CREATED', 'DEPOSIT_PAID', 'SCHEDULED', 'STARTED', 'COMPLETED', 'CANCELLED')),
  status          text NOT NULL,
  actor           text NOT NULL,
  note            text,
  correlation_id  text,
  at              timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX move_order_event_by_order ON move_order_event (move_order_id, id);
