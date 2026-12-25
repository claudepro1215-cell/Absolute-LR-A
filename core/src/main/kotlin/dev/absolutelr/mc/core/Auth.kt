package dev.absolutelr.mc.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.URLEncoder

/** What is kept between runs. There is no password here because the app never sees one. */
@Serializable
data class Session(
    val name: String,
    val uuid: String,
    val minecraftToken: String,
    val minecraftExpiresAt: Long,
    val microsoftRefreshToken: String,
)

data class DeviceCode(val userCode: String, val page: String, val deviceCode: String, val intervalSeconds: Int, val expiresAt: Long)

class SignInException(val reason: Reason, detail: String = "") : IOException(listOf(reason.text, detail).filter { it.isNotEmpty() }.joinToString(" ")) {
    enum class Reason(val text: String) {
        NOT_CONFIGURED("Esta compilación no tiene una app de Microsoft registrada."),
        EXPIRED("El código venció. Pedí uno nuevo."),
        DENIED("Rechazaste el permiso en la página de Microsoft."),
        NO_XBOX("La cuenta no tiene perfil de Xbox. Creá uno en xbox.com y volvé a entrar."),
        COUNTRY("Xbox Live no está disponible en el país de la cuenta."),
        CHILD("Es una cuenta infantil: un adulto tiene que agregarla a su grupo familiar de Microsoft."),
        APP_NOT_APPROVED("Mojang todavía no aprobó la app de Absolute LR para usar su servicio de cuentas."),
        NOT_OWNED("Esta cuenta no tiene Minecraft Java Edition."),
        FAILED("Microsoft respondió algo inesperado."),
    }
}

/**
 * Official sign-in: the player types a code on Microsoft's page, and this app only receives permission to act.
 * Microsoft → Xbox Live → XSTS → Minecraft Services, and then Minecraft is asked whether the account owns the game.
 */
class MicrosoftAuth(private val http: Http, private val clientId: String, private val now: () -> Long = System::currentTimeMillis) {
    private val login = "https://login.microsoftonline.com/consumers/oauth2/v2.0"
    private val scope = "XboxLive.signin offline_access"
    private val json = "application/json"

    val configured get() = clientId.isNotBlank()

    fun begin(): DeviceCode {
        if (!configured) throw SignInException(SignInException.Reason.NOT_CONFIGURED)
        val r = form("$login/devicecode", "client_id" to clientId, "scope" to scope)
        val o = parseObject(r.body)
        if (r.code != 200) throw SignInException(SignInException.Reason.FAILED, o.str("error").orEmpty())
        val page = o.str("verification_uri")!!
        return DeviceCode(o.str("user_code")!!, page, o.str("device_code")!!, o["interval"]?.jsonPrimitive?.longOrNull?.toInt() ?: 5, now() + (o["expires_in"]?.jsonPrimitive?.longOrNull ?: 900) * 1000)
    }

    /** One look at whether the player has finished. null = not yet; the caller waits [DeviceCode.intervalSeconds]. */
    fun poll(code: DeviceCode): Session? {
        if (now() >= code.expiresAt) throw SignInException(SignInException.Reason.EXPIRED)
        val r = form("$login/token", "grant_type" to "urn:ietf:params:oauth:grant-type:device_code", "client_id" to clientId, "device_code" to code.deviceCode)
        val o = parseObject(r.body)
        if (r.code == 200) return minecraft(o.str("access_token")!!, o.str("refresh_token")!!)
        when (o.str("error")) {
            "authorization_pending", "slow_down" -> return null
            "authorization_declined" -> throw SignInException(SignInException.Reason.DENIED)
            "expired_token" -> throw SignInException(SignInException.Reason.EXPIRED)
            else -> throw SignInException(SignInException.Reason.FAILED, o.str("error").orEmpty())
        }
    }

