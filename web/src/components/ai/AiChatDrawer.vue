<template>
  <!-- 宽屏（xl+）：推挤式面板，作为布局的右侧列存在，打开时压缩主区域而非覆盖其上；
       中窄屏（md–xl）：带遮罩的覆盖式侧栏；
       手机（<md）：底部抽屉，顶部把手可拖动调整高度 / 下拉关闭。
       宽度与高度动画统一放在外层，内层铺满外层，过渡期间内容不会重排抖动。 -->
  <div
    v-if="open"
    class="fixed inset-0 z-30 bg-[var(--md-sys-color-scrim)] backdrop-blur-[1px] xl:hidden"
    @click="close"
  />
  <div
    class="fixed inset-x-0 bottom-0 z-40 min-h-0 min-w-0 overflow-hidden rounded-t-[var(--md-sys-shape-corner-extra-large)] shadow-[var(--md-sys-elevation-level3)] transition-[width,height] duration-300 ease-out motion-reduce:transition-none md:max-xl:left-auto md:max-xl:right-0 md:max-xl:top-0 md:max-xl:bottom-0 md:max-xl:rounded-t-none md:max-xl:rounded-l-[var(--md-sys-shape-corner-extra-large-increased)] xl:static xl:inset-auto xl:h-full xl:shrink-0 xl:overflow-hidden xl:rounded-none xl:shadow-none"
    :class="[
      open ? 'w-full md:max-xl:w-[400px] xl:w-[440px]' : 'w-full md:max-xl:w-0 xl:w-0 [contain:paint]',
      open ? '' : 'max-md:shadow-none'
    ]"
    :style="sheetStyle"
    :inert="open ? null : ''"
    :aria-hidden="open ? 'false' : 'true'"
  >
    <aside
      class="w-full h-full min-h-0 flex flex-col bg-[var(--md-sys-color-surface-container-low)] transition-opacity duration-200 ease-out motion-reduce:transition-none"
      :class="open ? 'opacity-100' : 'opacity-0'"
      role="complementary"
      :aria-label="t('ai.drawerAria')"
    >
          <!-- 手机端拖动把手 -->
          <div
            class="md:hidden flex h-6 shrink-0 items-center justify-center touch-none select-none"
            :class="draggingSheet ? 'cursor-grabbing' : 'cursor-grab'"
            aria-hidden="true"
            @pointerdown.prevent="startSheetDrag"
            @pointermove.prevent="moveSheetDrag"
            @pointerup="endSheetDrag"
            @pointercancel="endSheetDrag"
          >
            <span class="h-1 w-8 rounded-full bg-[var(--md-sys-color-on-surface-variant)]/40" />
          </div>

          <!-- 头部 -->
          <div class="px-4 pt-2 md:pt-4 pb-3 border-b border-[var(--app-color-outline-hairline)] flex items-center justify-between gap-2.5 bg-[var(--md-sys-color-surface-container-low)]">
            <div class="flex items-center gap-2.5 min-w-0">
              <div class="relative w-9 h-9 rounded-full overflow-hidden shrink-0 ring-1 ring-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-high)]">
                <img :src="aiCopilotUrl" :alt="t('ai.assistantName')" class="w-full h-full object-cover" />
              </div>
              <div class="min-w-0">
                <h3 class="text-[15px] font-semibold text-[var(--md-sys-color-on-surface)] tracking-tight truncate leading-tight">
                  BetterHRBUST AI
                </h3>
                <p class="text-[11.5px] text-[var(--app-color-on-surface-muted)] mt-0.5 flex items-center gap-1.5 truncate">
                  <span
                    class="w-1.5 h-1.5 rounded-full shrink-0"
                    :class="
                      streaming
                        ? 'bg-[var(--md-sys-color-primary)] animate-pulse'
                        : ready
                          ? 'bg-[var(--app-color-success)]'
                          : 'bg-[var(--app-color-on-surface-muted)]/50'
                    "
                  />
                  <span class="truncate">
                    <template v-if="streaming">{{ round ? t('ai.thinkingRound', { round }) : t('ai.thinkingShort') }}</template>
                    <template v-else-if="ready">{{ t('ai.ready', { provider }) }}</template>
                    <template v-else>{{ t('ai.notConfigured') }}</template>
                  </span>
                </p>
              </div>
            </div>
            <div class="flex items-center gap-1 shrink-0">
              <button
                type="button"
                :title="t('ai.newChatTitle')"
                class="inline-flex items-center gap-1 px-2.5 h-8 rounded-full text-[12px] font-medium text-[var(--md-sys-color-on-surface-variant)] hover:text-[var(--md-sys-color-on-surface)] hover:bg-[var(--md-sys-color-surface-container-high)] cursor-pointer transition-colors"
                @click="onNewSession"
              >
                <Icon name="plus" customClass="w-3.5 h-3.5" />
                <span>{{ t('ai.newChat') }}</span>
              </button>
              <button
                type="button"
                :title="t('ai.history')"
                :class="[
                  'inline-flex items-center gap-1 px-2.5 h-8 rounded-full text-[12px] font-medium cursor-pointer transition-colors',
                  showHistory
                    ? 'bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)]'
                    : 'text-[var(--md-sys-color-on-surface-variant)] hover:text-[var(--md-sys-color-on-surface)] hover:bg-[var(--md-sys-color-surface-container-high)]'
                ]"
                @click="showHistory = !showHistory"
              >
                <Icon name="clock" customClass="w-3.5 h-3.5" />
                <span>{{ sessions.length || 0 }}</span>
              </button>
              <UiIconButton
                variant="standard"
                size="xsmall"
                :aria-label="t('ai.aiSettings')"
                :title="t('ai.aiSettings')"
                @click="openSettings"
              >
                <Icon name="settings" customClass="w-4 h-4" />
              </UiIconButton>
              <UiIconButton
                variant="standard"
                size="xsmall"
                :aria-label="t('ai.closeChat')"
                @click="close"
              >
                <Icon name="x" customClass="w-4 h-4" />
              </UiIconButton>
            </div>
          </div>

          <!-- 历史会话列表 -->
          <div
            v-if="showHistory"
            class="mx-4 mt-3 rounded-[var(--md-sys-shape-corner-extra-large)] bg-[var(--app-color-card-surface)] p-2.5 space-y-1 max-h-60 overflow-y-auto border border-[var(--app-color-outline-hairline)] shadow-[var(--md-sys-elevation-level3)]"
          >
            <div class="flex items-center justify-between px-2 py-1">
              <span class="text-[12px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('ai.history') }}</span>
              <span class="text-[11px] text-[var(--app-color-on-surface-muted)]">{{ t('ai.historyLimit') }}</span>
            </div>
            <p v-if="!sessions.length" class="text-[12px] text-[var(--app-color-on-surface-muted)] px-2 py-3 text-center">
              {{ t('ai.noHistory') }}
            </p>
            <div
              v-for="item in sessions"
              :key="item.id"
              :class="[
                'group flex items-center justify-between gap-2 px-3 py-2 rounded-[var(--md-sys-shape-corner-large)] cursor-pointer transition-colors',
                item.id === activeSessionId
                  ? 'bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)] font-medium'
                  : 'hover:bg-[var(--md-sys-color-surface-container)] text-[var(--md-sys-color-on-surface)]'
              ]"
              @click="onSelectSession(item.id)"
            >
              <div class="min-w-0 flex-1">
                <div class="text-[12.5px] truncate">{{ item.title }}</div>
                <div class="text-[11px] opacity-65 mt-0.5">{{ formatSessionTime(item.updatedAt) }}</div>
              </div>
              <button
                type="button"
                :aria-label="t('ai.deleteSession')"
                class="w-6 h-6 rounded-full flex items-center justify-center opacity-70 group-hover:opacity-100 text-[var(--app-color-on-surface-muted)] hover:text-[var(--app-color-danger)] hover:bg-[var(--app-color-danger-container)] shrink-0 cursor-pointer transition-all"
                @click.stop="deleteSession(item.id)"
              >
                <Icon name="trash" customClass="w-3.5 h-3.5" />
              </button>
            </div>
          </div>

          <!-- 消息区 -->
          <div ref="scrollRef" v-overlay-scroll class="flex-1 min-h-0 overflow-y-auto px-4 py-4 space-y-4">
            <!-- 未就绪引导 -->
            <div
              v-if="!ready"
              class="rounded-[var(--md-sys-shape-corner-extra-large)] bg-[var(--app-color-card-surface)] border border-[var(--app-color-outline-hairline)] p-5 space-y-4 shadow-sm"
            >
              <div class="flex items-center gap-3">
                <img :src="aiCopilotUrl" :alt="t('ai.assistantName')" class="w-11 h-11 rounded-2xl object-cover shrink-0" />
                <div>
                  <p class="text-[14px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('ai.setupTitle') }}</p>
                  <p class="text-[12px] text-[var(--app-color-on-surface-muted)] mt-0.5">{{ readiness.reason }}</p>
                </div>
              </div>
              <ol class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] space-y-2 list-decimal pl-4 leading-relaxed">
                <li>{{ t('ai.setupStep1') }}</li>
                <li>{{ t('ai.setupStep2') }}</li>
                <li>{{ t('ai.setupStep3') }}</li>
              </ol>
              <div class="flex flex-wrap gap-1.5 text-[11.5px] text-[var(--app-color-on-surface-muted)]">
                <span class="px-2.5 py-1 rounded-full bg-[var(--md-sys-color-surface-container)]">DeepSeek · api.deepseek.com/v1</span>
                <span class="px-2.5 py-1 rounded-full bg-[var(--md-sys-color-surface-container)]">Ollama · 127.0.0.1:11434/v1</span>
              </div>
              <UiButton variant="primary" size="sm" @click="openSettings">{{ t('ai.goSettings') }}</UiButton>
            </div>

            <!-- 空态欢迎页 -->
            <div v-else-if="entries.length === 0" class="py-2 space-y-5">
              <div class="flex flex-col items-center text-center px-2 pt-3 space-y-2.5">
                <div class="w-14 h-14 rounded-2xl overflow-hidden ring-4 ring-[var(--md-sys-color-primary-container)]/60 shadow-sm">
                  <img :src="aiCopilotUrl" :alt="t('ai.assistantName')" class="w-full h-full object-cover" />
                </div>
                <div class="space-y-1">
                  <h4 class="text-[15px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('ai.welcomeTitle') }}</h4>
                  <p class="text-[12.5px] text-[var(--app-color-on-surface-muted)] leading-relaxed max-w-[300px]">
                    {{ t('ai.welcomeDesc') }}
                  </p>
                </div>
              </div>

              <div class="grid grid-cols-1 gap-2">
                <button
                  v-for="sample in sampleCards"
                  :key="sample.prompt"
                  type="button"
                  class="group flex items-center gap-3 w-full text-left px-3.5 py-2.5 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--app-color-card-surface)] hover:bg-[var(--md-sys-color-surface-container)] border border-[var(--app-color-outline-hairline)] hover:border-[var(--md-sys-color-primary)]/35 cursor-pointer transition-all duration-150 active:scale-[0.99]"
                  @click="fill(sample.prompt)"
                >
                  <span class="w-8 h-8 rounded-[var(--md-sys-shape-corner-medium)] bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)] flex items-center justify-center shrink-0">
                    <Icon :name="sample.icon" customClass="w-4 h-4" />
                  </span>
                  <div class="min-w-0 flex-1">
                    <div class="text-[13px] font-medium text-[var(--md-sys-color-on-surface)] truncate">{{ sample.prompt }}</div>
                    <div class="text-[11px] text-[var(--app-color-on-surface-muted)] truncate">{{ sample.hint }}</div>
                  </div>
                  <Icon name="chevron-right" customClass="w-3.5 h-3.5 text-[var(--app-color-on-surface-muted)] opacity-0 group-hover:opacity-100 transition-opacity shrink-0" />
                </button>
              </div>
            </div>

            <!-- 消息列表 -->
            <template v-for="entry in entries" :key="entry.id">
              <div v-if="entry.role === 'user'" class="flex justify-end">
                <div
                  class="max-w-[85%] rounded-[20px] rounded-br-[6px] px-4 py-2.5 bg-[var(--md-sys-color-primary)] text-[13.5px] leading-relaxed text-[var(--md-sys-color-on-primary)] whitespace-pre-wrap break-words space-y-2 shadow-sm"
                >
                  <img
                    v-if="entry.imagePreview"
                    :src="entry.imagePreview"
                    :alt="t('ai.attachedImage')"
                    class="max-h-44 rounded-[var(--md-sys-shape-corner-medium)] object-contain bg-black/10"
                  />
                  <span v-else-if="entry.hadImage" class="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-white/15 text-[11px]">
                    {{ t('ai.attachedImage') }}
                  </span>
                  <div>{{ entry.text }}</div>
                </div>
              </div>

              <div
                v-else-if="entry.role === 'proposal' && entry.proposal"
                class="rounded-[var(--md-sys-shape-corner-extra-large)] bg-[var(--app-color-card-surface)] border border-[var(--md-sys-color-primary)]/30 p-4 space-y-3 shadow-sm"
              >
                <div class="flex items-start justify-between gap-2.5">
                  <div class="flex items-start gap-2.5 min-w-0">
                    <span class="w-8 h-8 rounded-[var(--md-sys-shape-corner-medium)] bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)] flex items-center justify-center shrink-0 mt-0.5">
                      <Icon name="calendar" customClass="w-4 h-4" />
                    </span>
                    <div class="min-w-0">
                      <div class="text-[13.5px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ entry.proposal.title }}</div>
                      <div class="text-[12px] text-[var(--md-sys-color-on-surface-variant)] mt-0.5 leading-relaxed">{{ entry.proposal.summary }}</div>
                    </div>
                  </div>
                  <span
                    v-if="entry.proposal.status === 'applied'"
                    class="px-2.5 py-1 rounded-full text-[11px] font-medium bg-[var(--app-color-success-container)] text-[var(--app-color-success)] shrink-0"
                  >
                    {{ t('ai.proposalApplied') }}
                  </span>
                  <span
                    v-else-if="entry.proposal.status === 'cancelled'"
                    class="px-2.5 py-1 rounded-full text-[11px] font-medium bg-[var(--md-sys-color-surface-container-highest)] text-[var(--app-color-on-surface-muted)] shrink-0"
                  >
                    {{ t('ai.proposalCancelled') }}
                  </span>
                </div>
                <div v-if="entry.proposal.status === 'pending'" class="flex items-center gap-2 pt-0.5">
                  <UiButton type="button" variant="primary" size="sm" @click="onConfirmScheduleProposal(entry.id)">
                    {{ t('ai.proposalApply') }}
                  </UiButton>
                  <UiButton type="button" variant="outline" size="sm" @click="rejectProposal(entry.id)">
                    {{ t('common.cancel') }}
                  </UiButton>
                </div>
              </div>

              <div v-else-if="entry.role === 'assistant'" class="group space-y-1.5">
                <div class="flex items-center justify-between gap-2">
                  <div class="flex items-center gap-2">
                    <img :src="aiCopilotUrl" alt="AI" class="w-5 h-5 rounded-full object-cover" />
                    <span class="text-[11.5px] font-medium text-[var(--app-color-on-surface-muted)]">{{ t('ai.assistantName') }}</span>
                  </div>
                  <button
                    v-if="!entry.pending && entry.text"
                    type="button"
                    class="opacity-0 group-hover:opacity-100 text-[11px] px-2 py-0.5 rounded-full text-[var(--app-color-on-surface-muted)] hover:text-[var(--md-sys-color-on-surface)] hover:bg-[var(--md-sys-color-surface-container-high)] cursor-pointer transition-all"
                    @click="copyText(entry.text)"
                  >
                    {{ t('common.copy') }}
                  </button>
                </div>
                <div class="rounded-[18px] rounded-tl-[6px] bg-[var(--app-color-card-surface)] border border-[var(--app-color-outline-hairline)] px-4 py-3 text-[13.5px] leading-relaxed text-[var(--md-sys-color-on-surface)]">
                  <div v-if="entry.pending" class="whitespace-pre-wrap break-words">
                    {{ entry.text }}<span class="inline-block w-1.5 h-3.5 ml-0.5 align-middle bg-[var(--md-sys-color-primary)] animate-pulse" />
                  </div>
                  <div v-else class="md-body" v-html="render(entry.text)" />
                </div>
              </div>

              <div v-else-if="entry.role === 'tool'" class="flex">
                <span class="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-[var(--md-sys-color-surface-container)] border border-[var(--app-color-outline-hairline)] text-[11.5px] text-[var(--md-sys-color-on-surface-variant)] max-w-full">
                  <span
                    class="w-1.5 h-1.5 rounded-full shrink-0"
                    :class="entry.pending ? 'bg-[var(--md-sys-color-primary)] animate-pulse' : 'bg-[var(--app-color-success)]'"
                  />
                  <span class="truncate">{{ entry.text }}</span>
                </span>
              </div>

              <div
                v-else-if="entry.role === 'error'"
                class="rounded-[var(--md-sys-shape-corner-large)] bg-[var(--app-color-danger-container)] border border-[var(--app-color-danger)]/20 px-4 py-2.5 text-[13px] text-[var(--md-sys-color-on-surface)] whitespace-pre-wrap break-words"
              >
                <span class="font-semibold text-[var(--app-color-danger)]">{{ t('ai.errorPrefix') }}</span>
                <span class="ml-2">{{ entry.text }}</span>
              </div>

              <div v-else class="text-[12px] text-[var(--app-color-on-surface-muted)] italic px-1">{{ entry.text }}</div>
            </template>
          </div>

          <!-- 统一圆角输入卡片 -->
          <form
            class="px-4 pt-2 pb-3.5"
            :style="isMobileSheet ? { paddingBottom: 'calc(14px + env(safe-area-inset-bottom, 0px))' } : undefined"
            @submit.prevent="submit"
          >
            <input
              ref="imageInputRef"
              type="file"
              accept="image/*"
              class="hidden"
              @change="onImageSelected"
            />
            <div class="rounded-[20px] bg-[var(--app-color-card-surface)] border border-[var(--app-color-outline-hairline)] focus-within:border-[var(--md-sys-color-primary)] focus-within:ring-2 focus-within:ring-[var(--md-sys-color-primary)]/15 shadow-sm transition-all overflow-hidden">
              <!-- 待发送图片预览 -->
              <div v-if="pendingImage" class="flex items-center gap-2.5 px-3.5 pt-3 pb-1.5">
                <img :src="pendingImage" :alt="t('ai.pendingImage')" class="w-11 h-11 rounded-[var(--md-sys-shape-corner-medium)] object-cover ring-1 ring-[var(--app-color-outline-hairline)]" />
                <span class="text-[12px] text-[var(--md-sys-color-on-surface-variant)] flex-1 truncate">{{ t('ai.pendingImageHint') }}</span>
                <button
                  type="button"
                  :aria-label="t('ai.removeImage')"
                  class="w-6 h-6 rounded-full flex items-center justify-center text-[var(--app-color-on-surface-muted)] hover:text-[var(--app-color-danger)] hover:bg-[var(--app-color-danger-container)] cursor-pointer"
                  @click="pendingImage = ''"
                >
                  <Icon name="x" customClass="w-3.5 h-3.5" />
                </button>
              </div>

              <!-- 语音录制状态条 -->
              <div
                v-if="voiceState.listening || voiceState.transcribing"
                class="flex flex-col gap-2 px-3.5 py-2.5 bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)] text-[12px]"
              >
                <span class="flex items-center gap-2 min-w-0">
                  <span class="w-2 h-2 rounded-full bg-[var(--md-sys-color-primary)] animate-ping shrink-0" />
                  <span class="truncate">
                    <template v-if="voiceState.transcribing">
                      {{ voiceState.action === 'send' ? t('ai.voiceTranscribingSend') : t('ai.voiceTranscribing') }}
                    </template>
                    <template v-else>
                      {{ voiceState.engine === 'deepseek_asr' ? t('ai.voiceDeepSeek') : t('ai.voiceListening') }}
                      · {{ voiceState.seconds }}s
                      <template v-if="voiceState.partial"> · {{ voiceState.partial }}</template>
                    </template>
                  </span>
                </span>
                <div
                  :class="[
                    'grid gap-2 w-full',
                    voiceState.listening ? 'grid-cols-3' : 'grid-cols-1'
                  ]"
                >
                  <button
                    type="button"
                    class="w-full py-1.5 rounded-full border border-[var(--app-color-on-surface-muted)]/30 bg-[var(--app-color-card-surface)]/45 text-[var(--md-sys-color-on-surface-variant)] font-medium text-center hover:bg-[var(--app-color-card-surface)]/75 cursor-pointer transition-colors"
                    @click="voice.cancel()"
                  >
                    {{ t('common.cancel') }}
                  </button>
                  <template v-if="voiceState.listening">
                    <button
                      type="button"
                      class="w-full py-1.5 rounded-full bg-[var(--app-color-card-surface)] text-[var(--md-sys-color-on-surface)] font-medium text-center cursor-pointer hover:brightness-95 transition-all"
                      @click="voice.insert()"
                    >
                      {{ t('ai.voiceInsert') }}
                    </button>
                    <button
                      type="button"
                      class="w-full py-1.5 rounded-full bg-[var(--md-sys-color-primary)] text-[var(--md-sys-color-on-primary)] font-medium text-center cursor-pointer hover:brightness-105 transition-all"
                      @click="voice.send()"
                    >
                      {{ t('ai.send') }}
                    </button>
                  </template>
                </div>
              </div>

              <label :for="chatInputId" class="visually-hidden">{{ t('ai.inputAria') }}</label>
              <textarea
                :id="chatInputId"
                v-model="input"
                rows="2"
                :disabled="streaming"
                enterkeyhint="send"
                :placeholder="t('ai.placeholder')"
                class="ai-chat-textarea w-full resize-none bg-transparent px-4 pt-3 pb-1.5 text-[13.5px] text-[var(--md-sys-color-on-surface)] placeholder:text-[var(--app-color-on-surface-muted)] outline-none disabled:opacity-60"
                @keydown="onKeydown"
                @paste="onPaste"
              />

              <div class="px-2.5 pb-2.5 pt-1 flex items-center justify-between gap-2">
                <div class="flex items-center gap-1">
                  <button
                    type="button"
                    :disabled="streaming"
                    :title="t('ai.uploadImageTitle')"
                    class="inline-flex items-center gap-1 h-8 px-2.5 rounded-full text-[12px] font-medium text-[var(--md-sys-color-on-surface-variant)] hover:text-[var(--md-sys-color-on-surface)] hover:bg-[var(--md-sys-color-surface-container)] disabled:opacity-45 cursor-pointer transition-colors"
                    @click="imageInputRef?.click()"
                  >
                    <svg class="w-4 h-4" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                      <rect x="3" y="3" width="18" height="18" rx="3" />
                      <circle cx="8.5" cy="8.5" r="1.5" />
                      <path d="m21 15-5-5L5 21" />
                    </svg>
                    <span>{{ t('ai.image') }}</span>
                  </button>
                  <button
                    type="button"
                    :disabled="streaming || voiceState.transcribing"
                    :title="t('ai.voiceInputTitle')"
                    :class="[
                      'inline-flex items-center gap-1 h-8 px-2.5 rounded-full text-[12px] font-medium disabled:opacity-45 cursor-pointer transition-colors',
                      voiceState.listening
                        ? 'bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)]'
                        : 'text-[var(--md-sys-color-on-surface-variant)] hover:text-[var(--md-sys-color-on-surface)] hover:bg-[var(--md-sys-color-surface-container)]'
                    ]"
                    @click="voice.toggle()"
                  >
                    <svg class="w-4 h-4" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                      <path d="M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3Z" />
                      <path d="M19 10v2a7 7 0 0 1-14 0v-2" />
                      <line x1="12" y1="19" x2="12" y2="22" />
                    </svg>
                    <span>{{ voiceState.listening ? t('ai.stop') : t('ai.voice') }}</span>
                  </button>
                  <button
                    v-if="!streaming && entries.length"
                    type="button"
                    :title="t('ai.clearTitle')"
                    class="inline-flex items-center gap-1 h-8 px-2.5 rounded-full text-[12px] font-medium text-[var(--app-color-on-surface-muted)] hover:text-[var(--md-sys-color-on-surface)] hover:bg-[var(--md-sys-color-surface-container)] cursor-pointer transition-colors"
                    @click="reset"
                  >
                    <span>{{ t('ai.clear') }}</span>
                  </button>
                </div>

                <button
                  v-if="streaming"
                  type="button"
                  class="inline-flex items-center gap-1.5 h-8 px-3.5 rounded-full bg-[var(--app-color-danger-container)] text-[var(--app-color-danger)] text-[12px] font-semibold cursor-pointer hover:brightness-95 transition-all"
                  @click="cancel"
                >
                  <span class="w-2 h-2 rounded-xs bg-current" />
                  <span>{{ t('ai.stop') }}</span>
                </button>
                <button
                  v-else
                  type="submit"
                  :disabled="!canChat || (!input.trim() && !pendingImage)"
                  class="inline-flex items-center gap-1.5 h-8 px-3.5 rounded-full bg-[var(--md-sys-color-primary)] text-[var(--md-sys-color-on-primary)] text-[12px] font-semibold cursor-pointer disabled:opacity-40 disabled:cursor-not-allowed hover:brightness-105 active:scale-95 transition-all"
                >
                  <Icon name="send" customClass="w-3.5 h-3.5" />
                  <span>{{ t('ai.send') }}</span>
                </button>
              </div>
            </div>
          </form>
    </aside>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, useId, watch } from 'vue';
