package me.rerere.rikkahub.data.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** v33 exists in two shipped lineages: fork mount preference vs upstream composite index. */
val Migration_33_35 = object : Migration(33, 35) {
    override fun migrate(db: SupportSQLiteDatabase) = reconcileStorageAndMessageIndex(db)
}

internal fun reconcileStorageAndMessageIndex(db: SupportSQLiteDatabase) {
    val columns = mutableSetOf<String>()
    db.query("PRAGMA table_info(`workspaces`)").use { cursor ->
        val name = cursor.getColumnIndexOrThrow("name")
        while (cursor.moveToNext()) columns += cursor.getString(name)
    }
    if ("mount_shared_storage" !in columns) {
        db.execSQL("ALTER TABLE `workspaces` ADD COLUMN `mount_shared_storage` INTEGER NOT NULL DEFAULT 0")
    }
    if ("storage_mounts" !in columns) {
        db.execSQL("ALTER TABLE `workspaces` ADD COLUMN `storage_mounts` TEXT NOT NULL DEFAULT '[]'")
    }
    db.execSQL("CREATE INDEX IF NOT EXISTS `index_message_node_conversation_id_node_index` ON `message_node` (`conversation_id`, `node_index`)")
    db.execSQL("DROP INDEX IF EXISTS `index_message_node_conversation_id`")
}