    /** A session good for playing now: the same one while it lasts, a renewed one after. */
    fun refresh(session: Session): Session {
        if (session.minecraftExpiresAt - now() > 10 * 60_000) return session
        val r = form("$login/token", "grant_type" to "refresh_token", "client_id" to clientId, "refresh_token" to session.microsoftRefreshToken, "scope" to scope)
        val o = parseObject(r.body)
        if (r.code != 200) throw SignInException(SignInException.Reason.EXPIRED)
        return minecraft(o.str("access_token")!!, o.str("refresh_token") ?: session.microsoftRefreshToken)
    }

    private fun minecraft(microsoft: String, refresh: String): Session {
        val xbl = xbox("https://user.auth.xboxlive.com/user/authenticate", "http://auth.xboxlive.com") {
            put("AuthMethod", JsonPrimitive("RPS")); put("SiteName", JsonPrimitive("user.auth.xboxlive.com")); put("RpsTicket", JsonPrimitive("d=$microsoft"))
        }
        val xsts = xbox("https://xsts.auth.xboxlive.com/xsts/authorize", "rp://api.minecraftservices.com/") {
            put("SandboxId", JsonPrimitive("RETAIL")); put("UserTokens", JsonArray(listOf(JsonPrimitive(xbl.first))))
        }
        val body = buildJsonObject { put("identityToken", JsonPrimitive("XBL3.0 x=${xsts.second};${xsts.first}")) }
        val mc = http.post("https://api.minecraftservices.com/authentication/login_with_xbox", body.toString(), json)
        if (mc.code == 403) throw SignInException(SignInException.Reason.APP_NOT_APPROVED)
        if (mc.code != 200) throw SignInException(SignInException.Reason.FAILED, "(Minecraft ${mc.code})")
        val granted = parseObject(mc.body)
        val token = granted.str("access_token")!!
        val bearer = mapOf("Authorization" to "Bearer $token")

        val owned = parseObject(http.text("https://api.minecraftservices.com/entitlements/mcstore", bearer)).arr("items").orEmpty()
            .mapNotNull { it.jsonObject.str("name") }
        // Game Pass does not always list the product; there, having a Java profile is what proves access.
        val profile = try {
            parseObject(http.text("https://api.minecraftservices.com/minecraft/profile", bearer))
        } catch (e: HttpException) {
            if (e.code == 404) throw SignInException(SignInException.Reason.NOT_OWNED) else throw e
        }
        if (owned.none { it == "game_minecraft" || it == "product_minecraft" } && profile.str("id") == null) throw SignInException(SignInException.Reason.NOT_OWNED)
        val lasts = granted["expires_in"]?.jsonPrimitive?.longOrNull ?: 86_400
        return Session(profile.str("name")!!, profile.str("id")!!, token, now() + lasts * 1000, refresh)
    }

    private fun xbox(url: String, party: String, properties: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): Pair<String, String> {
        val body = buildJsonObject {
            put("Properties", buildJsonObject(properties)); put("RelyingParty", JsonPrimitive(party)); put("TokenType", JsonPrimitive("JWT"))
        }
        val r = http.post(url, body.toString(), json, mapOf("Accept" to json))
        if (r.code != 200) {
            val code = runCatching { parseObject(r.body)["XErr"]?.jsonPrimitive?.longOrNull }.getOrNull()
            throw SignInException(
                when (code) {
                    2148916233L -> SignInException.Reason.NO_XBOX
                    2148916235L -> SignInException.Reason.COUNTRY
                    2148916236L, 2148916237L, 2148916238L -> SignInException.Reason.CHILD
                    else -> SignInException.Reason.FAILED
                },
                if (code == null) "(Xbox ${r.code})" else "",
            )
        }
        val o = parseObject(r.body)
        return o.str("Token")!! to o.obj("DisplayClaims")!!.arr("xui")!!.first().jsonObject.str("uhs")!!
    }

    private fun form(url: String, vararg fields: Pair<String, String>) = http.post(
        url, fields.joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v, "UTF-8") }, "application/x-www-form-urlencoded",
    )
}
