package com.v2ray.ang.handler

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.account.AccountAuth
import com.v2ray.ang.dto.account.AccountDiscount
import com.v2ray.ang.dto.account.AccountErrorCode
import com.v2ray.ang.dto.account.AccountOrder
import com.v2ray.ang.dto.account.AccountPlan
import com.v2ray.ang.dto.account.AccountResetChannel
import com.v2ray.ang.dto.account.AccountResetDelivery
import com.v2ray.ang.dto.account.AccountResult
import com.v2ray.ang.dto.account.AccountSession
import com.v2ray.ang.dto.account.AccountUser
import com.v2ray.ang.dto.account.AppRelease
import com.v2ray.ang.dto.account.NotificationPage
import com.v2ray.ang.dto.account.PanelNotification
import com.v2ray.ang.dto.account.PaymentCard
import com.v2ray.ang.dto.account.PaymentInfo
import com.v2ray.ang.dto.account.SupportMessage
import com.v2ray.ang.dto.account.SupportThread
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.dto.AppAd
import com.v2ray.ang.dto.AppMessage
import com.v2ray.ang.util.AccountAddress
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Client for the MO VPN account API and owner of the signed-in session.
 *
 * The API base URL and the session token are the only values persisted. The base URL lives in the
 * settings storage; the token is sealed by [MmkvManager.encodeAccountToken] with a Keystore key
 * and is never written to logs. Storage and transport run on [Dispatchers.IO]; JSON parsing runs
 * on [Dispatchers.Default].
 */
object AccountManager : AccountRepository {

    private const val BASE_PATH = "/api/v1"
    private const val TAG = AppConfig.TAG
    /** Matches the server cap; the compressor stays well below it. */
    private const val MAX_RECEIPT_BYTES = 3 * 1024 * 1024
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        // A redirect could move the bearer token to another host or downgrade it to plain HTTP.
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val tokenLock = Any()
    private var cachedToken: String? = null
    private var cachedTokenLoaded = false

    // ------------------------------------------------------------------ configuration

    /** API base without a trailing slash, or null when this build was compiled without one. */
    override suspend fun apiBase(): String? = withContext(Dispatchers.IO) { readApiBase() }

    /**
     * Blocking read used inside [Dispatchers.IO] request paths. Only the address compiled into the
     * app counts: a value stored by an older build that still had a setup screen is ignored, so an
     * install cannot be left pointing at a host that no longer belongs to this build.
     */
    private fun readApiBase(): String? {
        val candidate = AppConfig.ACCOUNT_API_BASE_DEFAULT ?: return null
        return AccountAddress.normalize(candidate)
    }

    // ------------------------------------------------------------------ session

    /** True when a bearer token is available, either restored or created in this process. */
    override suspend fun hasSession(): Boolean = withContext(Dispatchers.IO) {
        !sessionToken().isNullOrEmpty()
    }

    /** Forgets the session locally; the remote session is dropped by [logout]. */
    override suspend fun signOut() {
        withContext(Dispatchers.IO) { clearSession() }
    }

    private fun clearSession() {
        synchronized(tokenLock) {
            cachedToken = null
            cachedTokenLoaded = true
        }
        MmkvManager.removeAccountToken()
        // The offline copy belongs to the session that loaded it; another account must not read it.
        MmkvManager.encodeSettings(AppConfig.PREF_ACCOUNT_CACHE, "")
        // Delivery progress belongs to the account that just left: the next one starts its own
        // outbox, instead of inheriting a sequence that would silently skip newer messages.
        MmkvManager.encodeSettings(AppConfig.PREF_PANEL_NOTIFICATION_SEQ, 0L)
    }

    private fun sessionToken(): String? = synchronized(tokenLock) {
        if (!cachedTokenLoaded) {
            cachedToken = MmkvManager.decodeAccountToken()
            cachedTokenLoaded = true
        }
        cachedToken
    }

    private suspend fun setSession(auth: AccountAuth) {
        val token = auth.token ?: return
        val sealed = withContext(Dispatchers.IO) {
            synchronized(tokenLock) {
                cachedToken = token
                cachedTokenLoaded = true
            }
            MmkvManager.encodeAccountToken(token)
        }
        if (!sealed) {
            // Operation, component, non-secret reason. The token itself is never logged.
            LogUtil.w(TAG, "Account session token could not be sealed; keeping the session in memory only")
        }
    }

