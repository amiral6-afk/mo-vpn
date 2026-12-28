package com.v2ray.ang.ui.onboarding

import android.content.Intent
import android.os.Bundle
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.enums.Language
import com.v2ray.ang.handler.AppLocaleManager
import com.v2ray.ang.handler.MmkvManager.rememberMmkvString
import com.v2ray.ang.ui.account.AccountActivity
import com.v2ray.ang.ui.base.BaseComponentActivity
import com.v2ray.ang.ui.compose.MoIconButton
import com.v2ray.ang.ui.compose.MoLogoBadge
import com.v2ray.ang.ui.compose.MoMotion
import com.v2ray.ang.ui.compose.MoPrimaryButton
import com.v2ray.ang.ui.compose.MoSecondaryButton
import com.v2ray.ang.ui.compose.SelectListDialog
import com.v2ray.ang.ui.compose.ThemeManager
import com.v2ray.ang.ui.compose.resolveDarkTheme
import com.v2ray.ang.ui.main.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Entry point of the MO design flow: the welcome screen asks whether the user already has an
 * account and the follow-up screen offers registering or adding a subscription as a guest.
 *
 * The flow is shown until the user completes it there; restored servers, subscriptions or an
 * account token do not skip it.
 */
class WelcomeActivity : BaseComponentActivity() {

    private var accessJob: Job? = null

    private companion object {
        /** Values of `PREF_UI_MODE_NIGHT` the theme picker writes. */
        const val MODE_NIGHT_LIGHT = "1"
        const val MODE_NIGHT_DARK = "2"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        resolveAccess()
    }

    override fun onResume() {
        super.onResume()
        // Returning from sign-in or the guest flow re-checks the stored state.
        resolveAccess()
    }

    /**
     * Reads the persisted onboarding flag off the main thread. The flag is only set by a user action
     * in this flow, so every other install keeps seeing the welcome screens before the main screen.
     */
    private fun resolveAccess() {
        if (accessJob?.isActive == true) return
        accessJob = lifecycleScope.launch {
            val completed = withContext(Dispatchers.IO) { OnboardingState.isCompleted() }
            if (completed) openMain()
        }
    }

    private fun openMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    @Composable
    override fun ScreenContent() {
        var showCreateAsk by rememberSaveable { mutableStateOf(false) }
        // Null means "not read yet": neither step is drawn, so the welcome screen cannot flash on
        // the very first launch before the picker takes over.
        var themeChosen by remember { mutableStateOf<Boolean?>(null) }
        LaunchedEffect(Unit) {
            themeChosen = withContext(Dispatchers.IO) { !ThemeManager.needsPaletteChoice() }
        }
        if (themeChosen == null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            )
            return
        }
        if (themeChosen == false) {
            val palette by ThemeManager.palette.collectAsState()
            ThemePickerContent(
                selectedPalette = palette,
                darkMode = resolveDarkTheme(),
                onSelectPalette = { ThemeManager.setPalette(it) },
                onSelectDarkMode = { ThemeManager.setThemeMode(if (it) MODE_NIGHT_DARK else MODE_NIGHT_LIGHT) },
                onContinue = { themeChosen = true },
            )
            return
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 16.dp, bottom = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedVisibility(
                    visible = showCreateAsk,
                    enter = fadeIn(animationSpec = MoMotion.fade()),
                    exit = fadeOut(animationSpec = MoMotion.slideOut())
                ) {
                    MoIconButton(
                        iconRes = R.drawable.ic_arrow_back_24dp,
                        contentDescription = stringResource(R.string.acc_back),
                        onClick = { showCreateAsk = false }
                    )
                }
                Spacer(Modifier.weight(1f))
                LanguageChip()
            }
            AnimatedContent(
                targetState = showCreateAsk,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    val entering = fadeIn(animationSpec = MoMotion.fade()) +
                        slideInHorizontally(animationSpec = MoMotion.slide()) { width ->
                            if (targetState) -width / 7 else width / 7
                        }
                    val leaving = fadeOut(animationSpec = MoMotion.slideOut()) +
                        slideOutHorizontally(animationSpec = MoMotion.slideOut()) { width ->
                            if (targetState) width / 9 else -width / 9
                        }
                    entering togetherWith leaving
                },
                label = "welcome-step"
            ) { createAsk ->
                if (createAsk) {
                    CreateAskContent(
                        onCreateAccount = { openAccount(AccountActivity.INITIAL_REGISTER) },
                        onAddSubscription = {
                            startActivity(
                                Intent(this@WelcomeActivity, AddSubscriptionActivity::class.java)
                            )
                        }
                    )
                } else {
                    WelcomeContent(
                        onHaveAccount = { openAccount(AccountActivity.INITIAL_SIGN_IN) },
                        onNoAccount = { showCreateAsk = true }
                    )
                }
            }
        }
    }

    private fun openAccount(initialScreen: String) {
        startActivity(
            Intent(this, AccountActivity::class.java).apply {
                putExtra(AccountActivity.EXTRA_INITIAL_SCREEN, initialScreen)
            }
        )
    }
}

