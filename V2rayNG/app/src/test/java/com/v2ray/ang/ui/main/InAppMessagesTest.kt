package com.v2ray.ang.ui.main

import com.v2ray.ang.dto.AppMessage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class InAppMessagesTest {

    private fun banner(
        id: String,
        dismissible: Boolean = true,
        body: String = "text",
        updatedAt: Long = 0
    ) = AppMessage(id = id, body = body, dismissible = dismissible, updatedAt = updatedAt)

    @Test
    fun `a closed banner stays hidden`() {
        val visible = visibleInAppMessages(listOf(banner("a"), banner("b")), setOf("a@0"))
        assertEquals(listOf("b"), visible.map { it.id })
    }

    @Test
    fun `editing a closed message shows it again`() {
        val edited = banner("a", updatedAt = 99)
        val visible = visibleInAppMessages(listOf(edited), setOf("a@0"))
        assertEquals(listOf("a"), visible.map { it.id })
    }

    @Test
    fun `a pinned banner ignores an old dismissal`() {
        val visible = visibleInAppMessages(
            listOf(banner("pinned", dismissible = false)),
            setOf("pinned@0")
        )
        assertEquals(listOf("pinned"), visible.map { it.id })
    }

    @Test
    fun `a banner without an id or text is dropped`() {
        val visible = visibleInAppMessages(
            listOf(banner("", body = "text"), banner("no-body", body = " ")),
            emptySet()
        )
        assertEquals(emptyList<String>(), visible.map { it.id })
    }

    @Test
    fun `a pop-up message is not drawn as a banner`() {
        val messages = listOf(
            AppMessage(id = "b", body = "banner"),
            AppMessage(id = "d", body = "popup", placement = "dialog")
        )
        assertEquals(listOf("b"), bannerMessages(messages).map { it.id })
        assertEquals(listOf("d"), dialogMessages(messages).map { it.id })
    }
}
