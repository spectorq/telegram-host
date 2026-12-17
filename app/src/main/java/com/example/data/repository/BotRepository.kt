package com.example.data.repository

import com.example.core.model.AiChatRole
import com.example.core.model.EventTone
import com.example.core.model.PatchStatus
import com.example.data.db.AiChatDao
import com.example.data.db.AiChatMessageEntity
import com.example.data.db.AiChatSessionEntity
import com.example.data.db.BotProfileDao
import com.example.data.db.BotProfileEntity
import com.example.data.db.RecentEventDao
import com.example.data.db.RecentEventEntity
import kotlinx.coroutines.flow.Flow

class BotRepository(
    private val botProfileDao: BotProfileDao,
    private val aiChatDao: AiChatDao,
    private val recentEventDao: RecentEventDao
) {
    val botsFlow: Flow<List<BotProfileEntity>> = botProfileDao.observeAll()
    val recentEventsFlow: Flow<List<RecentEventEntity>> = recentEventDao.observeRecent()
    val chatSessionsFlow: Flow<List<AiChatSessionEntity>> = aiChatDao.observeSessions()

    suspend fun getBot(id: Long): BotProfileEntity? = botProfileDao.getById(id)

    suspend fun saveBot(profile: BotProfileEntity): Long = botProfileDao.upsert(profile)

    suspend fun deleteBot(id: Long) = botProfileDao.deleteById(id)

    suspend fun logEvent(title: String, tone: EventTone) {
        recentEventDao.insert(RecentEventEntity(title = title, tone = tone.name))
        recentEventDao.trimOld(40)
    }

    fun observeMessages(sessionId: Long): Flow<List<AiChatMessageEntity>> =
        aiChatDao.observeMessages(sessionId)

    suspend fun getMessagesOnce(sessionId: Long): List<AiChatMessageEntity> =
        aiChatDao.getMessagesOnce(sessionId)

    suspend fun createSession(botProfileId: Long?, title: String): Long {
        return aiChatDao.insertSession(
            AiChatSessionEntity(
                botProfileId = botProfileId,
                title = title
            )
        )
    }

    suspend fun deleteSession(sessionId: Long) = aiChatDao.deleteSession(sessionId)

    suspend fun updateSessionTitle(sessionId: Long, title: String) {
        aiChatDao.updateSessionMeta(sessionId, title, System.currentTimeMillis())
    }

    suspend fun addMessage(
        sessionId: Long,
        role: AiChatRole,
        content: String,
        attachmentPath: String = "",
        patchPayloadJson: String = "",
        patchStatus: PatchStatus = PatchStatus.PENDING
    ): Long {
        return aiChatDao.insertMessage(
            AiChatMessageEntity(
                sessionId = sessionId,
                role = role,
                content = content,
                attachmentPath = attachmentPath,
                patchPayloadJson = patchPayloadJson,
                patchStatus = patchStatus
            )
        )
    }

    suspend fun updatePatchStatus(messageId: Long, status: PatchStatus) {
        aiChatDao.updatePatchStatus(messageId, status)
    }
}
