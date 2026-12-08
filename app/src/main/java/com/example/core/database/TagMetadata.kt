package com.example.core.database

/**
 * Pure-Kotlin helper for normalizing, formatting, toggling, and filtering
 * custom searchable metadata tags persisted in Room.
 */
object TagMetadata {
    val DEFAULT_SUGGESTED_TAGS: List<String> = listOf(
        "Work",
        "Personal",
        "Receipt",
        "Invoice",
        "Contract",
        "ID Card",
        "Tax",
        "Notes"
    )

    const val MAX_TAG_LENGTH = 28
    const val MAX_TAGS_PER_DOCUMENT = 16

    fun normalizeTag(raw: String): String {
        val cleaned = raw
            .trim()
            .trimStart('#')
            .replace(',', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return ""
        return if (cleaned.length > MAX_TAG_LENGTH) cleaned.substring(0, MAX_TAG_LENGTH).trim() else cleaned
    }

    fun normalizedKey(raw: String): String = normalizeTag(raw).lowercase()

    fun normalizeTagList(tags: Iterable<String>): List<String> {
        val seenKeys = LinkedHashSet<String>()
        val result = ArrayList<String>()
        for (raw in tags) {
            val display = normalizeTag(raw)
            if (display.isEmpty()) continue
            val key = display.lowercase()
            if (seenKeys.add(key)) {
                result.add(display)
                if (result.size >= MAX_TAGS_PER_DOCUMENT) break
            }
        }
        return result
    }

    fun parseTags(storedCsv: String): List<String> {
        if (storedCsv.isBlank()) return emptyList()
        return normalizeTagList(storedCsv.split(','))
    }

    fun formatTags(tags: Iterable<String>): String =
        normalizeTagList(tags).joinToString(", ")

    fun toggleTag(existing: List<String>, rawTag: String): List<String> {
        val display = normalizeTag(rawTag)
        if (display.isEmpty()) return normalizeTagList(existing)
        val key = display.lowercase()
        val normalizedExisting = normalizeTagList(existing)
        return if (normalizedExisting.any { it.lowercase() == key }) {
            normalizedExisting.filterNot { it.lowercase() == key }
        } else {
            normalizeTagList(normalizedExisting + display)
        }
    }

    fun addCustomTag(existing: List<String>, rawInput: String): List<String> {
        val pieces = rawInput.split(',').map(::normalizeTag).filter { it.isNotEmpty() }
        if (pieces.isEmpty()) return normalizeTagList(existing)
        return normalizeTagList(existing + pieces)
    }

    fun matchesTag(storedCsv: String, selectedTag: String?): Boolean {
        val target = normalizeTag(selectedTag.orEmpty())
        if (target.isEmpty()) return true
        val targetKey = target.lowercase()
        return parseTags(storedCsv).any { it.lowercase() == targetKey }
    }

    fun mergeAvailableTags(storedDistinctTags: List<String>): List<String> =
        normalizeTagList(storedDistinctTags + DEFAULT_SUGGESTED_TAGS)
}
