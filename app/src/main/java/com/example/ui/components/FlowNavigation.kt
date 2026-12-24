package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.FlowDestination
import com.example.ui.theme.PlexoSurfaceCard

internal fun FlowDestination.icons(): Pair<ImageVector, ImageVector> {
  return when (this) {
    FlowDestination.HOME -> Icons.Filled.Home to Icons.Outlined.Home
    FlowDestination.SUBSCRIPTIONS -> Icons.Filled.Subscriptions to Icons.Outlined.Subscriptions
    FlowDestination.LIBRARY -> Icons.Filled.VideoLibrary to Icons.Outlined.VideoLibrary
    FlowDestination.PLUGINS -> Icons.Filled.Extension to Icons.Outlined.Extension
    FlowDestination.SHORTS -> Icons.Filled.Bolt to Icons.Outlined.Bolt
    FlowDestination.SETTINGS -> Icons.Filled.Settings to Icons.Outlined.Settings
  }
}

@Composable
fun FlowBottomNavigationBar(
  currentTab: FlowDestination,
  onSelectTab: (FlowDestination) -> Unit,
  modifier: Modifier = Modifier,
  tabs: List<FlowDestination> = FlowDestination.entries
) {
  com.example.core.NavBar.init(androidx.compose.ui.platform.LocalContext.current)
  val style by com.example.core.NavBar.style.collectAsState()
  if (style == "capsule") { GlassNavBar(currentTab, onSelectTab, tabs, modifier = modifier, source = GlassBackdrop.main, lite = com.example.core.CorePrefs.liteMode.collectAsState().value); return }
  val labelsMode by com.example.core.NavBar.labels.collectAsState()
  val slim by com.example.core.NavBar.slim.collectAsState()
  val colors = MaterialTheme.colorScheme
  androidx.compose.material3.Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .windowInsetsPadding(WindowInsets.navigationBars)
        .padding(horizontal = 14.dp, vertical = 8.dp),
    shape = androidx.compose.foundation.shape.RoundedCornerShape(36.dp),
    color = colors.background.copy(alpha = 0.72f),
    shadowElevation = 10.dp
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().height(if (slim) 58.dp else 66.dp).padding(horizontal = 6.dp),
      horizontalArrangement = Arrangement.SpaceEvenly,
      verticalAlignment = Alignment.CenterVertically
    ) {
      tabs.forEach { destination ->
        val selected = destination == currentTab
        val (filledIcon, outlinedIcon) = destination.icons()
        val tint by
          animateColorAsState(
            targetValue = if (selected) colors.onSurface else colors.onSurfaceVariant,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "tabTint"
          )
        NavigationBarItem(
          selected = selected,
          onClick = { onSelectTab(destination) },
          alwaysShowLabel = labelsMode == "all",
          modifier = Modifier.testTag("nav_tab_${destination.name.lowercase()}"),
          icon = {
            Icon(
              imageVector = if (selected) filledIcon else outlinedIcon,
              contentDescription = destination.label,
              tint = tint,
              modifier = Modifier.size(22.dp)
            )
          },
          label = {
            if (labelsMode != "none") Text(
              text = destination.label,
              style = MaterialTheme.typography.labelSmall,
              maxLines = 1,
              overflow = TextOverflow.Clip
            )
          },
          colors =
            NavigationBarItemDefaults.colors(
              selectedIconColor = colors.onSurface,
              selectedTextColor = colors.onSurface,
              indicatorColor = colors.onSurface.copy(alpha = 0.14f),
              unselectedIconColor = colors.onSurfaceVariant,
              unselectedTextColor = colors.onSurfaceVariant
            )
        )
      }
    }
  }
}

@Composable
fun FlowSideNavigationRail(
  currentTab: FlowDestination,
  onSelectTab: (FlowDestination) -> Unit,
  modifier: Modifier = Modifier,
  tabs: List<FlowDestination> = FlowDestination.entries
) {
  val colors = MaterialTheme.colorScheme
  NavigationRail(
    modifier = modifier.fillMaxHeight().width(84.dp),
    containerColor = Color.Transparent
  ) {
    Spacer(modifier = Modifier.height(12.dp))
    androidx.compose.foundation.layout.Column(
      modifier = Modifier.verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(6.dp),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      tabs.forEach { destination ->
        val selected = destination == currentTab
        val (filledIcon, outlinedIcon) = destination.icons()
        NavigationRailItem(
          selected = selected,
          onClick = { onSelectTab(destination) },
          modifier = Modifier.testTag("rail_tab_${destination.name.lowercase()}"),
          icon = {
            Icon(
              imageVector = if (selected) filledIcon else outlinedIcon,
              contentDescription = destination.label,
              modifier = Modifier.size(22.dp)
            )
          },
          label = {
            Text(
              text = destination.label,
              style = MaterialTheme.typography.labelSmall,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          },
          colors =
            NavigationRailItemDefaults.colors(
              selectedIconColor = colors.onSurface,
              selectedTextColor = colors.onSurface,
              indicatorColor = colors.onSurface.copy(alpha = 0.14f),
              unselectedIconColor = colors.onSurfaceVariant,
              unselectedTextColor = colors.onSurfaceVariant
            )
        )
      }
    }
  }
}
