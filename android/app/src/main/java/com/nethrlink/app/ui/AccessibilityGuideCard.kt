package com.nethrlink.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Shared diagnostic & step-by-step unlock guide shown when Accessibility is not yet active.
 * Addresses Android 13+ "Controlled by restricted setting" on sideloaded APKs and
 * detects when the service is enabled in Settings but not yet bound.
 */
@Composable
fun AccessibilityRestrictedGuide(
    accessibilityEnabledInSettings: Boolean,
    showRestrictedSettingsHint: Boolean,
    onOpenAppInfo: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember(showRestrictedSettingsHint, accessibilityEnabledInSettings) {
        mutableStateOf(showRestrictedSettingsHint || accessibilityEnabledInSettings)
    }

    Surface(
        shape = RoundedCornerShape(NethrSpace.radiusMd),
        color = NethrColors.Surface1,
        border = BorderStroke(
            1.dp,
            if (accessibilityEnabledInSettings) {
                NethrColors.WarningAmber.copy(alpha = 0.5f)
            } else {
                NethrColors.BorderSubtle
            }
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(NethrSpace.md),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.sm)
        ) {
            if (accessibilityEnabledInSettings) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = NethrColors.WarningAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Enabled in Settings, waiting to bind",
                        style = MaterialTheme.typography.labelLarge,
                        color = NethrColors.WarningAmber
                    )
                }
                Text(
                    text = "NethrLink Input Service is enabled in Android Accessibility, waiting for system bind. Toggle it off and on in Accessibility Settings if needed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NethrColors.TextSecondary
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = NethrColors.AccentPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Shows \"Controlled by restricted setting\"?",
                        style = MaterialTheme.typography.labelLarge,
                        color = NethrColors.TextPrimary
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = NethrColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(NethrSpace.xs)) {
                    Text(
                        text = "Android 13 and newer restrict Accessibility for manually installed apps until unlocked in App Info:",
                        style = MaterialTheme.typography.bodySmall,
                        color = NethrColors.TextSecondary
                    )
                    GuideStepLine(
                        step = "1.",
                        text = "Tap Enable above -> select NethrLink Input Service. If Android shows \"Controlled by restricted setting\", tap OK."
                    )
                    GuideStepLine(
                        step = "2.",
                        text = "Tap Open App Info below -> tap More (top-right) -> Allow restricted settings -> confirm with PIN or biometrics."
                    )
                    GuideStepLine(
                        step = "3.",
                        text = "Return to Accessibility and turn NethrLink Input Service ON."
                    )
                    Text(
                        text = "The More menu in App Info appears after opening NethrLink Input Service in Accessibility once.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NethrColors.TextMuted
                    )
                    Spacer(Modifier.height(NethrSpace.xs))
                    OutlinedButton(
                        onClick = onOpenAppInfo,
                        shape = RoundedCornerShape(NethrSpace.radiusSm),
                        border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = NethrColors.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(NethrSpace.sm))
                        Text(
                            text = "Open App Info",
                            color = NethrColors.TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideStepLine(step: String, text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(NethrSpace.xs),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = step,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = NethrColors.AccentPrimary
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = NethrColors.TextPrimary
        )
    }
}
