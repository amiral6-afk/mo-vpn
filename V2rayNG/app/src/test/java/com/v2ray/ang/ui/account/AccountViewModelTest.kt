package com.v2ray.ang.ui.account

import android.app.Application
import com.v2ray.ang.R
import com.v2ray.ang.dto.account.AccountAuth
import com.v2ray.ang.dto.account.AccountDiscount
import com.v2ray.ang.dto.account.AccountErrorCode
import com.v2ray.ang.dto.account.AccountInvite
import com.v2ray.ang.dto.account.AccountOrder
import com.v2ray.ang.dto.account.AccountPlan
import com.v2ray.ang.dto.account.AccountPlanState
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
import com.v2ray.ang.dto.entities.SubscriptionUsageInfo
import com.v2ray.ang.handler.AccountRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock

class AccountViewModelTest {

    private class FakeRepository(
        var base: String? = "https://account.example.com",
        var session: Boolean = false
    ) : AccountRepository {
        var signOutCalls = 0

        override suspend fun apiBase(): String? = base
        override suspend fun hasSession(): Boolean = session
        override suspend fun signOut() {
            signOutCalls += 1
            session = false
        }

        override suspend fun resetChannels(
            identifier: String
        ): AccountResult<List<AccountResetChannel>> = AccountResult.Success(emptyList())

        override suspend fun requestResetCode(
            identifier: String,
            channel: String,
            destination: String?
        ): AccountResult<AccountResetDelivery> {
            lastResetRequest = Triple(identifier, channel, destination)
            return AccountResult.Success(AccountResetDelivery())
        }

        /** Last reset request the ViewModel handed to the panel, destination included. */
        var lastResetRequest: Triple<String, String, String?>? = null

        override suspend fun resetDeliveryStatus(
            identifier: String
        ): AccountResult<AccountResetDelivery?> = AccountResult.Success(null)

        /** Code the last registration sent, so the screens' choice can be asserted. */
        var lastInviteCode: String? = null

        override suspend fun register(
            identifier: String,
            username: String,
            password: String,
            inviteCode: String?
        ): AccountResult<AccountAuth> {
            lastInviteCode = inviteCode
            return AccountResult.Failure(AccountErrorCode.GENERIC)
        }

        override suspend fun login(identifier: String, password: String): AccountResult<AccountAuth> =
            AccountResult.Failure(AccountErrorCode.GENERIC)

        override suspend fun applyInvite(code: String): AccountResult<AccountUser> =
            AccountResult.Failure(AccountErrorCode.GENERIC)

        override suspend fun resetPassword(
            identifier: String,
            code: String,
            password: String
        ): AccountResult<AccountAuth> = AccountResult.Failure(AccountErrorCode.GENERIC)

        override suspend fun logout() = Unit

        override suspend fun me(): AccountResult<AccountUser> =
            AccountResult.Failure(AccountErrorCode.GENERIC)

        override suspend fun ads(): AccountResult<List<com.v2ray.ang.dto.AppAd>> =
            AccountResult.Success(emptyList())

        override suspend fun reportAdView(id: String) = Unit

        override suspend fun reportMessageView(id: String) = Unit

        /** What the offline copy holds; a successful [me] would have written it. */
        var cached: AccountUser? = null

        override suspend fun cachedUser(): AccountUser? = cached

        override suspend fun saveCachedUser(user: AccountUser?) {
            cached = user
        }

        override suspend fun cancelOrder(orderId: String): AccountResult<AccountOrder> =
            AccountResult.Failure(AccountErrorCode.GENERIC)

        override suspend fun supportThread(): AccountResult<SupportThread> =
            AccountResult.Success(SupportThread())

        override suspend fun sendSupportTyping() = Unit

        override suspend fun sendSupportImage(
            bytes: ByteArray,
            mime: String,
            text: String,
            replyToId: String?
        ): AccountResult<List<SupportMessage>> = AccountResult.Success(emptyList())

        override suspend fun supportImage(messageId: String): AccountResult<ByteArray> =
            AccountResult.Failure(AccountErrorCode.GENERIC)

        override suspend fun sessions(): AccountResult<List<AccountSession>> =
            AccountResult.Success(emptyList())

        override suspend fun revokeSession(sessionId: String): AccountResult<List<AccountSession>> =
            AccountResult.Success(emptyList())

        override suspend fun changePassword(
            currentPassword: String,
            password: String
        ): AccountResult<Unit> = AccountResult.Success(Unit)

        override suspend fun appRelease(): AccountResult<AppRelease> =
            AccountResult.Success(AppRelease())

        override suspend fun orders(): AccountResult<List<AccountOrder>> =
            AccountResult.Success(emptyList())

        override suspend fun sendSupportMessage(
            text: String,
            replyToId: String?
        ): AccountResult<List<SupportMessage>> = AccountResult.Success(emptyList())

        override suspend fun toggleSupportReaction(
            messageId: String,
            emoji: String
        ): AccountResult<List<SupportMessage>> = AccountResult.Success(emptyList())

        override suspend fun notifications(since: Long): AccountResult<NotificationPage> =
            AccountResult.Success(NotificationPage())

        override suspend fun plans(): AccountResult<List<AccountPlan>> =
            AccountResult.Failure(AccountErrorCode.GENERIC)

        override suspend fun checkDiscount(code: String, planId: String): AccountResult<AccountDiscount> =
            AccountResult.Failure(AccountErrorCode.GENERIC)

        override suspend fun createOrder(
            planId: String,
            discountCode: String?
        ): AccountResult<AccountOrder> = AccountResult.Failure(AccountErrorCode.GENERIC)

        override suspend fun paymentInfo(): AccountResult<PaymentInfo> =
            AccountResult.Failure(AccountErrorCode.PAYMENT_UNAVAILABLE)

        override suspend fun order(orderId: String): AccountResult<AccountOrder> =
            AccountResult.Failure(AccountErrorCode.ORDER_NOT_FOUND)

        override suspend fun uploadReceipt(
            orderId: String,
            bytes: ByteArray,
            mime: String
        ): AccountResult<AccountOrder> = AccountResult.Failure(AccountErrorCode.GENERIC)
    }

