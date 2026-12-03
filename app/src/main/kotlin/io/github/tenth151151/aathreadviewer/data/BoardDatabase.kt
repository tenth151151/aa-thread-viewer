package io.github.tenth151151.aathreadviewer.data

import androidx.room3.Database
import androidx.room3.RoomDatabase

@Database(entities = [BoardEntity::class], version = 1)
abstract class BoardDatabase : RoomDatabase() {
    abstract fun boardDao(): BoardDao
}