import Icon from '@/components/icons/Icon.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiIconButton from '@/components/ui/UiIconButton.vue';
import aiCopilotUrl from '@/assets/ai-copilot.webp';
import { renderMarkdown } from '@/utils/markdown.js';
import { useAiChat } from '@/composables/useAiChat.js';
import { useSession } from '@/composables/useSession.js';
import { useToast } from '@/composables/useToast.js';
import { useI18n } from '@/composables/useI18n.js';
import { createVoiceRecorder } from '@/services/ai/voice.js';

const { t, locale } = useI18n();

const {
  open,
  view,
  entries,
  streaming,
  round,
  input,
  pendingImage,
  readiness,
  ready,
  provider,
  canChat,
  sessions,
  activeSessionId,
  toggle,
  send,
  cancel,
  reset,
  newSession,
  switchSession,
  deleteSession,
  confirmProposal,
  rejectProposal
} = useAiChat();
const { navigateTo } = useSession();
const { showToast } = useToast();
function onConfirmScheduleProposal(id) {
  if (!confirmProposal(id)) showToast({ title: t('ai.proposalExpired'), type: 'error' });
}

const chatInputId = useId();
const scrollRef = ref(null);
const imageInputRef = ref(null);
const showHistory = ref(false);
const voiceState = ref({ listening: false, transcribing: false, engine: 'deepseek_asr', seconds: 0, partial: '', action: 'insert' });

