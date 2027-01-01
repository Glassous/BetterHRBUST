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
    const val DISCLAIMER = "BetterHRBUST 为哈尔滨理工大学教务在线的第三方客户端（MITNC-1.1 源码可用许可），与学校官方无隶属关系；所有账号凭证、课表与成绩数据仅保存在用户本地。"

    const val MIT_LICENSE_TEXT = """MIT + No Capture License (MITNC-1.1)
SPDX-License-Identifier: LicenseRef-MITNC-1.1
Source-Available License (Not OSI Open Source)

Copyright (c) 2026 Glassous

Subject to the exclusions and conditions below (including Section 2(e)),
permission is hereby granted, free of charge, to any person or entity
other than an Excluded Party obtaining a copy of this software, source
code, research, prose, documentation, benchmarks, datasets, weights,
configurations, and associated files (the "Work"), to use, copy, modify,
merge, publish, distribute, sublicense, and/or sell the Work.

1. NOTICE, CMI, AND FLOW-DOWN. Every copy or substantial portion of the
Work must keep the above copyright notice, this entire license (including
Sections 1 and 2), the SPDX identifier, and any attribution or
rights-management identifier the author links to this license. Where
protected as copyright management information (17 U.S.C. § 1202(c)) or
electronic rights-management information, none of it may be removed or
altered in copying, scraping, ingestion, or distribution. "Covered
Artifact" means the Work, any substantial portion or direct modification
of it, and any dataset, synthetic training corpus, benchmark, or
fine-tuned weights incorporating or derived from it (not independent
third-party material or unrelated end-user apps in ordinary commerce).
Redistributed or sublicensed Covered Artifacts remain subject to this
license. Grants under this license to Excluded Parties are void.

2. NO CAPTURE EXCLUSION AND RESERVATION OF RIGHTS. This Section limits the
grant. All text and data mining rights are expressly reserved (including
EU Directive 2019/790 Art. 4(3) and equivalent laws worldwide) and
licensed only to non-Excluded parties, except as non-waivable law
requires. No copyright, patent, database, or other right is granted to an
Excluded Party, absent written terms with the copyright holder.
(a) Excluded Party. Any public or private entity whose Controlled Group
trains, post-trains, or commissions a general-purpose or foundation AI
model on publicly available third-party works (directly or via base models
or synthetic data) and, for that model, its family, or successors:
(i) Asymmetric Research Restriction: offers a public model that blocks or
materially degrades lawful scientific, software, defensive security, or
AI/ML research (including pretraining, architecture, tokenizer, optimizer,
or scaling) by policy, classifier, or capability cap, while keeping an
internal or privileged model free of that restriction or cap; or
(ii) Asymmetric VIP Gating: externally offers or deploys a general-purpose
frontier model or capability tier to an invitation-only, discretionarily
vetted, government-selected, or exclusive partner group, but withholds
substantially equivalent capabilities from the public on practically
obtainable, non-discriminatory published terms ("Public Terms").
"Controlled Group" means the entity, its predecessors, assignors,
successors and assigns, any entity controlling, controlled by, or under
common control with it (by majority voting ownership or power to direct
management or policies), and any coordinating joint venture or funded
proxy. Excluded Parties also include (A) officers, directors, employees,
contractors, and agents, solely while acting for such a Controlled Group;
and (B) any third-party cloud distributor, marketplace, or hosting
intermediary, solely while and to the extent it hosts, fine-tunes,
evaluates, operates, or commercially distributes a model or service whose
restriction or gating triggers Section 2(a)(i) or 2(a)(ii) for an Excluded
Party, or supplies it training or evaluation data (never its unrelated
products, open-source teams, or non-Excluded customer workloads).
(b) Safe Harbors. Conduct as to a model does not trigger Section 2(a) if
the Controlled Group (i) publicly releases unrestricted weights of the
uncapped or gated model (or a substantially equivalent one) for public use
and research. Nor is an entity excluded solely for: (ii) narrow safeguards
strictly against unlawful acts, CSAM, non-consensual intimate imagery,
CBRN weapons, or unauthorized active cyberattacks or malware, never as a
pretext for Section 2(a) conduct; (iii) mandatory sanctions, export
controls, or binding law; (iv) one non-commercial pre-release testing,
red-teaming, or rollout window of up to 90 consecutive days from earliest
external access across a model family, not reset by renaming or
relaunching, after which the model goes generally available, open-weight,
or is permanently withdrawn; (v) for Section 2(a)(ii) only, strictly
internal models, non-commercial academic peer-review checkpoints up to 180
days before publication, bespoke single-client vertical models trained
predominantly on that client's proprietary data, or narrow single-domain
defensive cyber or bio vetting programs, while the Controlled Group's
general-purpose frontier models stay available on Public Terms; or (vi)
Public Terms pricing, usage quotas, or objective capacity waitlists.
(c) Excluded Uses. All reservable rights are reserved against any Excluded
Party, and any crawler, pipeline, harness, model, or service run by or for
one, to access, copy, scrape, ingest, train, post-train, reinforce,
distill, evaluate, benchmark, generate synthetic data from, modify,
distribute, or use any Covered Artifact for any purpose ("Excluded Uses").
(d) No Pass-Through; Independent Users; Good Faith. No licensee or data
intermediary may sublicense, transfer, sell, curate, or knowingly supply a
Covered Artifact for use by an Excluded Party; mere public hosting is not
a breach. Notwithstanding any other provision of this license, an
independent non-Excluded licensee may send any Covered Artifact to any
third-party AI service for its own non-Excluded purposes, and that service
may only perform ephemeral session-scoped inference, transient prompt
caching, and legally required security and abuse logging strictly for that
licensee (transient tokenized caches need not retain notices). No right is
granted to that service, including via its terms of service, to retain it
beyond that scope or for any other Excluded Use. Non-Excluded licensees
are not in breach for good-faith dealings with a party not publicly
announced as an Excluded Party, absent actual knowledge or written notice.
(e) Status Flip, Exit Ramp, Termination, Severability. On becoming an
Excluded Party, an entity's rights end immediately and prospectively: no
rights in later versions and no new or continuing Excluded Use on any
copy, though its earlier compliant artifacts do not retroactively
infringe. It and every member of its Controlled Group, including
later-formed ones, stay excluded (within any Section 2(a)(A)-(B) limit)
until 30 consecutive days of publicly verifiable cure of all triggering
conduct (e.g., satisfying Section 2(b)(i)); a Section 2(a)(B) intermediary
is cured 30 consecutive days after ceasing the covered activity, or when
its principal completes its cure; prospective rights then resume
automatically, without excusing prior infringement or overriding an
uncured breach termination. Any breach of Section 1 or 2 ends the
breaching party's rights; a non-Excluded licensee curing an unintentional
breach within 30 days of written notice is reinstated. Compliant
downstream recipients are unaffected. If any term is unenforceable, the
rest survives and no right passes to any Excluded Party, as far as lawful.

3. DISCLAIMER. THE WORK IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF
MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN
NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM,
DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR
OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE WORK OR THE USE
OR OTHER DEALINGS IN THE WORK."""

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
                                text = "MITNC-1.1",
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
