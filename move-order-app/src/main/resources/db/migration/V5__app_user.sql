-- V5: staff who may log in. The password is a BCrypt hash ({bcrypt}$2a$10$...), never the text.
-- The dev profile still has its two classroom users in memory (application-dev.yaml); they are
-- never written here, so prod never ships them.
CREATE TABLE app_user (
  username       text PRIMARY KEY CHECK (username ~ '^[a-z][a-z0-9._-]{2,31}$'),
  password_hash  text NOT NULL,
  role           text NOT NULL CHECK (role IN ('DISPATCHER', 'MANAGER')),
  enabled        boolean NOT NULL DEFAULT true,
  created_by     text NOT NULL,
  created_at     timestamptz NOT NULL DEFAULT now()
);
