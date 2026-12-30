<template>
  <div ref="settingsRoot" class="space-y-6 max-w-4xl">
    <nav aria-label="设置分区" class="flex flex-wrap gap-2">
      <UiButton
        v-for="item in sectionLinks"
        :key="item.key"
        size="sm"
        variant="outline"
        :aria-controls="`bth-settings-${item.key}`"
        @click="focusSection(item.key)"
      >{{ item.label }}</UiButton>
    </nav>


    <!-- Academic Affairs Online Connection Status -->
    <UiCard id="bth-settings-connection" role="region" aria-label="教务连接" tabindex="-1" class="scroll-mt-3" title="教务在线连接状态">
      <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-3.5">
        <div class="flex items-center gap-3">
          <span
            class="w-2.5 h-2.5 rounded-full shrink-0"
            :class="isLoggedIn ? 'bg-[var(--app-color-success)]' : 'bg-[var(--app-color-warning)]'"
          />
          <span class="text-[15px] font-semibold text-[var(--md-sys-color-on-surface)]">
            {{ isLoggedIn ? '教务在线已连接并已登录' : '教务在线网关已配置（未登录）' }}
          </span>
        </div>
        <UiButton variant="outline" size="sm" @click="openLoginModal">
          {{ isLoggedIn ? '重新登录' : '登录教务在线' }}
        </UiButton>
      </div>
    </UiCard>

    <!-- 教务地址（自定义 base URL，官方为默认） -->
    <AcademicBaseCard />

    <!-- Theme Settings Card -->
    <UiCard id="bth-settings-appearance" role="region" aria-label="外观与主题" tabindex="-1" class="scroll-mt-3" title="外观与个性化设置">
      <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <div class="text-[15px] font-semibold text-[var(--md-sys-color-on-surface)]">深色模式 / 浅色模式</div>
          <div class="text-[13px] text-[var(--app-color-on-surface-muted)] mt-1">亮暗模式与主题配色可独立设置；默认理工靛蓝与 Android 端一致。</div>
        </div>
        <UiTabs
          :items="[
            { label: '跟随系统', value: 'system' },
            { label: '浅色', value: 'light' },
            { label: '深色', value: 'dark' }
          ]"
          :modelValue="themeMode"
          @update:modelValue="setTheme($event)"
        />
      </div>
      <div class="mt-5 pt-4 border-t border-[var(--app-color-outline-hairline)]">
        <ThemePalettePicker />
      </div>
    </UiCard>

    <!-- Keep consent, API key controls and local saving in the existing form. -->
    <AiSettingsCard id="bth-settings-ai" role="region" aria-label="AI 与 API" tabindex="-1" class="scroll-mt-3" />

    <!-- System Architecture & Probe Summary Card -->
    <UiCard id="bth-settings-about" role="region" aria-label="关于与许可" tabindex="-1" class="scroll-mt-3" title="关于 BetterHRBUST">
      <div class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] space-y-3.5 leading-relaxed">
        <p>
          <strong class="text-[var(--md-sys-color-on-surface)]">BetterHRBUST</strong> 是针对哈尔滨理工大学教务在线（清华教育在线 / 优慕课 URP 架构）的现代化套壳客户端。
        </p>
        <p>
          本项目为开源软件，遵循 <a
            href="https://github.com/Glassous/BetterHRBUST/blob/main/LICENSE"
            target="_blank"
            rel="noopener noreferrer"
            class="font-semibold text-[var(--md-sys-color-primary)] underline decoration-[var(--app-color-primary-border)] underline-offset-2 hover:decoration-[var(--md-sys-color-primary)] transition-colors"
          >MIT License</a> 协议发布，任何人都可以自由获取、修改与分发源码。欢迎前往仓库提交 Issue 或 Pull Request 参与共建，也欢迎点亮 Star 支持项目发展。
        </p>
        <div class="pt-1.5 flex flex-wrap items-center gap-2.5">
          <a
            href="https://github.com/Glassous/BetterHRBUST"
            target="_blank"
            rel="noopener noreferrer"
            class="inline-flex items-center gap-2.5 px-4 py-2.5 rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)] hover:bg-[var(--md-sys-color-surface-container-high)] hover:border-[var(--md-sys-color-outline-variant)] hover:-translate-y-0.5 active:scale-[0.98] transition-all duration-150 group"
          >
            <Icon name="github" custom-class="w-4 h-4 text-[var(--md-sys-color-on-surface)]" />
            <span class="text-[13px] font-medium text-[var(--md-sys-color-on-surface)]">GitHub 开源仓库</span>
            <span class="font-mono text-[13px] text-[var(--app-color-on-surface-muted)] group-hover:text-[var(--md-sys-color-on-surface-variant)] transition-colors">Glassous/BetterHRBUST</span>
            <Icon name="external-link" custom-class="w-3.5 h-3.5 text-[var(--app-color-on-surface-muted)] group-hover:text-[var(--md-sys-color-on-surface)] transition-colors" />
          </a>
          <UiButton variant="outline" size="sm" @click="licenseModalOpen = true">
            许可声明（MIT）
          </UiButton>
          <UiButton variant="outline" size="sm" @click="noticesModalOpen = true">
            第三方开源清单（{{ OPEN_SOURCE_LIBRARIES.length }} 项）
          </UiButton>
        </div>
      </div>
    </UiCard>

    <MascotHintSettings />

    <!-- 许可声明弹窗 -->
    <UiModal v-model="licenseModalOpen" title="开源许可声明" maxWidth="lg">
      <div class="space-y-4 text-[13px] text-[var(--md-sys-color-on-surface-variant)] leading-relaxed">
        <div class="p-3.5 rounded-[var(--md-sys-shape-corner-medium)] bg-[var(--md-sys-color-surface-container-low)] border border-[var(--app-color-outline-hairline)] space-y-1.5">
          <div class="font-semibold text-[var(--md-sys-color-on-surface)]">{{ PROJECT_LICENSE.name }} · {{ PROJECT_LICENSE.license }}</div>
          <div>{{ PROJECT_LICENSE.copyright }}</div>
          <p class="text-[var(--app-color-on-surface-muted)]">{{ PROJECT_LICENSE.disclaimer }}</p>
        </div>
        <pre class="p-4 rounded-[var(--md-sys-shape-corner-medium)] bg-[var(--md-sys-color-surface-container-low)] border border-[var(--app-color-outline-hairline)] font-mono text-[12px] leading-relaxed text-[var(--md-sys-color-on-surface)] whitespace-pre-wrap overflow-x-auto">{{ PROJECT_LICENSE.text }}</pre>
      </div>
      <template #footer>
        <a
          :href="PROJECT_LICENSE.licenseUrl"
          target="_blank"
          rel="noopener noreferrer"
          class="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-[var(--md-sys-shape-corner-medium)] text-[13px] font-medium text-[var(--md-sys-color-primary)] hover:bg-[var(--md-sys-color-surface-container-high)] transition-colors"
        >
          在 GitHub 查看原文
          <Icon name="external-link" custom-class="w-3.5 h-3.5" />
        </a>
        <UiButton variant="primary" size="sm" @click="licenseModalOpen = false">关闭</UiButton>
      </template>
    </UiModal>

    <!-- 第三方开源清单弹窗 -->
    <UiModal v-model="noticesModalOpen" title="第三方开源清单" maxWidth="lg">
      <div class="space-y-3 text-[13px] text-[var(--md-sys-color-on-surface-variant)]">
        <p class="text-[var(--app-color-on-surface-muted)]">
          BetterHRBUST Web 端与油猴脚本构建使用了以下开源软件与工具库，谨向各项目作者与开源社区致谢：
        </p>
        <div class="space-y-2.5">
          <div
            v-for="lib in OPEN_SOURCE_LIBRARIES"
            :key="lib.packageName"
            class="p-3.5 rounded-[var(--md-sys-shape-corner-medium)] bg-[var(--md-sys-color-surface-container-low)] border border-[var(--app-color-outline-hairline)] space-y-1.5"
          >
            <div class="flex flex-wrap items-center justify-between gap-2">
              <div class="flex flex-wrap items-center gap-2">
                <span class="font-semibold text-[14px] text-[var(--md-sys-color-on-surface)]">{{ lib.name }}</span>
                <span class="px-2 py-0.5 rounded-full text-[11px] font-mono bg-[var(--md-sys-color-surface-container-high)] text-[var(--app-color-on-surface-muted)]">v{{ lib.version }}</span>
                <span class="px-2 py-0.5 rounded-full text-[11px] font-medium bg-[var(--app-color-primary-soft)] text-[var(--md-sys-color-primary)]">{{ lib.license }}</span>
                <span class="px-2 py-0.5 rounded-full text-[11px] text-[var(--app-color-on-surface-muted)] border border-[var(--app-color-outline-hairline)]">{{ lib.category }}</span>
              </div>
              <a
                :href="lib.url"
                target="_blank"
                rel="noopener noreferrer"
                class="inline-flex items-center gap-1 text-[12px] font-medium text-[var(--md-sys-color-primary)] hover:underline"
              >
                主页
                <Icon name="external-link" custom-class="w-3 h-3" />
              </a>
            </div>
            <div class="font-mono text-[11.5px] text-[var(--app-color-on-surface-muted)]">{{ lib.packageName }}</div>
            <p class="text-[12.5px] text-[var(--md-sys-color-on-surface-variant)] leading-relaxed">{{ lib.description }}</p>
          </div>
        </div>

        <!-- Contributors 贡献者区块（独立分组，自动从 GitHub 同步） -->
        <ContributorsSection :active="noticesModalOpen" />
      </div>
      <template #footer>
        <UiButton variant="primary" size="sm" @click="noticesModalOpen = false">关闭</UiButton>
      </template>
    </UiModal>

  </div>
