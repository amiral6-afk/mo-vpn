package com.v2ray.ang.ui.account

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.account.AccountErrorCode
import com.v2ray.ang.dto.account.AccountInvite
import com.v2ray.ang.dto.account.AccountInviteMember
import com.v2ray.ang.dto.account.AccountOrder
import com.v2ray.ang.dto.account.AccountPlan
import com.v2ray.ang.dto.account.AccountPlanState
import com.v2ray.ang.dto.account.AccountResetChannel
import com.v2ray.ang.dto.account.AppRelease
import com.v2ray.ang.dto.entities.SubscriptionUsageInfo
import com.v2ray.ang.dto.account.AccountResetDelivery
import com.v2ray.ang.dto.account.AccountUser
import com.v2ray.ang.dto.account.PaymentCard
import com.v2ray.ang.dto.account.SupportMessage
import com.v2ray.ang.extension.toastSuccess
import com.v2ray.ang.ui.compose.MoAvatar
import com.v2ray.ang.ui.compose.MoCard
import com.v2ray.ang.ui.compose.MoMotion
import com.v2ray.ang.ui.compose.MoPrimaryButton
import com.v2ray.ang.ui.compose.MoProgressBar
import com.v2ray.ang.ui.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.compose.MoScreenHeader
import com.v2ray.ang.ui.compose.MoSecondaryButton
import com.v2ray.ang.ui.compose.MoTextField
import com.v2ray.ang.ui.compose.AD_PLACEMENT_ACCOUNT
import com.v2ray.ang.ui.compose.AD_PLACEMENT_PLANS
import com.v2ray.ang.ui.compose.InAppAdCards
import com.v2ray.ang.ui.compose.adsForPlacement
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

/** Title shown in the account header for each screen. */
private fun titleRes(screen: AccountScreen): Int = when (screen) {
    AccountScreen.SIGN_IN -> R.string.account_sign_in
    AccountScreen.REGISTER -> R.string.account_register_title
    AccountScreen.REGISTER_DONE -> R.string.account_register_done_title
    AccountScreen.RESET -> R.string.account_reset_title
    AccountScreen.ACCOUNT -> R.string.account_title
    AccountScreen.PLANS -> R.string.account_plans_title
    AccountScreen.PAYMENT -> R.string.account_payment_title
    AccountScreen.SUPPORT -> R.string.account_support_title
    AccountScreen.INVITE -> R.string.account_invite_title
    AccountScreen.INBOX -> R.string.account_inbox_title
    AccountScreen.ORDERS -> R.string.account_orders_title
    AccountScreen.SECURITY -> R.string.account_security_title
}

/**
 * Single host for every account screen. The activity owns navigation side effects (QR screen,
 * payment browser); this composable only renders [state] and reports [onAction].
 */