    // ------------------------------------------------------------------ auth

    /** Apps the panel offers for this account's reset code; an empty list means none configured. */
    override suspend fun resetChannels(identifier: String): AccountResult<List<AccountResetChannel>> =
        when (val result = execute("/auth/reset/channels?identifier=${encodeQuery(identifier)}")) {
            is AccountResult.Success -> {
                val channels = withContext(Dispatchers.Default) {
                    val array = result.data.get("channels") as? JsonArray
                        ?: return@withContext null
                    runCatching {
                        gson.fromJson(array, Array<AccountResetChannel>::class.java).toList()
                    }.getOrNull()
                }
                if (channels == null) AccountResult.Failure(AccountErrorCode.GENERIC)
                else AccountResult.Success(channels)
            }

            is AccountResult.Failure -> result
        }

    /**
     * Requests a reset code through the app the customer picked. The purpose is fixed here because
     * the server issues codes for a forgotten password only.
     */
    override suspend fun requestResetCode(
        identifier: String,
        channel: String,
        destination: String?
    ): AccountResult<AccountResetDelivery> =
        when (
            val result = execute(
                "/auth/otp/request",
                bodyOf(
                    "identifier" to identifier,
                    "purpose" to "reset",
                    "channel" to channel,
                    "destination" to destination?.trim().orEmpty()
                )
            )
        ) {
            is AccountResult.Success -> withContext(Dispatchers.Default) {
                val delivery = result.data.objectOrNull("delivery")?.let(::deliveryOf)
                if (delivery == null) AccountResult.Failure(AccountErrorCode.GENERIC)
                else AccountResult.Success(delivery)
            }

            is AccountResult.Failure -> result
        }

    /** Polled while the app shows "sending"; a null payload means there is no live code. */
    override suspend fun resetDeliveryStatus(identifier: String): AccountResult<AccountResetDelivery?> =
        when (val result = execute("/auth/otp/status?identifier=${encodeQuery(identifier)}")) {
            is AccountResult.Success -> withContext(Dispatchers.Default) {
                AccountResult.Success(result.data.objectOrNull("delivery")?.let(::deliveryOf))
            }

            is AccountResult.Failure -> result
        }

    private fun deliveryOf(json: JsonObject): AccountResetDelivery? =
        runCatching { gson.fromJson(json, AccountResetDelivery::class.java) }.getOrNull()

    private fun encodeQuery(value: String): String = URLEncoder.encode(value, "UTF-8")

    /**
     * Build a report carries so the panel can list the versions its customers run.
     *
     * The name beside the code is what the owner sees on the panel's versions page, so a beta
     * build is recognizable there without decoding versionCode numbers.
     */
    private fun appVersionQuery(versionCode: Int = BuildConfig.VERSION_CODE): String =
        "versionCode=$versionCode&versionName=${encodeQuery(BuildConfig.VERSION_NAME)}"

    override suspend fun register(
        identifier: String,
        username: String,
        password: String,
        inviteCode: String?
    ): AccountResult<AccountAuth> {
        val body = bodyOf("identifier" to identifier, "username" to username, "password" to password)
        // An empty field is the same as "I don't have a code"; the server sees no invite at all.
        val invite = inviteCode?.trim().orEmpty()
        if (invite.isNotEmpty()) body.addProperty("invite_code", invite)
        return authResult(execute("/auth/register", body))
    }

    override suspend fun login(identifier: String, password: String): AccountResult<AccountAuth> =
        authResult(execute("/auth/login", bodyOf("identifier" to identifier, "password" to password)))

    override suspend fun applyInvite(code: String): AccountResult<AccountUser> =
        when (val result = execute("/invite/apply", bodyOf("code" to code))) {
            is AccountResult.Success -> userFrom(result.data)
            is AccountResult.Failure -> result
        }

    override suspend fun resetPassword(
        identifier: String,
        code: String,
        password: String
    ): AccountResult<AccountAuth> =
        authResult(
            execute(
                "/auth/password/reset",
                bodyOf("identifier" to identifier, "code" to code, "password" to password)
            )
        )

