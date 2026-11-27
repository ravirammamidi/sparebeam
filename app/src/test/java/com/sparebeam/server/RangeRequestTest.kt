package com.sparebeam.server

import org.junit.Assert.*
import org.junit.Test

class RangeRequestTest {
    @Test fun parsesClosedRange() { assertEquals(RangeRequest.Valid(3, 7), RangeRequest.parse("bytes=3-7", 20)) }
    @Test fun parsesOpenEndedRange() { assertEquals(RangeRequest.Valid(8, 19), RangeRequest.parse("bytes=8-", 20)) }
    @Test fun parsesSuffixRange() { assertEquals(RangeRequest.Valid(15, 19), RangeRequest.parse("bytes=-5", 20)) }
    @Test fun rejectsOutOfBoundsRange() { assertEquals(RangeRequest.Invalid, RangeRequest.parse("bytes=20-", 20)) }
    @Test fun rejectsMalformedRange() { assertEquals(RangeRequest.Invalid, RangeRequest.parse("bytes=broken", 20)) }
    @Test fun rejectsInvalidNumbersIncludingOverflow() {
        for (header in listOf("bytes=abc-5", "bytes=2-abc", "bytes=+1-2", "bytes=9223372036854775808-4", "bytes=1-9223372036854775808")) {
            assertEquals(header, RangeRequest.Invalid, RangeRequest.parse(header, 20))
        }
    }

    @Test fun multiRangeFallsBackToAFullResponse() {
        assertNull(RangeRequest.forRepresentation("bytes=0-2, 7-10", 20))
    }

    @Test fun unknownLengthFallsBackToAFullResponse() {
        assertNull(RangeRequest.forRepresentation("bytes=0-", -1))
        assertEquals(RangeRequest.Invalid, RangeRequest.forRepresentation("bytes=0-", 0))
        assertEquals(RangeRequest.Valid(0, 19), RangeRequest.forRepresentation("bytes=0-", 20))
    }

    @Test fun linkedPathsPreserveFilenamesWithEmbeddedDots() {
        assertEquals(listOf("Summer..2026", "clip...mp4"), linkedPathSegments("Summer..2026/clip...mp4"))
        for (invalid in listOf("", "/video.mp4", "folder/../clip.mp4", "./clip.mp4", "folder//clip.mp4")) {
            assertNull(invalid, linkedPathSegments(invalid))
        }
    }
}
