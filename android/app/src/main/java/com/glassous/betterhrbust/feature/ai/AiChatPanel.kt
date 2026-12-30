@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.glassous.betterhrbust.feature.ai

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.feature.settings.AssistantAvatar
import com.glassous.betterhrbust.feature.settings.AssistantAvatarContent
import com.glassous.betterhrbust.feature.settings.AssistantAvatarEditorSheet
import com.glassous.betterhrbust.feature.settings.AssistantNameEditorDialog
import com.glassous.betterhrbust.feature.settings.DEFAULT_ASSISTANT_NAME
import com.glassous.betterhrbust.feature.settings.LocalAssistantAvatar
import com.glassous.glescompose.glass.LiquidGlassSegmentedControl
import com.glassous.glescompose.glass.LocalPageContentBackdrop
import com.glassous.glescompose.glass.rememberSolidColorBackdrop
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.glescompose.navigation.LocalSharedTransitionScope
import com.glassous.glescompose.panel.ChatPanelMotion
import com.glassous.glescompose.panel.ChatPanelOverlay
import com.glassous.glescompose.panel.ChatProfileHeader
import com.glassous.glescompose.panel.chatPanelBackdrop
import com.glassous.glescompose.panel.rememberChatPanelMotion
import com.glassous.glescompose.topbar.GlesTopBarDefaults
import com.glassous.glescompose.topbar.GlassTopBarIconButton
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.launch

private val AssistantAvatarSize = 88.dp

private enum class PanelPage(val label: String) {
    History("历史记录"), Settings("设置")
}

@Composable
internal fun AiChatPanelLayout(
    vm: AiAssistantViewModel,
    backdrop: Backdrop,
    onBack: () -> Unit,
    onNewChat: () -> Unit,
    onSelectSession: (String) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(topPadding: Dp, openSettings: () -> Unit, panelActive: Boolean) -> Unit
) {
    val sharedScope = checkNotNull(LocalSharedTransitionScope.current)
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val prefsManager = remember { BetterHrbustApp.instance.preferencesManager }
    val prefs by prefsManager.preferencesFlow.collectAsState(initial = prefsManager.latest)
    val assistantName = prefs?.assistantName?.takeIf { it.isNotBlank() } ?: DEFAULT_ASSISTANT_NAME
    val avatar = LocalAssistantAvatar.current
    val showAvatarFrame = avatar?.showBorder == true
    var open by remember { mutableStateOf(false) }
    var initialPage by remember { mutableStateOf(PanelPage.History) }
    var showAvatarEditor by remember { mutableStateOf(false) }
    var showNameEditor by remember { mutableStateOf(false) }
    var panelRequest by remember { mutableStateOf(0L) }
    val dismiss = {
        panelRequest++
        focus.clearFocus()
        open = false
    }
    val motion = rememberChatPanelMotion(open = open, onDismiss = dismiss)
    fun showPanel(page: PanelPage? = null) {
        focus.clearFocus()
        val request = ++panelRequest
        // History is a local list and remains available even when the API key was removed.
        if (page == PanelPage.History) {
            initialPage = page
            open = true
            return
        }
        scope.launch {
            val settings = vm.settingsForPanel()
            if (request != panelRequest) return@launch
            initialPage = page ?: if (!settings.apiKeyConfigured) PanelPage.Settings else PanelPage.History
            open = true
        }
    }

    val density = LocalDensity.current
    val topInset = LocalTopContentInset.current
    // 以原生头像、间距和昵称的首帧高度预留空间，随后采用实测值。展开时保留背后列表的位置。
    var headerHeight by remember(density) {
        mutableStateOf(AssistantAvatarSize + 18.dp + with(density) { 24.sp.toDp() })
    }
    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().chatPanelBackdrop(motion)) {
            content(topInset + headerHeight, { showPanel(PanelPage.Settings) }, open || motion.active)
            CompositionLocalProvider(LocalPageContentBackdrop provides backdrop) {
                AiAssistantTopBar(
                    motion = motion,
                    sharedScope = sharedScope,
                    assistantName = assistantName,
                    avatar = avatar,
                    showAvatarFrame = showAvatarFrame,
                    hasConversation = vm.messages.isNotEmpty(),
                    headerHeight = headerHeight,
                    onHeaderHeight = { headerHeight = it },
                    onBack = onBack,
                    onNewChat = onNewChat,
                    onOpenHistory = { showPanel(PanelPage.History) },
                    onOpen = { showPanel() }
                )
            }
        }
        motion.transition.AnimatedVisibility(
            visible = { it },
            enter = EnterTransition.None,
            exit = ExitTransition.None,
            modifier = Modifier.fillMaxSize()
        ) {
            ChatPanelOverlay(
                motion = motion,
                sharedTransitionScope = sharedScope,
                title = assistantName,
                showAvatarFrame = showAvatarFrame,
                onEditAvatar = { showAvatarEditor = true },
                onEditName = { showNameEditor = true },
                avatar = { avatarMod ->
                    Box(avatarMod) {
                        AssistantAvatarContent(avatar = avatar, modifier = Modifier.fillMaxSize())
                        // 面板完全展开且未折叠贴顶时显示轻巧相机角标，提示头像可点击更换
                        val badgeAlpha = ((motion.amount - 0.85f) / 0.15f).coerceIn(0f, 1f) *
                            (1f - (motion.collapse * 2.5f).coerceIn(0f, 1f))
                        if (badgeAlpha > 0.02f) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(if (showAvatarFrame) 6.dp else 2.dp)
                                    .size(26.dp)
                                    .graphicsLayer { alpha = badgeAlpha }
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PhotoCamera,
                                    contentDescription = "更换头像",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                },
                onDismiss = dismiss,
                backgroundBackdrop = backdrop
            ) {
                AiPanelPages(vm, initialPage, onSelectSession, onNewChat, dismiss)
            }
        }
        if (showAvatarEditor) {
            AssistantAvatarEditorSheet(
                currentAvatar = avatar,
                onDismiss = { showAvatarEditor = false }
            )
        }
        if (showNameEditor) {
            AssistantNameEditorDialog(
                currentName = assistantName,
                onDismiss = { showNameEditor = false },
                onSave = { newName ->
                    scope.launch { prefsManager.setAssistantName(newName) }
                }
            )
        }
    }
}

