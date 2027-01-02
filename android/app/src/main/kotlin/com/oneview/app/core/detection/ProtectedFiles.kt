package com.oneview.app.core.detection

/**
 * Recognises files that their seller locked to one account or app. ONEVIEW never tries to get
 * around such a lock; it only says what the file is and which app can open it.
 */
object ProtectedFiles {

    /** An explanation for the person, or null when the start of the file shows no lock. */
    fun reason(head: ByteArray, extension: String): String? {
        val text = String(head, Charsets.ISO_8859_1)
        return when {
            text.startsWith("\u00EADRMION") || (extension in setOf("kfx", "azw8") && "DRMION" in text) -> "This Kindle book is copy-protected. Only Amazon's Kindle app, signed in to the account that bought it, can open it."
            extension == "acsm" || ("<fulfillmentToken" in text && "adobe.com/adept" in text) -> "This is an Adobe download ticket, not the book itself. Open it with Adobe Digital Editions or your library's app to get the book."
            text.startsWith("TPZ") -> "This Kindle book (Topaz) is made for Amazon's Kindle app and can only be opened there."
            text.startsWith("PK") && "META-INF/rights.xml" in text -> "This book is copy-protected by Adobe. Open it with Adobe Digital Editions or the app of the shop you bought it from."
            text.startsWith("PK") && "META-INF/license.lcpl" in text -> "This book is copy-protected (Readium LCP). Open it with the reading app of your library or shop."
            "ftyp" == text.drop(4).take(4) && "sinf" in text && listOf("drms", "drmi", "encv", "enca").any { it in text } -> "This recording is copy-protected. Play it in the app you bought or downloaded it from."
            extension in setOf("aax", "aa", "aaxc") && ("aavd" in text || "aaxc" in text || head.size > 8 && head[4] == 0x57.toByte() && head[5] == 0x90.toByte()) -> "This Audible audiobook is copy-protected. Play it in the Audible app."
            text.startsWith("SCRTM") -> "This file is copy-protected and can only be opened in its own app."
            else -> null
        }
    }
}