const voice = createVoiceRecorder({
  getView: () => view.value,
  onState: s => {
    voiceState.value = s;
  },
  onResult: (text, action = 'insert') => {
    const current = input.value.trim();
    const combined = current ? `${current} ${text}` : text;
    input.value = combined;
    if (action === 'send') {
      send();
    }
  },
  onError: message => {
    showToast({ title: t('ai.voiceErrorTitle'), message, type: 'error' });
  }
});

function onNewSession() {
  newSession();
  showHistory.value = false;
}

function onSelectSession(id) {
  switchSession(id);
  showHistory.value = false;
}

function readImageFile(file) {
  if (!file || !file.type.startsWith('image/')) return;
  const reader = new FileReader();
  reader.onload = () => {
    if (typeof reader.result === 'string') {
      pendingImage.value = reader.result;
    }
  };
  reader.readAsDataURL(file);
}

function onImageSelected(event) {
  const file = event.target?.files?.[0];
  if (file) readImageFile(file);
  if (event.target) event.target.value = '';
}

function onPaste(event) {
  const items = event.clipboardData?.items;
  if (!items) return;
  for (const item of items) {
    if (item.type.startsWith('image/')) {
      const file = item.getAsFile();
      if (file) {
        readImageFile(file);
        event.preventDefault();
        break;
      }
    }
  }
}