    /** Best effort: drops the remote session and always clears the local token. */
    override suspend fun logout() {
        if (hasSession()) execute("/auth/logout", JsonObject())
        signOut()
    }

    // ------------------------------------------------------------------ account

    override suspend fun me(): AccountResult<AccountUser> =
        when (val result = execute("/me?${appVersionQuery()}")) {
        is AccountResult.Success -> userFrom(result.data)
        is AccountResult.Failure -> result
    }

    override suspend fun cachedUser(): AccountUser? = withContext(Dispatchers.IO) {
        val raw = MmkvManager.decodeSettingsString(AppConfig.PREF_ACCOUNT_CACHE)
        if (raw.isNullOrBlank()) return@withContext null
        runCatching { gson.fromJson(raw, AccountUser::class.java) }.getOrNull()
    }

    override suspend fun saveCachedUser(user: AccountUser?) {
        withContext(Dispatchers.IO) {
            MmkvManager.encodeSettings(
                AppConfig.PREF_ACCOUNT_CACHE,
                if (user == null) "" else gson.toJson(user)
            )
        }
    }

    override suspend fun sessions(): AccountResult<List<AccountSession>> =
        sessionsFrom(execute("/sessions"))

    override suspend fun revokeSession(sessionId: String): AccountResult<List<AccountSession>> {
        val safe = sessionId.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,64}")) }
            ?: return AccountResult.Failure(AccountErrorCode.GENERIC)
        return when (val result = execute("/sessions/$safe", delete = true)) {
            is AccountResult.Success -> {
                // Revoking the session this app uses means its token is gone on the server.
                if (result.data.boolOrNull("signedOut") == true) clearSession()
                sessionsFrom(result)
            }

            is AccountResult.Failure -> result
        }
    }

    override suspend fun changePassword(
        currentPassword: String,
        password: String
    ): AccountResult<Unit> =
        when (
            val result = execute(
                "/auth/password/change",
                bodyOf("currentPassword" to currentPassword, "password" to password)
            )
        ) {
            is AccountResult.Success -> AccountResult.Success(Unit)
            is AccountResult.Failure -> result
        }

    override suspend fun appRelease(): AccountResult<AppRelease> =
        when (val result = execute("/app/version")) {
            is AccountResult.Success -> withContext(Dispatchers.Default) {
                val release = result.data.objectOrNull("app")
                    ?.let { runCatching { gson.fromJson(it, AppRelease::class.java) }.getOrNull() }
                if (release == null) AccountResult.Failure(AccountErrorCode.GENERIC)
                else AccountResult.Success(release)
            }

            is AccountResult.Failure -> result
        }

    override suspend fun orders(): AccountResult<List<AccountOrder>> =
        when (val result = execute("/orders")) {
            is AccountResult.Success -> withContext(Dispatchers.Default) {
                val array = result.data.get("orders") as? JsonArray
                    ?: return@withContext AccountResult.Failure(AccountErrorCode.GENERIC)
                val list = runCatching {
                    gson.fromJson(array, Array<AccountOrder>::class.java).toList()
                }.getOrNull() ?: return@withContext AccountResult.Failure(AccountErrorCode.GENERIC)
                AccountResult.Success(list)
            }

            is AccountResult.Failure -> result
        }

    private suspend fun sessionsFrom(
        result: AccountResult<JsonObject>
    ): AccountResult<List<AccountSession>> = when (result) {
        is AccountResult.Success -> withContext(Dispatchers.Default) {
            val array = result.data.get("sessions") as? JsonArray
                ?: return@withContext AccountResult.Success(emptyList())
            val list = runCatching {
                gson.fromJson(array, Array<AccountSession>::class.java).toList()
            }.getOrNull() ?: return@withContext AccountResult.Failure(AccountErrorCode.GENERIC)
            AccountResult.Success(list)
        }

        is AccountResult.Failure -> result
    }

    /** Reading the chat is also what marks the owner's replies as seen on the server. */
    override suspend fun supportThread(): AccountResult<SupportThread> =
        when (val result = execute("/support")) {
            is AccountResult.Success -> withContext(Dispatchers.Default) {
                val array = result.data.get("messages") as? JsonArray
                    ?: return@withContext AccountResult.Failure(AccountErrorCode.GENERIC)
                val messages = runCatching {
                    gson.fromJson(array, Array<SupportMessage>::class.java).toList()
                }.getOrNull() ?: return@withContext AccountResult.Failure(AccountErrorCode.GENERIC)
                AccountResult.Success(
                    SupportThread(
                        messages = messages,
                        unread = result.data.intOrNull("unread") ?: 0,
                        ownerTyping = result.data.objectOrNull("typing")?.boolOrNull("owner") == true
                    )
                )
            }

            is AccountResult.Failure -> result
        }

    override suspend fun sendSupportTyping() {
        // A dropped ping only costs one typing indicator; the caller has nothing to undo.
        execute("/support/typing", JsonObject())
    }

    override suspend fun sendSupportImage(
        bytes: ByteArray,
        mime: String,
        text: String,
        replyToId: String?
    ): AccountResult<List<SupportMessage>> {
        if (bytes.isEmpty()) return AccountResult.Failure(AccountErrorCode.INVALID_IMAGE)
        if (bytes.size > MAX_RECEIPT_BYTES) return AccountResult.Failure(AccountErrorCode.RECEIPT_TOO_LARGE)
        val mediaType = when (mime) {
            "image/png" -> "image/png".toMediaType()
            "image/webp" -> "image/webp".toMediaType()
            else -> "image/jpeg".toMediaType()
        }
        val query = buildString {
            append("/support/image?text=").append(encodeQuery(text))
            if (!replyToId.isNullOrBlank()) append("&replyTo=").append(encodeQuery(replyToId))
        }
        return supportResult(execute(query, rawBody = bytes to mediaType))
    }

    override suspend fun supportImage(messageId: String): AccountResult<ByteArray> {
        val safe = messageId.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,64}")) }
            ?: return AccountResult.Failure(AccountErrorCode.GENERIC)
        return executeBytes("/support/$safe/image")
    }

    override suspend fun sendSupportMessage(
        text: String,
        replyToId: String?
    ): AccountResult<List<SupportMessage>> {
        val body = bodyOf("text" to text)
        // The server quotes only a message of this conversation; an unknown id is dropped there.
        if (!replyToId.isNullOrBlank()) body.addProperty("replyTo", replyToId)
        return supportResult(execute("/support", body))
    }

    /** Toggles one emoji on a message; the id is validated here so it cannot alter the path. */
    override suspend fun toggleSupportReaction(
        messageId: String,
        emoji: String
    ): AccountResult<List<SupportMessage>> {
        val safe = messageId.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,64}")) }
            ?: return AccountResult.Failure(AccountErrorCode.GENERIC)
        return supportResult(execute("/support/$safe/reaction", bodyOf("emoji" to emoji)))
    }

    /**
     * Broadcasts the owner sent from the panel with a sequence above [since]. The background task
     * stores the newest sequence it showed, so a poll only ever returns messages not seen yet.
     */
    override suspend fun notifications(since: Long): AccountResult<NotificationPage> =
        when (
            val result = execute(
                "/notifications?since=${maxOf(0L, since)}&${appVersionQuery()}"
            )
        ) {
            is AccountResult.Success -> {
                val page = withContext(Dispatchers.Default) {
                    val array = result.data.get("notifications") as? JsonArray
                        ?: return@withContext null
                    val parsed = runCatching {
                        gson.fromJson(array, Array<PanelNotification>::class.java).toList()
                    }.getOrNull() ?: return@withContext null
                    NotificationPage(
                        notifications = parsed,
                        latestSeq = result.data.longOrNull("latestSeq") ?: 0L
                    )
                }
                if (page == null) AccountResult.Failure(AccountErrorCode.GENERIC)
                else AccountResult.Success(page)
            }

            is AccountResult.Failure -> result
        }

    /**
     * Both chat calls answer with the whole conversation, so the list on screen is replaced in one
     * step after a send instead of being merged locally.
     */
    private suspend fun supportResult(
        result: AccountResult<JsonObject>
    ): AccountResult<List<SupportMessage>> = when (result) {
        is AccountResult.Success -> {
            val messages = withContext(Dispatchers.Default) {
                val array = result.data.get("messages") as? JsonArray ?: return@withContext null
                runCatching { gson.fromJson(array, Array<SupportMessage>::class.java).toList() }
                    .getOrNull()
            }
            if (messages == null) AccountResult.Failure(AccountErrorCode.GENERIC)
            else AccountResult.Success(messages)
        }

        is AccountResult.Failure -> result
    }

    override suspend fun plans(): AccountResult<List<AccountPlan>> = when (val result = execute("/plans")) {
        is AccountResult.Success -> {
            val array = result.data.get("plans") as? JsonArray
            if (array == null) {
                AccountResult.Failure(AccountErrorCode.GENERIC)
            } else {
                withContext(Dispatchers.Default) {
                    runCatching { gson.fromJson(array, Array<AccountPlan>::class.java).toList() }
                        .map { AccountResult.Success(it) }
                        .getOrElse { AccountResult.Failure(AccountErrorCode.GENERIC) }
                }
            }
        }

        is AccountResult.Failure -> result
    }

