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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WarningAmber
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
        shape = RoundedCornerShape(12.dp),
        color = NethrColors.Surface2,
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
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (accessibilityEnabledInSettings) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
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
                    text = "NethrLink Input Portal is turned on in Android Accessibility, but the service is not connected yet. Try toggling it off and back on in Accessibility Settings.",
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = NethrColors.AccentMagenta,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Shows \"Controlled by restricted setting\"?",
                        style = MaterialTheme.typography.labelLarge,
                        color = NethrColors.TextPrimary
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = NethrColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Android 13+ restricts Accessibility for sideloaded APKs until unlocked in App Info:",
                        style = MaterialTheme.typography.bodySmall,
                        color = NethrColors.TextSecondary
                    )
                    GuideStepLine(
                        step = "1.",
                        text = "Tap Open Accessibility → tap NethrLink Input Portal. If Android shows \"Controlled by restricted setting\", tap OK."
                    )
                    GuideStepLine(
                        step = "2.",
                        text = "Tap Open App Info below → tap ⋮ (top-right) → Allow restricted settings → confirm with your PIN or biometrics."
                    )
                    GuideStepLine(
                        step = "3.",
                        text = "Return to Accessibility and turn NethrLink Input Portal ON."
                    )
                    Text(
                        text = "Tip: The ⋮ menu in App Info only appears after you tap NethrLink Input Portal in Accessibility once.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NethrColors.TextMuted
                    )
                    Spacer(Modifier.height(2.dp))
                    OutlinedButton(
                        onClick = onOpenAppInfo,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            tint = NethrColors.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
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
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = step,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = NethrColors.AccentMagenta
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = NethrColors.TextPrimary
        )
    }
}