/* ---------------- 手机底部抽屉 ---------------- */
const mobileSheetMedia = typeof window !== 'undefined' && typeof window.matchMedia === 'function'
  ? window.matchMedia('(max-width: 767px)')
  : null;
const isMobileSheet = ref(mobileSheetMedia?.matches || false);
const sheetHeight = ref(0);
const draggingSheet = ref(false);
let sheetStartY = 0;
let sheetStartHeight = 0;
let sheetLastY = 0;
let sheetLastTime = 0;

/** 默认高度：约 72vh，限制在 360px – 92vh 之间 */
function defaultSheetHeight() {
  const vh = window.innerHeight;
  return Math.round(Math.min(Math.max(vh * 0.72, 360), vh * 0.92));
}

function maxSheetHeight() {
  return Math.round(window.innerHeight * 0.92);
}

const sheetStyle = computed(() => {
  if (!isMobileSheet.value) return undefined;
  return {
    height: `${sheetHeight.value}px`,
    // 拖动过程中关闭高度过渡，让抽屉严格跟手
    transition: draggingSheet.value ? 'none' : undefined
  };
});

function startSheetDrag(event) {
  if (!isMobileSheet.value || !open.value) return;
  if (event.button !== undefined && event.button !== 0) return;
  draggingSheet.value = true;
  sheetStartY = event.clientY;
  sheetStartHeight = sheetHeight.value || defaultSheetHeight();
  sheetLastY = event.clientY;
  sheetLastTime = performance.now();
  event.currentTarget.setPointerCapture?.(event.pointerId);
}