/**
     * Preview only: the percent lets the plan list show the discounted totals before an order is
     * created. The order itself is priced again by the server.
     */
    override suspend fun checkDiscount(code: String, planId: String): AccountResult<AccountDiscount> =
        when (val result = execute("/discounts/check", bodyOf("code" to code, "plan_id" to planId))) {
            is AccountResult.Success -> {
                val discount = withContext(Dispatchers.Default) {
                    val json = result.data.objectOrNull("discount") ?: return@withContext null
                    val checked = json.stringOrNull("code")?.takeIf { it.isNotBlank() } ?: return@withContext null
                    val percent = json.get("percent")
                        ?.takeIf { it.isJsonPrimitive }
                        ?.let { runCatching { it.asInt }.getOrNull() }
                        ?: return@withContext null
                    AccountDiscount(code = checked, percent = percent)
                }
                if (discount == null) AccountResult.Failure(AccountErrorCode.GENERIC)
                else AccountResult.Success(discount)
            }

            is AccountResult.Failure -> result
        }

    override suspend fun createOrder(planId: String, discountCode: String?): AccountResult<AccountOrder> {
        val body = bodyOf("plan_id" to planId)
        val code = discountCode?.trim().orEmpty()
        if (code.isNotEmpty()) body.addProperty("discount_code", code)
        return orderResult(execute("/orders", body))
    }

    override suspend fun paymentInfo(): AccountResult<PaymentInfo> = when (val result = execute("/payment/info")) {
        is AccountResult.Success -> {
            val info = withContext(Dispatchers.Default) {
                val payment = result.data.objectOrNull("payment") ?: return@withContext null
                val card = payment.objectOrNull("card")
                val number = card?.stringOrNull("number")
                if (number.isNullOrBlank()) {
                    null
                } else {
                    PaymentInfo(
                        available = payment.get("available")?.let { runCatching { it.asBoolean }.getOrNull() } ?: true,
                        card = PaymentCard(
                            number = number.filter(Char::isDigit),
                            holder = card.stringOrNull("holder"),
                            bank = card.stringOrNull("bank")
                        ),
                        notes = payment.get("notes")
                            ?.takeIf { it.isJsonArray }
                            ?.asJsonArray
                            ?.mapNotNull { element ->
                                runCatching { element.asString }.getOrNull()?.trim()?.takeIf(String::isNotEmpty)
                            }
                            ?: emptyList(),
                        // An older panel does not send this field; 0 means no mandatory wait.
                        readSeconds = payment.get("readSeconds")
                            ?.takeIf { it.isJsonPrimitive }
                            ?.let { runCatching { it.asInt }.getOrNull() }
                            ?: 0
                    )
                }
            }
            if (info == null) AccountResult.Failure(AccountErrorCode.PAYMENT_UNAVAILABLE)
            else AccountResult.Success(info)
        }

        is AccountResult.Failure -> result
    }

    override suspend fun order(orderId: String): AccountResult<AccountOrder> {
        val safe = safeOrderId(orderId) ?: return AccountResult.Failure(AccountErrorCode.ORDER_NOT_FOUND)
        return orderResult(execute("/orders/$safe"))
    }

    override suspend fun uploadReceipt(
        orderId: String,
        bytes: ByteArray,
        mime: String
    ): AccountResult<AccountOrder> {
        val safe = safeOrderId(orderId) ?: return AccountResult.Failure(AccountErrorCode.ORDER_NOT_FOUND)
        if (bytes.isEmpty()) return AccountResult.Failure(AccountErrorCode.INVALID_IMAGE)
        if (bytes.size > MAX_RECEIPT_BYTES) return AccountResult.Failure(AccountErrorCode.RECEIPT_TOO_LARGE)
        val mediaType = when (mime) {
            "image/png" -> "image/png".toMediaType()
            "image/webp" -> "image/webp".toMediaType()
            else -> "image/jpeg".toMediaType()
        }
        return orderResult(execute("/orders/$safe/receipt", rawBody = bytes to mediaType))
    }

    override suspend fun cancelOrder(orderId: String): AccountResult<AccountOrder> {
        val safe = safeOrderId(orderId) ?: return AccountResult.Failure(AccountErrorCode.ORDER_NOT_FOUND)
        return orderResult(execute("/orders/$safe/cancel", JsonObject()))
    }

    private fun safeOrderId(orderId: String): String? =
        orderId.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,64}")) }

    private suspend fun orderResult(result: AccountResult<JsonObject>): AccountResult<AccountOrder> =
        when (result) {
            is AccountResult.Success -> {
                val order = withContext(Dispatchers.Default) {
                    result.data.objectOrNull("order")
                        ?.let { runCatching { gson.fromJson(it, AccountOrder::class.java) }.getOrNull() }
                }
                if (order == null) AccountResult.Failure(AccountErrorCode.GENERIC)
                else AccountResult.Success(order)
            }

            is AccountResult.Failure -> result
        }

    /** Banners the panel wants on the main screen; the panel filters them by this build's version. */
    suspend fun inAppMessages(versionCode: Int): AccountResult<List<AppMessage>> =
        when (val result = execute("/messages?${appVersionQuery(versionCode)}")) {
            is AccountResult.Success -> {
                val messages = withContext(Dispatchers.Default) {
                    result.data.getAsJsonArray("messages")
                        ?.mapNotNull { element ->
                            runCatching { gson.fromJson(element, AppMessage::class.java) }.getOrNull()
                        }
                        ?: emptyList()
                }
                AccountResult.Success(messages)
            }

            is AccountResult.Failure -> result
        }

    override suspend fun ads(): AccountResult<List<AppAd>> = ads(BuildConfig.VERSION_CODE)

    /** One anonymous "connection started" ping; the panel stores only a daily count. */
    suspend fun reportConnect(configName: String?) {
        val body = JsonObject()
        val name = configName?.trim().orEmpty()
        if (name.isNotEmpty()) body.addProperty("config", name.take(80))
        execute("/stats/connect", body = body)
    }

    /** Impressions already sent in this app run, so recomposition cannot inflate the counters. */
    private val reportedViews = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /**
     * Reports that one ad or message was actually shown. Once per item per app run; the panel only
     * moves a counter. A failed send is forgotten so the next display can try again.
     */
    suspend fun reportView(type: String, id: String) {
        val safe = id.trim().take(64)
        if (safe.isEmpty()) return
        val key = "$type:$safe"
        if (!reportedViews.add(key)) return
        val body = JsonObject()
        body.addProperty("type", type)
        body.addProperty("id", safe)
        if (execute("/stats/view", body = body) !is AccountResult.Success) {
            reportedViews.remove(key)
        }
    }

    override suspend fun reportAdView(id: String) = reportView("ad", id)

    override suspend fun reportMessageView(id: String) = reportView("message", id)

    /** Promotional cards the panel publishes for this build's version. */
    suspend fun ads(versionCode: Int): AccountResult<List<AppAd>> =
        when (val result = execute("/ads?${appVersionQuery(versionCode)}")) {
            is AccountResult.Success -> {
                val ads = withContext(Dispatchers.Default) {
                    result.data.getAsJsonArray("ads")
                        ?.mapNotNull { element ->
                            runCatching { gson.fromJson(element, AppAd::class.java) }.getOrNull()
                        }
                        ?: emptyList()
                }
                AccountResult.Success(ads)
            }

            is AccountResult.Failure -> result
        }

    // ------------------------------------------------------------------ transport

    private suspend fun execute(
        path: String,
        body: JsonObject? = null,
        rawBody: Pair<ByteArray, MediaType>? = null,
        delete: Boolean = false
    ): AccountResult<JsonObject> =
        withContext(Dispatchers.IO) {
            val base = readApiBase()
                ?: return@withContext AccountResult.Failure(AccountErrorCode.INVALID_SERVER_ADDRESS)
            val builder = Request.Builder()
                .url(base + BASE_PATH + path)
                .header("Accept", "application/json")
            sessionToken()?.let { builder.header("Authorization", "Bearer $it") }
            val request = try {
                when {
                    delete -> builder.delete().build()
                    rawBody != null ->
                        builder.post(rawBody.first.toRequestBody(rawBody.second)).build()

                    body == null -> builder.get().build()
                    else -> builder.post(body.toString().toRequestBody(JSON_MEDIA_TYPE)).build()
                }
            } catch (e: IllegalArgumentException) {
                LogUtil.e(TAG, "Account request rejected an invalid URL for $path", e)
                return@withContext AccountResult.Failure(AccountErrorCode.INVALID_SERVER_ADDRESS)
            }

            try {
                client.newCall(request).execute().use { response ->
                    val payload = runCatching { JsonParser.parseString(response.body.string()).asJsonObject }
                        .getOrNull()
                    if (response.isSuccessful && payload != null) {
                        return@withContext AccountResult.Success(payload)
                    }
                    val code = payload?.errorCode()
                    LogUtil.w(TAG, "Account request failed for $path: HTTP ${response.code} ${code ?: "no_code"}")
                    if (code == "session_expired" || code == "unauthorized") signOut()
                    return@withContext AccountResult.Failure(mapError(code, response.code))
                }
            } catch (e: IOException) {
                LogUtil.w(TAG, "Account request could not reach the server for $path", e)
                AccountResult.Failure(AccountErrorCode.NETWORK)
            }
        }

    private suspend fun authResult(result: AccountResult<JsonObject>): AccountResult<AccountAuth> =
        when (result) {
            is AccountResult.Success -> {
                val auth = withContext(Dispatchers.Default) {
                    AccountAuth(
                        token = result.data.stringOrNull("token"),
                        expiresAt = result.data.longOrNull("expiresAt") ?: 0,
                        user = result.data.objectOrNull("user")
                            ?.let { runCatching { gson.fromJson(it, AccountUser::class.java) }.getOrNull() }
                    )
                }
                if (auth.token.isNullOrEmpty() || auth.user == null) {
                    AccountResult.Failure(AccountErrorCode.GENERIC)
                } else {
                    setSession(auth)
                    auth.user?.let { saveCachedUser(it) }
                    // The account owns the server list, so the link a guest scanned in from the
                    // welcome flow is dropped here. Every entry into a session (sign-in, sign-up,
                    // password reset) completes in this function, so none of them can miss it.
                    AccountSubscriptionSync.clearGuestSubscription()
                    AccountResult.Success(auth)
                }
            }

            is AccountResult.Failure -> result
        }

    private suspend fun userFrom(json: JsonObject): AccountResult<AccountUser> {
        val user = withContext(Dispatchers.Default) {
            json.objectOrNull("user")
                ?.let { runCatching { gson.fromJson(it, AccountUser::class.java) }.getOrNull() }
        }
        if (user == null) return AccountResult.Failure(AccountErrorCode.GENERIC)
        // Every answer that carried the account refreshes the offline copy used when it fails.
        saveCachedUser(user)
        return AccountResult.Success(user)
    }

    private fun mapError(code: String?, httpStatus: Int): AccountErrorCode = when (code) {
        "invalid_credentials" -> AccountErrorCode.INVALID_CREDENTIALS
        "code_invalid", "code_expired" -> AccountErrorCode.INVALID_CODE
        "rate_limited", "too_many_attempts" -> AccountErrorCode.RATE_LIMITED
        "channel_unavailable" -> AccountErrorCode.RESET_CHANNEL_UNAVAILABLE
        "destination_required" -> AccountErrorCode.RESET_DESTINATION_REQUIRED
        "invalid_destination" -> AccountErrorCode.RESET_DESTINATION_INVALID
        "already_registered" -> AccountErrorCode.ALREADY_REGISTERED
        // Without these two the sign-up form shows "an error occurred" for a taken username.
        "username_taken" -> AccountErrorCode.USERNAME_TAKEN
        "invalid_username" -> AccountErrorCode.INVALID_USERNAME
        "account_not_found" -> AccountErrorCode.ACCOUNT_NOT_FOUND
        "account_blocked" -> AccountErrorCode.ACCOUNT_BLOCKED
        "session_expired", "unauthorized" -> AccountErrorCode.SESSION_EXPIRED
        "weak_password" -> AccountErrorCode.WEAK_PASSWORD
        "wrong_password" -> AccountErrorCode.WRONG_PASSWORD
        "invalid_identifier" -> AccountErrorCode.INVALID_IDENTIFIER
        "payment_unavailable", "receipts_unavailable" -> AccountErrorCode.PAYMENT_UNAVAILABLE
        "unsupported_media_type" -> AccountErrorCode.INVALID_IMAGE
        "payload_too_large" -> AccountErrorCode.RECEIPT_TOO_LARGE
        "order_not_found" -> AccountErrorCode.ORDER_NOT_FOUND
        "order_not_reviewable", "order_not_pending" -> AccountErrorCode.ORDER_STATE_CHANGED
        "discount_invalid" -> AccountErrorCode.DISCOUNT_INVALID
        "discount_expired" -> AccountErrorCode.DISCOUNT_EXPIRED
        "discount_exhausted" -> AccountErrorCode.DISCOUNT_EXHAUSTED
        "invite_code_invalid" -> AccountErrorCode.INVITE_CODE_INVALID
        "invite_already_applied" -> AccountErrorCode.INVITE_ALREADY_APPLIED
        "invite_too_late" -> AccountErrorCode.INVITE_TOO_LATE
        else -> when (httpStatus) {
            413 -> AccountErrorCode.RECEIPT_TOO_LARGE
            415 -> AccountErrorCode.INVALID_IMAGE
            401 -> AccountErrorCode.INVALID_CREDENTIALS
            429 -> AccountErrorCode.RATE_LIMITED
            else -> AccountErrorCode.GENERIC
        }
    }

    private fun bodyOf(vararg fields: Pair<String, String>): JsonObject = JsonObject().apply {
        fields.forEach { (name, value) -> addProperty(name, value) }
    }

    private fun JsonObject.errorCode(): String? {
        val error = get("error") as? JsonObject ?: return null
        val code = error.get("code") ?: return null
        return if (code.isJsonPrimitive) code.asString else null
    }

    private fun JsonObject.stringOrNull(name: String): String? =
        get(name)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asString }.getOrNull() }

    private fun JsonObject.longOrNull(name: String): Long? =
        get(name)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asLong }.getOrNull() }

    private fun JsonObject.objectOrNull(name: String): JsonObject? = get(name) as? JsonObject

    private fun JsonObject.intOrNull(name: String): Int? =
        get(name)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asInt }.getOrNull() }

    private fun JsonObject.boolOrNull(name: String): Boolean? =
        get(name)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asBoolean }.getOrNull() }

    /** Raw response for a picture; a non-image error body is read for its code only. */
    private suspend fun executeBytes(path: String): AccountResult<ByteArray> =
        withContext(Dispatchers.IO) {
            val base = readApiBase()
                ?: return@withContext AccountResult.Failure(AccountErrorCode.INVALID_SERVER_ADDRESS)
            val builder = Request.Builder().url(base + BASE_PATH + path).header("Accept", "image/*")
            sessionToken()?.let { builder.header("Authorization", "Bearer $it") }
            val request = try {
                builder.get().build()
            } catch (e: IllegalArgumentException) {
                LogUtil.e(TAG, "Account image rejected an invalid URL for $path", e)
                return@withContext AccountResult.Failure(AccountErrorCode.INVALID_SERVER_ADDRESS)
            }
            try {
                client.newCall(request).execute().use { response ->
                    val body = response.body.bytes()
                    if (response.isSuccessful && body.isNotEmpty()) {
                        return@withContext AccountResult.Success(body)
                    }
                    val code = runCatching {
                        JsonParser.parseString(body.toString(Charsets.UTF_8)).asJsonObject.errorCode()
                    }.getOrNull()
                    AccountResult.Failure(mapError(code, response.code))
                }
            } catch (e: IOException) {
                LogUtil.w(TAG, "Account image could not reach the server for $path", e)
                AccountResult.Failure(AccountErrorCode.NETWORK)
            }
        }
}
