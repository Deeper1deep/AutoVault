package com.deeper.autovault.data

/** Guesses the type of a recovered file from its first bytes. */
object MediaSniffer {
    class Type(val kind: MediaKind, val mimeType: String, val extension: String)

    const val HEADER_BYTES = 16

    fun sniff(header: ByteArray): Type {
        fun at(offset: Int, text: String) = header.size >= offset + text.length &&
            text.indices.all { header[offset + it] == text[it].code.toByte() }

        return when {
            at(0, "\u00ff\u00d8\u00ff") -> Type(MediaKind.IMAGE, "image/jpeg", "jpg")
            at(0, "\u0089PNG") -> Type(MediaKind.IMAGE, "image/png", "png")
            at(0, "GIF8") -> Type(MediaKind.IMAGE, "image/gif", "gif")
            at(0, "RIFF") && at(8, "WEBP") -> Type(MediaKind.IMAGE, "image/webp", "webp")
            at(4, "ftyphei") || at(4, "ftypmif1") -> Type(MediaKind.IMAGE, "image/heic", "heic")
            at(4, "ftypavif") -> Type(MediaKind.IMAGE, "image/avif", "avif")
            at(4, "ftypqt") -> Type(MediaKind.VIDEO, "video/quicktime", "mov")
            at(4, "ftyp") -> Type(MediaKind.VIDEO, "video/mp4", "mp4")
            at(0, "\u001aE\u00df\u00a3") -> Type(MediaKind.VIDEO, "video/x-matroska", "mkv")
            // Unknown: still kept, and still restorable by renaming.
            else -> Type(MediaKind.IMAGE, "image/jpeg", "jpg")
        }
    }
}