function moveSheetDrag(event) {
  if (!draggingSheet.value) return;
  const dy = event.clientY - sheetStartY;
  const next = Math.max(0, Math.min(maxSheetHeight(), sheetStartHeight - dy));
  sheetHeight.value = Math.round(next);
  sheetLastY = event.clientY;
  sheetLastTime = performance.now();
}

function endSheetDrag(event) {
  if (!draggingSheet.value) return;
  draggingSheet.value = false;

  const vh = window.innerHeight;
  const dy = event.clientY - sheetStartY;
  const elapsed = Math.max(1, performance.now() - sheetLastTime);
  const velocity = (event.clientY - sheetLastY) / elapsed; // 正值 = 向下
  const height = sheetHeight.value || sheetStartHeight;

  // 快速下滑 / 下拉超过 140px / 高度低于 42%：关闭
  if (velocity > 0.8 || dy > 140 || height < vh * 0.42) {
    close();
    return;
  }

  // 拖到 82% 以上吸顶展开，否则回到默认高度
  sheetHeight.value = height > vh * 0.82 ? maxSheetHeight() : defaultSheetHeight();
}

function onMobileSheetMediaChange(event) {
  isMobileSheet.value = event.matches;
  if (!event.matches) {
    sheetHeight.value = 0;
    return;
  }
  if (open.value) sheetHeight.value = defaultSheetHeight();
}