@Composable
private fun AiAssistantTopBar(
    motion: ChatPanelMotion,
    sharedScope: SharedTransitionScope,
    assistantName: String,
    avatar: AssistantAvatar?,
    showAvatarFrame: Boolean,
    hasConversation: Boolean,
    headerHeight: Dp,
    onHeaderHeight: (Dp) -> Unit,
    onBack: () -> Unit,
    onNewChat: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpen: () -> Unit
) {
    val background = MaterialTheme.colorScheme.background
    val density = LocalDensity.current
    val topInset = LocalTopContentInset.current
    val fade = remember(background) {
        Brush.verticalGradient(
            0f to background.copy(alpha = 0.88f),
            0.55f to background.copy(alpha = 0.72f),
            0.84f to background.copy(alpha = 0.36f),
            1f to background.copy(alpha = 0f)
        )
    }
    Box(Modifier.fillMaxWidth().height(topInset).background(background.copy(alpha = 0.88f)))
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = topInset), contentAlignment = Alignment.TopCenter) {
        val headerLayout = aiHistoryHeaderLayout(maxWidth.value, density.fontScale, hasConversation)
        Box(Modifier.fillMaxWidth().height(headerHeight).background(fade))
        ChatProfileHeader(
            motion = motion,
            sharedTransitionScope = sharedScope,
            title = assistantName,
            showAvatarFrame = showAvatarFrame,
            avatarSize = headerLayout.avatarWidthDp.dp,
            onOpen = onOpen,
            modifier = Modifier.widthIn(max = headerLayout.centerMaxWidthDp.dp).onSizeChanged {
                if (!motion.active && it.height > 0) onHeaderHeight(with(density) { it.height.toDp() })
            },
            avatar = { modifier -> AssistantAvatarContent(avatar = avatar, modifier = modifier) }
        )
        // 仅中间的头像和昵称向下延伸，两侧控件保持原顶栏的垂直位置。
        Box(Modifier.fillMaxWidth().height(GlesTopBarDefaults.PageTopBarHeight).padding(horizontal = 16.dp)) {
            GlassTopBarIconButton(onClick = onBack, size = 48.dp, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", modifier = Modifier.size(20.dp))
            }
            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassTopBarIconButton(onClick = onOpenHistory, size = 48.dp, modifier = Modifier) {
                    Icon(Icons.Default.History, contentDescription = "历史记录", modifier = Modifier.size(20.dp))
                }
                if (headerLayout.showStandaloneNewChat) {
                    GlassTopBarIconButton(onClick = onNewChat, size = 48.dp, modifier = Modifier) {
                        Icon(Icons.Default.Add, contentDescription = "新建对话", modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AiPanelPages(
    vm: AiAssistantViewModel,
    initialPage: PanelPage,
    onSelectSession: (String) -> Unit,
    onNewChat: () -> Unit,
    dismiss: () -> Unit
) {
    val options = remember { PanelPage.entries.map { it to it.label } }
    val pager = rememberPagerState(initialPage = initialPage.ordinal) { options.size }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    LaunchedEffect(initialPage) { if (pager.currentPage != initialPage.ordinal) pager.scrollToPage(initialPage.ordinal) }
    LaunchedEffect(pager.currentPage) {
        if (pager.currentPage == PanelPage.History.ordinal) focus.clearFocus()
    }
    // 面板内容本身会被录制给顶栏采样，内部玻璃控件使用独立底色，避免循环采样。
    val backdrop = rememberSolidColorBackdrop(MaterialTheme.colorScheme.background)
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val scrollBottomInset = (navBottom - imeBottom).coerceAtLeast(0.dp)
    CompositionLocalProvider(LocalPageContentBackdrop provides backdrop) {
        // 仅对软键盘做外层避让，系统导航栏通过内部滚动列表的底部留白实现真正的全屏沉浸。
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.ime)) {
            LiquidGlassSegmentedControl(
                options = options,
                selected = PanelPage.entries[pager.currentPage],
                onSelect = { page -> scope.launch { pager.animateScrollToPage(page.ordinal) } },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                itemDecoration = { Modifier.heightIn(min = 44.dp) }
            )
            HorizontalPager(
                state = pager,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                // 在本次面板展开期间保留未保存的表单输入，不持久化密钥草稿。
                beyondViewportPageCount = 1
            ) { index ->
                when (PanelPage.entries[index]) {
                    PanelPage.History -> AiHistoryContent(
                        sessions = vm.historySessions,
                        activeSessionId = vm.currentSessionId,
                        bottomInset = scrollBottomInset,
                        onSelectSession = {
                            onSelectSession(it)
                            dismiss()
                        },
                        onDeleteSession = vm::deleteHistorySession,
                        onNewChat = {
                            onNewChat()
                            dismiss()
                        }
                    )
                    PanelPage.Settings -> AiSettingsForm(
                        settings = vm.settings,
                        readApiKey = vm::readApiKey,
                        hasApiKey = vm::hasApiKey,
                        dismiss = dismiss,
                        onSave = vm::saveSettings,
                        bottomInset = 12.dp + scrollBottomInset
                    )
                }
            }
        }
    }
}
