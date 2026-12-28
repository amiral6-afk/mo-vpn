package com.v2ray.ang.ui.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R
import com.v2ray.ang.ui.compose.MoIconButton
import com.v2ray.ang.ui.compose.MoTextField

/**
 * Home header of the MO design: menu button, brand title, account and the one-tap purchase
 * shortcut. Search replaces the whole row while it is active so the field keeps the full width.
 *
 * Refreshing the subscription lives on the subscription card itself, next to the traffic it
 * updates, so the header does not repeat it.
 */
@Composable
fun MainTopBar(
    isLoading: Boolean,
    isSearchActive: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSearchClose: () -> Unit,
    onMenuClick: () -> Unit,
    onAccountClick: () -> Unit,
    onBuyClick: () -> Unit,
) {
    Column(Modifier.statusBarsPadding()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isSearchActive) {
                MoIconButton(
                    iconRes = R.drawable.ic_arrow_back_24dp,
                    contentDescription = stringResource(R.string.acc_back),
                    onClick = onSearchClose,
                )
                SearchField(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    modifier = Modifier.weight(1f)
                )
            } else {
                MoIconButton(
                    iconRes = R.drawable.ic_menu_24dp,
                    contentDescription = stringResource(R.string.acc_open_menu),
                    onClick = onMenuClick,
                )
                Text(
                    text = stringResource(R.string.mo_app_name),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                MoIconButton(
                    iconRes = R.drawable.ic_account_24dp,
                    contentDescription = stringResource(R.string.account_title),
                    onClick = onAccountClick,
                )
                // The shop is one tap from anywhere: the customer buys before asking anything else.
                MoIconButton(
                    iconRes = R.drawable.ic_cart_24dp,
                    contentDescription = stringResource(R.string.account_plan_buy),
                    onClick = onBuyClick,
                )
            }
        }
        AnimatedVisibility(
            visible = isLoading,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        MoTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester),
            placeholder = stringResource(R.string.menu_item_search),
            leadingIconRes = R.drawable.ic_search_24dp,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            textStyle = TextStyle(fontSize = 16.sp),
        )
    }
}
