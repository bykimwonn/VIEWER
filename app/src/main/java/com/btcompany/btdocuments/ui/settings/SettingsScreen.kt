@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.btcompany.btdocuments.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.btcompany.btdocuments.R
import com.btcompany.btdocuments.data.settings.OrientationLock
import com.btcompany.btdocuments.data.settings.ReaderTheme
import com.btcompany.btdocuments.ui.btViewModelFactory

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: SettingsViewModel = viewModel(factory = btViewModelFactory { app, _ -> SettingsViewModel(app) }),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    val snackbar = remember { SnackbarHostState() }
    var confirmClear by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear cache?") },
            text = { Text("Cached page renders and temporary files will be removed. Your documents and reading positions are untouched.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    vm.clearCache()
                }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            },
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { TopAppBar(title = { Text("Settings", style = MaterialTheme.typography.titleLarge) }) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            SectionHeader("Opening")

            SettingSwitch(
                title = "Open documents in View Mode by default",
                subtitle = "Read-only launch — edit buffers stay off until you tap the edit icon.",
                checked = settings.viewModeByDefault,
                onChange = vm::setViewModeByDefault,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            SectionHeader("Reading")

            SettingChips(
                title = "Reading theme",
                options = listOf(
                    ReaderTheme.DAY to "Day",
                    ReaderTheme.SEPAIA to "Sepia",
                    ReaderTheme.DARK to "Dark",
                    ReaderTheme.AMOLED to "AMOLED",
                ),
                selected = settings.readerTheme,
                onSelect = vm::setReaderTheme,
            )

            SettingSlider(
                title = "Font size",
                value = settings.fontSizeSp.toFloat(),
                range = 12f..34f,
                valueText = "${settings.fontSizeSp} sp",
                onChange = { vm.setFontSize(it.toInt()) },
            )

            SettingSlider(
                title = "Line spacing",
                value = settings.lineHeight,
                range = 1.0f..2.4f,
                valueText = String.format("%.2f×", settings.lineHeight),
                onChange = vm::setLineHeight,
            )

            SettingSlider(
                title = "Page margins",
                value = settings.marginDp.toFloat(),
                range = 0f..48f,
                valueText = "${settings.marginDp} dp",
                onChange = { vm.setMargin(it.toInt()) },
            )

            SettingSwitch(
                title = "Reflow text to screen width",
                subtitle = "Wrap documents cleanly with no horizontal scrolling.",
                checked = settings.reflow,
                onChange = vm::setReflow,
            )

            SettingSwitch(
                title = "Keep screen on while reading",
                subtitle = "",
                checked = settings.keepScreenOn,
                onChange = vm::setKeepScreenOn,
            )

            SettingChips(
                title = "Screen orientation",
                options = listOf(
                    OrientationLock.AUTO to "Auto",
                    OrientationLock.PORTRAIT to "Portrait",
                    OrientationLock.LANDSCAPE to "Landscape",
                ),
                selected = settings.orientationLock,
                onSelect = vm::setOrientationLock,
            )

            SettingSwitch(
                title = "Fullscreen reading mode",
                subtitle = "Hide status & navigation bars when a document opens.",
                checked = settings.keepFullscreen,
                onChange = vm::setFullscreen,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            SectionHeader("Storage")

            SettingAction(
                title = "Clear cache",
                subtitle = "Cached PDF renders & temp files · ${SettingsViewModel.formatBytes(state.cacheBytes)}",
                onClick = { confirmClear = true },
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            SectionHeader("About")

            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(
                    stringResourceAppName(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "Version 1.0.0",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "by Bongani Tshuma · BT Company",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "Zero ads · Zero trackers · No internet permission · Works fully offline. " +
                        "Documents are parsed with lightweight native and streaming XML readers — " +
                        "no heavy office engines bundled.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                )
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun stringResourceAppName(): String =
    androidx.compose.ui.res.stringResource(R.string.app_name)

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp),
    )
}

@Composable
private fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SettingAction(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            )
        }
    }
}

@Composable
private fun <T> SettingChips(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, label) ->
                FilterChip(
                    selected = selected == value,
                    onClick = { onSelect(value) },
                    label = { Text(label) },
                )
            }
        }
    }
}

@Composable
private fun SettingSlider(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onChange: (Float) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                valueText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
