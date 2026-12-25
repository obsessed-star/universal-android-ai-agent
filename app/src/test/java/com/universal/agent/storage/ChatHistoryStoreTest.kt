package com.universal.agent.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatHistoryStoreTest {
    @Test fun roundTripsThreadsMessagesAndDetails() {
        val sample = listOf(
            ChatThread(
                id = "t1",
                title = "Chrome and battery",
                updatedAt = 2000L,
                messages = listOf(
                    ChatMessage("m1", "user", "Open Chrome and check battery", timestamp = 1900L),
                    ChatMessage(
                        id = "m2",
                        role = "assistant",
                        text = "Chrome'u açtım, pil seviyen şu an %94.",
                        status = "Verified",
                        details = listOf("19:00:01  Task started", "19:00:09  Battery at 94%"),
                        timestamp = 2000L
                    )
                )
            )
        )
        val encoded = ChatHistoryStore.encodeThreads(sample)
        val decoded = ChatHistoryStore.decodeThreads(encoded)
        assertEquals(1, decoded.size)
        assertEquals("t1", decoded[0].id)
        assertEquals("Chrome and battery", decoded[0].title)
        assertEquals(2, decoded[0].messages.size)
        assertEquals("Verified", decoded[0].messages[1].status)
        assertEquals(2, decoded[0].messages[1].details.size)
        assertEquals("Chrome'u açtım, pil seviyen şu an %94.", decoded[0].messages[1].text)
    }

    @Test fun failsOpenOnEmptyAndCorruptJson() {
        assertTrue(ChatHistoryStore.decodeThreads("").isEmpty())
        assertTrue(ChatHistoryStore.decodeThreads("not-valid-json").isEmpty())
        assertTrue(ChatHistoryStore.decodeThreads("""[{"no_id":true}]""").isEmpty())
    }
}
