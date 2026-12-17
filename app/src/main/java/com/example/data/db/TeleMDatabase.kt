package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        BotProfileEntity::class,
        AiChatSessionEntity::class,
        AiChatMessageEntity::class,
        RecentEventEntity::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(TeleMTypeConverters::class)
abstract class TeleMDatabase : RoomDatabase() {
    abstract fun botProfileDao(): BotProfileDao
    abstract fun aiChatDao(): AiChatDao
    abstract fun recentEventDao(): RecentEventDao

    companion object {
        @Volatile
        private var INSTANCE: TeleMDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE ai_chat_messages ADD COLUMN attachmentPath TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        fun getInstance(context: Context): TeleMDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TeleMDatabase::class.java,
                    "telem_host.db"
                ).addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
