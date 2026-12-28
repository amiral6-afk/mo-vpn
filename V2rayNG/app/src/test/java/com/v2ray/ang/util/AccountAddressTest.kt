package com.v2ray.ang.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AccountAddressTest {

    @Test
    fun keepsAnAbsoluteHttpsAddress() {
        assertEquals(
            "https://account.example.com",
            AccountAddress.normalize("https://account.example.com")
        )
    }

    @Test
    fun trimsWhitespaceAndTrailingSlashes() {
        assertEquals(
            "https://account.example.com",
            AccountAddress.normalize("  https://account.example.com/  ")
        )
    }

    @Test
    fun acceptsANullableApiSuffixAndStripsIt() {
        assertEquals(
            "https://account.example.com",
            AccountAddress.normalize("https://account.example.com/api/v1")
        )
        assertEquals(
            "https://account.example.com",
            AccountAddress.normalize("https://account.example.com/api/v1/")
        )
    }

    @Test
    fun keepsPortsAndCustomBasePaths() {
        assertEquals(
            "http://10.0.0.5:8787/mo",
            AccountAddress.normalize("http://10.0.0.5:8787/mo")
        )
    }

    @Test
    fun rejectsAnEmptyAddress() {
        assertNull(AccountAddress.normalize(""))
        assertNull(AccountAddress.normalize("   "))
        assertFalse(AccountAddress.isValid(""))
    }

    @Test
    fun rejectsAnAddressWithoutAScheme() {
        assertNull(AccountAddress.normalize("account.example.com"))
    }

    @Test
    fun rejectsANonHttpScheme() {
        assertNull(AccountAddress.normalize("ftp://account.example.com"))
        assertNull(AccountAddress.normalize("javascript:alert(1)"))
    }

    @Test
    fun rejectsAQueryOrFragment() {
        assertNull(AccountAddress.normalize("https://account.example.com?x=1"))
        assertNull(AccountAddress.normalize("https://account.example.com#top"))
    }

    @Test
    fun rejectsAnAddressWithoutAHost() {
        assertNull(AccountAddress.normalize("https:///api/v1"))
    }

    @Test
    fun acceptsAnUppercaseScheme() {
        assertTrue(AccountAddress.isValid("HTTPS://account.example.com"))
    }

    @Test
    fun rejectsPlainHttpToAPublicHost() {
        // Credentials and the session token must not travel unencrypted across the internet.
        assertNull(AccountAddress.normalize("http://account.example.com"))
        assertNull(AccountAddress.normalize("http://203.0.113.10:8899"))
        assertNull(AccountAddress.normalize("http://172.32.0.1"))
        assertNull(AccountAddress.normalize("http://11.0.0.1"))
    }

    @Test
    fun allowsPlainHttpOnLoopbackAndPrivateNetworks() {
        assertTrue(AccountAddress.isValid("http://localhost:8899"))
        assertTrue(AccountAddress.isValid("http://127.0.0.1:8899"))
        assertTrue(AccountAddress.isValid("http://10.119.26.7:8899"))
        assertTrue(AccountAddress.isValid("http://192.168.1.50"))
        assertTrue(AccountAddress.isValid("http://172.16.0.9"))
        assertTrue(AccountAddress.isValid("http://172.31.255.1"))
        assertTrue(AccountAddress.isValid("http://panel.local"))
        assertTrue(AccountAddress.isValid("http://[::1]:8899"))
    }

    @Test
    fun rejectsEmbeddedCredentials() {
        assertNull(AccountAddress.normalize("https://user:secret@account.example.com"))
        assertNull(AccountAddress.normalize("http://user@10.0.0.5:8787"))
    }

    @Test
    fun rejectsEmbeddedWhitespaceAndControlCharacters() {
        assertNull(AccountAddress.normalize("https://account.example.com/ path"))
        assertNull(AccountAddress.normalize("https://account.example.com/\u0000"))
        assertNull(AccountAddress.normalize("https://account.example.com/\nhttps://evil.example"))
    }

    @Test
    fun httpsIsAcceptedOnEveryHost() {
        assertEquals(
            "https://203.0.113.10:8899",
            AccountAddress.normalize("https://203.0.113.10:8899")
        )
    }
}
