package com.devwithzachary.completelinuxinstaller.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** One destination in [ScrollableBottomBar]. */
class BottomBarItem(
    val selected: Boolean,
    val onClick: () -> Unit,
    val icon: ImageVector,
    val label: String,
    val badge: Boolean = false
)

/**
 * A Material 3 style bottom bar that scrolls sideways when the items do not fit.
 * Every item keeps a minimum width, so labels never wrap, and the selected item is
 * scrolled into view.
 */
@Composable
fun ScrollableBottomBar(items: List<BottomBarItem>, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surfaceContainer) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().windowInsetsPadding(NavigationBarDefaults.windowInsets)
        ) {
            val itemWidth = maxOf(maxWidth / items.size, 84.dp)
            val scroll = rememberScrollState()
            val density = LocalDensity.current
            val viewportPx = with(density) { maxWidth.roundToPx() }
            val itemPx = with(density) { itemWidth.roundToPx() }
            val selectedIndex = items.indexOfFirst { it.selected }

            LaunchedEffect(selectedIndex, itemPx, viewportPx) {
                if (selectedIndex >= 0) {
                    withFrameNanos { }
                    val target = selectedIndex * itemPx - (viewportPx - itemPx) / 2
                    scroll.animateScrollTo(target.coerceIn(0, scroll.maxValue))
                }
            }

            Row(
                Modifier.horizontalScroll(scroll).height(80.dp),
                horizontalArrangement = Arrangement.Start
            ) {
                items.forEach { item ->
                    BottomBarEntry(item, Modifier.width(itemWidth))
                }
            }
        }
    }
}

@Composable
private fun BottomBarEntry(item: BottomBarItem, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxHeight()
            .selectable(
                selected = item.selected,
                onClick = item.onClick,
                role = Role.Tab,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .width(64.dp)
                .height(32.dp)
                .clip(CircleShape)
                .background(if (item.selected) scheme.secondaryContainer else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            BadgedBox(
                badge = {
                    if (item.badge) Badge(containerColor = scheme.primary)
                }
            ) {
                Icon(
                    item.icon,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = if (item.selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant
                )
            }
        }
        Text(
            item.label,
            modifier = Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (item.selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (item.selected) scheme.onSurface else scheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
    }
}
