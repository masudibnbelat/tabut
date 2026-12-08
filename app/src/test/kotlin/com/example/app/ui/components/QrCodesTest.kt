package com.example.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QrCodesTest {
    @Test fun parsesTabutUserLinksOnly() {
        assertEquals("alice", QrCodes.parseUser("tabut://user/alice"))
        assertEquals("alice", QrCodes.parseUser("https://tabut.onrender.com/invite/alice"))
        assertNull(QrCodes.parseUser("unknown://user/alice"))
        assertNull(QrCodes.parseUser("random text"))
    }

    @Test fun parsesShareLinks() {
        val link = "tabut://share/room_123?p=secret"
        assertEquals(link, QrCodes.parseShareLink(link))
        assertNull(QrCodes.parseShareLink("tabut://share/room_123"))
    }

    @Test fun parsesTabutGroupInvitesOnly() {
        assertEquals("AbC123", QrCodes.parseGroupInvite("tabut://group-invite/AbC123"))
        assertEquals("AbC123", QrCodes.parseGroupInvite("https://tabut.onrender.com/invite-group/AbC123"))
        assertNull(QrCodes.parseGroupInvite("tabut://user/alice"))
    }
}
