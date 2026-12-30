<template>
  <div class="space-y-6 pb-2">
    <PortalHero
      :updated-text="updatedText"
      :is-logged-in="isLoggedIn"
      :searching="state.search.loading"
      :refreshing="state.refreshing"
      @search="onSearch"
      @quick="onQuick"
      @refresh="refresh"
      @login="$emit('navigate', 'login')"
    />

    <UiCard v-if="state.search.keyword" :title="t('portal.searchResultsTitle')" :subtitle="t('portal.searchKeyword', { keyword: state.search.keyword })">
      <template #header-action>
        <UiButton variant="ghost" size="sm" @click="clearSearch">{{ t('common.clear') }}</UiButton>
      </template>
      <div v-if="state.search.loading" class="py-8 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
        {{ t('portal.searchingNotices') }}
      </div>
      <div v-else-if="state.search.error" class="py-6 text-center space-y-3">
        <p class="text-[13px] text-[var(--app-color-on-surface-muted)]">{{ state.search.error }}</p>
        <UiButton variant="outline" size="sm" @click="onSearch(state.search.keyword)">{{ t('common.retry') }}</UiButton>
      </div>
      <div v-else-if="state.search.items.length === 0" class="py-8 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
        {{ t('portal.noSearchMatches') }}
      </div>
      <div v-else class="divide-y divide-[var(--app-color-outline-hairline)]">
        <button
          v-for="item in state.search.items"
          :key="item.articleId"
          type="button"
          class="w-full text-left px-1 py-3 flex items-start gap-3 group cursor-pointer"
          @click="openArticle(item)"
        >
          <span class="min-w-0 flex-1">
            <span class="block text-[13.5px] leading-6 text-[var(--md-sys-color-on-surface)] group-hover:text-[var(--md-sys-color-primary)] line-clamp-2">
              {{ item.title }}
            </span>
            <span v-if="item.column" class="mt-1 block text-[12px] text-[var(--app-color-on-surface-muted)]">{{ item.column }}</span>
          </span>
          <span class="text-[12px] font-mono num-tabular text-[var(--app-color-on-surface-muted)] pt-0.5">{{ item.date }}</span>
        </button>
      </div>
    </UiCard>

    <div class="grid grid-cols-1 xl:grid-cols-3 gap-5 items-start">
      <div class="xl:col-span-2 space-y-5">
        <PortalSection
          id="portal-notices"
          :title="t('portal.notices')"
          :subtitle="t('portal.noticesSubtitle')"
          :items="state.notices.data?.items"
          :loading="state.notices.loading"
          :error="state.notices.error"
          :empty-text="t('portal.noticesEmpty')"
          @open="openArticle"
          @retry="loadAll"
        />

        <PortalSection
          id="portal-news"
          :title="t('portal.newsTitle')"
          :subtitle="t('portal.newsSubtitle')"
          :items="state.news.data?.items"
          :loading="state.news.loading"
          :error="state.news.error"
          :empty-text="t('portal.newsEmpty')"
          @open="openArticle"
          @retry="loadAll"
        />

        <section id="portal-downloads" class="space-y-3">
          <div class="flex items-end justify-between gap-3 px-1">
            <div>
              <h2 class="text-[17px] font-semibold tracking-tight text-[var(--md-sys-color-on-surface)]">{{ t('portal.downloadsTitle') }}</h2>
              <p class="mt-0.5 text-[12.5px] text-[var(--app-color-on-surface-muted)]">{{ t('portal.downloadsSubtitle') }}</p>
            </div>
          </div>

          <div v-if="state.downloads.loading" class="grid sm:grid-cols-2 gap-3">
            <UiSkeleton
              v-for="i in 4"
              :key="i"
              height="148px"
              radius="var(--md-sys-shape-corner-extra-large)"
            />
          </div>
          <div v-else-if="state.downloads.error" class="rounded-[var(--md-sys-shape-corner-extra-large)] bg-[var(--md-sys-color-surface-container-low)] p-6 text-center space-y-3">
            <p class="text-[13px] text-[var(--app-color-on-surface-muted)]">{{ state.downloads.error }}</p>
            <UiButton variant="outline" size="sm" @click="loadAll">{{ t('common.reload') }}</UiButton>
          </div>
          <UiWaterfall v-else :max-cols="2" gap-class="gap-3.5">
            <UiCard
              v-for="group in downloadGroups"
              :key="group.id"
              :title="group.name"
              :data-weight="Math.max(1, (group.items?.length || 1) * 0.45)"
              body-class="p-0"
            >
              <button
                v-for="item in group.items"
                :key="item.articleId"
                type="button"
                class="w-full text-left px-4 py-2.5 flex items-start gap-2.5 group cursor-pointer hover:bg-[var(--md-sys-color-surface-container-low)]/55 transition-colors"
                @click="openArticle(item)"
              >
                <Icon name="file-text" customClass="w-3.5 h-3.5 mt-1 shrink-0 text-[var(--app-color-on-surface-muted)]" />
                <span class="min-w-0 flex-1 text-[12.5px] leading-5 text-[var(--md-sys-color-on-surface-variant)] group-hover:text-[var(--md-sys-color-primary)] line-clamp-2">
                  {{ item.title }}
                </span>
              </button>
            </UiCard>
          </UiWaterfall>
        </section>

        <PortalSection
          :title="t('portal.achievementsTitle')"
          :subtitle="t('portal.achievementsSubtitle')"
          :items="state.achievements.data?.items"
          :loading="state.achievements.loading"
          :error="state.achievements.error"
          :empty-text="t('portal.achievementsEmpty')"
          @open="openArticle"
          @retry="loadAll"
        />

        <PortalSection
          :title="t('portal.innovationTitle')"
          :subtitle="t('portal.innovationSubtitle')"
          :items="state.innovation.data?.items"
          :loading="state.innovation.loading"
          :error="state.innovation.error"
          :empty-text="t('portal.innovationEmpty')"
          @open="openArticle"
          @retry="loadAll"
        />

        <PortalSection
          :title="t('portal.aboutTitle')"
          :subtitle="t('portal.aboutSubtitle')"
          :items="state.hot.data?.items"
          :loading="state.hot.loading"
          :error="state.hot.error"
          :empty-text="t('portal.aboutEmpty')"
          @open="openArticle"
          @retry="loadAll"
        />
      </div>

      <div class="space-y-5">
        <UiCard id="portal-useful" :title="t('portal.usefulTitle')" :subtitle="t('portal.usefulSubtitle')">
          <div class="space-y-2">
            <PortalTile
              v-for="item in state.useful"
              :key="item.id"
              :title="item.title"
              :tag="item.tag"
              icon="calendar"
              @select="openUseful(item)"
            />
          </div>
        </UiCard>

        <UiCard :title="t('portal.orgTitle')" :subtitle="t('portal.orgSubtitle')">
          <div class="grid grid-cols-1 gap-2">
            <PortalTile
              v-for="page in pages"
              :key="page.key"
              :title="page.name"
              :summary="page.summary"
              :icon="page.icon"
              @select="openPage(page)"
            />
          </div>
        </UiCard>

        <UiCard :title="t('portal.mailboxTitle')" :subtitle="t('portal.mailboxSubtitle')">
          <div class="space-y-3">
            <p class="text-[12.5px] leading-6 text-[var(--md-sys-color-on-surface-variant)]">
              {{ t('portal.mailboxDesc') }}
            </p>
            <div class="mailbox-row">
              <Icon name="mail" customClass="w-4 h-4 shrink-0 text-[var(--app-color-on-surface-muted)]" />
              <code class="flex-1 min-w-0 truncate text-[12.5px] text-[var(--md-sys-color-on-surface)]">{{ mailbox }}</code>
              <button type="button" class="mailbox-copy" @click="copyMailbox">
                {{ copied ? t('common.copied') : t('common.copy') }}
              </button>
            </div>
            <a :href="`mailto:${mailbox}`" class="mailbox-link">
              <Icon name="send" customClass="w-3.5 h-3.5" />
              {{ t('portal.openMailClient') }}
            </a>
          </div>
        </UiCard>
      </div>
    </div>

    <p class="px-1 pt-1 text-[11.5px] leading-5 text-[var(--app-color-on-surface-muted)]">
      {{ t('portal.disclaimer') }}
    </p>

    <PortalArticleModal
      v-model="modalVisible"
      :article="article"
      :loading="articleLoading"
      :error="articleError"
      @retry="reloadArticle"
    />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue';
