package com.v2ray.ang.ui.onboarding

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.extension.toastSuccess
import com.v2ray.ang.handler.AccountSubscriptionSync
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.handler.SubscriptionUpdater
import com.v2ray.ang.ui.account.AccountActivity
import com.v2ray.ang.ui.base.HelperBaseComponentActivity
import com.v2ray.ang.ui.compose.MoScreenHeader
import com.v2ray.ang.ui.compose.MoSecondaryButton
import com.v2ray.ang.util.Utils

/**
 * Guest entry of the MO design, for a customer who has no account yet.
 *
 * The only accepted source is a scanned QR code: a link cannot be typed, pasted or inherited, so a
 * guest can use exactly the subscription the owner handed over as a QR code. An account adds the
 * other paths (delivered subscription link, purchases).
 */
class AddSubscriptionActivity : HelperBaseComponentActivity() {

    @Composable
    override fun ScreenContent() {
        var errorRes by rememberSaveable { mutableStateOf<Int?>(null) }

        BackHandler { finish() }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            MoScreenHeader(
                title = stringResource(R.string.menu_item_scan_qrcode),
                onBack = { finish() }
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.mo_add_sub_headline),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.mo_add_sub_subtitle),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                MoSecondaryButton(
                    text = stringResource(R.string.menu_item_scan_qrcode),
                    onClick = {
                        launchQRCodeScanner { scanned ->
                            if (!scanned.isNullOrBlank()) {
                                addSubscription(url = scanned.trim(), name = "") { errorRes = it }
                            }
                        }
                    },
                    iconRes = R.drawable.ic_scan_24dp
                )

                errorRes?.let { res ->
                    Text(
                        text = stringResource(res),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(Modifier.height(8.dp))

                TextButton(
                    onClick = {
                        startActivity(
                            Intent(this@AddSubscriptionActivity, AccountActivity::class.java).apply {
                                putExtra(AccountActivity.EXTRA_INITIAL_SCREEN, AccountActivity.INITIAL_SIGN_IN)
                            }
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.mo_have_account_sign_in),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    /**
     * Validates the scanned link, stores the subscription and schedules its first download.
     * Rejections are reported through [onInvalid] so the screen owns the localization.
     */
    private fun addSubscription(url: String, name: String, onInvalid: (Int) -> Unit) {
        when {
            url.isEmpty() || !Utils.isValidUrl(url) -> {
                onInvalid(R.string.toast_invalid_url)
                return
            }

            !Utils.isValidSubUrl(url) -> {
                onInvalid(R.string.toast_insecure_url_protocol)
                return
            }
        }

        val item = SubscriptionItem(
            remarks = name.ifBlank { getString(R.string.mo_app_name) },
            url = url
        )
        // Scanning a second code replaces the previous link instead of adding a second group.
        val subId = SettingsManager.replaceSubscriptionLinksWith("", item)
        // The first sign-in drops this guest link, so it must be findable from the account layer.
        AccountSubscriptionSync.rememberGuestSubscription(subId)
        SettingsChangeManager.makeSetupGroupTab()
        SubscriptionUpdater.syncOne(subId = subId)
        OnboardingState.markCompleted()
        toastSuccess(R.string.toast_success)
        // The entry point re-checks storage on resume and opens the main screen, so this screen
        // never becomes a second way into the app.
        finish()
    }
}
