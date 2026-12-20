package com.danielealbano.androidremotecontrolmcp.mcp.pairing

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("dai claim link parsing")
class DaiClaimLinkParserTest {
    @Test
    @DisplayName("no dai fields means an ordinary pairing")
    fun noFieldsMeansNone() {
        assertEquals(DaiClaimLinkParser.Result.None, DaiClaimLinkParser.parse(null, null))
        assertEquals(DaiClaimLinkParser.Result.None, DaiClaimLinkParser.parse("", " "))
    }

    @Test
    @DisplayName("accepts an https dai URL and normalizes the trailing slash")
    fun acceptsHttps() {
        val result = DaiClaimLinkParser.parse("did:key:zDai", " https://dai.eu.bigt.ai/api/ ")

        assertTrue(result is DaiClaimLinkParser.Result.Valid)
        assertEquals("https://dai.eu.bigt.ai/api", (result as DaiClaimLinkParser.Result.Valid).link.url)
        assertEquals("did:key:zDai", result.link.did)
    }

    @Test
    @DisplayName("allows loopback http for local development")
    fun allowsLoopbackHttp() {
        val result = DaiClaimLinkParser.parse("did:key:zDai", "http://127.0.0.1:8106")

        assertTrue(result is DaiClaimLinkParser.Result.Valid)
        assertEquals("http://127.0.0.1:8106", (result as DaiClaimLinkParser.Result.Valid).link.url)
    }

    @Test
    @DisplayName("rejects partial, insecure or malformed links")
    fun rejectsInvalid() {
        assertEquals(DaiClaimLinkParser.Result.Invalid, DaiClaimLinkParser.parse("did:key:zDai", null))
        assertEquals(DaiClaimLinkParser.Result.Invalid, DaiClaimLinkParser.parse(null, "https://dai.example"))
        assertEquals(DaiClaimLinkParser.Result.Invalid, DaiClaimLinkParser.parse("not-a-did", "https://dai.example"))
        assertEquals(
            DaiClaimLinkParser.Result.Invalid,
            DaiClaimLinkParser.parse("did:key:zDai", "http://192.168.1.5:8106"),
        )
        assertEquals(
            DaiClaimLinkParser.Result.Invalid,
            DaiClaimLinkParser.parse("did:key:zDai", "ftp://dai.example"),
        )
        assertEquals(
            DaiClaimLinkParser.Result.Invalid,
            DaiClaimLinkParser.parse("did:key:zDai", "https://u:p@dai.example"),
        )
        assertEquals(
            DaiClaimLinkParser.Result.Invalid,
            DaiClaimLinkParser.parse("did:key:zDai", "https://dai.example/?q=1"),
        )
        assertEquals(
            DaiClaimLinkParser.Result.Invalid,
            DaiClaimLinkParser.parse("did:key:zDai", "https://dai.example/#x"),
        )
    }

    @Test
    @DisplayName("accepts an ML-DSA-sized did:key")
    fun acceptsLargeDid() {
        val did = "did:key:z" + "A".repeat(3_500)

        val result = DaiClaimLinkParser.parse(did, "https://dai.example")

        assertTrue(result is DaiClaimLinkParser.Result.Valid)
        assertEquals(did, (result as DaiClaimLinkParser.Result.Valid).link.did)
    }

    @Test
    @DisplayName("rejects a dai URL without a host")
    fun rejectsInvalidUrlWithoutHost() {
        assertNull(DaiClaimLinkParser.normalizeUrl("https://"))
    }
}
