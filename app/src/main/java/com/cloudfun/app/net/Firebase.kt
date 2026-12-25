package com.cloudfun.app.net

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object FirebaseConfig {
    /** Веб-ключ проекта не является секретом: доступ ограничивают правила базы. */
    const val API_KEY = "AIzaSyBlJ5x2lYIVuVL2qB0r4FX3a8zGe2SnFQk"
    const val PROJECT_ID = "do-leta-kz"

    /** Адрес Realtime Database. Если база создана не в США, поменяй его в профиле приложения. */
    const val DEFAULT_DATABASE_URL = "https://do-leta-kz-default-rtdb.firebaseio.com"
}

class FirebaseException(message: String) : IOException(message)

data class AuthState(val uid: String, val idToken: String, val refreshToken: String, val expiresAt: Long, val email: String = "")

class FirebaseClient(
    databaseUrl: String,
    private val apiKey: String = FirebaseConfig.API_KEY,
    private val authBase: String = "https://identitytoolkit.googleapis.com/v1",
    private val tokenBase: String = "https://securetoken.googleapis.com/v1"
) {
    val databaseUrl = databaseUrl.trim().trimEnd('/')

    @Volatile
    var auth: AuthState? = null
        private set

    var onAuthChanged: ((AuthState) -> Unit)? = null

    private fun open(url: String, method: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        return connection
    }

    private fun call(url: String, method: String, body: String?, type: String = "application/json", override: String? = null): Any? {
        val connection = open(url, method)
        if (override != null) connection.setRequestProperty("X-HTTP-Method-Override", override)
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", type)
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
        if (code !in 200..299) throw FirebaseException(explain(code, text))
        return if (text.isBlank()) null else Json.decode(text)
    }

    private fun explain(code: Int, text: String): String {
        val error = runCatching { asMsg(Json.decode(text))?.get("error") }.getOrNull()
        val reason = asMsg(error)?.str("message") ?: error as? String ?: ""
        return when {
            "ADMIN_ONLY_OPERATION" in reason || "OPERATION_NOT_ALLOWED" in reason -> "Включи этот способ входа в Firebase Authentication"
            "EMAIL_EXISTS" in reason -> "Такая почта уже зарегистрирована"
            "INVALID_LOGIN_CREDENTIALS" in reason || "INVALID_PASSWORD" in reason || "EMAIL_NOT_FOUND" in reason -> "Неверная почта или пароль"
            "WEAK_PASSWORD" in reason -> "Пароль должен быть не короче 6 символов"
            "INVALID_EMAIL" in reason -> "Неверный адрес почты"
            code == 401 || "Permission denied" in reason -> "Нет доступа: проверь правила Realtime Database"
            code == 404 -> "База не найдена: проверь адрес Realtime Database"
            else -> "Ошибка Firebase $code $reason".trim()
        }
    }

    private fun remember(uid: String, token: String, refresh: String, seconds: Long, email: String) {
        val state = AuthState(uid, token, refresh, System.currentTimeMillis() + (seconds - 120) * 1000, email)
        auth = state
        onAuthChanged?.invoke(state)
    }

    private fun account(endpoint: String, body: Map<String, Any?>, email: String) {
        val reply = asMsg(call("$authBase/$endpoint?key=$apiKey", "POST", Json.encode(body)))
            ?: throw FirebaseException("Пустой ответ авторизации")
        remember(
            reply.str("localId").ifEmpty { auth?.uid.orEmpty() },
            reply.str("idToken"),
            reply.str("refreshToken"),
            reply.str("expiresIn").toLongOrNull() ?: 3600L,
            email
        )
    }

    /** Восстанавливает прошлую сессию или создаёт анонимный аккаунт. */
    @Synchronized
    fun signIn(savedRefreshToken: String? = null, savedEmail: String = "") {
        if (savedRefreshToken != null) {
            try {
                refresh(savedRefreshToken, savedEmail)
                return
            } catch (error: FirebaseException) {
                // токен отозван или аккаунт удалён: создаём новый анонимный аккаунт
            }
        }
        account("accounts:signUp", mapOf("returnSecureToken" to true), "")
    }

    private fun refresh(token: String, email: String) {
        val form = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(token, "UTF-8")
        val reply = asMsg(call("$tokenBase/token?key=$apiKey", "POST", form, "application/x-www-form-urlencoded"))
            ?: throw FirebaseException("Пустой ответ авторизации")
        remember(
            reply.str("user_id"), reply.str("id_token"), reply.str("refresh_token"),
            reply.str("expires_in").toLongOrNull() ?: 3600L, email
        )
    }

    /** Привязывает почту и пароль к текущему аккаунту, чтобы профиль не потерялся. */
    fun linkEmail(email: String, password: String) = account(
        "accounts:update",
        mapOf("idToken" to token(), "email" to email, "password" to password, "returnSecureToken" to true),
        email
    )

    fun signInEmail(email: String, password: String) = account(
        "accounts:signInWithPassword",
        mapOf("email" to email, "password" to password, "returnSecureToken" to true),
        email
    )

    @Synchronized
    private fun token(): String {
        val state = auth ?: run {
            signIn()
            auth!!
        }
        if (System.currentTimeMillis() < state.expiresAt) return state.idToken
        refresh(state.refreshToken, state.email)
        return auth!!.idToken
    }

    private fun url(path: String) = "$databaseUrl/$path.json?auth=${token()}"

    fun get(path: String): Any? = call(url(path), "GET", null)

    fun put(path: String, value: Any?) {
        call(url(path), "PUT", Json.encode(value))
    }

    fun push(path: String, value: Any?) {
        call(url(path), "POST", Json.encode(value))
    }

    fun delete(path: String) {
        call(url(path), "DELETE", null)
    }

    /** Открывает поток изменений (Server-Sent Events); вызывающий читает и закрывает его. */
    fun stream(path: String): HttpURLConnection {
        var address = url(path)
        repeat(3) {
            val connection = open(address, "GET")
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "text/event-stream")
            // сжатие задерживало бы события в буфере
            connection.setRequestProperty("Accept-Encoding", "identity")
            connection.readTimeout = 45_000
            val code = connection.responseCode
            if (code == 200) return connection
            if (code in 300..399) {
                address = connection.getHeaderField("Location") ?: throw FirebaseException("Пустой редирект")
            } else {
                val text = connection.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                throw FirebaseException(explain(code, text))
            }
        }
        throw FirebaseException("Слишком много редиректов")
    }
}