/** "Welcome" screen: brand, purpose and the account question. */
@Composable
private fun WelcomeContent(
    onHaveAccount: () -> Unit,
    onNoAccount: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        EnterFromBottom(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            PulsingLogo()
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.mo_welcome_title),
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 22.sp, lineHeight = 30.sp),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.mo_welcome_subtitle),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Text(
            text = stringResource(R.string.mo_have_account_question),
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MoPrimaryButton(
                text = stringResource(R.string.mo_yes_have),
                onClick = onHaveAccount
            )
            MoSecondaryButton(
                text = stringResource(R.string.mo_no_have),
                onClick = onNoAccount
            )
        }
    }
}

/** "No account yet" screen: explains guest access and offers both paths. */
@Composable
private fun CreateAskContent(
    onCreateAccount: () -> Unit,
    onAddSubscription: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        EnterFromBottom(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            PulsingLogo()
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.mo_no_account_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.mo_no_account_subtitle),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Text(
            text = stringResource(R.string.mo_create_account_question),
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MoPrimaryButton(
                text = stringResource(R.string.mo_yes),
                onClick = onCreateAccount,
                modifier = Modifier.weight(1f)
            )
            MoSecondaryButton(
                text = stringResource(R.string.mo_no),
                onClick = onAddSubscription,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Compact language switch in the top bar of the first screen. The language list is the same one the
 * settings screen uses, so both entry points stay in sync.
 */
@Composable
private fun LanguageChip() {
    val entries = stringArrayResource(R.array.language_select).toList()
    val values = stringArrayResource(R.array.language_select_value).toList()
    val options = entries.zip(values)
    val storedCode by rememberMmkvString(AppConfig.PREF_LANGUAGE, Language.PERSIAN.code)
    val selected = options.firstOrNull { it.second == storedCode } ?: options.firstOrNull()
    var showDialog by rememberSaveable { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(percent = 50),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.clickable(
            onClickLabel = stringResource(R.string.title_language),
            onClick = { showDialog = true }
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_translate_24dp),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = selected?.first.orEmpty(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.width(2.dp))
            Icon(
                painter = painterResource(R.drawable.ic_expand_more_24dp),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (showDialog) {
        SelectListDialog(
            title = stringResource(R.string.title_language),
            options = options,
            optionText = { it.first },
            selectedOption = selected,
            onSelected = { option ->
                showDialog = false
                AppLocaleManager.setApplicationLanguage(option.second)
            },
            onDismiss = { showDialog = false },
            showRadio = true
        )
    }
}

/** Brand mark with a slow breathing scale so the first screen never looks static. */
@Composable
private fun PulsingLogo() {
    val transition = rememberInfiniteTransition(label = "welcome-logo")
    val scale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.035f,
        animationSpec = infiniteRepeatable(
            // Slow, symmetric breathing: the mark never draws attention to the movement itself.
            animation = tween(durationMillis = 4200, easing = MoMotion.EaseAmbient),
            repeatMode = RepeatMode.Reverse
        ),
        label = "welcome-logo-scale"
    )
    Box(
        modifier = Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    ) {
        MoLogoBadge(sizeDp = 76, iconSizeDp = 38)
    }
}

/** Fades and lifts its content in once, centered; used by both onboarding screens. */
@Composable
private fun EnterFromBottom(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val progress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = MoMotion.DURATION_SLOW + 80, easing = MoMotion.EaseOut),
        label = "welcome-enter"
    )
    Column(
        modifier = modifier.graphicsLayer {
            alpha = progress
            translationY = (1f - progress) * 24.dp.toPx()
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        content = content
    )
}