    private val user = AccountUser(
        id = "u1",
        identifierMasked = "al********@example.com",
        status = AccountUser.STATUS_ACTIVE,
        plan = AccountPlanState(id = "p1", name = "Basic", trafficTotalBytes = 10L, trafficUsedBytes = 2L)
    )

    private fun viewModel(repository: AccountRepository = FakeRepository()): AccountViewModel =
        AccountViewModel(mock<Application>(), repository)

    @Test
    fun initialScreenIsSignInWithEmptyFields() {
        val state = viewModel().uiState.value

        assertEquals(AccountScreen.SIGN_IN, state.screen)
        assertFalse(state.ready)
        assertFalse(state.hasSession)
        assertEquals("", state.identifier)
        assertEquals("", state.password)
        assertEquals("", state.code)
        assertEquals("", state.resetDestination)
        assertNull(state.error)
        assertNull(state.notice)
    }

    @Test
    fun loadedServicesReplaceStoredList() {
        val vm = viewModel()
        val services = listOf(
            AccountService(id = "s1", name = "Main", active = true),
            AccountService(id = "s2", name = "Backup", active = false)
        )

        val next = vm.afterServicesLoaded(AccountUiState(), services)

        assertEquals(services, next.services)
    }

    @Test
    fun selectingServiceMarksOnlyThatServiceActive() {
        val vm = viewModel()
        val state = AccountUiState(
            services = listOf(
                AccountService(id = "s1", name = "Main", active = true),
                AccountService(id = "s2", name = "Backup", active = false)
            )
        )

        val next = vm.afterServiceSelected(state, "s2")

        assertEquals(listOf(false, true), next.services.map { it.active })
        assertEquals("s2", next.services.single { it.active }.id)
        assertEquals(AccountNotice.SERVICE_SELECTED, next.notice)
    }

    @Test
    fun initializeWithoutServerOpensSignIn() {
        val vm = viewModel()

        val next = vm.afterInitialize(AccountUiState(), base = null, hasSession = false)

        assertTrue(next.ready)
        assertEquals(AccountScreen.SIGN_IN, next.screen)
        assertNull(next.serverAddress)
    }

    @Test
    fun initializeWithoutSessionOpensSignInAndKeepsAddress() {
        val vm = viewModel()

        val next = vm.afterInitialize(
            AccountUiState(),
            base = "https://account.example.com",
            hasSession = false
        )

        assertTrue(next.ready)
        assertEquals(AccountScreen.SIGN_IN, next.screen)
        assertEquals("https://account.example.com", next.serverAddress)
    }

    @Test
    fun initializeWithSessionOpensAccount() {
        val vm = viewModel()

        val next = vm.afterInitialize(
            AccountUiState(),
            base = "https://account.example.com",
            hasSession = true
        )

        assertEquals(AccountScreen.ACCOUNT, next.screen)
        assertTrue(next.signedIn)
    }

    @Test
    fun plansLoadedReplacesCachedListAndClearsError() {
        val vm = viewModel()
        val state = AccountUiState(
            screen = AccountScreen.PLANS,
            error = AccountErrorCode.NETWORK,
            isLoading = true
        )

        val next = vm.afterPlansLoaded(state, listOf(AccountPlan(id = "p9")))

        assertEquals(listOf("p9"), next.plans.map { it.id })
        assertNull(next.error)
    }

    @Test
    fun emptyPurchaseListStaysEmptyWithNoError() {
        val vm = viewModel()

        // A reachable server that publishes no plan is not an error: the screen says so itself.
        val next = vm.afterPlansLoaded(AccountUiState(screen = AccountScreen.PLANS), emptyList())

        assertTrue(next.plans.isEmpty())
        assertNull(next.error)
    }

    @Test
    fun codeInputKeepsOnlySixCharacters() {
        val vm = viewModel()

        vm.onAction(AccountAction.UpdateCode("1234567"))

        assertEquals("123456", vm.uiState.value.code)
    }

