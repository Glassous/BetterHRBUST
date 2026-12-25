package com.glassous.betterhrbust.feature.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.dialog.LiquidGlassAlertDialog
import com.glassous.glescompose.dialog.LocalLiquidGlassDialogDismiss
import com.glassous.betterhrbust.core.ui.components.MetricPill
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.betterhrbust.core.ui.components.TonalSurfaceCard
import com.glassous.betterhrbust.core.ui.components.defaultTonalCardColor
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.glassous.betterhrbust.core.ui.theme.AppShapes

internal data class OpenSourceLibrary(
    val name: String,
    val coordinates: String,
    val version: String,
    val license: String,
    val url: String,
    val description: String
)

internal object BetterHrbustLicenses {
    const val REPO_URL = "https://github.com/Glassous/BetterHRBUST"
    const val LICENSE_URL = "https://github.com/Glassous/BetterHRBUST/blob/main/LICENSE"
    const val COPYRIGHT = "Copyright (c) 2026 Glassous"
    const val DISCLAIMER = "BetterHRBUST 为哈尔滨理工大学教务在线的开源第三方客户端，与学校官方无隶属关系；所有账号凭证、课表与成绩数据仅保存在用户本地。"

    const val MIT_LICENSE_TEXT = """MIT License

Copyright (c) 2026 Glassous

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE."""

    val libraries: List<OpenSourceLibrary> = listOf(
        OpenSourceLibrary(
            name = "Hrbust-Auto-Eva",
            coordinates = "Leisurelybear/Hrbust-Auto-Eva",
            version = "1.8",
            license = "MIT",
            url = "https://github.com/Leisurelybear/Hrbust-Auto-Eva",
            description = "感谢 Leisurelybear 提供教务问卷预填与自动评教的实现参考。"
        ),
        OpenSourceLibrary(
            name = "Jetpack Compose & Material 3",
            coordinates = "androidx.compose.material3:material3",
            version = "1.5.0-rc01 (BOM 2026.09.00)",
            license = "Apache-2.0",
            url = "https://developer.android.com/jetpack/compose",
            description = "Android 声明式 UI 框架与 Material Design 3 Expressive 组件库。"
        ),
        OpenSourceLibrary(
            name = "AndroidX Core / Activity / Lifecycle",
            coordinates = "androidx.core:core-ktx · androidx.activity:activity-compose · androidx.lifecycle:*",
            version = "1.18.0 / 1.13.0 / 2.11.0",
            license = "Apache-2.0",
            url = "https://developer.android.com/jetpack/androidx",
            description = "AndroidX 核心扩展、Compose Activity 宿主与生命周期管理。"
        ),
        OpenSourceLibrary(
            name = "AndroidX Navigation & Adaptive",
            coordinates = "androidx.navigation:navigation-compose · androidx.compose.material3.adaptive:*",
            version = "2.10.2 / 1.1.0",
            license = "Apache-2.0",
            url = "https://developer.android.com/jetpack/androidx/releases/navigation",
            description = "多端自适应布局与 Compose 页面导航框架。"
        ),
        OpenSourceLibrary(
            name = "AndroidX Room & DataStore",
            coordinates = "androidx.room:room-runtime · androidx.datastore:datastore-preferences",
            version = "2.8.5 / 1.1.2",
            license = "Apache-2.0",
            url = "https://developer.android.com/training/data-storage/room",
            description = "本地 SQLite 结构化缓存与 Preferences 持久化存储。"
        ),
        OpenSourceLibrary(
            name = "AndroidX Glance AppWidget",
            coordinates = "androidx.glance:glance-appwidget",
            version = "1.2.0",
            license = "Apache-2.0",
            url = "https://developer.android.com/jetpack/androidx/releases/glance",
            description = "桌面课表小部件声明式构建框架。"
        ),
        OpenSourceLibrary(
            name = "Kotlin & KotlinX Coroutines / Serialization",
            coordinates = "org.jetbrains.kotlinx:kotlinx-coroutines-android · kotlinx-serialization-json",
            version = "1.9.0 / 1.7.3",
            license = "Apache-2.0",
            url = "https://github.com/Kotlin/kotlinx.coroutines",
            description = "Kotlin 异步协程调度与 JSON 序列化。"
        ),
        OpenSourceLibrary(
            name = "OkHttp",
            coordinates = "com.squareup.okhttp3:okhttp",
            version = "4.12.0",
            license = "Apache-2.0",
            url = "https://square.github.io/okhttp/",
            description = "教务在线会话与网络请求客户端。"
        ),
        OpenSourceLibrary(
            name = "jsoup",
            coordinates = "org.jsoup:jsoup",
            version = "1.18.3",
            license = "MIT",
            url = "https://jsoup.org/",
            description = "教务系统 HTML 页面解析与数据提取库。"
        ),
        OpenSourceLibrary(
            name = "AndroidLiquidGlass (Backdrop)",
            coordinates = "io.github.kyant0:backdrop",
            version = "2.0.2",
            license = "Apache-2.0",
            url = "https://github.com/Kyant0/AndroidLiquidGlass",
            description = "第三方液态玻璃库，提供实时背景模糊、折射与液态玻璃容器渲染能力。"
        )
    )

