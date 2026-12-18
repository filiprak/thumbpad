package com.thumbpad.android

import com.thumbpad.android.shortcuts.Favicons
import org.junit.Assert.assertEquals
import org.junit.Test

class FaviconsTest {
    @Test
    fun `page icons come largest first, then favicon ico`() {
        val html = """
            <html><head>
            <link rel="icon" href="/small.png" sizes="16x16">
            <LINK REL='shortcut icon' HREF='img/fav.ico'>
            <link href="https://cdn.example.com/touch.png" rel="apple-touch-icon">
            <link rel="icon" type="image/svg+xml" href="/logo.svg">
            <link rel="icon" sizes="32x32 64x64" href="/big.png?v=1&amp;x=2">
            <link rel="stylesheet" href="/style.css">
            <link rel="icon" href="javascript:alert(1)">
            </head></html>
        """.trimIndent()
        assertEquals(
            listOf(
                "https://cdn.example.com/touch.png",
                "https://example.com/big.png?v=1&x=2",
                "https://example.com/small.png",
                "https://example.com/news/img/fav.ico",
                "https://example.com/favicon.ico",
            ),
            Favicons.candidates("https://example.com/news/today", html),
        )
    }

    @Test
    fun `a page without icon links falls back to favicon ico`() {
        assertEquals(listOf("https://example.com/favicon.ico"), Favicons.candidates("https://example.com/a?b=c", ""))
    }
}
