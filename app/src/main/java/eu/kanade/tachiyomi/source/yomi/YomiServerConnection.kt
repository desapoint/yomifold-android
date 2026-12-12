package eu.kanade.tachiyomi.source.yomi

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Inject
@SingleIn(AppScope::class)
class YomiServerConnection(context: Context, private val json: Json) {

    @Serializable
    private class Settings(val address: String, val password: String, val serverId: String)

    @Serializable
    private class Credentials(val password: String)

    @Serializable
    private class Csrf(val token: String)

    @Serializable
    private class ServerIdentity(val id: String)

    @Serializable
    private class LayoutPreference(val releaseId: String?)

    private class Session(val origin: HttpUrl, val password: String, val serverId: String) {
        var sessionCookie: Cookie? = null
    }

    private val settingsFile = AtomicFile(File(context.noBackupFilesDir, "yomi-server"))
    private val transport = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var session: Session? = restoreSettings()

    val address: String?
        get() = session?.origin?.toString()?.removeSuffix("/")

    val client: OkHttpClient = transport.newBuilder()
        .addInterceptor { chain ->
            val active = session ?: throw IOException("Connect to Yomi Server in Settings.")
            val request = chain.request()
            val expectedServer = request.url.queryParameter("server")
            if (request.url.scheme != active.origin.scheme || request.url.host != active.origin.host ||
                request.url.port != active.origin.port || !request.url.encodedPath.startsWith("$API/") ||
                expectedServer != active.serverId || request.method != "GET"
            ) {
                throw IOException("This item is from a different Yomi Server.")
            }

            fun withCookie(cookie: Cookie): Request {
                if (!cookie.matches(
                        request.url,
                    )
                ) {
                    throw IOException("The session cookie cannot be used for this address.")
                }
                return request.newBuilder().header("Cookie", "${cookie.name}=${cookie.value}").build()
            }

            val cookie = sessionCookie(active)
            val response = chain.proceed(withCookie(cookie))
            if (response.code != 401) {
                response
            } else {
                response.close()
                chain.proceed(withCookie(sessionCookie(active, rejected = cookie)))
            }
        }
        .build()

    suspend fun connect(address: String, password: String) = withContext(Dispatchers.IO) {
        val origin = parseAddress(address)
        val (id, cookie) = signIn(origin, password)
        ensureActive()
        val connected = Session(origin, password, id).apply { sessionCookie = cookie }
        saveSettings(Settings(origin.toString(), password, id))
        session = connected
    }

    fun disconnect() {
        session = null
        settingsFile.delete()
    }

    fun url(path: String, serverId: String? = null, configure: HttpUrl.Builder.() -> Unit = {}): HttpUrl {
        val active = session ?: throw IOException("Connect to Yomi Server in Settings.")
        if (serverId != null &&
            serverId != active.serverId
        ) {
            throw IOException("This item is from a different Yomi Server.")
        }
        return active.origin.newBuilder()
            .encodedPath("$API/$path")
            .addQueryParameter("server", active.serverId)
            .apply(configure)
            .build()
    }

    fun serverId(): String = session?.serverId ?: throw IOException("Connect to Yomi Server in Settings.")

    fun browseUrl(): String = session?.origin?.toString() ?: "about:blank"

    suspend fun setPreferredLayout(serverId: String, root: String, series: String, release: String?) = withContext(
        Dispatchers.IO,
    ) {
        val active = session ?: throw IOException("Connect to Yomi Server in Settings.")
        val target = url("series/$root/$series/layout-reader", serverId)
        var cookie = sessionCookie(active)
        repeat(2) { attempt ->
            val csrfUrl = active.origin.newBuilder().encodedPath("/api/csrf").build()
            val csrfRequest = Request.Builder().url(csrfUrl)
                .header("Cookie", "${cookie.name}=${cookie.value}").build()
            val csrf = transport.newCall(csrfRequest).execute().use { response ->
                val token = json.decodeFromString<Csrf>(response.checkedBody()).token
                val csrfCookie = Cookie.parseAll(response.request.url, response.headers)
                    .firstOrNull { it.name.startsWith("MangaOrganizer.Csrf.") && it.matches(target) }
                    ?: throw IOException("The server did not return a Yomifold request token.")
                token to csrfCookie
            }
            ensureActive()
            if (session !== active || !cookie.matches(target)) throw IOException("The Yomi Server connection changed.")
            val request = Request.Builder().url(target)
                .header("Cookie", "${cookie.name}=${cookie.value}; ${csrf.second.name}=${csrf.second.value}")
                .header("X-CSRF-Token", csrf.first)
                .put(json.encodeToString(LayoutPreference(release)).toRequestBody("application/json".toMediaType()))
                .build()
            val status = transport.newCall(request).execute().use { it.code }
            if (status in 200..299) return@withContext
            if (status != 401 || attempt == 1) throw IOException("Could not save the preferred release (HTTP $status).")
            cookie = sessionCookie(active, rejected = cookie)
        }
    }