</template>

<script setup>
import { ref } from 'vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiModal from '@/components/ui/UiModal.vue';
import MascotHintSettings from '@/components/mascot/MascotHintSettings.vue';
import UiTabs from '@/components/ui/UiTabs.vue';
import Icon from '@/components/icons/Icon.vue';
import AcademicBaseCard from '@/components/settings/AcademicBaseCard.vue';
import AiSettingsCard from '@/components/settings/AiSettingsCard.vue';
import ThemePalettePicker from '@/components/settings/ThemePalettePicker.vue';
import ContributorsSection from '@/components/settings/ContributorsSection.vue';
import { OPEN_SOURCE_LIBRARIES, PROJECT_LICENSE } from '@/data/licenses.js';
import { useTheme } from '@/composables/useTheme.js';
import { useSession } from '@/composables/useSession.js';

const { themeMode, setTheme } = useTheme();
const { isLoggedIn, openLoginModal } = useSession();

// Scope the jump to this instance; don't change the URL/hash of a userscript host.
const settingsRoot = ref(null);
const sectionLinks = [
  { key: 'connection', label: '教务连接' },
  { key: 'appearance', label: '外观与主题' },
  { key: 'ai', label: 'AI 与 API' },
  { key: 'about', label: '关于与许可' }
];
function focusSection(key) {
  const target = settingsRoot.value?.querySelector(`#bth-settings-${key}`);
  if (!target) return;
  target.focus({ preventScroll: true });
  target.scrollIntoView({ block: 'start', behavior: 'instant' });
}

const licenseModalOpen = ref(false);
const noticesModalOpen = ref(false);
</script>