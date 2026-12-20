package com.danielealbano.androidremotecontrolmcp.mcp.pairing

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Parses and validates the optional dai link fields of a pair claim. */
internal object DaiClaimLinkParser {
    /** The optional dai link fields of a pair claim, after validation and URL normalization. */
    sealed interface Result {
        /** Neither field was sent; this is an ordinary pairing without tunnel URL reporting. */
        data object None : Result

        data class Valid(
            val link: DaiClaimLink,
        ) : Result

        data object Invalid : Result
    }

    /**
     * A link is accepted only when both fields are present, the DID starts with `did:`, and the URL
     * is an absolute http(s) URL with no credentials, query or fragment (http is limited to
     * loopback hosts). The URL is returned without a trailing slash, ready for appending
     * `/mobile/report`.
     */
    fun parse(
        didRaw: String?,
        urlRaw: String?,
    ): Result {
        val did = didRaw?.trim().orEmpty()
        val url = urlRaw?.trim().orEmpty()
        return when {
            did.isEmpty() && url.isEmpty() -> {
                Result.None
            }

            did.isEmpty() || url.isEmpty() || !isValidDid(did) -> {
                Result.Invalid
            }

            else -> {
                normalizeUrl(url)?.let { Result.Valid(DaiClaimLink(did = did, url = it)) } ?: Result.Invalid
            }
        }
    }

    fun normalizeUrl(raw: String): String? {
        val url = raw.trim().toHttpUrlOrNull() ?: return null
        return url.takeIf(::isAllowed)?.toString()?.trimEnd('/')
    }

    private fun isValidDid(did: String): Boolean = did.startsWith("did:") && did.length <= MAX_DID_LENGTH

    private fun isAllowed(url: HttpUrl): Boolean {
        val secureTransport = url.isHttps || url.host in LOOPBACK_HOSTS
        val noCredentials = url.username.isEmpty() && url.password.isEmpty()
        val noQueryOrFragment = url.query == null && url.fragment == null
        return secureTransport && noCredentials && noQueryOrFragment
    }

    private val LOOPBACK_HOSTS = setOf("localhost", "127.0.0.1", "::1")

    /** ML-DSA `did:key` values are about 3.5 KB; keep room for other did methods too. */
    private const val MAX_DID_LENGTH = 12_288
}