const sampleCards = computed(() => [
  { icon: 'score', prompt: t('ai.suggest1Prompt'), hint: t('ai.suggest1Hint') },
  { icon: 'timetable', prompt: t('ai.suggest2Prompt'), hint: t('ai.suggest2Hint') },
  { icon: 'calendar', prompt: t('ai.suggest3Prompt'), hint: t('ai.suggest3Hint') },
  { icon: 'exam', prompt: t('ai.suggest4Prompt'), hint: t('ai.suggest4Hint') }
]);

function formatSessionTime(ts) {
  if (!ts) return '';
  const diff = Date.now() - Number(ts);
  if (diff < 60 * 1000) return t('ai.justNow');
  if (diff < 60 * 60 * 1000) return t('ai.minutesAgo', { n: Math.floor(diff / 60000) });
  const d = new Date(ts);
  const pad = n => String(n).padStart(2, '0');
  const datePart = locale.value === 'en'
    ? `${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
    : `${d.getMonth() + 1}/${d.getDate()}`;
  return `${datePart} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

async function copyText(text) {
  try {
    await navigator.clipboard.writeText(text);
    showToast({ title: t('ai.copiedAnswer'), type: 'success' });
  } catch {
    // 忽略剪贴板权限拒绝
  }
}

function render(text) {
  return renderMarkdown(text || '');
}

function fill(sample) {
  input.value = sample;
}

function close() {
  toggle(false);
}

function openSettings() {
  toggle(false);
  navigateTo('settings');
}

function submit() {
  if (streaming.value) return;
  send();
}

function onKeydown(event) {
  if (event.key === 'Enter' && !event.shiftKey) {
    event.preventDefault();
    // 兼容输入法合成期间按 Enter 确认选词（含 Safari keyCode === 229 事件顺序差异）
    if (event.isComposing || event.keyCode === 229) return;
    submit();
  }
}

function onEscape(event) {
  if (event.key === 'Escape' && open.value) close();
}

/** ctrl+j 由 AppLayout 统一处理，这里只管 esc */
onMounted(() => {
  document.addEventListener('keydown', onEscape);
  mobileSheetMedia?.addEventListener('change', onMobileSheetMediaChange);
  if (isMobileSheet.value && open.value) sheetHeight.value = defaultSheetHeight();
});

onBeforeUnmount(() => {
  voice.cancel();
  document.removeEventListener('keydown', onEscape);
  mobileSheetMedia?.removeEventListener('change', onMobileSheetMediaChange);
});

watch(
  () => [entries.value.length, entries.value[entries.value.length - 1]?.text, streaming.value],
  async () => {
    await nextTick();
    const el = scrollRef.value;
    if (el) el.scrollTop = el.scrollHeight;
  }
);

// 抽屉打开时把焦点交给输入框，符合"打开即能问"的预期；手机端不自动聚焦，避免键盘立刻顶起抽屉
watch(open, async value => {
  if (!value || isMobileSheet.value) return;
  await nextTick();
  const area = document.querySelector(`[aria-label="${t('ai.drawerAria')}"] textarea`);
  if (area && typeof area.focus === 'function') area.focus();
});

// 手机端：打开时从底部升起，关闭时落回底部
watch(open, value => {
  if (!isMobileSheet.value) return;
  if (!value) {
    sheetHeight.value = 0;
    return;
  }
  sheetHeight.value = 0;
  requestAnimationFrame(() => {
    requestAnimationFrame(() => {
      if (open.value && isMobileSheet.value) sheetHeight.value = defaultSheetHeight();
    });
  });
});
</script>

<style scoped>
/* 输入卡片自身已有 focus-within 描边，这里关掉文本域自带的 focus-visible 外框：
   否则 2px 描边的上/左/右被 overflow-hidden 裁掉，只剩底部一条横线落在输入区与按钮行之间 */
.ai-chat-textarea:focus-visible {
  outline: none;
}

/* v-html 内容不受 scoped 约束，用 :deep 命中 */
.md-body :deep(p) {
  margin: 0.4em 0;
}
.md-body :deep(h1),
.md-body :deep(h2),
.md-body :deep(h3) {
  font-weight: 700;
  margin: 0.6em 0 0.3em;
  font-size: 1.02em;
}
.md-body :deep(ul),
.md-body :deep(ol) {
  margin: 0.35em 0;
  padding-left: 1.35em;
}
.md-body :deep(li) {
  margin: 0.15em 0;
}
.md-body :deep(code) {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 0.92em;
  background: var(--md-sys-color-surface-container-low);
  border-radius: 4px;
  padding: 0.1em 0.32em;
}
.md-body :deep(pre) {
  background: var(--md-sys-color-surface-container-low);
  border: 1px solid var(--app-color-outline-hairline);
  border-radius: var(--md-sys-shape-corner-medium);
  padding: 0.7em 0.85em;
  overflow-x: auto;
  margin: 0.5em 0;
}
.md-body :deep(pre code) {
  background: transparent;
  padding: 0;
}
.md-body :deep(table) {
  width: 100%;
  border-collapse: collapse;
  margin: 0.5em 0;
  font-size: 0.95em;
}
.md-body :deep(th),
.md-body :deep(td) {
  border: 1px solid var(--app-color-outline-hairline);
  padding: 0.35em 0.55em;
  text-align: left;
}
.md-body :deep(th) {
  background: var(--md-sys-color-surface-container-low);
  font-weight: 600;
}
.md-body :deep(blockquote) {
  border-left: 3px solid var(--md-sys-color-outline-variant);
  padding-left: 0.7em;
  color: var(--md-sys-color-on-surface-variant);
  margin: 0.4em 0;
}
.md-body :deep(a) {
  color: var(--md-sys-color-primary);
  text-decoration: underline;
  text-underline-offset: 2px;
}
</style>
