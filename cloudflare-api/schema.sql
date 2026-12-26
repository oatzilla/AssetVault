-- AssetVault Zero-Knowledge E2EE Schema (Cloudflare D1)
-- All sensitive fields are encrypted client-side with AES-256-GCM before upload.

CREATE TABLE IF NOT EXISTS vault_meta (
  id TEXT PRIMARY KEY,
  salt_b64 TEXT NOT NULL,
  verifier_b64 TEXT NOT NULL,
  kdf_iterations INTEGER NOT NULL DEFAULT 120000,
  updated_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS vault_records (
  id TEXT PRIMARY KEY,
  entity_type TEXT NOT NULL,
  ciphertext_b64 TEXT NOT NULL,
  iv_b64 TEXT NOT NULL,
  version INTEGER NOT NULL DEFAULT 1,
  deleted INTEGER NOT NULL DEFAULT 0,
  device_id TEXT NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_vault_records_updated ON vault_records(updated_at);
CREATE INDEX IF NOT EXISTS idx_vault_records_type ON vault_records(entity_type, deleted);

CREATE TABLE IF NOT EXISTS vault_blobs (
  id TEXT PRIMARY KEY,
  mime_type TEXT NOT NULL,
  ciphertext_b64 TEXT NOT NULL,
  iv_b64 TEXT NOT NULL,
  size_bytes INTEGER NOT NULL,
  sha256 TEXT NOT NULL,
  deleted INTEGER NOT NULL DEFAULT 0,
  updated_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_vault_blobs_updated ON vault_blobs(updated_at);
