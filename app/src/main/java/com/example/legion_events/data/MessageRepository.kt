/*
 * MessageRepository.kt
 *
 * Purpose: Define private entrant–owner chat access independently of announcements; either side can start it.
 * Role: Data contract in MVC; controllers depend on this interface instead of Firebase.
 * Outstanding issues: None.
 */
package com.example.legion_events.data

import com.example.legion_events.model.Reservation
import com.example.legion_events.model.Conversation
import com.example.legion_events.model.ChatMessage
import kotlinx.coroutines.flow.Flow

/**
 * A private thread with optional current campsite label and the viewing participant's UID.
 * @property conversation Stored membership and preview.
 * @property campsiteName Current campsite name, or null when unavailable.
 * @property myId Authenticated participant; used to distinguish sent messages in the view.
 */
data class ConversationSummary(val conversation: Conversation, val campsiteName: String?, val myId: String)

/** Uses only the authenticated identity; UIs never choose the sender or recipient UID. */
interface MessageRepository {
    /** Observes conversations where the current user is either the entrant or the owner. */
    fun observeConversations(): Flow<List<ConversationSummary>>
    /** Opens one stable entrant–owner thread for an active campsite, reusing it on retry. */
    suspend fun startConversation(campsiteId: String): String
    /**
     * Lets a campsite owner open the thread with an entrant reserving their campsite (US 02.12.01).
     * Reuses the entrant's thread for that campsite if one exists.
     * @param reservation A requested or confirmed booking at one of the signed-in owner's campsites.
     * @return The conversation ID.
     * @throws IllegalStateException If the booking is not the owner's, or is no longer requested or confirmed.
     */
    suspend fun startOwnerConversation(reservation: Reservation): String =
        throw UnsupportedOperationException("Owner messaging is not available here.")
    /** Reads a participant-owned thread, or null when absent or inaccessible. */
    suspend fun getConversation(conversationId: String): ConversationSummary?
    /** Observes only this participant's selected thread, in chronological order. */
    fun observeMessages(conversationId: String): Flow<List<ChatMessage>>
    /** Atomically sends text and updates the preview; reuse messageId to retry an uncertain send. */
    suspend fun send(conversationId: String, messageId: String, text: String)
}
