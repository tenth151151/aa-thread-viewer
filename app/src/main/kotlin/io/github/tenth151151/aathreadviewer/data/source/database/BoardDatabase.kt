package io.github.tenth151151.aathreadviewer.data.source.database

import androidx.room3.AutoMigration
import androidx.room3.Database
import androidx.room3.RoomDatabase

@Database(
    entities = [BoardEntity::class, ReadingPositionEntity::class],
    version = 3,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
abstract class BoardDatabase : RoomDatabase() {
    abstract fun boardDao(): BoardDao

    abstract fun readingPositionDao(): ReadingPositionDao
}
