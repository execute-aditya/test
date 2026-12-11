package com.waysync.app.core.designsystem

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.waysync.app.R

@Composable
fun WaySyncTopBar(
    title: String, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().background(WaySyncColors.Background).statusBarsPadding()
            .heightIn(min = 56.dp).padding(start = if (onBack == null) WaySyncLayout.PageMargin else 8.dp,
                end = WaySyncLayout.PageMargin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back),
                    tint = WaySyncColors.Text)
            }
            Spacer(Modifier.width(4.dp))
        }
        Text(title, Modifier.weight(1f).semantics { heading() },
            color = WaySyncColors.Text, style = MaterialTheme.typography.titleLarge,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

enum class WaySyncTab(@StringRes val label: Int, val icon: ImageVector) {
    HOME(R.string.home, Icons.Rounded.Home),
    MAP(R.string.map, Icons.Rounded.Map),
    GROUPS(R.string.groups, Icons.Rounded.Group),
    PROFILE(R.string.profile, Icons.Rounded.Person),
}

@Composable
fun WaySyncBottomBar(
    selectedTab: WaySyncTab, onTabSelected: (WaySyncTab) -> Unit, modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().background(WaySyncColors.Surface).navigationBarsPadding()) {
        HorizontalDivider(color = WaySyncColors.Border)
        Row(Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 8.dp).selectableGroup()) {
            WaySyncTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                val color = if (selected) WaySyncColors.Primary else WaySyncColors.SecondaryText
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .selectable(selected, role = Role.Tab, onClick = { onTabSelected(tab) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    Box(Modifier.size(56.dp, 32.dp).background(
                        if (selected) WaySyncColors.PrimaryTint else Color.Transparent, CircleShape),
                        contentAlignment = Alignment.Center) {
                        Icon(tab.icon, null, Modifier.size(24.dp), tint = color)
                    }
                    Text(stringResource(tab.label), style = MaterialTheme.typography.labelMedium, color = color)
                }
            }
        }
    }
}