    fun licenseSummary(license: String): String = when (license) {
        "MIT" -> "MIT License：允许自由使用、复制、修改与分发，需保留原作者版权及许可声明。"
        "Apache-2.0" -> "Apache License 2.0：允许商业使用、修改与分发，授予专利许可，需保留版权及变更声明。"
        else -> "遵循对应开源项目仓库中声明的许可协议。"
    }
}

/**
 * 开源清单与许可声明独立页面：
 * 上半部分展示 BetterHRBUST 本项目的 MIT 许可声明与开源仓库入口，
 * 下半部分展示 Android 端使用的第三方开源组件与液态玻璃库清单。
 */
@Composable
fun OpenSourceLicensesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val surfaceCardColor = defaultTonalCardColor()
    var selectedLib by remember { mutableStateOf<OpenSourceLibrary?>(null) }
    var contributorState by remember { mutableStateOf<ContributorsUiState>(ContributorsUiState.Loading) }
    var contributorsRetry by remember { mutableIntStateOf(0) }
    LaunchedEffect(contributorsRetry) {
        contributorState = ContributorsUiState.Loading
        contributorState = try {
            val result = ContributorRepository(context).load()
            if (result.contributors.isEmpty()) ContributorsUiState.Empty
            else ContributorsUiState.Loaded(
                contributors = result.contributors,
                stale = result.fromCache && result.stale
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ContributorsUiState.Error
        }
    }

    PageBackdropBox(
        modifier = modifier.fillMaxSize(),
        topBar = { FixedPageTopBar(title = "开源清单与许可声明", onBack = onBack) }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(
                top = pageTopBarTopPadding(),
                bottom = LocalBottomContentInset.current + 32.dp
            )
        ) {
            // 上半部分：本项目开源许可声明
            item {
                LicenseSectionLabel("本项目许可声明")
            }
            item {
                TonalSurfaceCard(
                    shape = AppShapes.Card,
                    containerColor = surfaceCardColor,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "BetterHRBUST",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = BetterHrbustLicenses.COPYRIGHT,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            MetricPill(
                                text = "MIT License",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }

                        Text(
                            text = BetterHrbustLicenses.DISCLAIMER,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Surface(
                            shape = AppShapes.InnerCard,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = BetterHrbustLicenses.MIT_LICENSE_TEXT,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 16.sp
                                ),
                                modifier = Modifier.padding(14.dp)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { openExternalUrlSafe(context, BetterHrbustLicenses.REPO_URL) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("GitHub 仓库", fontSize = 13.sp)
                            }
                            OutlinedButton(
                                onClick = { openExternalUrlSafe(context, BetterHrbustLicenses.LICENSE_URL) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("查看 LICENSE", fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            // 贡献者：实时抓取 GitHub Contributors（独立分组，与第三方依赖区分）
            item {
                Spacer(modifier = Modifier.height(4.dp))
                LicenseSectionLabel("Contributors 贡献者")
            }
            item {
                ContributorsCard(
                    state = contributorState,
                    surfaceCardColor = surfaceCardColor,
                    onRetry = { contributorsRetry += 1 },
                    onOpenProfile = { login -> openExternalUrlSafe(context, "https://github.com/$login") }
                )
            }

            // 下半部分：第三方开源清单
            item {
                Spacer(modifier = Modifier.height(4.dp))
                LicenseSectionLabel("第三方开源清单 (${BetterHrbustLicenses.libraries.size})")
            }

            items(BetterHrbustLicenses.libraries, key = { it.coordinates }) { lib ->
                Surface(
                    shape = AppShapes.Card,
                    color = surfaceCardColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AppShapes.Card)
                        .clickable { selectedLib = lib }
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = lib.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            MetricPill(
                                text = lib.license,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Text(
                            text = "${lib.coordinates} · ${lib.version}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = lib.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    selectedLib?.let { lib ->
        LiquidGlassAlertDialog(
            onDismissRequest = { selectedLib = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text(lib.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${lib.coordinates}\n版本：${lib.version} · 协议：${lib.license}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = lib.description,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = BetterHrbustLicenses.licenseSummary(lib.license),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = LocalLiquidGlassDialogDismiss.current) {
                    Text("关闭")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        val url = lib.url
                        selectedLib = null
                        openExternalUrlSafe(context, url)
                    }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("访问主页")
                }
            }
        )
    }
}

private sealed interface ContributorsUiState {
    data object Loading : ContributorsUiState
    data class Loaded(val contributors: List<Contributor>, val stale: Boolean) : ContributorsUiState
    data object Error : ContributorsUiState
    data object Empty : ContributorsUiState
}

@Composable
private fun ContributorsCard(
    state: ContributorsUiState,
    surfaceCardColor: androidx.compose.ui.graphics.Color,
    onRetry: () -> Unit,
    onOpenProfile: (String) -> Unit
) {
    TonalSurfaceCard(
        shape = AppShapes.Card,
        containerColor = surfaceCardColor,
        contentPadding = PaddingValues(14.dp)
    ) {
        when (state) {
            ContributorsUiState.Loading -> ContributorsSkeleton()
            ContributorsUiState.Error -> Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "暂时无法加载",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "请检查网络连接后重试",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onRetry,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("重试", fontSize = 13.sp)
                }
            }
            ContributorsUiState.Empty -> Text(
                text = "暂无贡献者",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp)
            )
            is ContributorsUiState.Loaded -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.stale) {
                    Text(
                        text = "当前展示本地缓存，网络暂不可用",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ContributorsGrid(state.contributors, onOpenProfile)
            }
        }
    }
}

@Composable
private fun ContributorsSkeleton() {
    val transition = rememberInfiniteTransition(label = "contributorSkeleton")
    val pulse by transition.animateFloat(
        initialValue = 0.42f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "contributorSkeletonPulse"
    )
    Column(
        modifier = Modifier.alpha(pulse),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(3) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.45f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.28f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    )
                }
            }
        }
    }
}

@Composable
private fun ContributorsGrid(
    contributors: List<Contributor>,
    onOpenProfile: (String) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth >= 720.dp -> 4
            maxWidth >= 480.dp -> 3
            else -> 2
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            contributors.chunked(columns).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { contributor ->
                        ContributorCell(
                            contributor = contributor,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenProfile(contributor.login) }
                        )
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ContributorCell(
    contributor: Contributor,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(AppShapes.InnerCard)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ContributorAvatar(
            login = contributor.login,
            avatarUrl = contributor.avatarUrl,
            size = 48.dp
        )
        Text(
            text = contributor.login,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${contributor.contributions} 次贡献",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun LicenseSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

private fun openExternalUrlSafe(context: Context, url: String) {
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "未找到可用的浏览器应用", Toast.LENGTH_SHORT).show()
    }
}
