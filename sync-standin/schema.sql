CREATE TABLE IF NOT EXISTS setups (
  uid TEXT PRIMARY KEY,
  revision INTEGER NOT NULL,
  saved_at TEXT NOT NULL,
  device TEXT NOT NULL,
  device_id TEXT NOT NULL,
  data BLOB NOT NULL,
  save_day TEXT NOT NULL,
  saves_today INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS previous_setups (
  uid TEXT PRIMARY KEY,
  revision INTEGER NOT NULL,
  saved_at TEXT NOT NULL,
  device TEXT NOT NULL,
  device_id TEXT NOT NULL,
  data BLOB NOT NULL
);
