package com.cove.bridge.near

/** File names come from another phone: only a plain name may come out, whatever went in. */
internal object NearName {
    private const val LONGEST = 120

    fun safe(name: String): String {
        val plain = buildString {
            for (c in name.substringAfterLast('/').substringAfterLast('\\')) {
                when {
                    c in ":*?\"<>|" -> append('_')
                    // control characters, and the ones that turn the direction of writing ("gpj.apk" shown as "kpa.jpg")
                    c.isISOControl() || Character.getType(c) == Character.FORMAT.toInt() -> Unit
                    else -> append(c)
                }
            }
        }.trim().trimStart('.').trimEnd('.', ' ')
        if (plain.isEmpty()) return "dosya"
        if (plain.length <= LONGEST) return plain
        val dot = plain.lastIndexOf('.')
        val ending = if (dot > 0 && plain.length - dot <= 12) plain.substring(dot) else ""
        return plain.take(LONGEST - ending.length).trimEnd { it.isHighSurrogate() || it == ' ' } + ending
    }
}
