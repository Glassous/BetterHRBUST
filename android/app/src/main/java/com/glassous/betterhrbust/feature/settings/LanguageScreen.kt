package com.glassous.betterhrbust.feature.settings

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.i18n.AppLanguage
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.i18n.L
import com.glassous.betterhrbust.core.i18n.LocalAppLanguage
import com.glassous.betterhrbust.core.i18n.languageDisplayLabel
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.betterhrbust.core.ui.theme.AppShapes
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import kotlinx.coroutines.launch

@Composable
internal fun LanguageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val currentLanguage = LocalAppLanguage.current
    val prefsManager = remember { BetterHrbustApp.instance.preferencesManager }
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val surfaceCardColor = defaultTonalCardColor()

    val detectedTag = remember {
        AppLocale.resolveLocale(AppLocale.PREF_SYSTEM, Resources.getSystem().configuration.locales)
    }
    val detectedLabel = if (detectedTag == AppLocale.EN) "English" else "简体中文"

    PageBackdropBox(
        modifier = Modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = L("语言", "Language"), onBack = onBack) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = pageTopBarTopPadding(), bottom = LocalBottomContentInset.current + 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TonalSurfaceCard(
                shape = AppShapes.Card,
                containerColor = surfaceCardColor,
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(
                    modifier = Modifier.selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    AppLanguage.entries.forEach { language ->
                        val active = language == currentLanguage
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(AppShapes.InnerCard)
                                .background(if (active) colors.secondaryContainer else Color.Transparent)
                                .selectable(
                                    selected = active,
                                    role = Role.RadioButton,
                                    onClick = {
                                        if (!active) {
                                            scope.launch {
                                                AppLocale.applyAndRefreshAll(context, prefsManager, language)
                                            }
                                        }
                                    }
                                )
                                .heightIn(min = 52.dp)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = languageDisplayLabel(language),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (active) colors.onSecondaryContainer else colors.onSurface
                                )
                                if (language == AppLanguage.SYSTEM) {
                                    Text(
                                        text = L("当前检测为：$detectedLabel", "Detected: $detectedLabel"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (active) colors.onSecondaryContainer else colors.onSurfaceVariant
                                    )
                                }
                            }
                            RadioButton(selected = active, onClick = null)
                        }
                    }
                }
            }

            Text(
                text = L(
                    "切换后将立即生效，并同步更新桌面小组件、上课提醒与手表端。",
                    "Changes apply immediately and sync to widgets, class alerts, and Wear OS."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}
