import { computed, ref } from 'vue';
import zhCN from '@/i18n/zh-CN.json';
import en from '@/i18n/en.json';

const STORAGE_KEY = 'better_hrbust_admin_language';
const VALID_PREFERENCES = new Set(['system', 'zh-CN', 'en']);
const MESSAGES = {
  'zh-CN': zhCN,
  en
};

function readPreference() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    return VALID_PREFERENCES.has(raw) ? raw : 'system';
  } catch {
    return 'system';
  }
}

export function resolveLocaleFromTagList(tags) {
  for (const tag of tags || []) {
    const normalized = String(tag || '').trim().toLowerCase().replace(/_/g, '-');
    if (normalized.startsWith('en')) return 'en';
    if (normalized.startsWith('zh')) return 'zh-CN';
  }
  return 'zh-CN';
}

function detectSystemLocale() {
  if (typeof navigator === 'undefined') return 'zh-CN';
  const tags = Array.isArray(navigator.languages) && navigator.languages.length > 0
    ? navigator.languages
    : [navigator.language];
  return resolveLocaleFromTagList(tags);
}

const preference = ref(readPreference());
const systemLocale = ref(detectSystemLocale());

const locale = computed(() => {
  if (preference.value === 'zh-CN' || preference.value === 'en') return preference.value;
  return systemLocale.value;
});

function applyDocumentLang(nextLocale) {
  if (typeof document !== 'undefined') {
    document.documentElement.lang = nextLocale;
    document.title = nextLocale === 'en' ? 'BetterHRBUST Admin' : 'BetterHRBUST 管理端';
  }
}

applyDocumentLang(locale.value);

if (typeof window !== 'undefined') {
  window.addEventListener('languagechange', () => {
    systemLocale.value = detectSystemLocale();
    if (preference.value === 'system') applyDocumentLang(locale.value);
  });
}

function lookupMessage(dict, key) {
  const parts = String(key || '').split('.');
  let current = dict;
  for (const part of parts) {
    if (current && typeof current === 'object' && Object.prototype.hasOwnProperty.call(current, part)) {
      current = current[part];
    } else {
      return undefined;
    }
  }
  return typeof current === 'string' ? current : undefined;
}

export function t(key, params) {
  const dict = MESSAGES[locale.value] || MESSAGES['zh-CN'];
  const template = lookupMessage(dict, key) ?? lookupMessage(MESSAGES['zh-CN'], key) ?? key;
  if (!params) return template;
  return template.replace(/\{(\w+)\}/g, (match, name) =>
    Object.prototype.hasOwnProperty.call(params, name) ? String(params[name]) : match
  );
}

export function getResolvedLocale() {
  return locale.value;
}

export function setLanguage(next) {
  const value = VALID_PREFERENCES.has(next) ? next : 'system';
  preference.value = value;
  try {
    localStorage.setItem(STORAGE_KEY, value);
  } catch {
    // ignore storage errors
  }
  applyDocumentLang(locale.value);
}

export function useI18n() {
  const languageOptions = computed(() => [
    { value: 'system', label: t('common.languageSystem') },
    { value: 'zh-CN', label: t('common.languageZhCN') },
    { value: 'en', label: t('common.languageEn') }
  ]);

  return {
    preference,
    locale,
    languageOptions,
    t,
    setLanguage
  };
}
