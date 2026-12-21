@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.btcompany.btdocuments.ui.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.btcompany.btdocuments.data.settings.AppSettings
import com.btcompany.btdocuments.data.settings.OrientationLock
import com.btcompany.btdocuments.data.settings.ReaderTheme
import com.btcompany.btdocuments.ui.theme.ReaderColors

/**
 * Tap-the-center HUD: themes, typography, brightness, orientation, reflow,
 * fullscreen and (for PDFs) scroll mode + page jumper.
 */
@Composable
fun ReaderHud(
    visible: Boolean,
    colors: ReaderColors,
    settings: AppSettings,
    brightness: Float?,
    systemBrightness: Float,
    onBrightness: (Float?) -> Unit,
    onTheme: (ReaderTheme) -> Unit,
    onFontSize: (Int) -> Unit,
    onLineHeight: (Float) -> Unit,
    onMargin: (Int) -> Unit,
    onReflow: (Boolean) -> Unit,
    onOrientation: (OrientationLock) -> Unit,
    onFullscreen: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    pdfControls: Boolean = false,
    pdfVertical: Boolean = true,
    onPdfVertical: (Boolean) -> Unit = {},
    onGoToPage: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { it }),
        exit = slideOutVertically(targetOffsetY = { it }),
        modifier = modifier,
    ) {
        Surface(
            color = colors.surface.copy(alpha = 0.97f),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            shadowElevation = 12.dp,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Reading controls",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close", tint = colors.secondaryText)
                    }
                }

                // Themes
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ReaderTheme.DAY to "Day",
                        ReaderTheme.SEPAIA to "Sepia",
                        ReaderTheme.DARK to "Dark",
                        ReaderTheme.AMOLED to "AMOLED",
                    ).forEach { (theme, label) ->
                        FilterChip(
                            selected = settings.readerTheme == theme,
                            onClick = { onTheme(theme) },
                            label = { Text(label) },
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                HudSlider(
                    label = "Font size",
                    valueText = "${settings.fontSizeSp} sp",
                    value = settings.fontSizeSp.toFloat(),
                    range = 12f..34f,
                    colors = colors,
                    onChange = { onFontSize(it.toInt()) },
                )

                HudSlider(
                    label = "Line spacing",
                    valueText = String.format("%.2f×", settings.lineHeight),
                    value = settings.lineHeight,
                    range = 1.0f..2.4f,
                    colors = colors,
                    onChange = onLineHeight,
                )

                HudSlider(
                    label = "Margins",
                    valueText = "${settings.marginDp} dp",
                    value = settings.marginDp.toFloat(),
                    range = 0f..48f,
                    colors = colors,
                    onChange = { onMargin(it.toInt()) },
                )

                // Brightness with reset-to-system
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Brightness",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.text,
                        modifier = Modifier.width(96.dp),
                    )
                    Slider(
                        value = brightness ?: systemBrightness,
                        onValueChange = { onBrightness(it) },
                        valueRange = 0.05f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.accent,
                            activeTrackColor = colors.accent,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { onBrightness(null) },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            Icons.Outlined.BrightnessAuto,
                            contentDescription = "Reset to system brightness",
                            tint = if (brightness == null) colors.accent else colors.secondaryText,
                        )
                    }
                }

                // Orientation lock
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Orientation",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.text,
                        modifier = Modifier.width(96.dp),
                    )
                    listOf(
                        OrientationLock.AUTO to "Auto",
                        OrientationLock.PORTRAIT to "Portrait",
                        OrientationLock.LANDSCAPE to "Landscape",
                    ).forEach { (lock, label) ->
                        FilterChip(
                            selected = settings.orientationLock == lock,
                            onClick = { onOrientation(lock) },
                            label = { Text(label) },
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Toggles row
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    HudToggle(
                        label = "Reflow",
                        checked = settings.reflow,
                        onCheckedChange = onReflow,
                        colors = colors,
                        modifier = Modifier.weight(1f),
                    )
                    HudToggle(
                        label = "Fullscreen",
                        checked = settings.keepFullscreen,
                        onCheckedChange = onFullscreen,
                        colors = colors,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (pdfControls) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        HudToggle(
                            label = "Vertical scroll",
                            checked = pdfVertical,
                            onCheckedChange = onPdfVertical,
                            colors = colors,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onGoToPage) {
                            Text("Go to page", color = colors.accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun HudSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    colors: ReaderColors,
    onChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.text,
            modifier = Modifier.width(96.dp),
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
            ),
            modifier = Modifier.weight(1f),
        )
        Text(
            valueText,
            style = MaterialTheme.typography.labelMedium,
            color = colors.secondaryText,
            modifier = Modifier.width(56.dp),
        )
    }
}

@Composable
private fun HudToggle(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    colors: ReaderColors,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.text,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = colors.accent,
                checkedThumbColor = colors.background,
            ),
        )
    }
}
