package io.github.tenth151151.aathreadviewer.data

import androidx.room3.AutoMigration
import androidx.room3.Database
import androidx.room3.RoomDatabase

@Database(
    entities = [BoardEntity::class, ReadingPositionEntity::class],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class BoardDatabase : RoomDatabase() {
    abstract fun boardDao(): BoardDao

    abstract fun readingPositionDao(): ReadingPositionDao
}
