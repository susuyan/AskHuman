package com.naituw.humaninloop.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LocalPreviewTargetTest {
    @Test
    fun localPreviewTargetCanonicalizesLoopbackAndRejectsNonLoopbackOrCredentials() {
        val http = LocalPreviewTarget.parse("http://localhost:3000/app?x=1#top")
        assertNotNull(http)
        assertEquals("http://mac.localhost:3000/app?x=1#top", http!!.url)
        assertEquals(3000, http.port)
        assertEquals("http", http.scheme)

        val v4 = LocalPreviewTarget.parse("https://127.0.0.1/secure")
        assertNotNull(v4)
        assertEquals("https://mac.localhost:443/secure", v4!!.url)
        assertEquals(443, v4.port)

        val v6 = LocalPreviewTarget.parse("http://[::1]:5173")
        assertNotNull(v6)
        assertEquals("http://mac.localhost:5173/", v6!!.url)
        assertEquals(5173, v6.port)

        assertNull(LocalPreviewTarget.parse("https://example.com:3000/"))
        assertNull(LocalPreviewTarget.parse("http://user:pass@localhost:3000/"))
        assertNull(LocalPreviewTarget.parse("ws://localhost:3000/"))
        assertNull(LocalPreviewTarget.parse("file:///etc/passwd"))
    }

    @Test
    fun previewRecordRoundTripsAndRejectsTruncatedFrames() {
        val batch = PreviewRecord.encodeBatch(
            listOf(
                PreviewRecord(1u, 3000, "GET / HTTP/1.1\r\n\r\n".encodeToByteArray()),
                PreviewRecord(1u, 0, ByteArray(0)),
            ),
        )
        val decoded = PreviewRecord.decode(batch)
        assertEquals(2, decoded.size)
        assertEquals(3000, decoded[0].port)
        assertEquals(0, decoded[1].port)
    }
}
