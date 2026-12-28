package com.v2ray.ang.ui.account

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.viewModels
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
import com.v2ray.ang.extension.toastSuccess
import com.v2ray.ang.ui.base.BaseComponentActivity
import com.v2ray.ang.ui.compose.MoMotion
import com.v2ray.ang.ui.compose.MoPrimaryButton
import com.v2ray.ang.ui.compose.MoScreenHeader
import com.v2ray.ang.ui.compose.MoSecondaryButton
import com.v2ray.ang.ui.compose.NavigationBarsSpacer
import com.v2ray.ang.util.Utils

/** Full-screen subscription QR code with copy and share actions, matching the MO design. */
class SubscriptionQrActivity : BaseComponentActivity() {

    companion object {
        const val EXTRA_URL = "subscriptionUrl"
        const val EXTRA_LABEL = "subscriptionLabel"
    }

    private val viewModel: SubscriptionQrViewModel by viewModels()

    @Composable
    override fun ScreenContent() {
        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        val label = intent.getStringExtra(EXTRA_LABEL).orEmpty()
        val bitmap by viewModel.qrCode.collectAsStateWithLifecycle()
        val context = LocalContext.current
        val image = remember(bitmap) { bitmap?.asImageBitmap() }
        // The plate grows and fades in once the code is ready, so the screen never pops.
        val appear by animateFloatAsState(
            targetValue = if (image != null) 1f else 0f,
            animationSpec = MoMotion.settle(),
            label = "qr-appear"
        )

        BackHandler { finish() }
        LaunchedEffect(url) { viewModel.generate(url) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .imePadding()
        ) {
            MoScreenHeader(
                title = stringResource(R.string.account_subscription_qr_title),
                onBack = { finish() }
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.mo_qr_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Surface(
                    modifier = Modifier.graphicsLayer {
                        alpha = appear
                        scaleX = 0.92f + 0.08f * appear
                        scaleY = 0.92f + 0.08f * appear
                    },
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Box(Modifier.padding(16.dp)) {
                        when {
                            image != null -> Surface(
                                color = Color.White,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Image(
                                    bitmap = image,
                                    contentDescription = stringResource(
                                        R.string.account_subscription_qr_description
                                    ),
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .size(200.dp)
                                        .padding(8.dp)
                                )
                            }

                            url.isEmpty() -> Text(
                                text = stringResource(R.string.account_subscription_unavailable),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(24.dp)
                            )

                            else -> Box(
                                modifier = Modifier.size(200.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                }

                if (url.isNotEmpty()) {
                    Text(
                        text = url,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Start,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (label.isNotEmpty()) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_about_24dp),
                        contentDescription = null,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(18.dp),
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = stringResource(R.string.mo_qr_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MoSecondaryButton(
                        text = stringResource(R.string.account_subscription_copy),
                        onClick = {
                            Utils.setClipboard(context, url)
                            context.toastSuccess(R.string.account_subscription_copied)
                        },
                        enabled = url.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    )
                    MoPrimaryButton(
                        text = stringResource(R.string.acc_share_subscription),
                        onClick = { shareSubscription(url) },
                        enabled = url.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    )
                }

                // These two buttons are the last thing on the page, and the app draws edge to
                // edge: without the inset the system navigation bar sits over them.
                NavigationBarsSpacer()
            }
        }
    }

    /** Hands the subscription link to the system share sheet; never logs or stores it. */
    private fun shareSubscription(url: String) {
        if (url.isEmpty()) return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.acc_share_subscription)))
    }
}