    private fun sessionCookie(active: Session, rejected: Cookie? = null): Cookie = synchronized(active) {
        val existing = active.sessionCookie
        if (existing != null && existing !== rejected && existing.expiresAt > System.currentTimeMillis()) {
            return@synchronized existing
        }
        if (active !== session) throw IOException("The Yomi Server connection changed.")
        val (id, cookie) = signIn(active.origin, active.password)
        if (id != active.serverId) throw IOException("The server identity changed. Reconnect in Settings.")
        active.sessionCookie = cookie
        cookie
    }

    private fun signIn(origin: HttpUrl, password: String): Pair<String, Cookie> {
        fun request(
            path: String,
        ): Request.Builder = Request.Builder().url(origin.newBuilder().encodedPath(path).build())

        val (csrf, csrfCookie) = transport.newCall(request("/api/csrf").build()).execute().use { response ->
            val token = json.decodeFromString<Csrf>(response.checkedBody()).token
            val cookie = Cookie.parseAll(response.request.url, response.headers)
                .firstOrNull {
                    it.name.startsWith("MangaOrganizer.Csrf.") &&
                        it.matches(request("/api/session").build().url)
                }
                ?: throw IOException("The address did not return a Yomifold sign-in cookie.")
            token to cookie
        }
        val login = request("/api/session")
            .header("Cookie", "${csrfCookie.name}=${csrfCookie.value}")
            .header("X-CSRF-Token", csrf)
            .post(json.encodeToString(Credentials(password)).toRequestBody("application/json".toMediaType()))
            .build()
        val cookie = transport.newCall(login).execute().use { response ->
            if (response.code == 401) throw IOException("The server rejected the password.")
            if (!response.isSuccessful) throw IOException("Yomi Server sign-in failed (HTTP ${response.code}).")
            Cookie.parseAll(response.request.url, response.headers)
                .firstOrNull { it.name.startsWith("MangaOrganizer.Session.") && it.matches(request(API).build().url) }
                ?: throw IOException("The server did not return a Yomifold session.")
        }
        val connected = request(API).header("Cookie", "${cookie.name}=${cookie.value}").build()
        val id = transport.newCall(connected).execute().use { response ->
            if (response.code ==
                404
            ) {
                throw IOException("Update Yomifold Server to a version with Android reading support.")
            }
            UUID.fromString(json.decodeFromString<ServerIdentity>(response.checkedBody()).id).toString()
        }
        return id to cookie
    }

    private fun Response.checkedBody(): String {
        if (!isSuccessful) throw IOException("Yomi Server returned HTTP $code.")
        return body.string()
    }

    private fun parseAddress(input: String): HttpUrl {
        val text = input.trim()
        val hasScheme = "://" in text
        val parsed = (if (hasScheme) text else "http://$text").toHttpUrlOrNull()
        require(
            parsed != null && parsed.username.isEmpty() && parsed.password.isEmpty() &&
                parsed.encodedPath == "/" && parsed.query == null && parsed.fragment == null,
        ) {
            "Enter the server’s HTTP or HTTPS address, including its port if needed."
        }
        val raw = text.trimEnd('/')
        val explicitPort = raw.substringAfterLast(']').substringAfterLast('/').contains(':')
        return if (!hasScheme && !explicitPort) parsed.newBuilder().port(8787).build() else parsed
    }

    private fun saveSettings(settings: Settings) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
        val bytes = cipher.iv + cipher.doFinal(json.encodeToString(settings).encodeToByteArray())
        val output = settingsFile.startWrite()
        try {
            output.write(bytes)
            settingsFile.finishWrite(output)
        } catch (e: IOException) {
            settingsFile.failWrite(output)
            throw e
        }
    }

    private fun restoreSettings(): Session? = runCatching {
        val bytes = settingsFile.readFully()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, encryptionKey(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        val settings = json.decodeFromString<Settings>(cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString())
        Session(parseAddress(settings.address), settings.password, settings.serverId)
    }.getOrNull()

    private fun encryptionKey(): SecretKey {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keys.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    companion object {
        const val API = "/api/yomi/v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_ALIAS = "yomifold-server-connection"
    }
}
