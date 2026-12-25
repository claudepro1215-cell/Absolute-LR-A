package dev.absolutelr.mc.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthTest {
    private var clock = 1_000_000L
    private var approved = false
    private var owns = true
    private var minecraftCode = 200
    private var xstsError: Long? = null

    private val http = FakeHttp().apply {
        page("https://api.minecraftservices.com/entitlements/mcstore") { (if (owns) """{"items":[{"name":"game_minecraft"}]}""" else """{"items":[]}""").encodeToByteArray() }
        page("https://api.minecraftservices.com/minecraft/profile") { if (owns) """{"id":"abc","name":"Agus"}""".encodeToByteArray() else throw HttpException(404, "profile", "") }
        onPost = { url, body ->
            when {
                url.endsWith("/devicecode") -> Http.Reply(200, """{"user_code":"ABCD1234","device_code":"dev","verification_uri":"https://www.microsoft.com/link","expires_in":900,"interval":5}""")
                url.endsWith("/token") && !approved && "device_code=dev" in body -> Http.Reply(400, """{"error":"authorization_pending"}""")
                url.endsWith("/token") -> Http.Reply(200, """{"access_token":"ms","refresh_token":"r2"}""")
                "user.auth" in url -> Http.Reply(200, """{"Token":"xbl","DisplayClaims":{"xui":[{"uhs":"h"}]}}""")
                "xsts" in url -> xstsError?.let { Http.Reply(401, """{"XErr":$it}""") } ?: Http.Reply(200, """{"Token":"xsts","DisplayClaims":{"xui":[{"uhs":"h"}]}}""")
                else -> Http.Reply(minecraftCode, """{"access_token":"mc","expires_in":86400}""")
            }
        }
    }
    private val auth = MicrosoftAuth(http, "id") { clock }

    private fun reason(block: () -> Unit) = assertThrows(SignInException::class.java) { block() }.reason

    @Test fun `waits for the player and then signs in`() {
        val code = auth.begin()
        assertEquals("ABCD1234", code.userCode)
        assertNull(auth.poll(code))
        approved = true
        val s = auth.poll(code)!!
        assertEquals("Agus" to "mc", s.name to s.minecraftToken)
        assertTrue(http.posts.any { "XBL3.0 x=h;xsts" in it.second })
    }

    @Test fun `an account without the game does not get in`() {
        owns = false; approved = true
        assertEquals(SignInException.Reason.NOT_OWNED, reason { auth.poll(auth.begin()) })
    }

    @Test fun `each refusal is explained`() {
        approved = true
        minecraftCode = 403
        assertEquals(SignInException.Reason.APP_NOT_APPROVED, reason { auth.poll(auth.begin()) })
        xstsError = 2148916233
        assertEquals(SignInException.Reason.NO_XBOX, reason { auth.poll(auth.begin()) })
        val code = auth.begin()
        clock += 901_000
        assertEquals(SignInException.Reason.EXPIRED, reason { auth.poll(code) })
        assertEquals(SignInException.Reason.NOT_CONFIGURED, reason { MicrosoftAuth(http, "").begin() })
    }

    @Test fun `renews only when it is about to expire`() {
        approved = true
        val s = auth.poll(auth.begin())!!
        assertSame(s, auth.refresh(s))
        clock += 86_400_000
        val renewed = auth.refresh(s)
        assertFalse(renewed === s)
        assertTrue(renewed.minecraftExpiresAt > s.minecraftExpiresAt)
    }
}