@Composable
fun AccountScreenContent(
    state: AccountUiState,
    onAction: (AccountAction) -> Unit,
    onOpenQr: (url: String, label: String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        MoScreenHeader(
            title = stringResource(titleRes(if (state.ready) state.screen else AccountScreen.ACCOUNT)),
            onBack = { onAction(AccountAction.Back) }
        )
        if (state.isLoading) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.secondary
            )
        }
        Box(Modifier.fillMaxSize().imePadding()) {
            if (!state.ready) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                return@Box
            }
            state.notice?.let { notice ->
                LaunchedEffect(notice) {
                    delay(4_000L)
                    onAction(AccountAction.DismissNotice)
                }
            }
            Column(Modifier.fillMaxSize()) {
                state.notice?.let { notice ->
                    NoticeBanner(notice = notice, onDismiss = { onAction(AccountAction.DismissNotice) })
                }
                AnimatedContent(
                    targetState = state.screen,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        val forward = targetState.ordinal >= initialState.ordinal
                        // UIKit push: the arriving page travels further and settles slowly, the
                        // leaving page drifts the other way and clears out first.
                        val entering = fadeIn(animationSpec = MoMotion.fade()) +
                            slideInHorizontally(animationSpec = MoMotion.slide()) { width ->
                                if (forward) width / 8 else -width / 8
                            }
                        val leaving = fadeOut(animationSpec = MoMotion.slideOut()) +
                            slideOutHorizontally(animationSpec = MoMotion.slideOut()) { width ->
                                if (forward) -width / 12 else width / 12
                            }
                        entering togetherWith leaving
                    },
                    label = "account-screen"
                ) { screen ->
                    when (screen) {
                        AccountScreen.SIGN_IN -> SignInScreen(state, onAction)
                        AccountScreen.REGISTER -> RegisterScreen(state, onAction)
                        AccountScreen.REGISTER_DONE -> RegisterDoneScreen(state, onAction)
                        AccountScreen.RESET -> ResetScreen(state, onAction)
                        AccountScreen.ACCOUNT -> AccountHomeScreen(state, onAction)
                        AccountScreen.PLANS -> PlansScreen(state, onAction)
                        AccountScreen.PAYMENT -> PaymentScreen(state, onAction, onOpenQr)
                        AccountScreen.SUPPORT -> SupportScreen(state, onAction)
                        AccountScreen.INVITE -> InviteScreen(state, onAction)
                        AccountScreen.INBOX -> InboxScreen(state, onAction)
                        AccountScreen.ORDERS -> OrdersScreen(state, onAction)
                        AccountScreen.SECURITY -> SecurityScreen(state, onAction)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------- screens

@Composable
private fun SignInScreen(
    state: AccountUiState,
    onAction: (AccountAction) -> Unit
) {
    FormColumn {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.account_sign_in),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            ScreenSubtitle(R.string.account_sign_in_subtitle)
        }
        IdentifierField(state.identifier, R.string.account_login_label) {
            onAction(AccountAction.UpdateIdentifier(it))
        }
        PasswordField(state.password, { onAction(AccountAction.UpdatePassword(it)) }) {
            onAction(AccountAction.SignIn)
        }
        ErrorText(state.error)
        MoPrimaryButton(
            text = stringResource(R.string.account_sign_in_action),
            onClick = { onAction(AccountAction.SignIn) },
            enabled = !state.isLoading
        )
        TextButton(
            onClick = { onAction(AccountAction.OpenReset) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.isLoading
        ) {
            Text(
                text = stringResource(R.string.account_forgot_password),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        TextButton(
            onClick = { onAction(AccountAction.OpenRegister) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.account_create_account),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun RegisterScreen(
    state: AccountUiState,
    onAction: (AccountAction) -> Unit
) {
    FormColumn {
        ScreenSubtitle(R.string.account_register_subtitle)
        IdentifierField(state.identifier, R.string.account_identifier_label) {
            onAction(AccountAction.UpdateIdentifier(it))
        }
        MoTextField(
            value = state.username,
            onValueChange = { onAction(AccountAction.UpdateUsername(it)) },
            placeholder = stringResource(R.string.account_username_label),
            leadingIconRes = R.drawable.ic_account_24dp,
            textDirectionLtr = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
        )
        PasswordField(state.password, { onAction(AccountAction.UpdatePassword(it)) }) {
            onAction(AccountAction.Register)
        }
        MoTextField(
            value = state.confirmPassword,
            onValueChange = { onAction(AccountAction.UpdateConfirmPassword(it)) },
            placeholder = stringResource(R.string.account_confirm_password_label),
            leadingIconRes = R.drawable.ic_lock_24dp,
            textDirectionLtr = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        )
        ErrorText(state.error)
        MoPrimaryButton(
            text = stringResource(R.string.account_register_action),
            onClick = { onAction(AccountAction.Register) },
            enabled = !state.isLoading
        )
        TextButton(
            onClick = { onAction(AccountAction.OpenSignIn) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.account_have_account),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/**
 * Shown once the account exists. Sign-up asks nothing else, and the optional invite code lives
 * here so a customer without one can finish immediately.
 */
@Composable
private fun RegisterDoneScreen(
    state: AccountUiState,
    onAction: (AccountAction) -> Unit
) {
    FormColumn {
        MoCard {
            Text(
                text = stringResource(R.string.account_register_done_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.account_register_done_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = stringResource(R.string.account_register_done_invite_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        MoTextField(
            value = state.inviteCode,
            onValueChange = { onAction(AccountAction.UpdateInviteCode(it)) },
            placeholder = stringResource(R.string.account_register_invite_label),
            leadingIconRes = R.drawable.ic_person_add_24dp,
            textDirectionLtr = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
        )
        ErrorText(state.inviteError)
        MoPrimaryButton(
            text = stringResource(R.string.account_register_invite_apply),
            onClick = { onAction(AccountAction.ApplyInviteCode) },
            enabled = !state.isLoading && state.inviteCode.isNotBlank()
        )
        MoSecondaryButton(
            text = stringResource(R.string.account_register_no_invite),
            onClick = { onAction(AccountAction.SkipInviteCode) },
            enabled = !state.isLoading
        )
    }
}

/**
 * Forgot-password screen. The customer first chooses the app that should carry the code; the code
 * and password fields appear only after the panel reports that the chosen app delivered it, and the
 * code stays valid for a day.
 */
@Composable
private fun ResetScreen(
    state: AccountUiState,
    onAction: (AccountAction) -> Unit
) {
    // While the panel is delivering the code, ask again until it reports sent or failed.
    LaunchedEffect(state.resetDelivery?.status) {
        if (state.resetDelivery?.isSending != true) return@LaunchedEffect
        repeat(40) {
            delay(2_000L)
            onAction(AccountAction.RefreshResetDelivery)
        }
    }
    val delivery = state.resetDelivery
    FormColumn {
        ScreenSubtitle(R.string.account_reset_subtitle)
        IdentifierField(state.identifier, R.string.account_login_label) {
            onAction(AccountAction.UpdateIdentifier(it))
        }
        if (state.resetChannels.isEmpty()) {
            MoSecondaryButton(
                text = stringResource(R.string.account_reset_send_code),
                onClick = { onAction(AccountAction.RequestResetCode) },
                enabled = !state.isLoading && !state.resetChannelsLoading
            )
            if (state.resetChannelsLoading) {
                Box(
                    Modifier.fillMaxWidth().height(56.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        } else {
            Text(
                text = stringResource(R.string.account_reset_choose_app),
                style = MaterialTheme.typography.labelLarge
            )
            state.resetChannels.forEach { channel ->
                ResetChannelOption(
                    channel = channel,
                    selected = channel.id == state.resetChannel,
                    onSelect = { onAction(AccountAction.SelectResetChannel(channel.id)) }
                )
            }
            val picked = state.resetChannels.firstOrNull { it.id == state.resetChannel }
            if (picked?.needsDestination == true) {
                MoTextField(
                    value = state.resetDestination,
                    onValueChange = { onAction(AccountAction.UpdateResetDestination(it)) },
                    placeholder = if (picked.id == "whatsapp") {
                        stringResource(R.string.account_reset_destination_whatsapp)
                    } else {
                        stringResource(R.string.account_reset_destination_telegram)
                    },
                    textDirectionLtr = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (picked.id == "whatsapp") {
                            KeyboardType.Phone
                        } else {
                            KeyboardType.Text
                        },
                        imeAction = ImeAction.Done
                    )
                )
                Text(
                    text = stringResource(R.string.account_reset_destination_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            MoPrimaryButton(
                text = stringResource(R.string.account_reset_send_code),
                onClick = { onAction(AccountAction.SendResetCode) },
                enabled = !state.isLoading && state.resendRemaining == 0 && state.resetChannel != null
            )
        }
        if (delivery != null) {
            Text(
                text = when {
                    delivery.isSent -> stringResource(
                        R.string.account_reset_status_sent,
                        delivery.destination.orEmpty(),
                        resetChannelName(delivery.channel)
                    )

                    delivery.isSending -> stringResource(R.string.account_reset_status_sending)
                    else -> stringResource(R.string.account_reset_status_failed)
                },
                style = MaterialTheme.typography.bodySmall,
                color = when {
                    delivery.isSent -> MaterialTheme.colorScheme.primary
                    delivery.isSending -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.error
                }
            )
            if (delivery.isSending) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
        if (delivery?.isSent == true) {
            Text(
                text = stringResource(R.string.account_reset_code_valid),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            MoTextField(
                value = state.code,
                onValueChange = { onAction(AccountAction.UpdateCode(it)) },
                placeholder = stringResource(R.string.account_otp_label),
                leadingIconRes = R.drawable.ic_lock_24dp,
                textDirectionLtr = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            )
            MoTextField(
                value = state.newPassword,
                onValueChange = { onAction(AccountAction.UpdateNewPassword(it)) },
                placeholder = stringResource(R.string.account_reset_new_password),
                leadingIconRes = R.drawable.ic_lock_24dp,
                textDirectionLtr = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            )
            ErrorText(state.error)
            MoPrimaryButton(
                text = stringResource(R.string.account_reset_submit),
                onClick = { onAction(AccountAction.ResetPassword) },
                enabled = !state.isLoading
            )
        } else {
            ErrorText(state.error)
        }
        if (state.error == AccountErrorCode.RESET_CHANNEL_UNAVAILABLE) {
            Text(
                text = stringResource(R.string.account_reset_no_channel),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (delivery != null && !delivery.isSent) {
            MoSecondaryButton(
                text = stringResource(R.string.account_reset_send_again),
                onClick = { onAction(AccountAction.SendResetCode) },
                enabled = !state.isLoading && state.resendRemaining == 0 && state.resetChannel != null
            )
        }
        if (state.resendRemaining > 0) {
            Text(
                text = stringResource(R.string.account_otp_resend_in, state.resendRemaining),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (delivery?.isSent == true) {
            TextButton(
                onClick = { onAction(AccountAction.ResendCode) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.isLoading && state.resendRemaining == 0
            ) {
                Text(
                    text = stringResource(R.string.account_otp_resend),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

/** One delivery app; `selectable` makes TalkBack report it as a chosen radio option. */
@Composable
private fun ResetChannelOption(
    channel: AccountResetChannel,
    selected: Boolean,
    onSelect: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        else MaterialTheme.colorScheme.surfaceContainer,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RadioButton(selected = selected, onClick = null)
            Column {
                Text(
                    text = resetChannelName(channel.id),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (channel.destination.isNotBlank()) {
                    Text(
                        text = channel.destination,
                        style = MaterialTheme.typography.bodySmall.copy(
                            textDirection = TextDirection.Ltr
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** Localized name of a delivery app; an unknown id is shown as the server sent it. */
@Composable
private fun resetChannelName(id: String?): String = when (id) {
    "email" -> stringResource(R.string.account_reset_channel_email)
    "sms" -> stringResource(R.string.account_reset_channel_sms)
    "telegram" -> stringResource(R.string.account_reset_channel_telegram)
    "whatsapp" -> stringResource(R.string.account_reset_channel_whatsapp)
    else -> id.orEmpty()
}

@Composable
private fun AccountHomeScreen(
    state: AccountUiState,
    onAction: (AccountAction) -> Unit
) {
    val user = state.user
    FormColumn {
        if (user == null) {
            if (state.isLoading) {
                // A slow panel must not trap the user on the spinner: retry and sign-out stay
                // reachable while the first account payload is still on its way.
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    MoSecondaryButton(
                        text = stringResource(R.string.mo_retry),
                        onClick = { onAction(AccountAction.Refresh) }
                    )
                    MoSecondaryButton(
                        text = stringResource(R.string.account_sign_out),
                        onClick = { onAction(AccountAction.SignOut) }
                    )
                }
            } else {
                ErrorText(state.error)
                MoPrimaryButton(
                    text = stringResource(R.string.account_refresh),
                    onClick = { onAction(AccountAction.Refresh) }
                )
                MoSecondaryButton(
                    text = stringResource(R.string.account_sign_out),
                    onClick = { onAction(AccountAction.SignOut) }
                )
            }
            return@FormColumn
        }

        val accountAds = adsForPlacement(state.ads, AD_PLACEMENT_ACCOUNT)
        if (accountAds.isNotEmpty()) {
            val context = LocalContext.current
            InAppAdCards(
                ads = accountAds,
                onOpenLink = { url -> runCatching { Utils.openUri(context, url) } },
                onShown = { ad -> onAction(AccountAction.AdShown(ad.id)) }
            )
            Spacer(Modifier.height(12.dp))
        }

        IdentityRow(user, state.subscriptionUsage?.expire ?: 0L)
        if (state.offline) {
            // The panel could not be reached; everything below is the last payload it returned.
            Text(
                text = stringResource(R.string.account_offline_notice),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
        user.openOrder?.let { order ->
            OpenOrderCard(order = order, onClick = { onAction(AccountAction.OpenPayment) })
        }
        // Traffic and expiry describe the same plan, so they share one card.
        PlanStatusCard(user.plan, state.subscriptionUsage)
        // Every subscription on the device is a service; the checked one is what the app uses.
        if (state.services.isNotEmpty()) {
            ServicesCard(services = state.services, onAction = onAction)
        }
        // Invite and support stay one tap away. The subscription QR lives on the home card and on
        // the payment result, so it is not repeated here.
        AccountQuickActions(
            onInvite = { onAction(AccountAction.OpenInvite) },
            onSupport = { onAction(AccountAction.OpenSupport) }
        )
        HomeMenuRow(
            unread = user.supportUnread,
            onInbox = { onAction(AccountAction.OpenInbox) },
            onOrders = { onAction(AccountAction.OpenOrders) },
            onSecurity = { onAction(AccountAction.OpenSecurity) }
        )
        state.appRelease?.takeIf { it.isNewerThan(BuildConfig.VERSION_CODE) }?.let { release ->
            UpdateCard(release)
        }
        PlanWarningCard(user.plan, state.subscriptionUsage)
        if (user.subscriptionUrl.isNullOrEmpty()) {
            Text(
                text = stringResource(R.string.account_subscription_unavailable),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        ErrorText(state.error)

        // An account without an active plan is here to buy one; an active plan is being extended.
        val hasActivePlan = user.plan?.active == true
        MoPrimaryButton(
            text = stringResource(
                if (hasActivePlan) R.string.account_plan_renew else R.string.account_plan_buy
            ),
            onClick = { onAction(AccountAction.OpenPlans) }
        )
        AccountSecondaryActions(
            refreshEnabled = !state.isLoading,
            onRefresh = { onAction(AccountAction.Refresh) },
            onSignOut = { onAction(AccountAction.SignOut) }
        )
    }
}

/**
 * The account page keeps only what a customer uses often; refresh and sign-out live in a section
 * that opens on request, so the page stops reading as a wall of equally loud buttons.
 */
@Composable
private fun AccountSecondaryActions(
    refreshEnabled: Boolean,
    onRefresh: () -> Unit,
    onSignOut: () -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MoMotion.settle(),
        label = "more-chevron"
    )
    TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(
                if (expanded) R.string.account_hide_options else R.string.account_more_options
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Icon(
            painter = painterResource(R.drawable.ic_expand_more_24dp),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(start = 6.dp)
                .size(18.dp)
                .rotate(chevron)
        )
    }
    AnimatedVisibility(visible = expanded) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MoSecondaryButton(
                text = stringResource(R.string.account_refresh),
                onClick = onRefresh,
                enabled = refreshEnabled,
                iconRes = R.drawable.ic_refresh_24dp
            )
            SignOutButton(onClick = onSignOut)
        }
    }
}

/** QR, invite and support as three equal tiles instead of three full-width buttons. */
@Composable
private fun AccountQuickActions(
    onInvite: () -> Unit,
    onSupport: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        QuickActionTile(
            iconRes = R.drawable.ic_person_add_24dp,
            label = stringResource(R.string.account_action_invite),
            onClick = onInvite,
            modifier = Modifier.weight(1f)
        )
        QuickActionTile(
            iconRes = R.drawable.ic_chat_24dp,
            label = stringResource(R.string.account_action_support),
            onClick = onSupport,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun QuickActionTile(
    iconRes: Int,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val content = if (enabled) MaterialTheme.colorScheme.onSurface
    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(64.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = content
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = if (enabled) MaterialTheme.colorScheme.primary else content
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PlansScreen(
    state: AccountUiState,
    onAction: (AccountAction) -> Unit
) {
    val currentPlanId = state.user?.plan?.id
    FormColumn {
        val plansAds = adsForPlacement(state.ads, AD_PLACEMENT_PLANS)
        if (plansAds.isNotEmpty()) {
            val context = LocalContext.current
            InAppAdCards(
                ads = plansAds,
                onOpenLink = { url -> runCatching { Utils.openUri(context, url) } },
                onShown = { ad -> onAction(AccountAction.AdShown(ad.id)) }
            )
            Spacer(Modifier.height(12.dp))
        }

        if (state.plans.isEmpty()) {
            when {
                state.isLoading -> Box(
                    Modifier.fillMaxWidth().height(120.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }

                state.error != null -> {
                    ErrorText(state.error)
                    MoPrimaryButton(
                        text = stringResource(R.string.account_plans_retry),
                        onClick = { onAction(AccountAction.RefreshPlans) }
                    )
                }

                else -> {
                    Text(
                        text = stringResource(R.string.account_plans_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    MoSecondaryButton(
                        text = stringResource(R.string.account_plans_retry),
                        onClick = { onAction(AccountAction.RefreshPlans) }
                    )
                }
            }
            return@FormColumn
        }
        DiscountCard(state = state, onAction = onAction)
        // The server applies the best of the typed code and the automatic invite discount, so the
        // previewed prices use the same rule instead of only the typed code.
        val automaticPercent = state.user?.invite?.bestAutomaticPercent ?: 0
        val discountPercent = maxOf(state.discount?.percent ?: 0, automaticPercent)
        state.plans.forEach { plan ->
            PlanCard(
                plan = plan,
                isCurrent = currentPlanId != null && plan.id == currentPlanId,
                enabled = !state.isLoading && plan.id != null,
                discountPercent = discountPercent,
                onChoose = { plan.id?.let { onAction(AccountAction.Purchase(it)) } }
            )
        }
        ErrorText(state.error)
    }
}

/**
 * Chat with the owner. The conversation is the page: Telegram and email the owner published stay
 * above it as an alternative, and the composer is pinned at the bottom.
 */
/** Inbox, order history and security: three entries that stay under the plan card. */
@Composable
private fun HomeMenuRow(
    unread: Int,
    onInbox: () -> Unit,
    onOrders: () -> Unit,
    onSecurity: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        TextButton(onClick = onInbox, modifier = Modifier.weight(1f)) {
            Text(
                text = if (unread > 0) {
                    stringResource(R.string.account_menu_inbox_badge, unread)
                } else {
                    stringResource(R.string.account_menu_inbox)
                },
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center
            )
        }
        TextButton(onClick = onOrders, modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.account_menu_orders),
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center
            )
        }
        TextButton(onClick = onSecurity, modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.account_menu_security),
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** Update card the panel publishes; the download link opens in the browser. */
@Composable
private fun UpdateCard(release: AppRelease) {
    val handler = LocalUriHandler.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.account_update_title, release.versionName),
                style = MaterialTheme.typography.titleSmall
            )
            if (release.notes.isNotBlank()) {
                Text(release.notes, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { runCatching { handler.openUri(release.url) } }) {
                Text(stringResource(R.string.account_update_button))
            }
        }
    }
}

/** Warns when the plan is about to expire or its traffic is nearly used up. */
@Composable
private fun PlanWarningCard(plan: AccountPlanState?, usage: SubscriptionUsageInfo?) {
    if (plan == null || !plan.active) return
    val now = System.currentTimeMillis() / 1000L
    // The link's expiry, never the panel's: the panel date is computed at approval time and drifts
    // from what the provider actually enforces, which is what made the countdown wrong.
    val expiresAt = usage?.expire ?: 0L
    val daysLeft = if (expiresAt > now) (expiresAt - now + 86_399) / 86_400 else 0L
    // Only the link's own figures count: the plan's limits are what the owner sold, not what the
    // customer used, so they must not turn into a "nearly full" warning.
    val total = usage?.total ?: 0L
    val used = usage?.used ?: 0L
    val nearlyFull = total > 0L && used * 100 / total >= 90
    if (!nearlyFull && (expiresAt <= 0L || daysLeft > 3)) return
    val message = when {
        nearlyFull -> stringResource(R.string.account_plan_warning_traffic)
        daysLeft <= 0 -> stringResource(R.string.account_plan_warning_expiry_today)
        else -> stringResource(R.string.account_plan_warning_expiry, daysLeft)
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

/** Broadcasts the panel sent this account, newest first. */
@Composable
private fun InboxScreen(state: AccountUiState, onAction: (AccountAction) -> Unit) {
    // Same pattern as the chat and the payment screen: the inbox re-reads itself while it stays
    // visible, so a message the owner sends shows up without pressing the refresh button.
    LaunchedEffect(Unit) {
        while (true) {
            delay(INBOX_REFRESH_MILLIS)
            onAction(AccountAction.RefreshNotifications(silent = true))
        }
    }
    FormColumn {
        ScreenSubtitle(R.string.account_inbox_subtitle)
        if (state.notificationsLoading && state.notifications.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        if (!state.notificationsLoading && state.notifications.isEmpty()) {
            Text(
                text = stringResource(R.string.account_inbox_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        state.notifications.forEach { item ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall)
                    if (item.body.isNotBlank()) {
                        Text(item.body, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        text = relativeTime(item.at),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        ErrorText(state.error)
        MoSecondaryButton(
            text = stringResource(R.string.account_inbox_refresh),
            onClick = { onAction(AccountAction.RefreshNotifications(silent = false)) },
            enabled = !state.notificationsLoading
        )
    }
}

/** Every order this account ever created, newest first. */
@Composable
private fun OrdersScreen(state: AccountUiState, onAction: (AccountAction) -> Unit) {
    // The open list re-reads itself while it stays visible, so an approval in the panel arrives
    // without pressing the refresh button.
    LaunchedEffect(Unit) {
        while (true) {
            delay(ORDERS_REFRESH_MILLIS)
            onAction(AccountAction.RefreshOrders(silent = true))
        }
    }
    FormColumn {
        ScreenSubtitle(R.string.account_orders_subtitle)
        if (state.ordersLoading && state.orders.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        if (!state.ordersLoading && state.orders.isEmpty()) {
            Text(
                text = stringResource(R.string.account_orders_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        state.orders.forEach { order ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = order.planName.orEmpty(),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = stringResource(orderStatusRes(order.status)),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = stringResource(R.string.account_orders_amount, plainNumber(order.payable)),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = relativeTime(order.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        ErrorText(state.error)
        MoSecondaryButton(
            text = stringResource(R.string.account_orders_refresh),
            onClick = { onAction(AccountAction.RefreshOrders(silent = false)) },
            enabled = !state.ordersLoading
        )
    }
}

/** Change the password and end sessions on other devices. */
@Composable
private fun SecurityScreen(state: AccountUiState, onAction: (AccountAction) -> Unit) {
    // Same pattern as the inbox: the device list re-reads itself while the screen is open, so a
    // sign-in on another phone shows up without pressing the refresh button.
    LaunchedEffect(Unit) {
        while (true) {
            delay(SECURITY_REFRESH_MILLIS)
            onAction(AccountAction.RefreshSessions(silent = true))
        }
    }
    FormColumn {
        ScreenSubtitle(R.string.account_security_subtitle)
        Text(
            text = stringResource(R.string.account_security_password_title),
            style = MaterialTheme.typography.labelLarge
        )
        MoTextField(
            value = state.currentPasswordDraft,
            onValueChange = { onAction(AccountAction.UpdateCurrentPassword(it)) },
            placeholder = stringResource(R.string.account_security_current),
            leadingIconRes = R.drawable.ic_lock_24dp,
            textDirectionLtr = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next)
        )
        MoTextField(
            value = state.newPasswordDraft,
            onValueChange = { onAction(AccountAction.UpdateNewPasswordDraft(it)) },
            placeholder = stringResource(R.string.account_security_new),
            leadingIconRes = R.drawable.ic_lock_24dp,
            textDirectionLtr = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next)
        )
        MoTextField(
            value = state.confirmNewPasswordDraft,
            onValueChange = { onAction(AccountAction.UpdateConfirmNewPassword(it)) },
            placeholder = stringResource(R.string.account_security_confirm),
            leadingIconRes = R.drawable.ic_lock_24dp,
            textDirectionLtr = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done)
        )
        MoPrimaryButton(
            text = stringResource(R.string.account_security_change),
            onClick = { onAction(AccountAction.ChangePassword) },
            enabled = !state.passwordChanging
        )
        ErrorText(state.error)
        Text(
            text = stringResource(R.string.account_security_sessions_title),
            style = MaterialTheme.typography.labelLarge
        )
        if (state.sessionsLoading && state.sessions.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        if (!state.sessionsLoading && state.sessions.isEmpty()) {
            Text(
                text = stringResource(R.string.account_security_sessions_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        state.sessions.forEach { session ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = session.device.ifBlank {
                                stringResource(R.string.account_security_this_device)
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = relativeTime(session.lastSeenAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = { onAction(AccountAction.RevokeSession(session.id)) },
                        enabled = !state.sessionsLoading
                    ) {
                        Text(
                            text = stringResource(
                                if (session.current) R.string.account_security_sign_out_here
                                else R.string.account_security_revoke
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
        MoSecondaryButton(
            text = stringResource(R.string.account_security_refresh),
            onClick = { onAction(AccountAction.RefreshSessions(silent = false)) },
            enabled = !state.sessionsLoading
        )
    }
}

private fun orderStatusRes(status: String?): Int = when (status) {
    AccountOrder.STATUS_AWAITING_REVIEW -> R.string.account_orders_status_awaiting
    AccountOrder.STATUS_PAID -> R.string.account_orders_status_paid
    AccountOrder.STATUS_REJECTED -> R.string.account_orders_status_rejected
    AccountOrder.STATUS_CANCELLED -> R.string.account_orders_status_cancelled
    else -> R.string.account_orders_status_pending
}

/** A date and time in the device's calendar, used by the inbox and the order list. */
@Composable
private fun relativeTime(at: Long): String {
    if (at <= 0L) return ""
    val locale = LocalConfiguration.current.locales[0]
    return remember(at, locale) {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
            .format(Date(at * 1000L))
    }
}

/** Digits grouped like every other amount in the app. */
@Composable
private fun plainNumber(value: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(value, locale) {
        NumberFormat.getIntegerInstance(locale).format(value)
    }
}

@Composable
private fun SupportScreen(state: AccountUiState, onAction: (AccountAction) -> Unit) {
    val support = state.user?.support
    val messages = state.supportMessages
    val listState = rememberLazyListState()
    // A new message, a late reply and the first load all land at the bottom of the conversation.
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }
    // Same pattern as the payment screen: the chat loads when it opens and re-reads itself while
    // it stays visible, so an owner reply appears without leaving the page.
    LaunchedEffect(Unit) {
        onAction(AccountAction.RefreshSupport)
        while (true) {
            delay(SUPPORT_REFRESH_MILLIS)
            onAction(AccountAction.RefreshSupport)
        }
    }
    Column(Modifier.fillMaxSize()) {
        val channels = listOfNotNull(
            support?.telegram?.takeIf { it.isNotBlank() },
            support?.email?.takeIf { it.isNotBlank() }
        )
        if (channels.isNotEmpty() || !state.user?.workingHours.isNullOrBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (channels.isNotEmpty()) {
                    Text(
                        text = channels.joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium.copy(
                            textDirection = TextDirection.Ltr
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                state.user?.workingHours?.takeIf { it.isNotBlank() }?.let { hours ->
                    Text(
                        text = stringResource(R.string.account_support_working_hours, hours),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (messages.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_chat_24dp),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = stringResource(R.string.account_support_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages, key = { it.id ?: "${it.at}-${it.text.hashCode()}" }) { message ->
                    SupportBubble(
                        message = message,
                        images = state.supportImages,
                        onReact = { emoji ->
                            message.id?.let { onAction(AccountAction.ReactSupportMessage(it, emoji)) }
                        },
                        onReply = { message.id?.let { onAction(AccountAction.ReplySupportMessage(it)) } }
                    )
                }
            }
        }
        if (state.supportTyping) {
            Text(
                text = stringResource(R.string.account_support_typing),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)
            )
        }
        ErrorText(state.error)
        SupportComposer(
            draft = state.supportDraft,
            sending = state.supportSending,
            uploading = state.supportUploading,
            replyTarget = state.supportReplyToId
                ?.let { id -> messages.firstOrNull { it.id == id } },
            onCancelReply = { onAction(AccountAction.CancelSupportReply) },
            onDraftChange = { onAction(AccountAction.UpdateSupportDraft(it)) },
            onSend = { onAction(AccountAction.SendSupportMessage) },
            onAttach = { uri -> onAction(AccountAction.AttachSupportImage(uri)) }
        )
    }
}

/** How often the visible chat re-reads the conversation, so replies arrive without a tap. */
private const val SUPPORT_REFRESH_MILLIS = 5_000L

/** How often the visible inbox re-reads the panel, so a new message arrives without a tap. */
private const val INBOX_REFRESH_MILLIS = 10_000L

/** How often the open order list re-reads the panel, so an approval arrives by itself. */
private const val ORDERS_REFRESH_MILLIS = 15_000L

/** How often the open security screen re-reads the devices signed in to this account. */
private const val SECURITY_REFRESH_MILLIS = 20_000L

/** Emoji the app offers on a message; the panel and the server accept exactly these six. */
private val SUPPORT_REACTIONS = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")

/**
 * One bubble: the customer's own messages on the start edge, support replies on the other. Its
 * quoted reply and reaction chips come from the server, and the two text buttons below it start a
 * reply or open the emoji palette.
 */
@Composable
private fun SupportBubble(
    message: SupportMessage,
    images: Map<String, ImageBitmap>,
    onReact: (String) -> Unit,
    onReply: () -> Unit
) {
    val locale = LocalConfiguration.current.locales[0]
    val time = remember(message.at, locale) {
        if (message.at <= 0L) "" else
            DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(Date(message.at * 1000L))
    }
    val fromSupport = message.fromOwner
    // Presentation state of one bubble: the palette belongs to the message on screen, not to data.
    var paletteShown by rememberSaveable(message.id) { mutableStateOf(false) }
    val muted = (if (fromSupport) MaterialTheme.colorScheme.onPrimary
    else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.75f)
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (fromSupport) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Column(
            horizontalAlignment = if (fromSupport) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (fromSupport) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainer,
                contentColor = if (fromSupport) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurface
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 300.dp)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (fromSupport) {
                        Text(
                            text = stringResource(R.string.account_support_reply_from_support),
                            style = MaterialTheme.typography.labelSmall,
                            color = muted
                        )
                    }
                    message.replyTo?.let { quoted ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (fromSupport) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = stringResource(
                                        if (quoted.fromOwner) R.string.account_support_reply_from_support
                                        else R.string.account_support_reply_from_you
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = muted
                                )
                                Text(
                                    text = quoted.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    message.id?.let { images[it] }?.let { bitmap ->
                        Image(
                            bitmap = bitmap,
                            contentDescription = stringResource(
                                R.string.account_support_image_description
                            ),
                            modifier = Modifier.widthIn(max = 260.dp)
                        )
                    }
                    if (message.text.isNotBlank()) {
                        SelectionContainer {
                            Text(text = message.text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (time.isNotEmpty()) {
                        Text(text = time, style = MaterialTheme.typography.labelSmall, color = muted)
                    }
                }
            }
            if (message.reactions.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    message.reactions.forEach { reaction ->
                        Surface(
                            onClick = { onReact(reaction.emoji) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (reaction.mine) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.height(26.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${reaction.emoji} ${reaction.count}",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { paletteShown = !paletteShown }) {
                    Text(
                        text = stringResource(R.string.account_support_react),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                TextButton(onClick = onReply, enabled = message.id != null) {
                    Text(
                        text = stringResource(R.string.account_support_reply_action),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            if (paletteShown) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    SUPPORT_REACTIONS.forEach { emoji ->
                        val label = stringResource(R.string.account_support_react_with, emoji)
                        TextButton(
                            onClick = {
                                paletteShown = false
                                onReact(emoji)
                            },
                            modifier = Modifier.semantics { contentDescription = label }
                        ) {
                            Text(text = emoji)
                        }
                    }
                }
            }
        }
    }
}

/** Composer under the conversation; a quoted reply sits above the field until it is sent or cancelled. */
@Composable
private fun SupportComposer(
    draft: String,
    sending: Boolean,
    uploading: Boolean,
    replyTarget: SupportMessage?,
    onCancelReply: () -> Unit,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onAttach: (android.net.Uri) -> Unit
) {
    val canSend = draft.isNotBlank() && !sending
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onAttach(uri)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // The composer is the one thing here that cannot scroll, so it carries the bottom
            // system inset itself instead of relying on the spacer used by the forms.
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (replyTarget != null) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(
                                R.string.account_support_replying_to,
                                stringResource(
                                    if (replyTarget.fromOwner) R.string.account_support_reply_from_support
                                    else R.string.account_support_reply_from_you
                                )
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = replyTarget.text,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(onClick = onCancelReply) {
                        Text(text = stringResource(R.string.account_support_cancel_reply))
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MoTextField(
                value = draft,
                onValueChange = onDraftChange,
                modifier = Modifier.weight(1f),
                placeholder = stringResource(R.string.account_support_message_hint),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                trailing = {
                    TextButton(onClick = onSend, enabled = canSend) {
                        Text(
                            text = stringResource(
                                if (sending) R.string.account_support_sending
                                else R.string.account_support_send
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (canSend) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            maxLines = 1
                        )
                    }
                }
            )
        }
        TextButton(
            onClick = { picker.launch("image/*") },
            enabled = !uploading && !sending,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(
                    if (uploading) R.string.account_support_uploading_image
                    else R.string.account_support_attach_image
                ),
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

// ---------------------------------------------------------------------------- cards

/** Avatar plus account identity, as the design's account header block. */
@Composable
private fun IdentityRow(user: AccountUser, usageExpire: Long) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        MoAvatar(text = avatarInitials(user.identifierMasked), sizeDp = 56)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = user.identifierMasked.orEmpty(),
                style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = planCaption(user, usageExpire),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** First two characters of the account identifier, or the active state when it is empty. */
private fun avatarInitials(identifier: String?): String {
    val trimmed = identifier?.trim().orEmpty()
    if (trimmed.isEmpty()) return "MO"
    return trimmed.take(2).uppercase()
}

@Composable
private fun planCaption(user: AccountUser, usageExpire: Long): String {
    // Same authority as the card: the subscription link reports the expiry, and the panel's own date
    // is not a substitute for it.
    val status = stringResource(
        if (user.isActive) R.string.account_status_active else R.string.account_status_blocked
    )
    if (usageExpire <= 0L) return status
    val days = AccountValidation.daysRemaining(usageExpire, System.currentTimeMillis())
    return "$status · " + stringResource(R.string.account_expiry_days, days)
}

/**
 * The services on this device: each stored subscription group is one, and the checked row is the
 * group the main screen connects with. Tapping another row switches to it.
 */
@Composable
private fun ServicesCard(
    services: List<AccountService>,
    onAction: (AccountAction) -> Unit
) {
    MoCard {
        Text(
            text = stringResource(R.string.account_services_title),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        services.forEach { service ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = service.active, role = Role.RadioButton) {
                        onAction(AccountAction.SelectService(service.id))
                    }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RadioButton(selected = service.active, onClick = null)
                Text(
                    text = service.name.ifBlank {
                        stringResource(R.string.account_services_unnamed)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * One card for the whole plan: the traffic bar and, right under it, exactly when the plan ends.
 * They answer the same question, and a second card made the account page read as two plans.
 */
@Composable
private fun PlanStatusCard(
    plan: com.v2ray.ang.dto.account.AccountPlanState?,
    usage: com.v2ray.ang.dto.entities.SubscriptionUsageInfo?
) {
    MoCard {
        Text(
            text = stringResource(R.string.account_traffic_title),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // The used figure comes from the subscription link, which is the only party that counts
        // traffic. The plan's own bytes are never shown as usage: they would be a number the app
        // made up, and the customer would read it as real.
        val usedBytes = usage?.used ?: 0L
        val totalBytes = usage?.total ?: 0L
        if (usedBytes > 0L || totalBytes > 0L) {
            if (totalBytes > 0L) {
                MoProgressBar(progress = usedBytes.toFloat() / totalBytes.toFloat())
            }
            val total = if (totalBytes > 0L) {
                trafficValue(AccountValidation.traffic(totalBytes))
            } else {
                stringResource(R.string.sub_info_unlimited)
            }
            Text(
                text = stringResource(
                    R.string.account_traffic_used,
                    trafficValue(AccountValidation.traffic(usedBytes)),
                    total
                ),
                style = MaterialTheme.typography.bodySmall.copy(
                    textDirection = TextDirection.Ltr,
                    textAlign = TextAlign.Right
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            // No link, or a link that reports no figures: say so instead of showing a number that
            // did not come from the subscription.
            Text(
                text = stringResource(
                    if (plan == null) R.string.account_plan_none else R.string.account_traffic_unavailable
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // The installed link is the authority on when the plan ends: the panel's own date is
        // computed at approval time and can sit weeks away from what the provider enforces, so it is
        // never shown as the expiry.
        val expiresAt = usage?.expire ?: 0L
        if (expiresAt > 0L) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
            Text(
                text = stringResource(R.string.account_expiry_title),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = expiryDate(expiresAt),
                style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = expiryRemainingText(expiresAt),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else if (plan != null) {
            // A plan without a reporting link: say the date is unknown instead of showing the
            // panel's estimate as if the provider had confirmed it.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
            Text(
                text = stringResource(R.string.account_expiry_title),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stringResource(R.string.account_expiry_unavailable),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Time left on the plan as days and hours, not rounded days: a plan that ends this evening must
 * not read as a whole day left. The date above carries the exact time of day.
 */
@Composable
private fun expiryRemainingText(expiresAtSeconds: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val digits = remember(locale) {
        NumberFormat.getIntegerInstance(locale).apply { isGroupingUsed = false }
    }
    val remainingMillis = expiresAtSeconds * 1000L - System.currentTimeMillis()
    return when {
        remainingMillis <= 0L -> stringResource(R.string.account_plan_expired)
        remainingMillis >= DAY_MILLIS -> stringResource(
            R.string.account_expiry_remaining,
            digits.format(remainingMillis / DAY_MILLIS),
            digits.format((remainingMillis % DAY_MILLIS) / HOUR_MILLIS)
        )

        remainingMillis >= HOUR_MILLIS ->
            stringResource(R.string.account_expiry_hours, digits.format(remainingMillis / HOUR_MILLIS))

        else -> stringResource(
            R.string.account_expiry_minutes,
            digits.format((remainingMillis / MINUTE_MILLIS).coerceAtLeast(1L))
        )
    }
}

private const val MINUTE_MILLIS = 60_000L
private const val HOUR_MILLIS = 60L * MINUTE_MILLIS
private const val DAY_MILLIS = 24L * HOUR_MILLIS

/**
 * Share code of the signed-in account, shown as the one thing this page is for. A friend who
 * registers with it and pays at least once makes the invite successful, which earns one coupon of
 * [AccountInvite.percent] off a single purchase; the server applies it on its own.
 */
@Composable
private fun InviteCodeCard(invite: AccountInvite) {
    val context = LocalContext.current
    var copied by rememberSaveable { mutableStateOf(false) }
    MoCard {
        Text(
            text = stringResource(R.string.account_invite_code_label),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Text(
                text = invite.code,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                style = MaterialTheme.typography.headlineSmall.copy(
                    textDirection = TextDirection.Ltr,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 4.sp
                ),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        MoSecondaryButton(
            text = stringResource(
                if (copied) R.string.account_invite_copied else R.string.account_invite_copy
            ),
            onClick = {
                Utils.setClipboard(context, invite.code)
                copied = true
            },
            iconRes = R.drawable.ic_copy
        )
        Text(
            text = stringResource(R.string.account_invite_share_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(R.string.account_invite_hint, invite.percent),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Invite code of whoever sent this customer. The panel accepts it only while the account is new, so
 * the card disappears once a code is linked or the window has passed.
 */
@Composable
private fun InviteApplyCard(state: AccountUiState, onAction: (AccountAction) -> Unit) {
    MoCard {
        Text(
            text = stringResource(R.string.account_invite_apply_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = stringResource(R.string.account_invite_apply_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        MoTextField(
            value = state.inviteCode,
            onValueChange = { onAction(AccountAction.UpdateInviteCode(it)) },
            placeholder = stringResource(R.string.account_register_invite_label),
            leadingIconRes = R.drawable.ic_person_add_24dp,
            textDirectionLtr = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
        )
        ErrorText(state.inviteError)
        MoPrimaryButton(
            text = stringResource(R.string.account_register_invite_apply),
            onClick = { onAction(AccountAction.ApplyInviteCode) },
            enabled = !state.isLoading && state.inviteCode.isNotBlank()
        )
    }
}

/** How long after sign-up the panel still accepts an invite code. */
private const val INVITE_APPLY_WINDOW_SECONDS = 2L * 24 * 60 * 60

/** True while this account may still be linked to an invite code: no code yet, under two days old. */
private fun inviteApplyWindowOpen(user: AccountUser?): Boolean {
    if (user == null || user.invite?.invitedBy != null) return false
    val createdAt = user.createdAt
    if (createdAt <= 0L) return false
    val age = System.currentTimeMillis() / 1000L - createdAt
    return age in 0..INVITE_APPLY_WINDOW_SECONDS
}

/** Three figures side by side: who was invited, who paid, and the coupons that are ready. */
@Composable
private fun InviteStatsRow(invite: AccountInvite) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        InviteStat(
            value = invite.invited,
            label = stringResource(R.string.account_invite_stat_invited),
            modifier = Modifier.weight(1f)
        )
        InviteStat(
            value = invite.successful,
            label = stringResource(R.string.account_invite_stat_successful),
            modifier = Modifier.weight(1f),
            highlight = invite.successful > 0
        )
        InviteStat(
            value = invite.rewards,
            label = stringResource(R.string.account_invite_stat_rewards),
            modifier = Modifier.weight(1f),
            highlight = invite.rewards > 0
        )
    }
}

@Composable
private fun InviteStat(
    value: Int,
    label: String,
    modifier: Modifier = Modifier,
    highlight: Boolean = false
) {
    val locale = LocalConfiguration.current.locales[0]
    val digits = remember(value, locale) {
        NumberFormat.getIntegerInstance(locale).apply { isGroupingUsed = false }
    }
    Surface(
        modifier = modifier.height(64.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = digits.format(value),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = if (highlight) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Dedicated invite section: the share code, what it earned, and who it brought in. */
@Composable
private fun InviteScreen(state: AccountUiState, onAction: (AccountAction) -> Unit) {
    val invite = state.user?.invite
    FormColumn {
        if (invite == null || invite.code.isBlank()) {
            Text(
                text = stringResource(R.string.account_invite_unavailable),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@FormColumn
        }
        InviteCodeCard(invite)
        // A new account that arrived without a code can still add one for two days.
        if (inviteApplyWindowOpen(state.user)) InviteApplyCard(state, onAction)
        InviteStatsRow(invite)
        InvitedMembersCard(invite.users)
        ErrorText(state.error)
        TextButton(
            onClick = { onAction(AccountAction.Refresh) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.isLoading
        ) {
            Text(
                text = stringResource(R.string.account_refresh),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/** The accounts the share code brought in, oldest first, each with whether it already paid. */
@Composable
private fun InvitedMembersCard(members: List<AccountInviteMember>) {
    MoCard {
        Text(
            text = stringResource(R.string.account_invite_users_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (members.isEmpty()) {
            Text(
                text = stringResource(R.string.account_invite_users_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@MoCard
        }
        members.forEachIndexed { index, member ->
            if (index > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
            }
            val name = member.username?.takeIf { it.isNotBlank() } ?: "—"
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MoAvatar(text = avatarInitials(name), sizeDp = 36)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            textDirection = TextDirection.Ltr
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (member.joinedAt > 0L) {
                        Text(
                            text = stringResource(
                                R.string.account_invite_joined,
                                joinedDate(member.joinedAt)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                InviteStatusPill(member.paid)
            }
        }
    }
}

/** Paid / waiting as a pill, so the state is a shape instead of another line of small text. */
@Composable
private fun InviteStatusPill(paid: Boolean) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (paid) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surface,
        contentColor = if (paid) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Text(
            text = stringResource(
                if (paid) R.string.account_invite_user_paid else R.string.account_invite_user_pending
            ),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Calendar day an invited account signed up, in the device's locale and digits. */
@Composable
private fun joinedDate(seconds: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(seconds, locale) {
        DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(seconds * 1000L))
    }
}

/**
 * Discount field above the plans. A code is checked once by the server; its percent then shows on
 * every plan price and travels with the next order, which the server prices again.
 */
@Composable
private fun DiscountCard(state: AccountUiState, onAction: (AccountAction) -> Unit) {
    // An invited account already carries its own discount on the first purchase, so the typed
    // code is locked until that order is paid; afterwards the field opens again.
    val invitePercent = state.user?.invite?.firstOrderPercent ?: 0
    MoCard {
        Text(
            text = stringResource(R.string.account_discount_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (invitePercent > 0) {
            Text(
                text = stringResource(R.string.account_discount_invite_locked, invitePercent),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
            return@MoCard
        }
        MoTextField(
            value = state.discountDraft,
            onValueChange = { onAction(AccountAction.UpdateDiscountCode(it)) },
            placeholder = stringResource(R.string.account_discount_placeholder),
            leadingIconRes = R.drawable.ic_promotion_24dp,
            textDirectionLtr = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done
            ),
            enabled = !state.discountChecking
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MoPrimaryButton(
                text = stringResource(R.string.account_discount_apply),
                onClick = { onAction(AccountAction.ApplyDiscount) },
                modifier = Modifier.weight(1f),
                enabled = !state.isLoading && !state.discountChecking && state.discountDraft.isNotBlank()
            )
            if (state.discount != null || state.discountDraft.isNotEmpty()) {
                MoSecondaryButton(
                    text = stringResource(R.string.account_discount_clear),
                    onClick = { onAction(AccountAction.ClearDiscount) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        state.discount?.let { discount ->
            Text(
                text = stringResource(
                    R.string.account_discount_applied,
                    discount.code,
                    discount.percent
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        state.discountError?.let { code ->
            Text(
                text = stringResource(errorRes(code)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun PlanCard(
    plan: AccountPlan,
    isCurrent: Boolean,
    enabled: Boolean,
    discountPercent: Int,
    onChoose: () -> Unit
) {
    MoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = plan.name.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(
                        R.string.account_plan_meta,
                        stringResource(R.string.account_plan_days, plan.durationDays),
                        stringResource(R.string.account_plan_traffic, plan.trafficGb)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isCurrent) {
                Text(
                    text = stringResource(R.string.account_plan_current),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        val percent = discountPercent.coerceIn(0, 100)
        if (percent > 0) {
            val discounted = plan.price - plan.price * percent / 100
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(
                        R.string.account_plan_price,
                        AccountValidation.price(plan.price),
                        plan.currency.orEmpty()
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textDecoration = TextDecoration.LineThrough
                )
                Text(
                    text = stringResource(
                        R.string.account_plan_discounted_price,
                        AccountValidation.price(discounted),
                        plan.currency.orEmpty()
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        } else {
            Text(
                text = stringResource(
                    R.string.account_plan_price,
                    AccountValidation.price(plan.price),
                    plan.currency.orEmpty()
                ),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        MoPrimaryButton(
            text = stringResource(R.string.account_plan_buy),
            onClick = onChoose,
            enabled = enabled
        )
    }
}

// ---------------------------------------------------------------------------- shared pieces

@Composable
private fun FormColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Tables, foldables and landscape keep the same thumb-sized column instead of stretching
        // inputs across the whole screen.
        Column(
            modifier = Modifier
                .widthIn(max = MO_FORM_MAX_WIDTH)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            content()
            // The app draws edge to edge, so the last control of every form would otherwise sit
            // under the gesture or three-button navigation bar, where a tap belongs to the system.
            NavigationBarsSpacer()
        }
    }
}

/** Widest a form column gets on a wide screen. */
private val MO_FORM_MAX_WIDTH = 520.dp

@Composable
private fun ScreenSubtitle(resId: Int, argument: String? = null) {
    Text(
        text = if (argument == null) {
            stringResource(resId)
        } else {
            stringResource(resId, argument)
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun ErrorText(code: AccountErrorCode?) {
    if (code == null) return
    Text(
        text = stringResource(errorRes(code)),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error
    )
}

private fun errorRes(code: AccountErrorCode): Int = when (code) {
    AccountErrorCode.NETWORK -> R.string.account_error_network
    AccountErrorCode.GENERIC -> R.string.account_error_generic
    AccountErrorCode.INVALID_SERVER_ADDRESS -> R.string.account_error_server
    AccountErrorCode.INVALID_IDENTIFIER -> R.string.account_error_identifier
    AccountErrorCode.INVALID_USERNAME -> R.string.account_error_username
    AccountErrorCode.USERNAME_TAKEN -> R.string.account_error_username_taken
    AccountErrorCode.WEAK_PASSWORD -> R.string.account_error_password
    AccountErrorCode.WRONG_PASSWORD -> R.string.account_error_wrong_password
    AccountErrorCode.PASSWORD_MISMATCH -> R.string.account_error_password_mismatch
    AccountErrorCode.INVALID_CODE -> R.string.account_error_code
    AccountErrorCode.INVALID_CREDENTIALS -> R.string.account_error_credentials
    AccountErrorCode.RATE_LIMITED -> R.string.account_error_rate_limited
    AccountErrorCode.ALREADY_REGISTERED -> R.string.account_error_already_registered
    AccountErrorCode.INVITE_CODE_INVALID -> R.string.account_error_invite_code
    AccountErrorCode.INVITE_ALREADY_APPLIED -> R.string.account_error_invite_already
    AccountErrorCode.INVITE_TOO_LATE -> R.string.account_error_invite_late
    AccountErrorCode.ACCOUNT_NOT_FOUND -> R.string.account_error_account_not_found
    AccountErrorCode.ACCOUNT_BLOCKED -> R.string.account_error_blocked
    AccountErrorCode.SESSION_EXPIRED -> R.string.account_error_session_expired
    AccountErrorCode.RESET_CHANNEL_UNAVAILABLE -> R.string.account_error_reset_channel
    AccountErrorCode.RESET_DESTINATION_REQUIRED -> R.string.account_error_reset_destination_required
    AccountErrorCode.RESET_DESTINATION_INVALID -> R.string.account_error_reset_destination_invalid
    AccountErrorCode.PAYMENT_UNAVAILABLE -> R.string.account_error_payment_unavailable
    AccountErrorCode.INVALID_IMAGE -> R.string.account_error_receipt_image
    AccountErrorCode.RECEIPT_TOO_LARGE -> R.string.account_error_receipt_large
    AccountErrorCode.ORDER_NOT_FOUND -> R.string.account_error_order_missing
    AccountErrorCode.ORDER_STATE_CHANGED -> R.string.account_error_order_changed
    AccountErrorCode.INVALID_DISCOUNT_CODE -> R.string.account_error_discount_format
    AccountErrorCode.DISCOUNT_INVALID -> R.string.account_error_discount_invalid
    AccountErrorCode.DISCOUNT_EXPIRED -> R.string.account_error_discount_expired
    AccountErrorCode.DISCOUNT_EXHAUSTED -> R.string.account_error_discount_exhausted
}

@Composable
private fun IdentifierField(value: String, placeholderRes: Int, onChange: (String) -> Unit) {
    MoTextField(
        value = value,
        onValueChange = onChange,
        placeholder = stringResource(placeholderRes),
        leadingIconRes = R.drawable.ic_account_24dp,
        textDirectionLtr = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
    )
}

@Composable
private fun PasswordField(value: String, onChange: (String) -> Unit, onDone: () -> Unit) {
    var visible by rememberSaveable { mutableStateOf(false) }
    MoTextField(
        value = value,
        onValueChange = onChange,
        placeholder = stringResource(R.string.account_password_label),
        leadingIconRes = R.drawable.ic_lock_24dp,
        textDirectionLtr = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        trailing = {
            TextButton(onClick = { visible = !visible }) {
                Text(
                    text = stringResource(
                        if (visible) R.string.account_hide_password else R.string.account_show_password
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    )
}

/** Sign-out action of the account screen: outlined, red content, as in the design. */
@Composable
private fun SignOutButton(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.error,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.account_sign_out),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun InfoRow(labelRes: Int, value: String) {
    MoCard {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                textDirection = TextDirection.Ltr,
                textAlign = TextAlign.Right
            ),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun NoticeBanner(notice: AccountNotice, onDismiss: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(noticeRes(notice)),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.account_dismiss))
            }
        }
    }
}

private fun noticeRes(notice: AccountNotice): Int = when (notice) {
    AccountNotice.CODE_SENT -> R.string.account_notice_code_sent
    AccountNotice.ORDER_CREATED -> R.string.account_notice_order_created
    AccountNotice.PAYMENT_UNAVAILABLE -> R.string.account_notice_payment_unavailable
    AccountNotice.RECEIPT_SENT -> R.string.account_notice_receipt_sent
    AccountNotice.ORDER_CLOSED -> R.string.account_notice_order_closed
    AccountNotice.SIGNED_OUT -> R.string.account_notice_signed_out
    AccountNotice.INVITE_APPLIED -> R.string.account_notice_invite_applied
    AccountNotice.PASSWORD_CHANGED -> R.string.account_notice_password_changed
    AccountNotice.SESSION_REVOKED -> R.string.account_notice_session_revoked
    AccountNotice.SERVICE_SELECTED -> R.string.account_notice_service_selected
}

/** "Used of total" needs the unit localized, so the value and its unit are built together. */
@Composable
private fun trafficValue(traffic: AccountValidation.Traffic): String {
    val unit = when (traffic.unit) {
        AccountValidation.TrafficUnit.MB -> stringResource(R.string.account_unit_mb)
        AccountValidation.TrafficUnit.GB -> stringResource(R.string.account_unit_gb)
        AccountValidation.TrafficUnit.TB -> stringResource(R.string.account_unit_tb)
    }
    return "${traffic.value} $unit"
}

/** Exact end of the plan: the day and the time of day, in the device's calendar and digits. */
@Composable
private fun expiryDate(expiresAtSeconds: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(expiresAtSeconds, locale) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
            .format(Date(expiresAtSeconds * 1000L))
    }
}

// ---------------------------------------------------------------------------- payment

/**
 * The three things the manual card-to-card screen can ask for. The order stage, not a local
 * flag, selects the phase, so a stage change from the owner panel replaces the whole step.
 */
internal enum class PaymentPhase { CHECKOUT, REVIEW, PAID, CLOSED }

internal fun paymentPhaseOf(order: AccountOrder?): PaymentPhase = when (order?.status) {
    AccountOrder.STATUS_AWAITING_REVIEW -> PaymentPhase.REVIEW
    AccountOrder.STATUS_PAID -> PaymentPhase.PAID
    // The panel closes an order that never received a receipt; nothing is payable any more.
    AccountOrder.STATUS_CANCELLED -> PaymentPhase.CLOSED
    else -> PaymentPhase.CHECKOUT
}

/** How often the visible payment screen re-reads the order stage from the server. */
private const val PAYMENT_POLL_MILLIS = 15_000L

/** Why the current stage is not `paid`, or null while the order is active. */
@Composable
private fun PaymentScreen(
    state: AccountUiState,
    onAction: (AccountAction) -> Unit,
    onOpenQr: (url: String, label: String) -> Unit
) {
    val order = state.activeOrder
    if (order == null) {
        FormColumn {
            ScreenSubtitle(R.string.account_payment_no_order)
            ErrorText(state.error)
            MoPrimaryButton(
                text = stringResource(R.string.account_payment_choose_plan),
                onClick = { onAction(AccountAction.OpenPlans) }
            )
            MoSecondaryButton(
                text = stringResource(R.string.account_refresh),
                onClick = { onAction(AccountAction.Refresh) },
                enabled = !state.isLoading
            )
        }
        return
    }

    // Approval happens in the owner panel, on another device. Polling the stage while this screen
    // is visible is what makes the result appear without the user leaving and re-entering. The
    // effect is keyed by the stage, so it stops as soon as the order is paid.
    LaunchedEffect(order.id, order.status) {
        if (order.status == AccountOrder.STATUS_PAID) return@LaunchedEffect
        while (true) {
            delay(PAYMENT_POLL_MILLIS)
            onAction(AccountAction.RefreshOrder(silent = true))
        }
    }

    FormColumn {
        PaymentHero(order)
        AnimatedContent(
            targetState = paymentPhaseOf(order),
            transitionSpec = {
                (fadeIn(MoMotion.fade()) + slideInVertically(MoMotion.slide()) { height -> height / 14 }) togetherWith
                    fadeOut(MoMotion.slideOut())
            },
            label = "payment-phase"
        ) { phase ->
            when (phase) {
                PaymentPhase.CHECKOUT -> CheckoutPayment(state, order, onAction)
                PaymentPhase.REVIEW -> ReviewPayment(state, onAction)
                PaymentPhase.PAID -> PaidPayment(state, onAction, onOpenQr)
                PaymentPhase.CLOSED -> ClosedPayment(state.activeOrder, onAction)
            }
        }
    }
}

/**
 * Flat summary of the order: one accent surface, so the amount and the stage are the only things
 * asking for attention. The `onPrimary` text keeps its contrast in light, dark and dynamic color.
 */
@Composable
private fun PaymentHero(order: AccountOrder) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.primary,
        contentColor = colors.onPrimary
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.account_payment_order_title),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onPrimary.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.18f),
                    contentColor = colors.onPrimary
                ) {
                    Text(
                        text = stringResource(stageLabelRes(order.status)),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            Text(
                text = order.planName ?: order.planId ?: stringResource(R.string.account_plans_title),
                style = MaterialTheme.typography.titleMedium,
                color = colors.onPrimary
            )
            Text(
                text = moneyValue(order.payable, order.currency),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = colors.onPrimary
            )
            // The unique tail is what lets the panel match the bank transfer to this order; an
            // order created before that feature has no tail and needs no warning.
            if (order.payableAmount > order.amount) {
                Text(
                    text = stringResource(R.string.account_payment_exact_amount),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onPrimary.copy(alpha = 0.85f)
                )
            }
            // The saved amount is what the customer must transfer, so the code and the money it
            // took off stay visible next to it.
            if (order.discountAmount > 0) {
                // A typed code names itself; the invite and referral discounts are automatic and
                // are labelled by where they came from.
                val discountText = when (order.discountSource) {
                    AccountOrder.DISCOUNT_SOURCE_INVITE -> stringResource(
                        R.string.account_payment_discount_invite,
                        AccountValidation.price(order.discountAmount),
                        AccountValidation.price(order.originalAmount)
                    )

                    AccountOrder.DISCOUNT_SOURCE_REFERRAL -> stringResource(
                        R.string.account_payment_discount_referral,
                        AccountValidation.price(order.discountAmount),
                        AccountValidation.price(order.originalAmount)
                    )

                    else -> stringResource(
                        R.string.account_payment_discount_line,
                        order.discountCode.orEmpty(),
                        AccountValidation.price(order.discountAmount),
                        AccountValidation.price(order.originalAmount)
                    )
                }
                Text(
                    text = discountText,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onPrimary.copy(alpha = 0.85f),
                    maxLines = 2
                )
            }
            // The customer has to retype the amount in a banking app, so the exact figure is one
            // tap away instead of being copied from a formatted string.
            TextButton(
                onClick = {
                    Utils.setClipboard(context, order.payable.toString())
                    context.toastSuccess(R.string.account_payment_amount_copied)
                }
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_copy),
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.account_payment_copy_amount),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onPrimary
                )
            }
            Text(
                text = order.id.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onPrimary.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Checkout: notes first, then the card number, then the receipt. */
@Composable
private fun CheckoutPayment(
    state: AccountUiState,
    order: AccountOrder,
    onAction: (AccountAction) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (order.status == AccountOrder.STATUS_REJECTED) {
            RejectedCard(order.reviewNote)
        }
        PaymentNotesCard(
            state = state,
            onAction = onAction
        )
        val card = state.payment?.card?.takeIf { !it.number.isNullOrEmpty() }
        // The notes are a gate, not a paragraph: they cover the screen until the customer ticks
        // the box and confirms, and only then does the card number appear below.
        if (state.paymentNotesDialog && card != null) {
            PaymentNotesDialog(state = state, onAction = onAction)
        }
        card?.takeIf { state.paymentCardRevealed }?.let { shown -> BankCard(shown) }
        ReceiptCard(state = state, order = order, onAction = onAction)
        ClosePurchaseButton(state = state, order = order, onAction = onAction)
        ErrorText(state.error)
    }
}

/**
 * Lets the customer close the purchase instead of leaving a half-finished order behind. The confirm
 * step exists because closing is one-way: the order can never be paid or reviewed again.
 */
@Composable
private fun ClosePurchaseButton(
    state: AccountUiState,
    order: AccountOrder,
    onAction: (AccountAction) -> Unit
) {
    // Closing is only for an order that has not been paid yet. Once the money is sent (receipt
    // uploaded or the bank SMS confirmed it) the purchase belongs to the customer and cannot be
    // thrown away from under them.
    if (order.status != AccountOrder.STATUS_PENDING && order.status != AccountOrder.STATUS_REJECTED) return
    var confirming by rememberSaveable(order.id) { mutableStateOf(false) }
    MoSecondaryButton(
        text = stringResource(R.string.account_payment_close_purchase),
        onClick = { confirming = true },
        enabled = !state.isLoading && !state.isUploading
    )
    if (confirming) {
        Dialog(onDismissRequest = { confirming = false }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.account_payment_close_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.account_payment_close_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    MoPrimaryButton(
                        text = stringResource(R.string.account_payment_close_confirm),
                        onClick = {
                            confirming = false
                            onAction(AccountAction.CancelOrder)
                        },
                        enabled = !state.isLoading
                    )
                    MoSecondaryButton(
                        text = stringResource(R.string.account_payment_close_dismiss),
                        onClick = { confirming = false }
                    )
                }
            }
        }
    }
}

/** A closed order: the receipt deadline passed, so the only useful step is a new order. */
@Composable
private fun ClosedPayment(order: AccountOrder?, onAction: (AccountAction) -> Unit) {
    // The customer who pressed "close purchase" must not be told the 20 minutes ran out.
    val body = if (order?.cancelReason == AccountOrder.CANCEL_REASON_USER) {
        R.string.account_payment_closed_by_user_body
    } else {
        R.string.account_payment_closed_body
    }
    MoCard {
        Text(
            text = stringResource(R.string.account_payment_closed_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = stringResource(body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        MoPrimaryButton(
            text = stringResource(R.string.account_payment_new_order),
            onClick = { onAction(AccountAction.OpenPlans) }
        )
    }
}

/**
 * The server notes the user must accept before the card number exists on screen. Each note fades
 * in after the previous one so the short list reads as a sequence, not a wall of text.
 */
@Composable
private fun PaymentNotesCard(
    state: AccountUiState,
    onAction: (AccountAction) -> Unit
) {
    val payment = state.payment
    val card = payment?.card?.takeIf { !it.number.isNullOrEmpty() }
    MoCard {
        Text(
            text = stringResource(R.string.account_payment_notes_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (payment == null) {
            if (state.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                Text(
                    text = stringResource(R.string.account_error_payment_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                MoSecondaryButton(
                    text = stringResource(R.string.account_payment_reload),
                    onClick = { onAction(AccountAction.RefreshPaymentInfo) },
                    enabled = !state.isLoading
                )
            }
        } else if (card == null) {
            Text(
                text = stringResource(R.string.account_error_payment_unavailable),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
            MoSecondaryButton(
                text = stringResource(R.string.account_payment_reload),
                onClick = { onAction(AccountAction.RefreshPaymentInfo) },
                enabled = !state.isLoading
            )
        } else {
            if (!state.paymentCardRevealed) {
                Text(
                    text = stringResource(R.string.account_payment_notes_pending),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                MoSecondaryButton(
                    text = stringResource(R.string.account_payment_notes_open),
                    onClick = { onAction(AccountAction.OpenNotes) }
                )
            }
        }
    }
}

/**
 * Mandatory notes dialog. The confirm button stays disabled until the panel-configured reading
 * time ended and the customer ticked the box; dismissing any other way is not offered.
 */
@Composable
private fun PaymentNotesDialog(
    state: AccountUiState,
    onAction: (AccountAction) -> Unit
) {
    val notes = state.payment?.notes?.ifEmpty {
        listOf(stringResource(R.string.account_payment_note_default))
    } ?: emptyList()
    var ticked by rememberSaveable { mutableStateOf(false) }
    // The notes are mandatory: a tap beside them or a single back press must not make them go
    // away. Only ticking the box and confirming leaves this dialog.
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.account_payment_notes_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                notes.forEach { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (state.paymentReadSecondsRemaining > 0) {
                    // The owner decides this time in the panel; the button waits for it.
                    Text(
                        text = stringResource(
                            R.string.account_payment_read_wait,
                            state.paymentReadSecondsRemaining
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Checkbox(checked = ticked, onCheckedChange = { ticked = it })
                    Text(
                        text = stringResource(R.string.account_payment_notes_checkbox),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                MoPrimaryButton(
                    text = stringResource(R.string.account_payment_show_card),
                    onClick = { onAction(AccountAction.AcceptNotes) },
                    enabled = ticked && state.paymentReadSecondsRemaining <= 0
                )
            }
        }
    }
}

/**
 * Flat card number block: the number is grouped for reading and never wrapped, and the copy
 * button carries its own localized name so it is a separate TalkBack target from the card text.
 */
@Composable
private fun BankCard(card: PaymentCard) {
    val context = LocalContext.current
    val number = card.number.orEmpty()
    val grouped = remember(number) { number.chunked(4).joinToString(" ") }
    MoCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = card.bank?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.account_payment_card_bank_default),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            IconButton(
                onClick = {
                    Utils.setClipboard(context, number)
                    context.toastSuccess(R.string.account_payment_card_copied)
                }
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_copy),
                    contentDescription = stringResource(R.string.account_payment_copy_card),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        SelectionContainer {
            Text(
                text = grouped,
                style = MaterialTheme.typography.titleLarge.copy(letterSpacing = 1.sp),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Text(
            text = card.holder?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.account_payment_card_holder_default),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Time left to pay, as a labelled bar: the caption names the figure and the bar shows how much of
 * the window is left, so the customer sees a closing order without reading a paragraph.
 */
@Composable
private fun PaymentTimeBar(remainingSeconds: Int) {
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val expired = remainingSeconds <= 0
    val urgent = remainingSeconds in 1..PAYMENT_URGENT_SECONDS
    val accent = if (urgent || expired) colors.error else colors.primary
    val time = remember(remainingSeconds, locale) {
        AccountValidation.countdown(remainingSeconds, locale)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.account_payment_time_title),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant
            )
            Text(
                text = time,
                style = MaterialTheme.typography.titleSmall,
                color = accent
            )
        }
        MoProgressBar(
            progress = remainingSeconds.toFloat() / AccountValidation.PAYMENT_WINDOW_SECONDS,
            color = accent
        )
    }
}

/** Last part of the payment window; the caption and the bar switch to the error colour there. */
private const val PAYMENT_URGENT_SECONDS = 5 * 60

/** Receipt step: pick a photo, preview it, then send it for review. */
@Composable
private fun ReceiptCard(
    state: AccountUiState,
    order: AccountOrder,
    onAction: (AccountAction) -> Unit
) {
    // The picked photo is an uncommitted local choice; the upload itself goes through the
    // ViewModel. A new order or a new stage starts with no selection.
    var picked by rememberSaveable(order.id, order.status) { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) picked = uri
    }
    MoCard {
        Text(
            text = stringResource(R.string.account_payment_receipt_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = stringResource(R.string.account_payment_receipt_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        PaymentTimeBar(remainingSeconds = state.paymentSecondsRemaining)
        picked?.let { uri ->
            AsyncImage(
                model = uri,
                contentDescription = stringResource(R.string.account_payment_receipt_preview),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
        }
        MoSecondaryButton(
            text = stringResource(
                if (picked == null) R.string.account_payment_pick_receipt
                else R.string.account_payment_change_receipt
            ),
            onClick = {
                picker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            enabled = !state.isUploading,
            iconRes = R.drawable.ic_image_24dp
        )
        if (picked != null) {
            MoPrimaryButton(
                text = stringResource(
                    if (state.isUploading) R.string.account_payment_uploading
                    else R.string.account_payment_send_receipt
                ),
                onClick = { picked?.let { onAction(AccountAction.UploadReceipt(it)) } },
                enabled = !state.isUploading
            )
        }
        if (state.isUploading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

/** Review stage: a timeline plus a pulsing hint that the owner is looking at the receipt. */
@Composable
private fun ReviewPayment(state: AccountUiState, onAction: (AccountAction) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        PaymentTimeline(order = state.activeOrder)
        MoCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.account_payment_review_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = stringResource(R.string.account_payment_review_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (state.activeOrder?.autoPaid == true) {
                Text(
                    text = stringResource(R.string.account_payment_auto_confirmed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            // The same promise the main screen repeats: the owner still owes the customer the
            // subscription link, and every full hour of that wait adds free traffic.
            val bonusRate = state.user?.delayBonusGbPerHour ?: 0
            if (bonusRate > 0) {
                Text(
                    text = stringResource(R.string.account_order_bonus_note, bonusRate),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            val earnedBonus = state.activeOrder?.bonusGb ?: 0
            if (earnedBonus > 0) {
                Text(
                    text = stringResource(R.string.account_order_bonus_earned, earnedBonus),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            state.user?.workingHours?.takeIf { it.isNotBlank() }?.let { hours ->
                Text(
                    text = stringResource(R.string.account_order_working_hours, hours),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        state.activeOrder?.let { order ->
            ClosePurchaseButton(state = state, order = order, onAction = onAction)
        }
        ErrorText(state.error)
        MoSecondaryButton(
            text = stringResource(R.string.account_payment_review_refresh),
            onClick = { onAction(AccountAction.RefreshOrder(silent = false)) },
            enabled = !state.isLoading,
            iconRes = R.drawable.ic_refresh_24dp
        )
    }
}

/** Paid stage: the delivered subscription link and the QR shortcut. */
@Composable
private fun PaidPayment(
    state: AccountUiState,
    onAction: (AccountAction) -> Unit,
    onOpenQr: (url: String, label: String) -> Unit
) {
    val context = LocalContext.current
    val url = state.user?.subscriptionUrl?.takeIf { it.isNotBlank() }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        PaidBadge()
        PaymentTimeline(order = state.activeOrder)
        MoCard {
            Text(
                text = stringResource(R.string.account_payment_link_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (url == null) {
                Text(
                    text = stringResource(R.string.account_payment_link_missing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                MoSecondaryButton(
                    text = stringResource(R.string.account_refresh),
                    onClick = { onAction(AccountAction.Refresh) },
                    enabled = !state.isLoading
                )
            } else {
                SelectionContainer {
                    Text(
                        text = url,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                MoPrimaryButton(
                    text = stringResource(R.string.account_payment_copy_link),
                    onClick = {
                        Utils.setClipboard(context, url)
                        context.toastSuccess(R.string.account_payment_link_copied)
                    }
                )
                MoSecondaryButton(
                    text = stringResource(R.string.account_subscription_qr),
                    onClick = { onOpenQr(url, state.user.identifierMasked.orEmpty()) }
                )
            }
        }
        ErrorText(state.error)
    }
}

/** Animated confirmation badge; it looks like the design's success state without new assets. */
@Composable
private fun PaidBadge() {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.55f,
        // Linear settle so the badge grows out of itself instead of popping into place.
        animationSpec = MoMotion.settle(),
        label = "paid-badge"
    )
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .scale(scale)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_action_done),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(30.dp)
            )
        }
    }
}

/** Four step vertical timeline; the number of finished steps comes from the order stage. */
@Composable
private fun PaymentTimeline(order: AccountOrder?) {
    val completed = when (order?.status) {
        AccountOrder.STATUS_AWAITING_REVIEW, AccountOrder.STATUS_REJECTED -> 2
        AccountOrder.STATUS_PAID -> 4
        else -> 1
    }
    val labels = listOf(
        R.string.account_payment_timeline_created,
        // An automatically confirmed transfer never had a receipt photo.
        if (order?.autoPaid == true) R.string.account_payment_timeline_paid
        else R.string.account_payment_timeline_receipt,
        R.string.account_payment_timeline_review,
        R.string.account_payment_timeline_active
    )
    MoCard {
        Text(
            text = stringResource(R.string.account_payment_timeline_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        labels.forEachIndexed { index, labelRes ->
            PaymentStep(
                label = stringResource(labelRes),
                done = index < completed,
                current = index == completed,
                last = index == labels.lastIndex
            )
        }
    }
}

@Composable
private fun PaymentStep(label: String, done: Boolean, current: Boolean, last: Boolean) {
    val colors = MaterialTheme.colorScheme
    val active = done || current
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(if (done) 22.dp else 14.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                done -> colors.primary
                                current -> colors.primary.copy(alpha = 0.35f)
                                else -> colors.outlineVariant
                            }
                        )
                )
                if (done) {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_done),
                        contentDescription = null,
                        tint = colors.onPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            if (!last) {
                Box(
                    Modifier
                        .width(2.dp)
                        .height(26.dp)
                        .background(if (done) colors.primary else colors.outlineVariant)
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) colors.onSurface else colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

/**
 * Title of the unfinished-order card. A receipt already sent means the owner is checking, so it is
 * not "payment incomplete" any more.
 */
internal fun openOrderTitleRes(status: String?): Int = when (status) {
    AccountOrder.STATUS_AWAITING_REVIEW -> R.string.account_order_reviewing_title
    AccountOrder.STATUS_REJECTED -> R.string.account_payment_rejected_title
    else -> R.string.account_home_open_order
}

/** Hint under that title: only an unreviewed order still asks the customer to act. */
internal fun openOrderHintRes(status: String?): Int = when (status) {
    AccountOrder.STATUS_AWAITING_REVIEW -> R.string.account_order_open_status
    else -> R.string.account_payment_continue
}

/** Home card that offers the unfinished order after an app restart. */
@Composable
private fun OpenOrderCard(order: AccountOrder, onClick: () -> Unit) {
    MoCard(
        modifier = Modifier.semantics(mergeDescendants = true) { role = Role.Button },
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(openOrderTitleRes(order.status)),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            StageChip(order.status)
        }
        Text(
            text = moneyValue(order.payable, order.currency),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = stringResource(openOrderHintRes(order.status)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/** Colored stage label reused by the home card. */
@Composable
private fun StageChip(status: String?) {
    val colors = MaterialTheme.colorScheme
    val container = when (status) {
        AccountOrder.STATUS_PAID -> colors.primaryContainer
        AccountOrder.STATUS_AWAITING_REVIEW -> colors.tertiaryContainer
        AccountOrder.STATUS_REJECTED -> colors.errorContainer
        AccountOrder.STATUS_CANCELLED -> colors.surfaceVariant
        else -> colors.secondaryContainer
    }
    val content = when (status) {
        AccountOrder.STATUS_PAID -> colors.onPrimaryContainer
        AccountOrder.STATUS_AWAITING_REVIEW -> colors.onTertiaryContainer
        AccountOrder.STATUS_REJECTED -> colors.onErrorContainer
        AccountOrder.STATUS_CANCELLED -> colors.onSurfaceVariant
        else -> colors.onSecondaryContainer
    }
    Surface(shape = RoundedCornerShape(50), color = container, contentColor = content) {
        Text(
            text = stringResource(stageLabelRes(status)),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

private fun stageLabelRes(status: String?): Int = when (status) {
    AccountOrder.STATUS_AWAITING_REVIEW -> R.string.account_payment_status_awaiting_review
    AccountOrder.STATUS_PAID -> R.string.account_payment_status_paid
    AccountOrder.STATUS_REJECTED -> R.string.account_payment_status_rejected
    AccountOrder.STATUS_CANCELLED -> R.string.account_payment_status_cancelled
    else -> R.string.account_payment_status_pending
}

/** Reason the owner gave for a rejected receipt plus the retry instruction. */
@Composable
private fun RejectedCard(note: String?) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.account_payment_rejected_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = note?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.account_payment_rejected_no_note),
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = stringResource(R.string.account_payment_rejected_retry),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

/** Amount with the locale's digit grouping and the currency the server sent. */
@Composable
private fun moneyValue(amount: Long, currency: String?): String {
    val locale = LocalConfiguration.current.locales[0]
    val numeric = remember(amount, locale) { NumberFormat.getIntegerInstance(locale).format(amount) }
    val unit = currency?.trim().orEmpty()
    return if (unit.isEmpty()) numeric else "$numeric $unit"
}
