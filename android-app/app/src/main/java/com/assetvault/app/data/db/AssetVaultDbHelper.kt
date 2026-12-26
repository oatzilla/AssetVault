package com.assetvault.app.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Production SQLite + FTS5 local database (Offline-First Source of Truth).
 */
class AssetVaultDbHelper(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    companion object {
        const val DB_NAME = "assetvault.db"
        const val DB_VERSION = 2
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE assets (
                id TEXT PRIMARY KEY,
                parent_asset_id TEXT,
                type TEXT NOT NULL,
                name TEXT NOT NULL,
                subtitle TEXT NOT NULL DEFAULT '',
                purchase_date INTEGER,
                purchase_price REAL NOT NULL DEFAULT 0,
                warranty_end_date INTEGER,
                current_odometer INTEGER NOT NULL DEFAULT 0,
                notes TEXT NOT NULL DEFAULT '',
                is_archived INTEGER NOT NULL DEFAULT 0,
                deleted INTEGER NOT NULL DEFAULT 0,
                version INTEGER NOT NULL DEFAULT 1,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE asset_specs (
                id TEXT PRIMARY KEY,
                asset_id TEXT NOT NULL,
                spec_key TEXT NOT NULL,
                spec_value TEXT NOT NULL,
                category TEXT NOT NULL DEFAULT 'ทั่วไป',
                deleted INTEGER NOT NULL DEFAULT 0,
                version INTEGER NOT NULL DEFAULT 1,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE reminder_rules (
                id TEXT PRIMARY KEY,
                asset_id TEXT NOT NULL,
                title TEXT NOT NULL,
                trigger_type TEXT NOT NULL DEFAULT 'DATE_ONLY',
                interval_months INTEGER NOT NULL DEFAULT 0,
                interval_km INTEGER NOT NULL DEFAULT 0,
                next_due_date INTEGER,
                next_due_odometer INTEGER,
                alert_days_before TEXT NOT NULL DEFAULT '60,30,7,1',
                is_active INTEGER NOT NULL DEFAULT 1,
                deleted INTEGER NOT NULL DEFAULT 0,
                version INTEGER NOT NULL DEFAULT 1,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE service_logs (
                id TEXT PRIMARY KEY,
                asset_id TEXT NOT NULL,
                reminder_rule_id TEXT,
                tech_id TEXT,
                title TEXT NOT NULL,
                category TEXT NOT NULL DEFAULT 'MAINTENANCE',
                performed_date INTEGER NOT NULL,
                odometer_at_service INTEGER,
                fuel_liters REAL,
                energy_unit TEXT NOT NULL DEFAULT 'LITER',
                is_full_tank INTEGER NOT NULL DEFAULT 1,
                cost_amount REAL NOT NULL DEFAULT 0,
                notes TEXT NOT NULL DEFAULT '',
                deleted INTEGER NOT NULL DEFAULT 0,
                version INTEGER NOT NULL DEFAULT 1,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE card_items (
                id TEXT PRIMARY KEY,
                asset_id TEXT,
                card_type TEXT NOT NULL,
                title TEXT NOT NULL,
                issuer TEXT NOT NULL DEFAULT '',
                holder_name TEXT NOT NULL DEFAULT '',
                card_number TEXT NOT NULL DEFAULT '',
                last4 TEXT NOT NULL DEFAULT '',
                issue_date INTEGER,
                expiry_date INTEGER,
                alert_days_before TEXT NOT NULL DEFAULT '60,30,7,1',
                front_image_path TEXT,
                back_image_path TEXT,
                ocr_raw_text TEXT NOT NULL DEFAULT '',
                notes TEXT NOT NULL DEFAULT '',
                deleted INTEGER NOT NULL DEFAULT 0,
                version INTEGER NOT NULL DEFAULT 1,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE contact_techs (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                specialty TEXT NOT NULL,
                phone TEXT NOT NULL DEFAULT '',
                line_id TEXT NOT NULL DEFAULT '',
                notes TEXT NOT NULL DEFAULT '',
                deleted INTEGER NOT NULL DEFAULT 0,
                version INTEGER NOT NULL DEFAULT 1,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE attachments (
                id TEXT PRIMARY KEY,
                asset_id TEXT,
                service_log_id TEXT,
                card_id TEXT,
                file_path TEXT NOT NULL,
                mime_type TEXT NOT NULL,
                label TEXT NOT NULL,
                ocr_text TEXT NOT NULL DEFAULT '',
                is_protected INTEGER NOT NULL DEFAULT 0,
                size_bytes INTEGER NOT NULL DEFAULT 0,
                deleted INTEGER NOT NULL DEFAULT 0,
                version INTEGER NOT NULL DEFAULT 1,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE sync_meta (
                k TEXT PRIMARY KEY,
                v TEXT NOT NULL
            )
            """.trimIndent()
        )

        // FTS4/FTS5 full-text search index (FTS4 universally available across all Android SQLite builds)
        db.execSQL(
            """
            CREATE VIRTUAL TABLE vault_fts USING fts4(
                entity_id,
                entity_type,
                title,
                body
            )
            """.trimIndent()
        )

        db.execSQL("CREATE INDEX idx_specs_asset ON asset_specs(asset_id)")
        db.execSQL("CREATE INDEX idx_reminders_asset ON reminder_rules(asset_id)")
        db.execSQL("CREATE INDEX idx_logs_asset ON service_logs(asset_id)")
        db.execSQL("CREATE INDEX idx_attach_asset ON attachments(asset_id)")
        db.execSQL("CREATE INDEX idx_cards_expiry ON card_items(expiry_date)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            runCatching {
                db.execSQL("ALTER TABLE service_logs ADD COLUMN energy_unit TEXT NOT NULL DEFAULT 'LITER'")
            }
            runCatching {
                db.execSQL("ALTER TABLE service_logs ADD COLUMN is_full_tank INTEGER NOT NULL DEFAULT 1")
            }
        }
    }
}
