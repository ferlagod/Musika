package com.ferlagod.musika.data.remote

/**
 * Traduce las entidades HTML que a veces llegan en títulos, artistas y álbumes de YouTube o de las
 * descripciones (`L&apos;Enfant Sauvage`, `Beyonc&#233;`...). Kotlin puro: se prueba en la JVM.
 */
object HtmlEntities {
    private val entity = Regex("""&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z]{2,8});""")
    private val named = mapOf(
        "amp" to "&", "quot" to "\"", "apos" to "'", "lt" to "<", "gt" to ">", "nbsp" to " ",
    )

    fun decode(text: String): String {
        if ('&' !in text) return text
        return entity.replace(text) { m ->
            val body = m.groupValues[1]
            val code = when {
                body.startsWith("#x") || body.startsWith("#X") -> body.substring(2).toIntOrNull(16)
                body.startsWith("#") -> body.substring(1).toIntOrNull()
                else -> null
            }
            when {
                code != null && Character.isValidCodePoint(code) -> String(Character.toChars(code))
                code == null -> named[body.lowercase()] ?: m.value
                else -> m.value
            }
        }
    }
}
