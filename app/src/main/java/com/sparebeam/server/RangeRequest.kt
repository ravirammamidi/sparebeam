package com.sparebeam.server

sealed interface RangeRequest {
    data class Valid(val start: Long, val end: Long) : RangeRequest { val length get() = end - start + 1 }
    data object Invalid : RangeRequest
    companion object {
        private val singleRange = Regex("bytes=([0-9]*)-([0-9]*)", RegexOption.IGNORE_CASE)

        fun forRepresentation(header: String?, size: Long): RangeRequest? {
            // Multipart byte ranges are optional. Serve the entire representation for these requests.
            if (size < 0 || header == null || ',' in header) return null
            return parse(header, size)
        }

        fun parse(header: String, size: Long): RangeRequest {
            if (size <= 0) return Invalid
            val match = singleRange.matchEntire(header) ?: return Invalid
            val (first, last) = match.destructured
            if (first.isEmpty()) {
                val suffixLength = last.toLongOrNull() ?: return Invalid
                if (suffixLength == 0L) return Invalid
                return Valid((size - suffixLength).coerceAtLeast(0), size - 1)
            }

            val start = first.toLongOrNull() ?: return Invalid
            val requestedEnd = if (last.isEmpty()) size - 1 else last.toLongOrNull() ?: return Invalid
            val end = requestedEnd.coerceAtMost(size - 1)
            return if (start >= size || end < start) Invalid else Valid(start, end)
        }
    }
}
