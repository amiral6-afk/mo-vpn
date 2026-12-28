package com.v2ray.ang.ui.account

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.viewModelScope
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.account.AccountAuth
import com.v2ray.ang.dto.account.AccountDiscount
import com.v2ray.ang.dto.account.AccountErrorCode
import com.v2ray.ang.dto.account.AccountOrder
import com.v2ray.ang.dto.account.AccountResetDelivery
import com.v2ray.ang.dto.account.AccountResult
import com.v2ray.ang.dto.account.AccountSession
import com.v2ray.ang.dto.account.AccountUser
import com.v2ray.ang.dto.account.NotificationPage
import com.v2ray.ang.dto.account.PaymentInfo
import com.v2ray.ang.dto.account.SupportMessage
import com.v2ray.ang.dto.account.SupportThread
import com.v2ray.ang.handler.AccountManager
import com.v2ray.ang.handler.AccountRepository
import com.v2ray.ang.handler.AccountSubscriptionSync
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.ui.base.BaseViewModel
import com.v2ray.ang.util.ReceiptImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Owns account screen state, validation and API calls.
 *
 * Network work runs through [AccountRepository], which is injectable for JVM tests. Every state
 * transition lives in an `internal` pure function so success and failure branches can be asserted
 * without a dispatcher, a server, or MMKV.
 */