    @Test
    fun signInRejectsInvalidIdentifierBeforeAnyRequest() {
        val vm = viewModel()
        vm.onAction(AccountAction.UpdateIdentifier("ali@"))
        vm.onAction(AccountAction.UpdatePassword("1234abcd"))

        vm.onAction(AccountAction.SignIn)

        assertEquals(AccountErrorCode.INVALID_IDENTIFIER, vm.uiState.value.error)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun signInRejectsDigitsOnlyPassword() {
        val vm = viewModel()
        vm.onAction(AccountAction.UpdateIdentifier("ali@example.com"))
        vm.onAction(AccountAction.UpdatePassword("12345678"))

        vm.onAction(AccountAction.SignIn)

        assertEquals(AccountErrorCode.WEAK_PASSWORD, vm.uiState.value.error)
    }

    @Test
    fun registrationLeavesPasswordStrengthToTheServer() {
        val vm = viewModel()
        val state = AccountUiState(
            identifier = "ali@example.com",
            username = "ali_2026",
            password = "short",
            confirmPassword = "short"
        )

        // The server reports an already-registered address before the password, so a local
        // strength check must not block the request and hide that message.
        assertNull(vm.registerValidationError(state))
        assertEquals(
            AccountErrorCode.PASSWORD_MISMATCH,
            vm.registerValidationError(state.copy(confirmPassword = "other"))
        )
    }

    @Test
    fun registerRejectsInvalidUsername() {
        val vm = viewModel()
        vm.onAction(AccountAction.UpdateIdentifier("ali@example.com"))
        vm.onAction(AccountAction.UpdateUsername("a!"))
        vm.onAction(AccountAction.UpdatePassword("1234abcd"))
        vm.onAction(AccountAction.UpdateConfirmPassword("1234abcd"))

        vm.onAction(AccountAction.Register)

        assertEquals(AccountErrorCode.INVALID_USERNAME, vm.uiState.value.error)
    }

    @Test
    fun registerRejectsMismatchedPasswordConfirmation() {
        val vm = viewModel()
        vm.onAction(AccountAction.UpdateIdentifier("ali@example.com"))
        vm.onAction(AccountAction.UpdateUsername("ali_2026"))
        vm.onAction(AccountAction.UpdatePassword("1234abcd"))
        vm.onAction(AccountAction.UpdateConfirmPassword("1234abce"))

        vm.onAction(AccountAction.Register)

        assertEquals(AccountErrorCode.PASSWORD_MISMATCH, vm.uiState.value.error)
    }

    @Test
    fun signInAcceptsAUsername() {
        val vm = viewModel()
        vm.onAction(AccountAction.UpdateIdentifier("ali_2026"))
        vm.onAction(AccountAction.UpdatePassword("12345678"))

        vm.onAction(AccountAction.SignIn)

        // The username passed identifier validation, so the weak password is what fails.
        assertEquals(AccountErrorCode.WEAK_PASSWORD, vm.uiState.value.error)
    }

    @Test
    fun registerRejectsInvalidIdentifierBeforeAnyRequest() {
        val vm = viewModel()
        vm.onAction(AccountAction.UpdateIdentifier("ali@"))
        vm.onAction(AccountAction.UpdatePassword("1234abcd"))

        vm.onAction(AccountAction.Register)

        assertEquals(AccountErrorCode.INVALID_IDENTIFIER, vm.uiState.value.error)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun resetPasswordRejectsIncompleteCode() {
        val vm = viewModel()
        vm.onAction(AccountAction.OpenReset)
        vm.onAction(AccountAction.UpdateIdentifier("ali@example.com"))
        vm.onAction(AccountAction.UpdateNewPassword("1234abcd"))
        vm.onAction(AccountAction.UpdateCode("12"))

        vm.onAction(AccountAction.ResetPassword)

        assertEquals(AccountErrorCode.INVALID_CODE, vm.uiState.value.error)
    }

    @Test
    fun resetPasswordRejectsWeakNewPassword() {
        val vm = viewModel()
        vm.onAction(AccountAction.OpenReset)
        vm.onAction(AccountAction.UpdateIdentifier("ali@example.com"))
        vm.onAction(AccountAction.UpdateCode("123456"))
        vm.onAction(AccountAction.UpdateNewPassword("12345678"))

        vm.onAction(AccountAction.ResetPassword)

        assertEquals(AccountErrorCode.WEAK_PASSWORD, vm.uiState.value.error)
    }

    @Test
    fun resetCodeRequestRejectsInvalidIdentifierBeforeAnyRequest() {
        val vm = viewModel()
        vm.onAction(AccountAction.OpenReset)
        vm.onAction(AccountAction.UpdateIdentifier("ali@"))

        vm.onAction(AccountAction.RequestResetCode)

        assertEquals(AccountErrorCode.INVALID_IDENTIFIER, vm.uiState.value.error)
        assertEquals(AccountScreen.RESET, vm.uiState.value.screen)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun chatChannelWithoutDestinationAsksForOneBeforeSending() {
        val vm = viewModel()

        val error = vm.resetDestinationError(
            AccountUiState(
                resetChannels = listOf(AccountResetChannel(id = "telegram", needsDestination = true)),
                resetChannel = "telegram"
            )
        )

        assertEquals(AccountErrorCode.RESET_DESTINATION_REQUIRED, error)
        assertNull(vm.uiState.value.error)
    }

    @Test
    fun storedChannelNeedsNoDestinationAndTypedOneIsAccepted() {
        val vm = viewModel()

        assertNull(
            vm.resetDestinationError(
                AccountUiState(
                    resetChannels = listOf(
                        AccountResetChannel(id = "email", destination = "al***@example.com")
                    ),
                    resetChannel = "email"
                )
            )
        )
        assertNull(
            vm.resetDestinationError(
                AccountUiState(
                    resetChannels = listOf(
                        AccountResetChannel(id = "whatsapp", needsDestination = true)
                    ),
                    resetChannel = "whatsapp",
                    resetDestination = "  989121234567 "
                )
            )
        )
    }

    @Test
    fun forgotPasswordActionOpensResetScreenAndClearsTheCode() {
        val vm = viewModel()
        vm.onAction(AccountAction.UpdateCode("123456"))
        vm.onAction(AccountAction.UpdateNewPassword("newpass12"))

        vm.onAction(AccountAction.OpenReset)

        assertEquals(AccountScreen.RESET, vm.uiState.value.screen)
        assertEquals("", vm.uiState.value.code)
        assertEquals("", vm.uiState.value.newPassword)
        assertNull(vm.uiState.value.error)
    }

    @Test
    fun authSuccessResetsCredentialsAndOpensAccount() {
        val vm = viewModel()
        val pending = AccountUiState(
            screen = AccountScreen.RESET,
            password = "1234abcd",
            newPassword = "newpass12",
            code = "123456",
            resendRemaining = 30,
            error = AccountErrorCode.INVALID_CODE
        )

        val next = vm.afterAuthSuccess(pending, AccountAuth(token = "t", user = user))

        assertEquals(AccountScreen.ACCOUNT, next.screen)
        assertEquals(user, next.user)
        assertEquals("", next.password)
        assertEquals("", next.newPassword)
        assertEquals("", next.code)
        assertEquals(0, next.resendRemaining)
        assertNull(next.error)
        assertNull(next.notice)
        assertTrue(next.hasSession)
    }

    @Test
    fun userLoadedClearsPreviousError() {
        val vm = viewModel()
        val next = vm.afterUserLoaded(AccountUiState(error = AccountErrorCode.NETWORK), user)

        assertEquals(user, next.user)
        assertNull(next.error)
    }

    @Test
    fun expiredSessionReturnsToSignInAndDropsUser() {
        val vm = viewModel()
        val signedIn = AccountUiState(screen = AccountScreen.ACCOUNT, user = user, password = "1234abcd")

        val next = vm.afterFailure(signedIn, AccountErrorCode.SESSION_EXPIRED)

        assertEquals(AccountScreen.SIGN_IN, next.screen)
        assertNull(next.user)
        assertEquals("", next.password)
        assertEquals(AccountErrorCode.SESSION_EXPIRED, next.error)
    }

    @Test
    fun otherFailuresKeepTheCurrentScreen() {
        val vm = viewModel()
        val plans = AccountUiState(screen = AccountScreen.PLANS, user = user)

        val next = vm.afterFailure(plans, AccountErrorCode.RATE_LIMITED)

        assertEquals(AccountScreen.PLANS, next.screen)
        assertEquals(user, next.user)
        assertEquals(AccountErrorCode.RATE_LIMITED, next.error)
    }

    @Test
    fun resetCodeRequestKeepsResetScreenWithDeliveryState() {
        val vm = viewModel()

        val next = vm.afterResetCodeRequested(
            AccountUiState(screen = AccountScreen.RESET, identifier = "ali@example.com"),
            AccountResetDelivery(status = AccountResetDelivery.STATUS_SENT, channel = "sms", destination = "***1234")
        )

        assertEquals(AccountScreen.RESET, next.screen)
        assertTrue(next.resetDelivery!!.isSent)
        assertEquals(AccountNotice.CODE_SENT, next.notice)
        assertEquals("", next.code)
        assertNull(next.error)
        assertFalse(next.isLoading)
    }

    @Test
    fun createdOrderOpensTheCardPaymentScreen() {
        val vm = viewModel()
        val order = AccountOrder(
            id = "o1",
            status = AccountOrder.STATUS_PENDING,
            paymentUrl = "https://pay.example.com/o1"
        )

        val next = vm.afterOrder(AccountUiState(screen = AccountScreen.PLANS, error = AccountErrorCode.NETWORK), order)

        assertEquals(AccountScreen.PAYMENT, next.screen)
        assertEquals(order, next.activeOrder)
        assertFalse(next.paymentCardRevealed)
        assertNull(next.notice)
        assertNull(next.error)
    }

    @Test
    /** A legacy gateway URL is never opened: the flow is card, receipt, then the delivered link. */
    fun createdOrderNeverHandsAPaymentUrlToTheBrowser() {
        val vm = viewModel()

        val withUrl = vm.afterOrder(AccountUiState(), AccountOrder(id = "o1", paymentUrl = "https://pay.example.com/o1"))
        val withoutUrl = vm.afterOrder(AccountUiState(), AccountOrder(id = "o1", paymentUrl = null))
        val unsafeUrl = vm.afterOrder(AccountUiState(), AccountOrder(id = "o1", paymentUrl = "javascript:alert(1)"))

        assertNull(withUrl.paymentUrl)
        assertNull(withoutUrl.paymentUrl)
        assertNull(unsafeUrl.paymentUrl)
        assertEquals(AccountScreen.PAYMENT, withoutUrl.screen)
        assertEquals(AccountScreen.PAYMENT, unsafeUrl.screen)
    }

    @Test
    fun paymentInfoWithACardClearsTheError() {
        val vm = viewModel()
        val info = PaymentInfo(
            available = true,
            card = PaymentCard(number = "6037000000000000", holder = "MO VPN", bank = "Bank"),
            notes = listOf("Send the receipt here.")
        )

        val next = vm.afterPaymentInfo(AccountUiState(error = AccountErrorCode.GENERIC), info)

        assertEquals(info, next.payment)
        assertNull(next.error)
    }

    @Test
    fun paymentInfoStartsTheMandatoryReadingTime() {
        val vm = viewModel()
        val info = PaymentInfo(
            available = true,
            card = PaymentCard(number = "6037000000000000"),
            notes = listOf("Read me"),
            readSeconds = 15
        )

        val next = vm.afterPaymentInfo(AccountUiState(), info)

        assertEquals(15, next.paymentReadSecondsRemaining)
        assertFalse(next.paymentCardRevealed)
        assertFalse(next.paymentNotesAccepted)
        // The notes open as a dialog over the checkout, not as a paragraph in place.
        assertTrue(next.paymentNotesDialog)
    }

    @Test
    fun theCardIsRevealedOnlyAfterTheNotesTimeRanOut() {
        val vm = viewModel()

        val locked = vm.afterAcceptNotes(
            AccountUiState(paymentReadSecondsRemaining = 3, paymentNotesDialog = true)
        )
        assertFalse(locked.paymentCardRevealed)
        assertTrue(locked.paymentNotesDialog)

        val unlocked = vm.afterAcceptNotes(
            AccountUiState(paymentReadSecondsRemaining = 0, paymentNotesDialog = true)
        )
        assertTrue(unlocked.paymentCardRevealed)
        assertTrue(unlocked.paymentNotesAccepted)
        assertFalse(unlocked.paymentNotesDialog)
    }

    @Test
    fun theTrafficFiguresComeFromTheSubscriptionLink() {
        val vm = viewModel()
        val usage = SubscriptionUsageInfo(upload = 1_000, download = 2_000, total = 50_000)

        val next = vm.afterSubscriptionUsage(AccountUiState(), usage)

        assertEquals(usage, next.subscriptionUsage)
        assertEquals(3_000, next.subscriptionUsage?.used)
    }

    @Test
    fun closingThePurchaseClearsTheHomeCardAndTheNotesGate() {
        val vm = viewModel()
        val closed = AccountOrder(id = "o1", status = AccountOrder.STATUS_CANCELLED)

        val next = vm.afterOrderCancelled(
            AccountUiState(
                screen = AccountScreen.PAYMENT,
                user = user,
                activeOrder = AccountOrder(id = "o1", status = AccountOrder.STATUS_PENDING),
                paymentNotesDialog = true,
                paymentCardRevealed = true
            ),
            closed
        )

        assertEquals(closed, next.activeOrder)
        assertNull(next.user?.openOrder)
        assertFalse(next.paymentNotesDialog)
        assertFalse(next.paymentCardRevealed)
        assertEquals(AccountNotice.ORDER_CLOSED, next.notice)
    }

    @Test
    fun aClosedOrderAsksForANewOrder() {
        assertEquals(
            PaymentPhase.CLOSED,
            paymentPhaseOf(AccountOrder(id = "o1", status = AccountOrder.STATUS_CANCELLED))
        )
        assertEquals(
            PaymentPhase.CHECKOUT,
            paymentPhaseOf(AccountOrder(id = "o2", status = AccountOrder.STATUS_PENDING))
        )
    }

    @Test
    fun paymentInfoWithoutACardReportsUnavailable() {
        val vm = viewModel()

        val next = vm.afterPaymentInfo(AccountUiState(), PaymentInfo(available = false, card = null))

        assertEquals(AccountErrorCode.PAYMENT_UNAVAILABLE, next.error)
    }

    @Test
    fun paymentInfoWithABlankCardNumberReportsUnavailable() {
        val vm = viewModel()

        val next = vm.afterPaymentInfo(AccountUiState(), PaymentInfo(available = true, card = PaymentCard(number = "")))

        assertEquals(AccountErrorCode.PAYMENT_UNAVAILABLE, next.error)
    }

    @Test
    fun anOrderTransfersItsUniqueAmountAndFallsBackToThePrice() {
        assertEquals(100L, AccountOrder(amount = 100).payable)
        assertEquals(100_037L, AccountOrder(amount = 100_000, payableAmount = 100_037).payable)
    }

    @Test
    fun anUnfinishedOrderStaysOnTheHomeScreen() {
        val vm = viewModel()
        val order = AccountOrder(id = "o1", status = AccountOrder.STATUS_AWAITING_REVIEW, hasReceipt = true)

        val next = vm.afterOrderStatus(AccountUiState(user = user, error = AccountErrorCode.NETWORK), order)

        assertEquals(order, next.activeOrder)
        assertEquals(order, next.user?.openOrder)
        assertNull(next.error)
    }

    @Test
    fun aRejectedOrderStaysOpenSoTheReceiptCanBeResent() {
        val vm = viewModel()

        val next = vm.afterOrderStatus(
            AccountUiState(user = user),
            AccountOrder(id = "o1", status = AccountOrder.STATUS_REJECTED, reviewNote = "Amount differs")
        )

        assertEquals(AccountOrder.STATUS_REJECTED, next.user?.openOrder?.status)
    }

    @Test
    fun theFirstPaidOrderUnlocksTheDiscountCodeField() {
        val vm = viewModel()
        val invited = user.copy(invite = AccountInvite(code = "MO25", firstOrderPercent = 25))

        val before = vm.afterOrderStatus(
            AccountUiState(user = invited),
            AccountOrder(id = "o1", status = AccountOrder.STATUS_AWAITING_REVIEW)
        )
        assertEquals(25, before.user?.invite?.firstOrderPercent)

        val after = vm.afterOrderStatus(
            AccountUiState(user = invited),
            AccountOrder(id = "o1", status = AccountOrder.STATUS_PAID)
        )
        assertEquals(0, after.user?.invite?.firstOrderPercent)
    }

    @Test
    fun aPaidOrderIsRemovedFromTheOpenOrders() {
        val vm = viewModel()
        val state = AccountUiState(user = user.copy(openOrder = AccountOrder(id = "o1")))

        val next = vm.afterOrderStatus(state, AccountOrder(id = "o1", status = AccountOrder.STATUS_PAID))

        assertNull(next.user?.openOrder)
        assertEquals(AccountOrder.STATUS_PAID, next.activeOrder?.status)
    }

    @Test
    fun uploadingAReceiptMovesToReviewAndNotifies() {
        val vm = viewModel()
        val order = AccountOrder(id = "o1", status = AccountOrder.STATUS_AWAITING_REVIEW, hasReceipt = true)

        val next = vm.afterReceiptUploaded(AccountUiState(user = user, isUploading = true), order)

        assertEquals(order, next.activeOrder)
        assertEquals(order, next.user?.openOrder)
        assertFalse(next.isUploading)
        assertEquals(AccountNotice.RECEIPT_SENT, next.notice)
        assertNull(next.error)
    }

    @Test
    fun aSentReceiptReadsAsBeingCheckedNotAsUnpaid() {
        assertEquals(
            R.string.account_order_reviewing_title,
            openOrderTitleRes(AccountOrder.STATUS_AWAITING_REVIEW)
        )
        assertEquals(
            R.string.account_order_open_status,
            openOrderHintRes(AccountOrder.STATUS_AWAITING_REVIEW)
        )
        assertEquals(
            R.string.account_home_open_order,
            openOrderTitleRes(AccountOrder.STATUS_PENDING)
        )
        assertEquals(
            R.string.account_payment_continue,
            openOrderHintRes(AccountOrder.STATUS_PENDING)
        )
    }

    @Test
    fun thePaymentPhaseFollowsTheOrderStage() {
        assertEquals(PaymentPhase.CHECKOUT, paymentPhaseOf(null))
        assertEquals(PaymentPhase.CHECKOUT, paymentPhaseOf(AccountOrder(status = AccountOrder.STATUS_PENDING)))
        assertEquals(PaymentPhase.CHECKOUT, paymentPhaseOf(AccountOrder(status = AccountOrder.STATUS_REJECTED)))
        assertEquals(PaymentPhase.REVIEW, paymentPhaseOf(AccountOrder(status = AccountOrder.STATUS_AWAITING_REVIEW)))
        assertEquals(PaymentPhase.PAID, paymentPhaseOf(AccountOrder(status = AccountOrder.STATUS_PAID)))
        // A cancelled order was closed by the receipt deadline and cannot be paid any more.
        assertEquals(PaymentPhase.CLOSED, paymentPhaseOf(AccountOrder(status = AccountOrder.STATUS_CANCELLED)))
    }

    @Test
    fun signingOutClearsThePaymentState() {
        val vm = viewModel()
        val paying = AccountUiState(
            screen = AccountScreen.PAYMENT,
            signedIn = true,
            user = user,
            activeOrder = AccountOrder(id = "o1"),
            payment = PaymentInfo(available = true, card = PaymentCard(number = "6037000000000000")),
            paymentCardRevealed = true,
            isUploading = true
        )

        val next = vm.afterSignOut(paying)

        assertNull(next.activeOrder)
        assertNull(next.payment)
        assertFalse(next.paymentCardRevealed)
        assertFalse(next.isUploading)
    }

    @Test
    fun backFromPaymentReturnsToAccount() {
        val vm = viewModel()

        val next = vm.afterBack(
            AccountUiState(
                screen = AccountScreen.PAYMENT,
                activeOrder = AccountOrder(id = "o1"),
                error = AccountErrorCode.NETWORK
            )
        )

        assertEquals(AccountScreen.ACCOUNT, next?.screen)
        assertNull(next?.error)
    }

    @Test
    fun signOutClearsSessionAndPlans() {
        val vm = viewModel()
        val signedIn = AccountUiState(
            screen = AccountScreen.ACCOUNT,
            user = user,
            plans = listOf(AccountPlan(id = "p2")),
            password = "1234abcd"
        )

        val next = vm.afterSignOut(signedIn)

        assertEquals(AccountScreen.SIGN_IN, next.screen)
        assertNull(next.user)
        assertTrue(next.plans.isEmpty())
        assertEquals("", next.password)
        assertEquals(AccountNotice.SIGNED_OUT, next.notice)
        assertNull(next.error)
    }

    @Test
    fun backFromRegisterReturnsToSignIn() {
        val vm = viewModel()
        vm.onAction(AccountAction.OpenRegister)

        vm.onAction(AccountAction.Back)

        assertEquals(AccountScreen.SIGN_IN, vm.uiState.value.screen)
    }

    @Test
    fun backFromResetClearsCodeAndCountdown() {
        val vm = viewModel()
        val next = vm.afterBack(
            AccountUiState(
                screen = AccountScreen.RESET,
                code = "123456",
                newPassword = "newpass12",
                resendRemaining = 20,
                error = AccountErrorCode.INVALID_CODE
            )
        )

        assertEquals(AccountScreen.SIGN_IN, next?.screen)
        assertEquals("", next?.code)
        assertEquals("", next?.newPassword)
        assertEquals(0, next?.resendRemaining)
        assertNull(next?.error)
    }

    @Test
    fun backFromPlansAndSupportReturnsToAccount() {
        val vm = viewModel()
        vm.onAction(AccountAction.OpenSupport)

        vm.onAction(AccountAction.Back)

        assertEquals(AccountScreen.ACCOUNT, vm.uiState.value.screen)
    }

    @Test
    fun inviteSectionOpensAndBackReturnsToAccount() {
        val vm = viewModel()
        vm.onAction(AccountAction.OpenInvite)

        assertEquals(AccountScreen.INVITE, vm.uiState.value.screen)

        vm.onAction(AccountAction.Back)

        assertEquals(AccountScreen.ACCOUNT, vm.uiState.value.screen)
    }

    @Test
    fun backFromTopLevelScreensFinishesTheActivity() {
        val vm = viewModel()

        assertNull(vm.afterBack(AccountUiState(screen = AccountScreen.SIGN_IN)))
        assertNull(vm.afterBack(AccountUiState(screen = AccountScreen.ACCOUNT)))
    }

    @Test
    fun checkedDiscountIsStoredInCanonicalForm() {
        val vm = viewModel()

        val next = vm.afterDiscountChecked(
            AccountUiState(discountDraft = "mo20", discountChecking = true),
            AccountDiscount(code = "MO20", percent = 20)
        )

        assertEquals("MO20", next.discountDraft)
        assertEquals(20, next.discount?.percent)
        assertNull(next.discountError)
        assertFalse(next.discountChecking)
    }

    @Test
    fun rejectedDiscountKeepsPlansAndReportsOnlyTheField() {
        val vm = viewModel()
        val plan = AccountPlan(id = "p1", name = "Basic", price = 99000)

        val next = vm.afterDiscountFailed(
            AccountUiState(plans = listOf(plan), discountDraft = "GONE"),
            AccountErrorCode.DISCOUNT_INVALID
        )

        assertEquals(listOf(plan), next.plans)
        assertNull(next.discount)
        assertEquals(AccountErrorCode.DISCOUNT_INVALID, next.discountError)
        assertNull(next.error)
    }

    @Test
    fun tooShortDiscountCodeFailsWithoutARequest() {
        val vm = viewModel()
        vm.onAction(AccountAction.UpdateDiscountCode("mo"))

        vm.onAction(AccountAction.ApplyDiscount)

        assertEquals(AccountErrorCode.INVALID_DISCOUNT_CODE, vm.uiState.value.discountError)
        assertNull(vm.uiState.value.discount)
    }

    @Test
    fun discountDraftIsUppercasedAndTrimmedToTheServerLimit() {
        val vm = viewModel()

        vm.onAction(AccountAction.UpdateDiscountCode("abc-" + "x".repeat(40)))

        assertEquals(24, vm.uiState.value.discountDraft.length)
        assertTrue(vm.uiState.value.discountDraft.startsWith("ABC-"))
    }

    @Test
    fun clearingDiscountRemovesDraftAndError() {
        val vm = viewModel()
        vm.onAction(AccountAction.UpdateDiscountCode("MO20"))
        vm.onAction(AccountAction.ClearDiscount)

        assertEquals("", vm.uiState.value.discountDraft)
        assertNull(vm.uiState.value.discount)
        assertNull(vm.uiState.value.discountError)
    }

    @Test
    fun registrationOpensTheSuccessScreenWithTheInviteStep() {
        val vm = viewModel()

        val next = vm.afterRegistered(
            AccountUiState(screen = AccountScreen.REGISTER, password = "Secret123", confirmPassword = "Secret123"),
            AccountAuth(token = "token", user = user)
        )

        assertEquals(AccountScreen.REGISTER_DONE, next.screen)
        assertTrue(next.signedIn)
        assertEquals(user, next.user)
        assertEquals("", next.password)
        assertEquals("", next.inviteCode)
        assertNull(next.inviteError)
    }

    @Test
    fun savedInviteOpensTheAccountAndClearsTheField() {
        val vm = viewModel()
        val invited = user.copy(invite = AccountInvite(code = "MINE01", invitedBy = "fr***@example.com", firstOrderPercent = 25))

        val next = vm.afterInviteApplied(
            AccountUiState(screen = AccountScreen.REGISTER_DONE, inviteCode = "FRIEND", isLoading = true),
            invited
        )

        assertEquals(AccountScreen.ACCOUNT, next.screen)
        assertEquals(invited, next.user)
        assertEquals("", next.inviteCode)
        assertNull(next.inviteError)
        assertFalse(next.isLoading)
        assertEquals(AccountNotice.INVITE_APPLIED, next.notice)
    }

    @Test
    fun backFromTheSuccessScreenLandsOnTheAccount() {
        val vm = viewModel()

        val next = vm.afterBack(AccountUiState(screen = AccountScreen.REGISTER_DONE, signedIn = true))

        assertEquals(AccountScreen.ACCOUNT, next?.screen)
    }

    @Test
    fun typedInviteCodeIsUppercasedAndLimited() {
        val vm = viewModel()

        vm.onAction(AccountAction.UpdateInviteCode("friend-code" + "x".repeat(40)))

        assertEquals(24, vm.uiState.value.inviteCode.length)
        assertTrue(vm.uiState.value.inviteCode.startsWith("FRIEND-CODE"))
    }

    @Test
    fun automaticInviteDiscountUsesTheLargestSinglePercent() {
        assertEquals(25, AccountInvite(percent = 20, firstOrderPercent = 25).bestAutomaticPercent)
        assertEquals(20, AccountInvite(percent = 20, rewards = 2).bestAutomaticPercent)
        assertEquals(0, AccountInvite(percent = 20).bestAutomaticPercent)
    }

    @Test
    fun supportThreadCarriesUnreadAndTypingState() {
        val vm = viewModel()
        val user = AccountUser(id = "u1", supportUnread = 2)

        val next = vm.afterSupportThread(
            AccountUiState(screen = AccountScreen.SUPPORT, user = user),
            SupportThread(messages = emptyList(), unread = 2, ownerTyping = true)
        )

        assertTrue(next.supportTyping)
        assertEquals(0, next.user?.supportUnread)
        assertNull(next.error)
    }

    @Test
    fun aFailedRefreshShowsTheCachedAccountMarkedOffline() {
        val vm = viewModel()
        val cached = AccountUser(id = "u1", identifierMasked = "a***@example.com")

        val offline = vm.afterRefreshFailed(
            AccountUiState(screen = AccountScreen.ACCOUNT, signedIn = true),
            AccountErrorCode.NETWORK,
            cached
        )

        assertEquals(cached, offline.user)
        assertTrue(offline.offline)
        assertEquals(AccountErrorCode.NETWORK, offline.error)

        val online = vm.afterUserLoaded(offline, cached)
        assertFalse(online.offline)
    }

    @Test
    fun aFailedRefreshWithoutACacheOrSessionFallsBackToThePlainFailure() {
        val vm = viewModel()

        val empty = vm.afterRefreshFailed(
            AccountUiState(screen = AccountScreen.ACCOUNT, signedIn = true),
            AccountErrorCode.NETWORK,
            null
        )
        assertNull(empty.user)
        assertFalse(empty.offline)

        val signedOut = vm.afterRefreshFailed(
            AccountUiState(
                screen = AccountScreen.ACCOUNT,
                signedIn = true,
                user = AccountUser(id = "u1")
            ),
            AccountErrorCode.SESSION_EXPIRED,
            AccountUser(id = "u1")
        )
        assertEquals(AccountScreen.SIGN_IN, signedOut.screen)
        assertNull(signedOut.user)
        assertFalse(signedOut.offline)
    }

    @Test
    fun orderAndDeviceListsReplaceTheirLoadingState() {
        val vm = viewModel()
        val order = AccountOrder(id = "o1", planName = "Basic")
        val session = AccountSession(id = "s1", device = "Pixel")

        val withOrders = vm.afterOrders(
            AccountUiState(screen = AccountScreen.ORDERS, ordersLoading = true),
            listOf(order)
        )
        assertEquals(listOf(order), withOrders.orders)
        assertFalse(withOrders.ordersLoading)

        val withSessions = vm.afterSessions(
            AccountUiState(screen = AccountScreen.SECURITY, sessionsLoading = true),
            listOf(session)
        )
        assertEquals(listOf(session), withSessions.sessions)
        assertFalse(withSessions.sessionsLoading)
    }

    @Test
    fun inboxPutsTheNewestMessageFirstAfterARefresh() {
        val vm = viewModel()

        val next = vm.afterNotifications(
            AccountUiState(screen = AccountScreen.INBOX, notificationsLoading = true),
            NotificationPage(
                notifications = listOf(
                    PanelNotification(seq = 1, title = "old", body = "", at = 10),
                    PanelNotification(seq = 3, title = "new", body = "", at = 30)
                ),
                latestSeq = 3
            )
        )

        assertEquals(listOf("new", "old"), next.notifications.map { it.title })
        assertFalse(next.notificationsLoading)
    }

    @Test
    fun requestedCodeStaysHiddenUntilThePanelReportsItSent() {
        val vm = viewModel()

        val sending = vm.afterResetCodeRequested(
            AccountUiState(),
            AccountResetDelivery(status = AccountResetDelivery.STATUS_SENDING)
        )
        assertFalse(sending.resetDelivery!!.isSent)
        assertNull(sending.notice)

        val sent = vm.afterResetCodeRequested(
            sending,
            AccountResetDelivery(
                status = AccountResetDelivery.STATUS_SENT,
                channel = "email",
                destination = "a***@example.com"
            )
        )
        assertTrue(sent.resetDelivery!!.isSent)
        assertEquals(AccountNotice.CODE_SENT, sent.notice)

        val failed = vm.afterResetCodeRequested(
            AccountUiState(),
            AccountResetDelivery(status = AccountResetDelivery.STATUS_FAILED, failed = true)
        )
        assertFalse(failed.resetDelivery!!.isSent)
        assertNull(failed.notice)
    }

    @Test
    fun replyTargetIsArmedAndCancelled() {
        val vm = viewModel()

        vm.onAction(AccountAction.ReplySupportMessage("m1"))
        assertEquals("m1", vm.uiState.value.supportReplyToId)

        vm.onAction(AccountAction.CancelSupportReply)
        assertNull(vm.uiState.value.supportReplyToId)
    }

    @Test
    fun replyTargetSurvivesWhileItsMessageExistsAndDropsWhenGone() {
        val vm = viewModel()
        val message = SupportMessage(id = "m1", text = "hello")

        vm.onAction(AccountAction.ReplySupportMessage("m1"))
        val kept = vm.afterSupportMessages(vm.uiState.value, listOf(message))
        assertEquals("m1", kept.supportReplyToId)

        val dropped = vm.afterSupportMessages(kept, emptyList())
        assertNull(dropped.supportReplyToId)
    }

}
