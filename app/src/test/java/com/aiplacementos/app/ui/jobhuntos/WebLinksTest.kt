package com.aiplacementos.app.ui.jobhuntos

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The one rule for what Job Hunt OS will open or save as a link. */
class WebLinksTest {

    @Test
    fun `absolute web addresses with a host are links`() {
        listOf(
            "https://meet.example.com/abc-defg-hij",
            "HTTPS://Acme.dev/jobs/1?ref=board#apply",
            "http://careers.example.org",
            "https://teams.example.com/l/meetup-join/19%3ameeting?context={\"Tid\":\"x\"}|y",
            "https://user@example.com:8443/path",
            "  https://acme.dev/jobs/1  ",
        ).forEach { assertTrue(it, WebLinks.isWebLink(it)) }
    }

    @Test
    fun `anything that is not a web address is never a link`() {
        listOf(
            null,
            "",
            "   ",
            "javascript:alert(1)",
            "intent://scan/#Intent;scheme=zxing;end",
            "file:///sdcard/notes.txt",
            "content://contacts/people/1",
            "data:text/html,<script>alert(1)</script>",
            "ftp://files.example.com",
            "https://",
            "https:///path-without-host",
            "://example.com",
            "www.example.com",
            "Floor 3, 12 Park Street",
            "https://exa mple.com",
            "https://example.com/\nhttps://other.example",
        ).forEach { assertFalse(it.toString(), WebLinks.isWebLink(it)) }
    }
}
