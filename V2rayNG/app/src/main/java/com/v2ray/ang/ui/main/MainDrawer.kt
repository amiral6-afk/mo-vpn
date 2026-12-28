package com.v2ray.ang.ui.main

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.ui.compose.AppDivider
import com.v2ray.ang.ui.compose.DrawerSheetFraction
import com.v2ray.ang.ui.compose.MoLogoBadge
import com.v2ray.ang.ui.compose.MoMenuRow
import com.v2ray.ang.ui.compose.verticalScrollbar

enum class MainDestination(@DrawableRes val iconRes: Int, @StringRes val labelRes: Int) {
    Account(R.drawable.ic_account_24dp, R.string.account_title),
    /** Account screen opened straight on the purchase list; never listed in the drawer. */
    AccountPlans(R.drawable.ic_account_24dp, R.string.account_plan_buy),
    /** Account screen opened straight on the order in progress; never listed in the drawer. */
    AccountOrder(R.drawable.ic_account_24dp, R.string.account_order_open_status),
    Subscriptions(R.drawable.ic_subscriptions_24dp, R.string.title_sub_setting),
    PerAppProxy(R.drawable.ic_per_apps_24dp, R.string.drawer_per_app_proxy),
    Routing(R.drawable.ic_routing_24dp, R.string.routing_settings_title),
    UserAssets(R.drawable.ic_file_24dp, R.string.title_user_asset_setting),
    Settings(R.drawable.ic_settings_24dp, R.string.title_settings),
    Logcat(R.drawable.ic_logcat_24dp, R.string.title_logcat),
    CheckUpdate(R.drawable.ic_check_update_24dp, R.string.update_check_for_update),
    BackupRestore(R.drawable.ic_restore_24dp, R.string.title_configuration_backup_restore),
    About(R.drawable.ic_about_24dp, R.string.title_about)
}

/**
 * Everyday shortcuts only: the account screen and the settings the customer actually changes.
 *
 * Subscription links, routing, per-app proxying, assets, logs, promotion and backup stay reachable
 * from the screens that need them (the empty main screen offers adding a subscription), so the
 * drawer is not a list of power-user tools.
 */
private val accountDrawerItems = listOf(
    MainDestination.Account,
    MainDestination.PerAppProxy,
    MainDestination.Settings
)

private val supportDrawerItems = listOf(
    MainDestination.About
)

/** Cap of the drawer sheet in the design; the sheet shrinks to 78% on narrow windows. */
private val DrawerMaxWidth = 300.dp
private val MenuGroupPadding = 8.dp

/**
 * Drawer of the MO design: brand header, grouped menu rows, the theme entry and the version footer.
 */
@Composable
fun MainDrawerContent(
    drawerState: DrawerState,
    onNavigate: (MainDestination) -> Unit,
    onThemePicker: () -> Unit
) {
    val scrollState = rememberScrollState()
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val sheetWidth = minOf(screenWidth * DrawerSheetFraction, DrawerMaxWidth)

    ModalDrawerSheet(
        drawerState = drawerState,
        modifier = Modifier
            .width(sheetWidth)
            .fillMaxHeight(),
        drawerShape = RoundedCornerShape(0.dp),
        drawerContainerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .verticalScroll(scrollState)
                .verticalScrollbar(scrollState)
                .padding(bottom = 20.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MoLogoBadge()
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.mo_app_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }

            AppDivider()

            Column(Modifier.padding(vertical = MenuGroupPadding)) {
                accountDrawerItems.forEach { destination ->
                    MoMenuRow(
                        iconRes = destination.iconRes,
                        label = stringResource(destination.labelRes),
                        onClick = { onNavigate(destination) }
                    )
                }
                // Appearance is a dialog on the current screen, not a destination of its own.
                MoMenuRow(
                    iconRes = R.drawable.ic_palette_24dp,
                    label = stringResource(R.string.menu_item_theme),
                    onClick = onThemePicker
                )
            }

            AppDivider(modifier = Modifier.padding(horizontal = 20.dp))

            Column(Modifier.padding(vertical = MenuGroupPadding)) {
                supportDrawerItems.forEach { destination ->
                    MoMenuRow(
                        iconRes = destination.iconRes,
                        label = stringResource(destination.labelRes),
                        onClick = { onNavigate(destination) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            AppDivider()
            Text(
                text = stringResource(R.string.mo_version, BuildConfig.VERSION_NAME),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp),
                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Right,
                maxLines = 1
            )
        }
    }
}