import PortalHero from '@/components/portal/PortalHero.vue';
import PortalSection from '@/components/portal/PortalSection.vue';
import PortalTile from '@/components/portal/PortalTile.vue';
import PortalArticleModal from '@/components/portal/PortalArticleModal.vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiWaterfall from '@/components/ui/UiWaterfall.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiSkeleton from '@/components/ui/UiSkeleton.vue';
import Icon from '@/components/icons/Icon.vue';
import { usePortalData } from '@/composables/usePortalData.js';
import { useSession } from '@/composables/useSession.js';
import { getPortalArticle } from '@/services/portal/api.js';
import { PORTAL_MAILBOX } from '@/services/portal/columns.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

/**
 * 需要硬编码的栏目正文。
 * 专业设置的远程正文只有一张 downloadTheolFile 图片，代理不可用时会空白，
 * 这里改用本地结构化数据（src/data/majors2025.js）以真实表格渲染。
 */
const LOCAL_ARTICLES = {
  majors: {
    title: '哈尔滨理工大学本科专业设置表（历史沿革）2025 年',
    date: '',
    views: '',
    tag: '更新自 2025 年',
    table: 'majors',
    html: '',
    attachments: [],
    isExternal: false,
    note: ''
  }
};

const emit = defineEmits(['navigate']);

