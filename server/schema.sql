-- One row per account. The server only ever holds ciphertext and a hash: it cannot read anyone's data.
CREATE TABLE IF NOT EXISTS accounts (
  id          TEXT PRIMARY KEY,          -- hash of the username, computed on the phone
  auth_hash   TEXT NOT NULL,             -- SHA-256 of the login proof the phone sends
  wrapped_key TEXT NOT NULL,             -- the data key, locked with the password-derived key
  blob        TEXT NOT NULL,             -- the encrypted data
  version     INTEGER NOT NULL,
  fails       INTEGER NOT NULL DEFAULT 0,
  lock_until  INTEGER NOT NULL DEFAULT 0,
  updated_at  INTEGER NOT NULL
);
