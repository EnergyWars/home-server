package com.wafflehq.lightdeck.data.connection

import com.wafflehq.lightdeck.data.security.SecretCipher
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerUrlsTest {
    @Test
    fun `adds scheme and default port`() {
        assertEquals("http://raspberrypi:8080/", ServerUrls.normalize("raspberrypi").toString())
        assertEquals("http://192.0.2.5:8080/", ServerUrls.normalize(" 192.0.2.5/ ").toString())
    }

    @Test
    fun `keeps explicit port and https`() {
        assertEquals("http://pi:9000/", ServerUrls.normalize("pi:9000").toString())
        assertEquals(80, ServerUrls.normalize("http://pi:80")?.port)
        assertEquals("https://home.example/", ServerUrls.normalize("https://home.example").toString())
        assertEquals("http://[::1]:8080/", ServerUrls.normalize("http://[::1]:8080").toString())
    }

    @Test
    fun `keeps path prefix`() {
        assertEquals("https://proxy.example/home/", ServerUrls.normalize("https://proxy.example/home/").toString())
    }

    @Test
    fun `rejects invalid input`() {
        listOf("", "   ", "ftp://pi", "http://pi?x=1", "http://pi#frag", "http://user@pi", "pi with space", "http://").forEach {
            assertNull(it, ServerUrls.normalize(it))
        }
    }

    @Test
    fun `validates token length and whitespace`() {
        assertTrue(ServerUrls.isValidToken("a".repeat(24)))
        assertFalse(ServerUrls.isValidToken("a".repeat(23)))
        assertFalse(ServerUrls.isValidToken("a".repeat(12) + " " + "a".repeat(12)))
    }
}

class ServerConnectionStoreTest {
    private val cipher = object : SecretCipher {
        override fun encrypt(plain: String) = "enc:$plain"
        override fun decrypt(encoded: String) = encoded.removePrefix("enc:").takeIf { encoded.startsWith("enc:") }
    }

    @Test
    fun `empty store has no connection`() = runTest {
        val store = ServerConnectionStore(FakePreferencesDataStore(), cipher)

        assertNull(store.current())
        assertEquals("", store.savedUrl.first())
    }

    @Test
    fun `save stores encrypted token and restores connection`() = runTest {
        val dataStore = FakePreferencesDataStore()
        val store = ServerConnectionStore(dataStore, cipher)
        val connection = ServerConnection("http://pi:8080/".toHttpUrl(), "t".repeat(24))

        store.save(connection)

        assertEquals(connection, store.current())
        assertEquals("http://pi:8080/", store.savedUrl.first())
        assertTrue(dataStore.data.first().asMap().values.contains("enc:" + "t".repeat(24)))
    }

    @Test
    fun `undecryptable token yields no connection`() = runTest {
        val broken = object : SecretCipher {
            override fun encrypt(plain: String) = plain
            override fun decrypt(encoded: String): String? = null
        }
        val store = ServerConnectionStore(FakePreferencesDataStore(), broken)
        store.save(ServerConnection("http://pi:8080/".toHttpUrl(), "x".repeat(24)))

        assertNull(store.current())
    }

    @Test
    fun `clear removes connection`() = runTest {
        val store = ServerConnectionStore(FakePreferencesDataStore(), cipher)
        store.save(ServerConnection("http://pi:8080/".toHttpUrl(), "x".repeat(24)))

        store.clear()

        assertNull(store.current())
        assertEquals("", store.savedUrl.first())
    }
}
