package com.v2ray.ang.ui.account

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.v2ray.ang.ui.base.BaseComponentActivity
import com.v2ray.ang.ui.base.BaseViewModelEvent
import com.v2ray.ang.ui.onboarding.OnboardingState
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Account entry point: server setup, sign-in, registration, one-time code, plan, traffic, support.
 *
 * Navigation inside the screen is state in [AccountViewModel]; the two external destinations
 * (subscription QR screen and the payment browser) are owned here.
 */
class AccountActivity : BaseComponentActivity() {

    companion object {
        /** Selects the screen shown after the saved server address has been restored. */
        const val EXTRA_INITIAL_SCREEN = "initialScreen"
        const val INITIAL_SIGN_IN = "signIn"
        const val INITIAL_REGISTER = "register"
        /** Opens the purchase list directly, used by the ``buy subscription`` shortcut. */
        const val INITIAL_PLANS = "plans"
        /** Opens the order in progress, used by the main-page status card. */
        const val INITIAL_ORDER = "order"
        /** Opens the support chat, used by a notification about an owner reply. */
        const val INITIAL_SUPPORT = "support"
        /** Opens the notification inbox, used by a notification about a broadcast. */
        const val INITIAL_INBOX = "inbox"
        /** Result extra: the subscription group the customer picked as the active service. */
        const val EXTRA_SELECTED_SERVICE = "selectedService"
    }

    private val accountViewModel: AccountViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        accountViewModel.initialize()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                accountViewModel.viewModelEvent.collect { event ->
                    if (event == BaseViewModelEvent.FinishActivity) finish()
                }
            }
        }
    }

    @Composable
    override fun ScreenContent() {
        val state by accountViewModel.uiState.collectAsStateWithLifecycle()
        val context = LocalContext.current

        BackHandler { accountViewModel.onAction(AccountAction.Back) }

        val initialScreen = intent.getStringExtra(EXTRA_INITIAL_SCREEN)
        var appliedInitialScreen by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(state.ready, state.serverAddress, state.signedIn, state.user) {
            if (!state.ready || appliedInitialScreen) return@LaunchedEffect
            // A build compiled without an account server has nothing to open yet, so the
            // requested screen waits for the address the app was built with.
            if (state.serverAddress == null) return@LaunchedEffect
            // The order screen follows `openOrder`, so it waits for the account payload to load.
            if (initialScreen == INITIAL_ORDER && state.signedIn && state.user == null) {
                return@LaunchedEffect
            }
            appliedInitialScreen = true
            when (initialScreen) {
                INITIAL_REGISTER -> accountViewModel.onAction(AccountAction.OpenRegister)
                INITIAL_SIGN_IN -> accountViewModel.onAction(AccountAction.OpenSignIn)
                INITIAL_PLANS -> accountViewModel.onAction(
                    if (state.signedIn) AccountAction.OpenPlans else AccountAction.OpenSignIn
                )
                INITIAL_ORDER -> accountViewModel.onAction(
                    if (state.signedIn) AccountAction.OpenPayment else AccountAction.OpenSignIn
                )
                INITIAL_SUPPORT -> accountViewModel.onAction(
                    if (state.signedIn) AccountAction.OpenSupport else AccountAction.OpenSignIn
                )
                INITIAL_INBOX -> accountViewModel.onAction(
                    if (state.signedIn) AccountAction.OpenInbox else AccountAction.OpenSignIn
                )
            }
        }

        // Launched from the welcome flow: the flow ends at the account page, which sign-in reaches
        // at once and a fresh registration reaches after its invite step. Keying on the session
        // alone would close the screen on the "account created" step and never offer the invite.
        val fromOnboarding = initialScreen == INITIAL_SIGN_IN || initialScreen == INITIAL_REGISTER
        LaunchedEffect(state.screen, state.hasSession) {
            if (!fromOnboarding || !state.hasSession) return@LaunchedEffect
            if (state.screen != AccountScreen.ACCOUNT) return@LaunchedEffect
            // Signing in through the welcome flow also completes onboarding.
            withContext(Dispatchers.IO) { OnboardingState.markCompleted() }
            finish()
        }

        LaunchedEffect(state.paymentUrl) {
            val url = state.paymentUrl ?: return@LaunchedEffect
            // AccountValidation only exposes http(s) here; openUri is not given vless:// or javascript:.
            Utils.openUri(context, url)
            accountViewModel.onAction(AccountAction.ConsumePaymentUrl)
        }

        AccountScreenContent(
            state = state,
            onAction = { action ->
                accountViewModel.onAction(action)
                // The main screen is paused behind this page, so the choice travels back with it.
                if (action is AccountAction.SelectService && action.id.isNotBlank()) {
                    setResult(
                        android.app.Activity.RESULT_OK,
                        Intent().putExtra(EXTRA_SELECTED_SERVICE, action.id)
                    )
                }
            },
            onOpenQr = { url, label ->
                startActivity(
                    Intent(this, SubscriptionQrActivity::class.java).apply {
                        putExtra(SubscriptionQrActivity.EXTRA_URL, url)
                        putExtra(SubscriptionQrActivity.EXTRA_LABEL, label)
                    }
                )
            }
        )
    }
}
