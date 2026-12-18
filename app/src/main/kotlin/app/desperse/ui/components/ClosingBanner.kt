package app.desperse.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.desperse.core.util.openInAppBrowser
import app.desperse.data.dto.response.ClosingInfo
import app.desperse.data.repository.PlatformConfig
import app.desperse.ui.theme.DesperseSpacing

/**
 * Effective platform config (feature flags + closing state), provided once at the app root.
 * Defaults to "everything enabled" so previews and tests behave like a normal platform.
 */
val LocalPlatformConfig = compositionLocalOf { PlatformConfig() }

@Composable
fun ProvidePlatformConfig(config: PlatformConfig, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPlatformConfig provides config, content = content)
}

/**
 * Slim "Desperse is closing" banner. Renders nothing when closing is inactive.
 * Dismissal is handled by the caller (per session).
 */
@Composable
fun ClosingBanner(
    closing: ClosingInfo?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (closing?.active != true) return
    val context = LocalContext.current

    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(
                start = DesperseSpacing.lg,
                top = DesperseSpacing.sm,
                bottom = DesperseSpacing.sm,
                end = DesperseSpacing.xs
            ),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = closing.title ?: "Desperse is closing",
                    style = MaterialTheme.typography.labelLarge
                )
                if (!closing.message.isNullOrBlank()) {
                    Text(
                        text = closing.message,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = DesperseSpacing.micro)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(DesperseSpacing.xs)) {
                    if (!closing.infoUrl.isNullOrBlank()) {
                        TextButton(onClick = { context.openInAppBrowser(closing.infoUrl) }) {
                            Text("Learn more")
                        }
                    }
                    if (!closing.exportUrl.isNullOrBlank()) {
                        TextButton(onClick = { context.openInAppBrowser(closing.exportUrl) }) {
                            Text("Export wallet")
                        }
                    }
                }
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                FaIcon(
                    icon = FaIcons.Xmark,
                    size = 14.dp,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    contentDescription = "Dismiss"
                )
            }
        }
    }
}
