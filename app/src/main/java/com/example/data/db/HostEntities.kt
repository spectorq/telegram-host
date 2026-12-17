package com.example.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.TypeConverter
import androidx.room.Update
import com.example.core.model.AiChatRole
import com.example.core.model.EngineMode
import com.example.core.model.PatchStatus
import kotlinx.coroutines.flow.Flow

class TeleMTypeConverters {
    @TypeConverter
    fun fromEngineMode(value: EngineMode): String = value.name

    @TypeConverter
    fun toEngineMode(raw: String): EngineMode =
        runCatching { EngineMode.valueOf(raw) }.getOrDefault(EngineMode.EMBEDDED_PYTHON)

    @TypeConverter
    fun fromAiRole(value: AiChatRole): String = value.name

    @TypeConverter
    fun toAiRole(raw: String): AiChatRole =
        runCatching { AiChatRole.valueOf(raw) }.getOrDefault(AiChatRole.ASSISTANT)

    @TypeConverter
    fun fromPatchStatus(value: PatchStatus): String = value.name

    @TypeConverter
    fun toPatchStatus(raw: String): PatchStatus =
        runCatching { PatchStatus.valueOf(raw) }.getOrDefault(PatchStatus.PENDING)
}

@Entity(tableName = "bot_profiles")
data class BotProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val projectDir: String,
    val entryFile: String,
    val arguments: String = "",
    val engineMode: EngineMode = EngineMode.EMBEDDED_PYTHON,
    val autoRestart: Boolean = true,
    val envVarsJson: String = "{}",
    val lastRunAt: Long = 0L,
    val totalRestarts: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "ai_chat_sessions")
data class AiChatSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val botProfileId: Long?,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "ai_chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = AiChatSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class AiChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val role: AiChatRole,
    val content: String,
    val attachmentPath: String = "",
    val patchPayloadJson: String = "",
    val patchStatus: PatchStatus = PatchStatus.PENDING,
    val timestampMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "recent_events")
data class RecentEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val tone: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Dao
interface BotProfileDao {
    @Query("SELECT * FROM bot_profiles ORDER BY lastRunAt DESC, createdAt DESC")
    fun observeAll(): Flow<List<BotProfileEntity>>

    @Query("SELECT * FROM bot_profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): BotProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: BotProfileEntity): Long

    @Update
    suspend fun update(entity: BotProfileEntity)

    @Query("DELETE FROM bot_profiles WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE bot_profiles SET lastRunAt = :timestamp WHERE id = :id")
    suspend fun updateLastRun(id: Long, timestamp: Long)

    @Query("UPDATE bot_profiles SET totalRestarts = totalRestarts + 1 WHERE id = :id")
    suspend fun incrementRestarts(id: Long)
}

@Dao
interface AiChatDao {
    @Query("SELECT * FROM ai_chat_sessions ORDER BY updatedAt DESC")
    fun observeSessions(): Flow<List<AiChatSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: AiChatSessionEntity): Long

    @Query("UPDATE ai_chat_sessions SET updatedAt = :updatedAt, title = :title WHERE id = :sessionId")
    suspend fun updateSessionMeta(sessionId: Long, title: String, updatedAt: Long)

    @Query("DELETE FROM ai_chat_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: Long)

    @Query("SELECT * FROM ai_chat_messages WHERE sessionId = :sessionId ORDER BY timestampMillis ASC, id ASC")
    fun observeMessages(sessionId: Long): Flow<List<AiChatMessageEntity>>

    @Query("SELECT * FROM ai_chat_messages WHERE sessionId = :sessionId ORDER BY timestampMillis ASC, id ASC")
    suspend fun getMessagesOnce(sessionId: Long): List<AiChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: AiChatMessageEntity): Long

    @Query("UPDATE ai_chat_messages SET patchStatus = :status WHERE id = :messageId")
    suspend fun updatePatchStatus(messageId: Long, status: PatchStatus)
}

@Dao
interface RecentEventDao {
    @Query("SELECT * FROM recent_events ORDER BY createdAtMillis DESC LIMIT 20")
    fun observeRecent(): Flow<List<RecentEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: RecentEventEntity)

    @Query("DELETE FROM recent_events WHERE id NOT IN (SELECT id FROM recent_events ORDER BY createdAtMillis DESC LIMIT :keep)")
    suspend fun trimOld(keep: Int)
}
