package com.example.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StickerCatalogTest {
    @Test fun roundTripsBundledStickerReferences() {
        val reference = StickerCatalog.reference("cats", "happy")
        assertEquals("sticker:cats:happy", reference)
        assertEquals("cats" to "happy", StickerCatalog.parse(reference))
    }

    @Test fun rejectsUnknownStickers() {
        assertNull(StickerCatalog.parse("sticker:unknown:happy"))
        assertNull(StickerCatalog.parse("sticker:cats:not-a-sticker"))
        assertNull(StickerCatalog.parse("ordinary message"))
    }
}
