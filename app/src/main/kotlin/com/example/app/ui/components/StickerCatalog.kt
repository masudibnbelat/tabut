package com.example.app.ui.components

data class StickerPack(val id: String, val name: String, val extension: String, val names: List<String>)

object StickerCatalog {
    val packs = listOf(
        StickerPack("default", "Tabut Faces", "webp", listOf("happy", "laugh", "love", "cool", "wow", "sad", "angry", "sleepy", "cry", "wink", "think", "party", "shy", "kiss", "dizzy", "plead")),
        StickerPack("animated", "Tabut Animated", "webp", listOf("happy", "laugh", "love", "wow", "cry", "angry", "party", "sleepy")),
        StickerPack("cats", "Cats", "webp", listOf("happy", "laugh", "love", "sleepy", "angry", "cry")),
        StickerPack("mice", "Mice", "webp", listOf("happy", "laugh", "love", "wow", "sleepy", "party")),
    )

    fun asset(pack: String, name: String): String {
        val extension = packs.firstOrNull { it.id == pack }?.extension ?: "webp"
        return "file:///android_asset/stickers/$pack/$name.$extension"
    }

    fun reference(pack: String, name: String) = "sticker:$pack:$name"
    fun parse(text: String): Pair<String, String>? {
        val parts = text.split(':')
        if (parts.size != 3 || parts[0] != "sticker") return null
        val pack = packs.firstOrNull { it.id == parts[1] } ?: return null
        if (parts[2] !in pack.names) return null
        return parts[1] to parts[2]
    }
}