class AccountViewModel(
    application: Application,
    private val repository: AccountRepository
) : BaseViewModel(application) {

    constructor(application: Application) : this(application, AccountManager)

    private val _uiState = MutableStateFlow(AccountUiState())
    val uiState: StateFlow<AccountUiState> = _uiState.asStateFlow()

    private var resendJob: Job? = null
    private var initializeJob: Job? = null
    private var readCountdownJob: Job? = null
    private var paymentCountdownJob: Job? = null

    /**
     * Restores the saved server address and session off the main thread and chooses the first
     * screen once per ViewModel lifetime.
     */
    fun initialize() {
        if (initializeJob != null) return
        initializeJob = viewModelScope.launch {
            val base = repository.apiBase()
            val hasSession = base != null && repository.hasSession()
            update { afterInitialize(it, base, hasSession) }
            loadAds()
            loadServices()
            if (hasSession) refresh()
        }
    }

    fun onAction(action: AccountAction) {
        when (action) {
            is AccountAction.AdShown -> {
                if (action.adId.isNotBlank()) {
                    viewModelScope.launch { repository.reportAdView(action.adId) }
                }
            }
            is AccountAction.UpdateIdentifier -> update { it.copy(identifier = action.value) }
            is AccountAction.UpdateUsername -> update { it.copy(username = action.value) }
            is AccountAction.UpdatePassword -> update { it.copy(password = action.value) }
            is AccountAction.UpdateConfirmPassword -> update { it.copy(confirmPassword = action.value) }
            is AccountAction.UpdateNewPassword -> update { it.copy(newPassword = action.value) }
            is AccountAction.UpdateCode -> update { it.copy(code = action.value.take(6)) }
            is AccountAction.UpdateInviteCode -> update {
                // The server stores codes uppercase and never longer than 24 characters.
                it.copy(
                    inviteCode = action.value.uppercase(Locale.ROOT).take(MAX_DISCOUNT_CODE_LENGTH),
                    inviteError = null
                )
            }
            AccountAction.OpenSignIn -> showScreen(AccountScreen.SIGN_IN)
            AccountAction.OpenRegister -> showScreen(AccountScreen.REGISTER)
            AccountAction.OpenReset -> openReset()
            AccountAction.SignIn -> signIn()
            AccountAction.Register -> register()
            AccountAction.ApplyInviteCode -> applyInvite()
            AccountAction.SkipInviteCode -> skipInvite()
            AccountAction.RequestResetCode -> loadResetChannels()
            AccountAction.SendResetCode -> sendResetCode()
            is AccountAction.SelectResetChannel -> update {
                it.copy(
                    resetChannel = action.channel,
                    resetDestination = "",
                    resetDelivery = null,
                    code = "",
                    error = null
                )
            }
            is AccountAction.UpdateResetDestination -> update {
                it.copy(resetDestination = action.destination, error = null)
            }

            AccountAction.RefreshResetDelivery -> refreshResetDelivery()
            AccountAction.ResetPassword -> resetPassword()
            AccountAction.ResendCode -> resendCode()
            AccountAction.Refresh -> refresh()
            is AccountAction.SelectService -> selectService(action.id)
            AccountAction.OpenPlans -> openPlans()
            AccountAction.RefreshPlans -> loadPlans()
            AccountAction.OpenSupport -> showScreen(AccountScreen.SUPPORT)
            AccountAction.RefreshSupport -> loadSupport()
            is AccountAction.UpdateSupportDraft -> {
                update { it.copy(supportDraft = action.value.take(MAX_SUPPORT_LENGTH)) }
                pingSupportTyping(action.value)
            }

            AccountAction.SendSupportMessage -> sendSupportMessage()
            is AccountAction.AttachSupportImage -> attachSupportImage(action.uri)
            is AccountAction.ReplySupportMessage -> update {
                it.copy(supportReplyToId = action.messageId)
            }

            AccountAction.CancelSupportReply -> update { it.copy(supportReplyToId = null) }
            is AccountAction.ReactSupportMessage -> reactToSupportMessage(action.messageId, action.emoji)
            AccountAction.OpenInvite -> showScreen(AccountScreen.INVITE)
            AccountAction.OpenInbox -> {
                showScreen(AccountScreen.INBOX)
                loadNotifications()
            }

            is AccountAction.RefreshNotifications -> loadNotifications(action.silent)
            AccountAction.OpenOrders -> {
                showScreen(AccountScreen.ORDERS)
                loadOrders()
            }

            is AccountAction.RefreshOrders -> loadOrders(action.silent)
            AccountAction.OpenSecurity -> {
                showScreen(AccountScreen.SECURITY)
                update { it.copy(error = null, notice = null) }
                loadSessions()
            }

            is AccountAction.RefreshSessions -> loadSessions(action.silent)
            is AccountAction.RevokeSession -> revokeSession(action.sessionId)
            is AccountAction.UpdateCurrentPassword -> update {
                it.copy(currentPasswordDraft = action.value)
            }

            is AccountAction.UpdateNewPasswordDraft -> update {
                it.copy(newPasswordDraft = action.value)
            }

            is AccountAction.UpdateConfirmNewPassword -> update {
                it.copy(confirmNewPasswordDraft = action.value)
            }

            AccountAction.ChangePassword -> changePassword()
            is AccountAction.Purchase -> purchase(action.planId)
            is AccountAction.UpdateDiscountCode -> updateDiscountCode(action.value)
            AccountAction.ApplyDiscount -> applyDiscount()
            AccountAction.ClearDiscount -> clearDiscount()
            AccountAction.OpenPayment -> openPayment()
            AccountAction.AcceptNotes -> update { afterAcceptNotes(it) }
            AccountAction.OpenNotes -> update { it.copy(paymentNotesDialog = true) }
            AccountAction.CloseNotes -> update { it.copy(paymentNotesDialog = false) }
            AccountAction.RefreshPaymentInfo -> loadPaymentInfo(force = true)
            is AccountAction.UploadReceipt -> uploadReceipt(action.uri)
            is AccountAction.RefreshOrder -> refreshOrder(action.silent)
            AccountAction.CancelOrder -> cancelOrder()
            AccountAction.SignOut -> signOut()
            AccountAction.ConsumePaymentUrl -> update { it.copy(paymentUrl = null) }
            AccountAction.DismissError -> update { it.copy(error = null) }
            AccountAction.DismissNotice -> update { it.copy(notice = null) }
            AccountAction.Back -> back()
        }
    }

    // ------------------------------------------------------------------ actions

    /** Last typing ping, so a long message sends a handful of pings instead of one per key. */
    private var lastTypingPingAt = 0L

    /** Tells the panel the customer is writing; throttled to one ping every four seconds. */
    private fun pingSupportTyping(value: String) {
        if (value.isBlank() || _uiState.value.screen != AccountScreen.SUPPORT) return
        val now = System.currentTimeMillis()
        if (now - lastTypingPingAt < 4_000L) return
        lastTypingPingAt = now
        viewModelScope.launch { repository.sendSupportTyping() }
    }

    private fun showScreen(screen: AccountScreen) {
        update { it.copy(screen = screen, error = null, notice = null) }
    }

    private fun signIn() {
        val state = _uiState.value
        // Sign-in accepts an email, a phone number or the account's username.
        AccountValidation.validateLoginId(state.identifier)?.let {
            update { current -> current.copy(error = it) }
            return
        }
        val password = state.password.trim()
        AccountValidation.validatePassword(password)?.let {
            update { current -> current.copy(error = it) }
            return
        }
        val identifier = AccountValidation.normalizeLoginId(state.identifier)
        request(
            call = { repository.login(identifier, password) },
            onSuccess = ::afterAuthSuccess
        )
    }

    /**
     * Registration uses the password only; no code is sent or required. The repeated password is
     * mandatory and must match before any request is made.
     */
    private fun register() {
        val state = _uiState.value
        registerValidationError(state)?.let {
            update { current -> current.copy(error = it) }
            return
        }
        val password = state.password.trim()
        val identifier = AccountValidation.normalizeIdentifier(state.identifier)
        request(
            call = { repository.register(identifier, state.username.trim(), password) },
            onSuccess = ::afterRegistered
        )
    }

    /**
     * What the sign-up form can reject on its own; null means the request should be sent.
     *
     * Password strength is deliberately not checked here: the server reports an address that
     * already has an account before it judges the password, and a local check would replace that
     * message with a misleading password error.
     */
    internal fun registerValidationError(state: AccountUiState): AccountErrorCode? {
        AccountValidation.validateIdentifier(state.identifier)?.let { return it }
        AccountValidation.validateUsername(state.username)?.let { return it }
        val password = state.password.trim()
        return AccountValidation.validatePasswordConfirmation(password, state.confirmPassword.trim())
    }

    /**
     * The account exists now. The invite code is asked on this success screen instead of the form,
     * so signing up never depends on having one.
     */
    private fun applyInvite() {
        val code = _uiState.value.inviteCode.trim()
        if (code.isEmpty()) {
            update { it.copy(inviteError = AccountErrorCode.INVITE_CODE_INVALID) }
            return
        }
        viewModelScope.launch {
            update { it.copy(isLoading = true, inviteError = null, error = null) }
            when (val result = repository.applyInvite(code)) {
                is AccountResult.Success -> update {
                    // Applying from the invite section keeps that page open so the new member list
                    // shows up at once; the sign-up screen still closes into the account page.
                    if (it.screen == AccountScreen.INVITE) {
                        it.copy(
                            user = result.data,
                            inviteCode = "",
                            inviteError = null,
                            isLoading = false,
                            error = null,
                            notice = AccountNotice.INVITE_APPLIED
                        )
                    } else {
                        afterInviteApplied(it, result.data)
                    }
                }
                is AccountResult.Failure ->
                    update { it.copy(isLoading = false, inviteError = result.code) }
            }
        }
    }

    /** Leaves the success screen without an invite code; the account is already usable. */
    private fun skipInvite() {
        update {
            it.copy(
                screen = AccountScreen.ACCOUNT,
                inviteCode = "",
                inviteError = null,
                error = null
            )
        }
    }

    /** Opens the forgot-password flow, keeping the typed identifier for reuse. */
    private fun openReset() {
        cancelResend()
        update {
            it.copy(
                screen = AccountScreen.RESET,
                code = "",
                newPassword = "",
                resendRemaining = 0,
                resetChannels = emptyList(),
                resetChannel = null,
                resetDelivery = null,
                resetChannelsLoading = false,
                error = null,
                notice = null
            )
        }
    }

    /** Step one: the customer chooses the app that should carry the code. */
    private fun loadResetChannels() {
        val state = _uiState.value
        AccountValidation.validateLoginId(state.identifier)?.let {
            update { current -> current.copy(error = it) }
            return
        }
        val identifier = AccountValidation.normalizeLoginId(state.identifier)
        viewModelScope.launch {
            update {
                it.copy(
                    resetChannelsLoading = true,
                    resetChannels = emptyList(),
                    resetChannel = null,
                    resetDestination = "",
                    resetDelivery = null,
                    code = "",
                    error = null,
                    notice = null
                )
            }
            when (val result = repository.resetChannels(identifier)) {
                is AccountResult.Success -> update {
                    it.copy(
                        resetChannelsLoading = false,
                        resetChannels = result.data,
                        resetChannel = result.data.firstOrNull()?.id,
                        error = if (result.data.isEmpty()) {
                            AccountErrorCode.RESET_CHANNEL_UNAVAILABLE
                        } else {
                            null
                        }
                    )
                }

                is AccountResult.Failure -> update {
                    it.copy(resetChannelsLoading = false, error = result.code)
                }
            }
        }
    }

    /** Step two: the code is sent through the selected app; its status is polled afterwards. */
    private fun sendResetCode() {
        val state = _uiState.value
        AccountValidation.validateLoginId(state.identifier)?.let {
            update { current -> current.copy(error = it) }
            return
        }
        val channel = state.resetChannel
        if (channel == null) {
            loadResetChannels()
            return
        }
        // A chat app has no stored address, so the typed one is required before anything is sent.
        resetDestinationError(state)?.let { problem ->
            update { current -> current.copy(error = problem) }
            return
        }
        val selected = state.resetChannels.firstOrNull { it.id == channel }
        val destination = if (selected?.needsDestination == true) state.resetDestination.trim() else null
        val identifier = AccountValidation.normalizeLoginId(state.identifier)
        viewModelScope.launch {
            update { it.copy(isLoading = true, error = null) }
            when (val result = repository.requestResetCode(identifier, channel, destination)) {
                is AccountResult.Success -> {
                    update { current -> afterResetCodeRequested(current, result.data) }
                    startResendCountdown(OTP_RESEND_SECONDS)
                }

                is AccountResult.Failure -> update {
                    it.copy(isLoading = false, error = result.code)
                }
            }
        }
    }

    /** Null when the picked app can receive the code; channel format errors are the panel's job. */
    internal fun resetDestinationError(state: AccountUiState): AccountErrorCode? {
        val selected = state.resetChannels.firstOrNull { it.id == state.resetChannel } ?: return null
        if (!selected.needsDestination) return null
        return if (state.resetDestination.isBlank()) {
            AccountErrorCode.RESET_DESTINATION_REQUIRED
        } else {
            null
        }
    }

    private fun resendCode() {
        val state = _uiState.value
        if (state.resendRemaining > 0) return
        if (state.resetChannels.isEmpty()) {
            loadResetChannels()
            return
        }
        sendResetCode()
    }

    /** Polled only while a send is in flight, so a delivered code appears by itself. */
    private fun refreshResetDelivery() {
        val state = _uiState.value
        if (state.screen != AccountScreen.RESET || state.resetDelivery?.isSending != true) return
        val identifier = AccountValidation.normalizeLoginId(state.identifier)
        if (identifier.isEmpty()) return
        viewModelScope.launch {
            when (val result = repository.resetDeliveryStatus(identifier)) {
                is AccountResult.Success -> update {
                    val delivery = result.data ?: return@update it
                    it.copy(resetDelivery = delivery)
                }

                is AccountResult.Failure -> Unit
            }
        }
    }

    /** Completes the forgot-password flow and signs the user in with the new password. */
    private fun resetPassword() {
        val state = _uiState.value
        AccountValidation.validateLoginId(state.identifier)?.let {
            update { current -> current.copy(error = it) }
            return
        }
        AccountValidation.validateCode(state.code)?.let {
            update { current -> current.copy(error = it) }
            return
        }
        val password = state.newPassword.trim()
        AccountValidation.validatePassword(password)?.let {
            update { current -> current.copy(error = it) }
            return
        }
        val identifier = AccountValidation.normalizeLoginId(state.identifier)
        request(
            call = { repository.resetPassword(identifier, state.code.trim(), password) },
            onSuccess = ::afterAuthSuccess
        )
    }

    /** Ads are public; a failure keeps the previous cards instead of clearing the screen. */
    private fun loadAds() {
        viewModelScope.launch {
            if (repository.apiBase() == null) return@launch
            when (val result = repository.ads()) {
                is AccountResult.Success -> update { it.copy(ads = result.data) }
                is AccountResult.Failure -> Unit
            }
        }
    }

    /**
     * Re-reads the account payload and stores it for offline use. A failure falls back to the last
     * stored payload, so a flaky panel connection never blanks the plan and the support entry.
     */
    private fun refresh() {
        loadAds()
        viewModelScope.launch {
            update { it.copy(isLoading = true, error = null) }
            val result = if (repository.hasSession()) {
                repository.me()
            } else {
                AccountResult.Failure(AccountErrorCode.SESSION_EXPIRED)
            }
            when (result) {
                is AccountResult.Success -> {
                    repository.saveCachedUser(result.data)
                    update { afterUserLoaded(it, result.data).copy(isLoading = false) }
                    loadServices()
                    syncSubscription()
                }

                is AccountResult.Failure -> {
                    // Read off the state lambda: the cache lives on disk, so it is a suspend call.
                    val cached = repository.cachedUser()
                    update {
                        afterRefreshFailed(it, result.code, cached).copy(isLoading = false)
                    }
                }
            }
        }
        loadAppRelease()
    }

    /**
     * Reads the subscriptions stored on this device as the services the account page lists.
     *
     * The group id is the identity, so adding or removing a group never renames the active one.
     * Disk work stays off the main thread; the state only receives the finished list.
     */
    private fun loadServices() {
        viewModelScope.launch {
            val services = withContext(Dispatchers.IO) { readServices() }
            update { afterServicesLoaded(it, services) }
        }
    }

    private fun readServices(): List<AccountService> {
        val activeId = MmkvManager.decodeSettingsString(AppConfig.CACHE_SUBSCRIPTION_ID, "").orEmpty()
        return MmkvManager.decodeSubscriptions().map { cache ->
            AccountService(
                id = cache.guid,
                name = cache.subscription.remarks,
                active = cache.guid == activeId
            )
        }
    }

    /**
     * Makes one stored group the service the app connects with. The main screen reads the same
     * preference, and the setup flag makes it reload its groups when the account page closes.
     */
    private fun selectService(id: String) {
        if (id.isBlank()) return
        viewModelScope.launch {
            val applied = withContext(Dispatchers.IO) {
                val exists = MmkvManager.decodeSubscription(id) != null
                if (exists) {
                    MmkvManager.encodeSettings(AppConfig.CACHE_SUBSCRIPTION_ID, id)
                    SettingsChangeManager.makeSetupGroupTab()
                }
                exists
            }
            if (applied) update { afterServiceSelected(it, id) }
        }
    }

    /** The update card is public, so a failure is silent: no card is simply shown. */
    private fun loadAppRelease() {
        viewModelScope.launch {
            val result = repository.appRelease()
            if (result is AccountResult.Success) {
                update { it.copy(appRelease = result.data) }
            }
        }
    }

    /**
     * Reads the inbox.
     *
     * [silent] is the automatic poll of the open inbox: no spinner, and a failed check leaves the
     * list and the last error alone instead of blanking what the user is looking at.
     */
    private fun loadNotifications(silent: Boolean = false) {
        if (silent) {
            viewModelScope.launch {
                val result = repository.notifications(0)
                if (result is AccountResult.Success) {
                    update { afterNotifications(it, result.data) }
                }
            }
            return
        }
        viewModelScope.launch {
            update { it.copy(notificationsLoading = true, error = null) }
            when (val result = repository.notifications(0)) {
                is AccountResult.Success -> update { afterNotifications(it, result.data) }

                is AccountResult.Failure -> update {
                    it.copy(notificationsLoading = false, error = result.code)
                }
            }
        }
    }

    /** Newest message first; the inbox shows the last thing the owner sent at the top. */
    internal fun afterNotifications(
        state: AccountUiState,
        page: NotificationPage
    ): AccountUiState = state.copy(
        notificationsLoading = false,
        notifications = page.notifications.sortedByDescending { item -> item.seq }
    )

    /**
     * Reads the order list.
     *
     * [silent] is the automatic poll of the open list: no spinner, and a failed check leaves the
     * rows and the last error alone while an approval happens in the panel.
     */
    private fun loadOrders(silent: Boolean = false) {
        if (silent) {
            viewModelScope.launch {
                val result = repository.orders()
                if (result is AccountResult.Success) update { afterOrders(it, result.data) }
            }
            return
        }
        viewModelScope.launch {
            update { it.copy(ordersLoading = true, error = null) }
            when (val result = repository.orders()) {
                is AccountResult.Success -> update { afterOrders(it, result.data) }

                is AccountResult.Failure -> update {
                    it.copy(ordersLoading = false, error = result.code)
                }
            }
        }
    }

    /** The server owns the order list, so its answer replaces what the screen shows. */
    internal fun afterOrders(state: AccountUiState, orders: List<AccountOrder>): AccountUiState =
        state.copy(ordersLoading = false, orders = orders)

    /**
     * Reads the devices signed in to this account.
     *
     * [silent] is the automatic poll of the open security screen: no spinner, and a failed check
     * keeps the list a password change or another device's sign-in may have just changed.
     */
    private fun loadSessions(silent: Boolean = false) {
        if (silent) {
            viewModelScope.launch {
                val result = repository.sessions()
                if (result is AccountResult.Success) update { afterSessions(it, result.data) }
            }
            return
        }
        viewModelScope.launch {
            update { it.copy(sessionsLoading = true, error = null) }
            when (val result = repository.sessions()) {
                is AccountResult.Success -> update { afterSessions(it, result.data) }

                is AccountResult.Failure -> update {
                    it.copy(sessionsLoading = false, error = result.code)
                }
            }
        }
    }

    /** The server owns the device list, so its answer replaces what the screen shows. */
    internal fun afterSessions(
        state: AccountUiState,
        sessions: List<AccountSession>
    ): AccountUiState = state.copy(sessionsLoading = false, sessions = sessions)

    /** Ends one device; revoking this app's own session sends it back to the sign-in screen. */
    private fun revokeSession(sessionId: String) {
        viewModelScope.launch {
            update { it.copy(sessionsLoading = true, error = null) }
            when (val result = repository.revokeSession(sessionId)) {
                is AccountResult.Success -> {
                    val stillSignedIn = repository.hasSession()
                    update { current ->
                        if (stillSignedIn) {
                            current.copy(
                                sessionsLoading = false,
                                sessions = result.data,
                                notice = AccountNotice.SESSION_REVOKED
                            )
                        } else {
                            afterSignOut(current)
                        }
                    }
                }

                is AccountResult.Failure -> update {
                    it.copy(sessionsLoading = false, error = result.code)
                }
            }
        }
    }

    private fun changePassword() {
        val state = _uiState.value
        if (state.currentPasswordDraft.isBlank()) {
            update { it.copy(error = AccountErrorCode.WRONG_PASSWORD) }
            return
        }
        val next = state.newPasswordDraft.trim()
        AccountValidation.validatePassword(next)?.let {
            update { current -> current.copy(error = it) }
            return
        }
        AccountValidation.validatePasswordConfirmation(next, state.confirmNewPasswordDraft.trim())?.let {
            update { current -> current.copy(error = it) }
            return
        }
        viewModelScope.launch {
            update { it.copy(passwordChanging = true, error = null) }
            when (val result = repository.changePassword(state.currentPasswordDraft, next)) {
                is AccountResult.Success -> update {
                    it.copy(
                        passwordChanging = false,
                        currentPasswordDraft = "",
                        newPasswordDraft = "",
                        confirmNewPasswordDraft = "",
                        notice = AccountNotice.PASSWORD_CHANGED
                    )
                }

                is AccountResult.Failure -> update {
                    it.copy(passwordChanging = false, error = result.code)
                }
            }
        }
    }

    /**
     * Installs the link the owner delivered for this account, so the servers are ready when the
     * customer goes back to the main screen. The helper is idempotent: the same link is an update.
     */
    private fun syncSubscription() {
        viewModelScope.launch {
            val context = getApplication<Application>()
            val link = _uiState.value.user?.subscriptionUrl?.takeIf { it.isNotBlank() }
            val syncResult =
                AccountSubscriptionSync.sync(context, link, context.getString(R.string.mo_app_name))
            if (syncResult == AccountSubscriptionSync.Result.Empty) {
                toastError(R.string.account_subscription_empty)
            }
            // The link may have installed a new group, which is one more service to list.
            loadServices()
            // Traffic is counted by the subscription panel, not by the account server: the card
            // shows what the link just reported in its `Subscription-Userinfo` header.
            // Traffic and expiry come from the link's header only, so a stale report is refreshed
            // here instead of being shown as if it were current.
            AccountSubscriptionSync.refreshUsage()?.let { usage ->
                update { afterSubscriptionUsage(it, usage) }
            }
        }
    }

    /** The used-traffic figures always come from the subscription link. */
    internal fun afterSubscriptionUsage(
        state: AccountUiState,
        usage: com.v2ray.ang.dto.entities.SubscriptionUsageInfo
    ): AccountUiState = state.copy(subscriptionUsage = usage)

    /**
     * Opens the purchase list and always reloads it from the server, so a price or plan change is
     * visible immediately and a failure is reported instead of a stale list.
     */
    private fun openPlans() {
        showScreen(AccountScreen.PLANS)
        // A code belongs to one checkout; opening the list again starts with an empty field.
        update { it.copy(plans = emptyList(), discountDraft = "", discount = null, discountError = null) }
        loadPlans()
    }

    private fun loadPlans() {
        request(
            call = { repository.plans() },
            onSuccess = ::afterPlansLoaded
        )
    }

    /**
     * Re-reads the chat. The screen asks for this when it opens and while it stays visible, the
     * same way the payment screen follows its order.
     */
    private fun loadSupport() {
        request(
            call = { repository.supportThread() },
            // A chat that already has messages keeps them on screen while the refresh runs.
            showLoading = _uiState.value.supportMessages.isEmpty(),
            onSuccess = { state, thread ->
                // Pictures load after the text, so a slow image never delays the conversation.
                loadSupportImages()
                afterSupportThread(state, thread)
            }
        )
    }

    /** Prepares one picture on IO, sends it with the draft as caption, then reloads the chat. */
    private fun attachSupportImage(uri: Uri) {
        viewModelScope.launch {
            update { it.copy(supportUploading = true, error = null) }
            val prepared = withContext(Dispatchers.IO) {
                ReceiptImage.prepare(getApplication<Application>(), uri)
            }
            if (prepared == null) {
                update { it.copy(supportUploading = false, error = AccountErrorCode.INVALID_IMAGE) }
                return@launch
            }
            val state = _uiState.value
            val result = repository.sendSupportImage(
                prepared.bytes,
                prepared.mime,
                state.supportDraft.trim(),
                state.supportReplyToId
            )
            when (result) {
                is AccountResult.Success -> {
                    update {
                        afterSupportMessages(it, result.data).copy(
                            supportDraft = "",
                            supportUploading = false,
                            supportReplyToId = null
                        )
                    }
                    loadSupportImages()
                }

                is AccountResult.Failure -> update {
                    it.copy(supportUploading = false, error = result.code)
                }
            }
        }
    }

    /** Decodes chat pictures on the default dispatcher; each message is fetched once. */
    private fun loadSupportImages() {
        val state = _uiState.value
        val missing = state.supportMessages
            .filter { it.hasImage && it.id != null && !state.supportImages.containsKey(it.id) }
            .mapNotNull { it.id }
            .take(MAX_SUPPORT_IMAGES)
        if (missing.isEmpty()) return
        viewModelScope.launch {
            missing.forEach { id ->
                val result = repository.supportImage(id)
                if (result is AccountResult.Success) {
                    val bitmap = withContext(Dispatchers.Default) {
                        runCatching {
                            BitmapFactory.decodeByteArray(result.data, 0, result.data.size)?.asImageBitmap()
                        }.getOrNull()
                    }
                    if (bitmap != null) {
                        update { it.copy(supportImages = it.supportImages + (id to bitmap)) }
                    }
                }
            }
        }
    }

    private fun sendSupportMessage() {
        val state = _uiState.value
        val text = state.supportDraft.trim()
        if (text.isEmpty() || state.supportSending) return
        val replyToId = state.supportReplyToId
        viewModelScope.launch {
            update { it.copy(supportSending = true, error = null) }
            when (val result = repository.sendSupportMessage(text, replyToId)) {
                is AccountResult.Success -> update {
                    afterSupportMessages(it, result.data)
                        .copy(supportDraft = "", supportSending = false, supportReplyToId = null)
                }

                is AccountResult.Failure -> update {
                    it.copy(supportSending = false, error = result.code)
                }
            }
        }
    }

    /** The server answers with the whole conversation, so reaction counts replace the old list. */
    private fun reactToSupportMessage(messageId: String, emoji: String) {
        viewModelScope.launch {
            when (val result = repository.toggleSupportReaction(messageId, emoji)) {
                is AccountResult.Success -> update { afterSupportMessages(it, result.data) }
                is AccountResult.Failure -> update { it.copy(error = result.code) }
            }
        }
    }

    private fun purchase(planId: String) {
        // The applied code is sent as it was checked; the server prices the order again.
        val code = _uiState.value.discount?.code
        request(
            call = { repository.createOrder(planId, code) },
            onSuccess = { state, order ->
                afterOrder(state, order).copy(discountDraft = "", discount = null, discountError = null)
            },
            onComplete = {
                // Force the read: a card cached by an earlier purchase would make the cached-value
                // shortcut return before the notes gate and its wait are applied to this checkout.
                loadPaymentInfo(force = true)
                startPaymentCountdown()
            }
        )
    }

    private fun updateDiscountCode(value: String) {
        update {
            it.copy(
                discountDraft = value.uppercase(Locale.ROOT).take(MAX_DISCOUNT_CODE_LENGTH),
                // Editing the field invalidates the previous result until it is checked again.
                discount = null,
                discountError = null
            )
        }
    }

    /**
     * Validates the typed code against the first plan, which the server uses only to price the
     * preview. The percent it returns applies to every plan and to the order that follows.
     */
    private fun applyDiscount() {
        val state = _uiState.value
        val code = state.discountDraft.trim()
        if (!DISCOUNT_CODE.matches(code)) {
            update { it.copy(discountError = AccountErrorCode.INVALID_DISCOUNT_CODE) }
            return
        }
        val planId = state.plans.firstOrNull()?.id
        if (planId == null) {
            update { it.copy(discountError = AccountErrorCode.GENERIC) }
            return
        }
        viewModelScope.launch {
            update { it.copy(discountChecking = true, discountError = null) }
            when (val result = repository.checkDiscount(code, planId)) {
                is AccountResult.Success -> update { afterDiscountChecked(it, result.data) }
                is AccountResult.Failure -> update { afterDiscountFailed(it, result.code) }
            }
        }
    }

    private fun clearDiscount() {
        update { it.copy(discountDraft = "", discount = null, discountError = null, discountChecking = false) }
    }

    /**
     * Opens the payment screen for the latest order that still needs the user. A fresh `/me`
     * payload carries `openOrder`, so an order is not lost by closing the app; without one the
     * plan list is the only useful destination.
     */
    private fun openPayment() {
        val state = _uiState.value
        val order = state.activeOrder ?: state.user?.openOrder
        if (order == null) {
            openPlans()
            return
        }
        update {
            it.copy(
                screen = AccountScreen.PAYMENT,
                activeOrder = order,
                paymentCardRevealed = false,
                paymentNotesAccepted = false,
                paymentNotesDialog = true,
                // Re-entering the checkout shows the notes again, so the mandatory wait restarts.
                paymentReadSecondsRemaining = it.payment?.readSeconds?.coerceAtLeast(0) ?: 0,
                error = null,
                notice = null
            )
        }
        loadPaymentInfo()
        refreshOrder(silent = true)
        startReadCountdown()
        startPaymentCountdown()
    }

    private fun loadPaymentInfo(force: Boolean = false) {
        if (!force && _uiState.value.payment != null) return
        request(
            call = { repository.paymentInfo() },
            onSuccess = ::afterPaymentInfo,
            onComplete = { startReadCountdown() }
        )
    }

    /**
     * Counts down the server-configured reading time. The card cannot be revealed before it ends,
     * and the mandatory notes stay on screen meanwhile.
     */
    private fun startReadCountdown() {
        cancelReadCountdown()
        if (_uiState.value.paymentReadSecondsRemaining <= 0) return
        readCountdownJob = viewModelScope.launch {
            while (_uiState.value.paymentReadSecondsRemaining > 0) {
                delay(1000L)
                update {
                    it.copy(
                        paymentReadSecondsRemaining =
                            (it.paymentReadSecondsRemaining - 1).coerceAtLeast(0)
                    )
                }
            }
        }
    }

    private fun cancelReadCountdown() {
        readCountdownJob?.cancel()
        readCountdownJob = null
    }

    /**
     * Ticks the time left to pay the open order. The panel closes an unpaid order at its deadline,
     * so the bar on the checkout reads the same figure the server enforces.
     */
    private fun startPaymentCountdown() {
        cancelPaymentCountdown()
        val order = _uiState.value.activeOrder ?: return
        paymentCountdownJob = viewModelScope.launch {
            while (true) {
                val seconds = AccountValidation.paymentSecondsLeft(
                    createdAtSeconds = order.createdAt,
                    payableUntilSeconds = order.payableUntil,
                    nowMillis = System.currentTimeMillis()
                )
                update { it.copy(paymentSecondsRemaining = seconds) }
                if (seconds <= 0) break
                delay(1000L)
            }
        }
    }

    private fun cancelPaymentCountdown() {
        paymentCountdownJob?.cancel()
        paymentCountdownJob = null
    }

    /**
     * Re-reads the stage of the active order.
     *
     * [silent] is the automatic poll of the payment screen: a transient network failure must not
     * replace the stage the user is looking at, and no progress bar is shown.
     */
    private fun refreshOrder(silent: Boolean) {
        val orderId = _uiState.value.activeOrder?.id ?: return
        if (silent) {
            viewModelScope.launch {
                val result = repository.order(orderId)
                if (result is AccountResult.Success) {
                    update { afterOrderStatus(it, result.data) }
                    ensureActivePlan()
                }
            }
            return
        }
        request(
            call = { repository.order(orderId) },
            onSuccess = ::afterOrderStatus,
            onComplete = ::ensureActivePlan
        )
    }

    /** Closes the purchase the customer no longer wants; the screen then shows it as closed. */
    private fun cancelOrder() {
        val orderId = _uiState.value.activeOrder?.id ?: return
        request(
            call = { repository.cancelOrder(orderId) },
            onSuccess = ::afterOrderCancelled
        )
    }

    /** After approval the account payload still has to learn the new plan and the pasted link. */
    private fun ensureActivePlan() {
        val state = _uiState.value
        if (state.activeOrder?.status == AccountOrder.STATUS_PAID && state.user?.plan?.active != true) {
            refresh()
        }
    }

    /**
     * Compresses the picked photo off the main thread and uploads only the re-encoded JPEG.
     * The receipt itself is not kept in memory after the request.
     */
    private fun uploadReceipt(uri: Uri) {
        val orderId = _uiState.value.activeOrder?.id ?: return
        viewModelScope.launch {
            update { it.copy(isUploading = true, error = null) }
            val prepared = withContext(Dispatchers.IO) {
                ReceiptImage.prepare(getApplication<Application>(), uri)
            }
            if (prepared == null) {
                update { it.copy(isUploading = false, error = AccountErrorCode.INVALID_IMAGE) }
                return@launch
            }
            when (val result = repository.uploadReceipt(orderId, prepared.bytes, prepared.mime)) {
                is AccountResult.Success -> update { afterReceiptUploaded(it, result.data) }
                is AccountResult.Failure ->
                    update { it.copy(isUploading = false, error = result.code) }
            }
        }
    }

    private fun signOut() {
        cancelResend()
        cancelReadCountdown()
        cancelPaymentCountdown()
        viewModelScope.launch {
            repository.logout()
            update { afterSignOut(it) }
        }
    }

    private fun back() {
        val leavingPayment = _uiState.value.screen == AccountScreen.PAYMENT
        if (leavingPayment) {
            cancelReadCountdown()
            cancelPaymentCountdown()
        }
        when (val next = afterBack(_uiState.value)) {
            null -> finishActivity()
            else -> {
                update { next }
                // Returning from the payment screen must refresh `openOrder` so the home card
                // reflects a review that happened while the screen was open.
                if (leavingPayment && next.screen == AccountScreen.ACCOUNT) refresh()
            }
        }
    }

    /** Maps Back for [state]; null means the activity must finish. */
    internal fun afterBack(state: AccountUiState): AccountUiState? = when (state.screen) {
        AccountScreen.SIGN_IN, AccountScreen.ACCOUNT -> null
        AccountScreen.REGISTER, AccountScreen.RESET ->
            state.copy(
                screen = AccountScreen.SIGN_IN,
                code = "",
                newPassword = "",
                confirmPassword = "",
                error = null,
                resendRemaining = 0
            )

        AccountScreen.REGISTER_DONE,
        AccountScreen.PLANS,
        AccountScreen.PAYMENT,
        AccountScreen.SUPPORT,
        AccountScreen.INVITE,
        AccountScreen.INBOX,
        AccountScreen.ORDERS,
        AccountScreen.SECURITY ->
            state.copy(screen = AccountScreen.ACCOUNT, error = null, inviteError = null)
    }

    // ------------------------------------------------------------------ state transitions

    /** Registration success: the invite step follows, then the account page. */
    internal fun afterRegistered(state: AccountUiState, auth: AccountAuth): AccountUiState = state.copy(
        screen = AccountScreen.REGISTER_DONE,
        signedIn = true,
        user = auth.user,
        password = "",
        confirmPassword = "",
        inviteCode = "",
        inviteError = null,
        error = null,
        notice = null
    )

    /** A saved invite code signs nobody in again; it only updates the loaded account. */
    internal fun afterInviteApplied(state: AccountUiState, user: AccountUser): AccountUiState = state.copy(
        screen = AccountScreen.ACCOUNT,
        user = user,
        signedIn = true,
        inviteCode = "",
        inviteError = null,
        isLoading = false,
        error = null,
        notice = AccountNotice.INVITE_APPLIED
    )

    internal fun afterAuthSuccess(state: AccountUiState, auth: AccountAuth): AccountUiState {
        cancelResend()
        return state.copy(
            screen = AccountScreen.ACCOUNT,
            signedIn = true,
            user = auth.user,
            password = "",
            confirmPassword = "",
            newPassword = "",
            code = "",
            inviteCode = "",
            inviteError = null,
            resendRemaining = 0,
            activeOrder = null,
            payment = null,
            paymentCardRevealed = false,
            isUploading = false,
            discountDraft = "",
            discount = null,
            discountError = null,
            discountChecking = false,
            error = null,
            notice = null
        )
    }

    internal fun afterUserLoaded(state: AccountUiState, user: AccountUser): AccountUiState =
        state.copy(user = user, signedIn = true, offline = false, error = null)

    /** The device decides which services exist; the state only mirrors the stored list. */
    internal fun afterServicesLoaded(
        state: AccountUiState,
        services: List<AccountService>
    ): AccountUiState = state.copy(services = services)

    /** One service becomes the active one; the list keeps every other entry as it was. */
    internal fun afterServiceSelected(state: AccountUiState, id: String): AccountUiState =
        state.copy(
            services = state.services.map { it.copy(active = it.id == id) },
            notice = AccountNotice.SERVICE_SELECTED,
            error = null
        )

    /**
     * A refresh that did not reach the panel. With a stored payload the customer stays on the
     * account page and sees it marked offline; without one, or once the session is gone, the
     * screen shows the plain failure it already had.
     */
    internal fun afterRefreshFailed(
        state: AccountUiState,
        code: AccountErrorCode,
        cached: AccountUser?
    ): AccountUiState {
        val failed = afterFailure(state, code)
        if (code == AccountErrorCode.SESSION_EXPIRED || cached == null) return failed
        return failed.copy(
            user = cached,
            signedIn = true,
            offline = true,
            screen = if (state.screen == AccountScreen.SIGN_IN) {
                AccountScreen.ACCOUNT
            } else {
                state.screen
            }
        )
    }

    /** Chat sends and reactions answer with the list only; typing state is unchanged by them. */
    internal fun afterSupportMessages(
        state: AccountUiState,
        messages: List<SupportMessage>
    ): AccountUiState = afterSupportThread(state, SupportThread(messages))

    /** The server owns the conversation, so its list replaces whatever was on screen. */
    internal fun afterSupportThread(
        state: AccountUiState,
        thread: SupportThread
    ): AccountUiState = state.copy(
        supportMessages = thread.messages,
        supportTyping = thread.ownerTyping,
        // Opening the chat marks its replies read on the server too.
        user = state.user?.copy(supportUnread = 0),
        // A reply to a message the server no longer has must not stay armed in the composer.
        supportReplyToId = state.supportReplyToId?.takeIf { id -> thread.messages.any { it.id == id } },
        error = null
    )

    /** A successful purchase list replaces whatever was cached before. */
    internal fun afterPlansLoaded(
        state: AccountUiState,
        plans: List<com.v2ray.ang.dto.account.AccountPlan>
    ): AccountUiState = state.copy(plans = plans, error = null)

    /** A checked code is stored in the server's canonical form and clears the previous failure. */
    internal fun afterDiscountChecked(state: AccountUiState, discount: AccountDiscount): AccountUiState =
        state.copy(
            discountDraft = discount.code,
            discount = discount,
            discountError = null,
            discountChecking = false
        )

    /** A rejected code never clears the plan list; only the field shows the reason. */
    internal fun afterDiscountFailed(state: AccountUiState, code: AccountErrorCode): AccountUiState =
        state.copy(discount = null, discountError = code, discountChecking = false)

    internal fun afterFailure(state: AccountUiState, code: AccountErrorCode): AccountUiState =
        if (code == AccountErrorCode.SESSION_EXPIRED) {
            state.copy(
                screen = AccountScreen.SIGN_IN,
                signedIn = false,
                user = null,
                password = "",
                code = "",
                error = code
            )
        } else {
            state.copy(error = code)
        }

    /**
     * A requested code stays hidden: the entry fields wait until the panel reports the chosen app
     * actually delivered it. A failed or still-sending code keeps them away.
     */
    internal fun afterResetCodeRequested(
        state: AccountUiState,
        delivery: AccountResetDelivery
    ): AccountUiState = state.copy(
        screen = AccountScreen.RESET,
        code = "",
        resetDelivery = delivery,
        isLoading = false,
        error = null,
        notice = if (delivery.isSent) AccountNotice.CODE_SENT else null
    )

    /** Chooses the first screen from the persisted session; the address is the compiled one. */
    internal fun afterInitialize(
        state: AccountUiState,
        base: String?,
        hasSession: Boolean
    ): AccountUiState = state.copy(
        ready = true,
        signedIn = hasSession,
        screen = if (hasSession) AccountScreen.ACCOUNT else AccountScreen.SIGN_IN,
        serverAddress = base
    )

    /**
     * A created order always opens the manual card-to-card screen. A legacy gateway URL is not
     * opened, because the flow the owner asked for is: pay by card, upload the receipt, wait for
     * approval and receive the subscription link in the app.
     */
    internal fun afterOrder(state: AccountUiState, order: AccountOrder): AccountUiState = state.copy(
        screen = AccountScreen.PAYMENT,
        activeOrder = order,
        paymentCardRevealed = false,
        paymentUrl = null,
        error = null,
        notice = null
    )

    internal fun afterPaymentInfo(state: AccountUiState, info: PaymentInfo): AccountUiState = state.copy(
        payment = info,
        // The notes are mandatory: the dialog opens over the checkout and its button only unlocks
        // after this many full seconds, then the customer ticks the box and confirms.
        paymentReadSecondsRemaining = info.readSeconds.coerceAtLeast(0),
        paymentCardRevealed = false,
        paymentNotesAccepted = false,
        paymentNotesDialog = info.available && info.card?.number?.isNotEmpty() == true,
        error = if (info.available && info.card?.number?.isNotEmpty() == true) {
            null
        } else {
            AccountErrorCode.PAYMENT_UNAVAILABLE
        }
    )

    /**
     * Confirms the notes. The card number exists on screen only after the notes stayed up for the
     * configured time; the tick itself is required by the dialog before this is called.
     */
    internal fun afterAcceptNotes(state: AccountUiState): AccountUiState =
        if (state.paymentReadSecondsRemaining > 0) {
            state
        } else {
            state.copy(
                paymentNotesAccepted = true,
                paymentCardRevealed = true,
                paymentNotesDialog = false
            )
        }

    /** Keeps the order, the home screen's `openOrder` and the current stage in one place. */
    internal fun afterOrderStatus(state: AccountUiState, order: AccountOrder): AccountUiState {
        val user = state.user?.copy(openOrder = order.takeIf { it.isOpen })
        // The first paid order ends the invitee's first-order discount, which is what unlocks the
        // discount-code field; the next `/me` carries the same value from the server.
        val unlocked = if (
            order.status == AccountOrder.STATUS_PAID &&
            user != null &&
            user.invite != null
        ) {
            user.copy(invite = user.invite.copy(firstOrderPercent = 0))
        } else {
            user
        }
        return state.copy(activeOrder = order, user = unlocked, error = null)
    }

    /** A closed purchase leaves the home card, and the dialog can no longer gate anything. */
    internal fun afterOrderCancelled(state: AccountUiState, order: AccountOrder): AccountUiState = state.copy(
        activeOrder = order,
        user = state.user?.copy(openOrder = null),
        paymentNotesDialog = false,
        paymentNotesAccepted = false,
        paymentCardRevealed = false,
        paymentReadSecondsRemaining = 0,
        error = null,
        notice = AccountNotice.ORDER_CLOSED
    )

    internal fun afterReceiptUploaded(state: AccountUiState, order: AccountOrder): AccountUiState = state.copy(
        activeOrder = order,
        user = state.user?.copy(openOrder = order),
        isUploading = false,
        error = null,
        notice = AccountNotice.RECEIPT_SENT
    )

    /** True while the order still expects an action from the user or the owner. */
    private val AccountOrder.isOpen: Boolean
        get() = status == AccountOrder.STATUS_PENDING ||
            status == AccountOrder.STATUS_AWAITING_REVIEW ||
            status == AccountOrder.STATUS_REJECTED

    internal fun afterSignOut(state: AccountUiState): AccountUiState = state.copy(
        screen = AccountScreen.SIGN_IN,
        signedIn = false,
        user = null,
        password = "",
        confirmPassword = "",
        newPassword = "",
        code = "",
        plans = emptyList(),
        resendRemaining = 0,
        activeOrder = null,
        payment = null,
        paymentCardRevealed = false,
        paymentReadSecondsRemaining = 0,
        paymentNotesAccepted = false,
        paymentNotesDialog = false,
        subscriptionUsage = null,
        supportMessages = emptyList(),
        supportDraft = "",
        supportSending = false,
        supportTyping = false,
        supportImages = emptyMap(),
        supportUploading = false,
        notifications = emptyList(),
        orders = emptyList(),
        sessions = emptyList(),
        currentPasswordDraft = "",
        newPasswordDraft = "",
        confirmNewPasswordDraft = "",
        appRelease = null,
        resetChannels = emptyList(),
        resetChannel = null,
        resetDelivery = null,
        resetChannelsLoading = false,
        isUploading = false,
        discountDraft = "",
        discount = null,
        discountError = null,
        discountChecking = false,
        error = null,
        notice = AccountNotice.SIGNED_OUT
    )

    // ------------------------------------------------------------------ plumbing

    private fun <T> request(
        call: suspend () -> AccountResult<T>,
        showLoading: Boolean = true,
        onSuccess: (AccountUiState, T) -> AccountUiState,
        onComplete: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            if (showLoading) {
                update { it.copy(isLoading = true, error = null) }
            } else {
                update { it.copy(error = null) }
            }
            val result = call()
            update { state ->
                when (result) {
                    is AccountResult.Success -> onSuccess(state, result.data)
                    is AccountResult.Failure -> afterFailure(state, result.code)
                }.copy(isLoading = false)
            }
            onComplete?.invoke()
        }
    }

    private fun startResendCountdown(seconds: Long) {
        cancelResend()
        if (seconds <= 0L) return
        resendJob = viewModelScope.launch {
            var remaining = seconds.toInt()
            while (remaining > 0) {
                update { it.copy(resendRemaining = remaining) }
                delay(1000L)
                remaining -= 1
            }
            update { it.copy(resendRemaining = 0) }
        }
    }

    private fun cancelResend() {
        resendJob?.cancel()
        resendJob = null
    }

    private fun update(transform: (AccountUiState) -> AccountUiState) {
        _uiState.update(transform)
    }
}

/** Mirrors the server's rule for a discount code: 3-24 letters, digits, dash or underscore. */
private val DISCOUNT_CODE = Regex("^[A-Z0-9_-]{3,24}$")

/** Matches the longest code the field accepts, so typing can never exceed the server's limit. */
private const val MAX_DISCOUNT_CODE_LENGTH = 24

/** Longest chat message the server stores; the field refuses to grow past it. */
private const val MAX_SUPPORT_LENGTH = 1000

/** The panel's minimum wait before another reset code may be requested. */
private const val OTP_RESEND_SECONDS = 60L

/** Pictures fetched per refresh; the rest arrive on the next poll, keeping memory bounded. */
private const val MAX_SUPPORT_IMAGES = 12