const { isLoggedIn } = useSession();
const { state, updatedText, downloadGroups, pages: pageConfigs, loadAll, refresh, runSearch, clearSearch } =
  usePortalData();

const PAGE_ICONS = {
  org: 'users',
  duties: 'shield',
  flows: 'process',
  majors: 'program',
  docs: 'file-text'
};
const pages = computed(() =>
  pageConfigs.value.map((page) => ({ ...page, icon: PAGE_ICONS[page.key] || 'file-text' }))
);

const modalVisible = ref(false);
const article = ref(null);
const articleLoading = ref(false);
const articleError = ref('');
const currentArticleId = ref('');

onMounted(loadAll);

function onSearch(keyword) {
  runSearch(keyword, 354);
}

function onQuick(key) {
  const target = document.getElementById(`portal-${key}`);
  target?.scrollIntoView({ behavior: 'smooth', block: 'start' });
}

async function loadArticle(articleId) {
  if (!articleId) return;
  currentArticleId.value = articleId;
  modalVisible.value = true;
  article.value = null;
  articleError.value = '';
  articleLoading.value = true;
  try {
    article.value = await getPortalArticle(articleId);
  } catch (error) {
    articleError.value = error?.message || t('portal.articleLoadFailed');
  } finally {
    articleLoading.value = false;
  }
}

function reloadArticle() {
  loadArticle(currentArticleId.value);
}

function openArticle(item) {
  if (!item?.articleId) {
    openPlaceholder(item?.title || t('portal.articleDetails'), t('portal.externalNewsNote'));
    return;
  }
  loadArticle(item.articleId);
}

function openUseful(item) {
  loadArticle(item.id);
}

function openPage(page) {
  const local = LOCAL_ARTICLES[page.key];
  if (local) {
    currentArticleId.value = '';
    article.value = local;
    articleError.value = '';
    articleLoading.value = false;
    modalVisible.value = true;
    return;
  }

  const pageData = state.pages[page.key]?.data;
  const first = pageData?.items?.[0];
  if (first?.articleId) {
    openArticle(first);
    return;
  }
  if (pageData?.article?.html) {
    currentArticleId.value = '';
    article.value = { ...pageData.article, note: '' };
    articleError.value = '';
    articleLoading.value = false;
    modalVisible.value = true;
    return;
  }
  openPlaceholder(page.name, t('portal.noSectionArticleNote'));
}

function openPlaceholder(title, note) {
  currentArticleId.value = '';
  article.value = { title, date: '', views: '', html: '', attachments: [], isExternal: false, note };
  articleError.value = '';
  articleLoading.value = false;
  modalVisible.value = true;
}

const mailbox = PORTAL_MAILBOX;
const copied = ref(false);
let copiedTimer = null;

function fallbackCopy(text) {
  const area = document.createElement('textarea');
  area.value = text;
  area.setAttribute('readonly', '');
  area.style.position = 'fixed';
  area.style.opacity = '0';
  document.body.appendChild(area);
  area.select();
  document.execCommand('copy');
  document.body.removeChild(area);
}

async function copyMailbox() {
  try {
    if (navigator.clipboard?.writeText) await navigator.clipboard.writeText(mailbox);
    else fallbackCopy(mailbox);
  } catch {
    fallbackCopy(mailbox);
  }
  copied.value = true;
  clearTimeout(copiedTimer);
  copiedTimer = setTimeout(() => {
    copied.value = false;
  }, 1600);
}

</script>

<style scoped>
.mailbox-row {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  padding: 0.55rem 0.65rem;
  border-radius: var(--md-sys-shape-corner-medium);
  border: 1px solid var(--app-color-outline-hairline);
  background: var(--md-sys-color-surface-container-high);
}

.mailbox-copy {
  padding: 0.2rem 0.55rem;
  border-radius: 9999px;
  border: 1px solid var(--app-color-outline-hairline);
  background: var(--app-color-card-surface);
  color: var(--md-sys-color-on-surface-variant);
  font-size: 11.5px;
  cursor: pointer;
  transition: background 160ms ease, color 160ms ease;
}

.mailbox-copy:hover {
  background: var(--md-sys-color-surface-container-lowest);
  color: var(--md-sys-color-primary);
}

.mailbox-link {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  font-size: 12.5px;
  color: var(--md-sys-color-primary);
}

.mailbox-link:hover {
  text-decoration: underline;
  text-underline-offset: 2px;
}
</style>
