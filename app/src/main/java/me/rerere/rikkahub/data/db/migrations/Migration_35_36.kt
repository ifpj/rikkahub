package me.rerere.rikkahub.data.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** v35 was shipped by both upstream (preview) and this fork (primary storage switch). */
val Migration_35_36 = object : Migration(35, 36) {
    override fun migrate(db: SupportSQLiteDatabase) {
        reconcileStorageAndMessageIndex(db)
        addConversationPreviews(db)
    }
}
