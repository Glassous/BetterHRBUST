package com.glassous.betterhrbust.core.i18n

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import kotlinx.coroutines.launch

/**
 * Reusable language selector dropdown displaying all [AppLanguage.entries]
 * in the active language (`跟随系统` or `System Default`, `简体中文`, `English`).
 *
 * Designed to scale cleanly when additional languages are added later.
 * Switching immediately persists the choice and refreshes widgets, notifications,
 * and Wear OS sync via [AppLocale.applyAndRefreshAll].
 */
@Composable
fun AppLanguagePickerChip(
    modifier: Modifier = Modifier,
    onLanguageSelected: ((AppLanguage) -> Unit)? = null
) {
    val context = LocalContext.current
    val currentLanguage = LocalAppLanguage.current
    val prefsManager = remember { BetterHrbustApp.instance.preferencesManager }
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }

    val shortLabel = when (currentLanguage) {
        AppLanguage.SYSTEM -> L("跟随系统", "Auto")
        AppLanguage.ZH_CN -> "中文"
        AppLanguage.EN -> "EN"
    }

    Box(modifier = modifier) {
        Surface(
            onClick = { expanded = true },
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
            tonalElevation = 1.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Language,
                    contentDescription = L("切换语言", "Switch language"),
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = shortLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }
        AppLanguageDropdownMenu(
            expanded = expanded,
            currentLanguage = currentLanguage,
            onDismiss = { expanded = false },
            onSelect = { language ->
                expanded = false
                if (language != currentLanguage) {
                    scope.launch {
                        AppLocale.applyAndRefreshAll(context, prefsManager, language)
                    }
                    onLanguageSelected?.invoke(language)
                }
            }
        )
    }
}

/**
 * Full-width settings row variant for `MineScreen` that opens the same
 * selectable dropdown menu containing every supported [AppLanguage].
 */
@Composable
fun AppLanguagePickerRow(
    modifier: Modifier = Modifier,
    onLanguageSelected: ((AppLanguage) -> Unit)? = null
) {
    val context = LocalContext.current
    val currentLanguage = LocalAppLanguage.current
    val prefsManager = remember { BetterHrbustApp.instance.preferencesManager }
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Language,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = L("语言", "Language"),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = languageDisplayLabel(currentLanguage),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = when (currentLanguage) {
                    AppLanguage.SYSTEM -> L("系统", "System")
                    AppLanguage.ZH_CN -> "中文"
                    AppLanguage.EN -> "EN"
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
        AppLanguageDropdownMenu(
            expanded = expanded,
            currentLanguage = currentLanguage,
            onDismiss = { expanded = false },
            onSelect = { language ->
                expanded = false
                if (language != currentLanguage) {
                    scope.launch {
                        AppLocale.applyAndRefreshAll(context, prefsManager, language)
                    }
                    onLanguageSelected?.invoke(language)
                }
            }
        )
    }
}

@Composable
fun languageDisplayLabel(language: AppLanguage): String = when (language) {
    AppLanguage.SYSTEM -> L("跟随系统", "System Default")
    AppLanguage.ZH_CN -> "简体中文"
    AppLanguage.EN -> "English"
}

@Composable
private fun AppLanguageDropdownMenu(
    expanded: Boolean,
    currentLanguage: AppLanguage,
    onDismiss: () -> Unit,
    onSelect: (AppLanguage) -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        AppLanguage.entries.forEach { language ->
            val selected = language == currentLanguage
            DropdownMenuItem(
                text = {
                    Text(
                        text = languageDisplayLabel(language),
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                },
                trailingIcon = if (selected) {
                    {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    null
                },
                onClick = { onSelect(language) }
            )
        }
    }
}
