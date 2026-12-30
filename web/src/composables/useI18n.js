import { computed, ref } from 'vue';
import { storageGetItem, storageRemoveItem, storageSetItem } from '@/services/storage.js';
import zhCN from '@/i18n/zh-CN.json';
import en from '@/i18n/en.json';

export const LANGUAGE_STORAGE_KEY = 'better_hrbust_language';

const MESSAGES = {
  'zh-CN': zhCN,
  en
};

export const LANGUAGE_OPTIONS = [
  { value: 'system', labelKey: 'language.system' },
  { value: 'zh-CN', label: '简体中文' },
  { value: 'en', label: 'English' }
];

function normalizePreference(value) {
  if (value === 'zh-CN' || value === 'en') return value;
  return 'system';
}

export function resolveSystemLocale(languages) {
  const candidates = Array.isArray(languages) && languages.length > 0
    ? languages
    : typeof navigator !== 'undefined'
      ? (navigator.languages?.length ? navigator.languages : [navigator.language])
      : [];

  for (const raw of candidates) {
    if (!raw || typeof raw !== 'string') continue;
    const normalized = raw.trim().toLowerCase().replace(/_/g, '-');
    if (normalized.startsWith('en')) return 'en';
    if (normalized.startsWith('zh')) return 'zh-CN';
  }
  return 'zh-CN';
}

function getByPath(obj, path) {
  if (!obj || typeof path !== 'string') return undefined;
  const parts = path.split('.');
  let current = obj;
  for (const part of parts) {
    if (current == null || typeof current !== 'object') return undefined;
    current = current[part];
  }
  return current;
}

function interpolate(template, params) {
  if (typeof template !== 'string') return template;
  if (!params || typeof params !== 'object') return template;
  return template.replace(/\{(\w+)\}/g, (_, key) => {
    const val = params[key];
    return val === undefined || val === null ? '' : String(val);
  });
}

const preference = ref(normalizePreference(storageGetItem(LANGUAGE_STORAGE_KEY)));
const systemLocale = ref(resolveSystemLocale());

const locale = computed(() => {
  if (preference.value === 'zh-CN' || preference.value === 'en') return preference.value;
  return systemLocale.value;
});

function syncDocumentLang(lang) {
  if (typeof document === 'undefined' || !document.documentElement) return;
  document.documentElement.lang = lang;
}

function setPreference(next) {
  const normalized = normalizePreference(next);
  preference.value = normalized;
  if (normalized === 'system') {
    storageRemoveItem(LANGUAGE_STORAGE_KEY);
    systemLocale.value = resolveSystemLocale();
  } else {
    storageSetItem(LANGUAGE_STORAGE_KEY, normalized);
  }
  syncDocumentLang(locale.value);
}

export function t(key, params, overrideLocale) {
  const active = overrideLocale || locale.value;
  const primary = MESSAGES[active] || MESSAGES['zh-CN'];
  const fallback = MESSAGES['zh-CN'];
  const raw = getByPath(primary, key) ?? getByPath(fallback, key);
  if (raw === undefined) return key;
  return interpolate(String(raw), params);
}

const COURSE_TYPE_MAP = {
  必修: 'courseType.required',
  必修课: 'courseType.required',
  限选: 'courseType.restrictedElective',
  限选课: 'courseType.restrictedElective',
  任选: 'courseType.freeElective',
  任选课: 'courseType.freeElective'
};

export function translateCourseType(raw) {
  const text = String(raw || '').trim();
  if (!text) return '';
  const key = COURSE_TYPE_MAP[text];
  if (key) return t(key);
  if (locale.value === 'en') {
    if (text.includes('必修')) return t('courseType.required');
    if (text.includes('限选')) return t('courseType.restrictedElective');
    if (text.includes('任选')) return t('courseType.freeElective');
  }
  return text;
}

const GRADE_LEVEL_MAP = {
  优秀: 'gradeLevel.excellent',
  优: 'gradeLevel.excellent',
  良好: 'gradeLevel.good',
  良: 'gradeLevel.good',
  中等: 'gradeLevel.fair',
  中: 'gradeLevel.fair',
  及格: 'gradeLevel.pass',
  通过: 'gradeLevel.pass',
  不及格: 'gradeLevel.fail',
  不通过: 'gradeLevel.fail'
};

export function translateGradeLevel(raw) {
  const text = String(raw || '').trim();
  if (!text) return '';
  const key = GRADE_LEVEL_MAP[text];
  if (key) return t(key);
  return text;
}

/** 1 (Mon) – 7 (Sun) */
export function formatWeekday(day) {
  const n = Number(day);
  if (n >= 1 && n <= 7) return t(`weekday.${n}`);
  return String(day ?? '');
}

export function formatWeek(n) {
  return t('week.number', { n });
}

export function formatWeekRange(start, end) {
  return t('week.range', { start, end });
}

/** Unambiguous ISO date YYYY-MM-DD */
export function formatDateISO(input) {
  if (!input) return '';
  const d = input instanceof Date ? input : new Date(input);
  if (Number.isNaN(d.getTime())) return String(input);
  const pad = n => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

/** 24-hour time HH:mm */
export function formatTime24(input) {
  if (!input) return '';
  const d = input instanceof Date ? input : new Date(input);
  if (Number.isNaN(d.getTime())) return String(input);
  const pad = n => String(n).padStart(2, '0');
  return `${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

// Listen to OS/browser language changes when following system
if (typeof window !== 'undefined' && typeof window.addEventListener === 'function') {
  window.addEventListener('languagechange', () => {
    systemLocale.value = resolveSystemLocale();
    if (preference.value === 'system') {
      syncDocumentLang(locale.value);
    }
  });

  // Cross-tab sync
  window.addEventListener('storage', event => {
    if (event.key !== LANGUAGE_STORAGE_KEY) return;
    const next = normalizePreference(event.newValue);
    if (next === preference.value) return;
    preference.value = next;
    syncDocumentLang(locale.value);
  });
}

// Initial html[lang] sync
syncDocumentLang(locale.value);

export function useI18n() {
  const languageOptions = computed(() =>
    LANGUAGE_OPTIONS.map(opt => ({
      value: opt.value,
      label: opt.labelKey ? t(opt.labelKey) : opt.label
    }))
  );

  return {
    t,
    locale,
    preference,
    setPreference,
    LANGUAGE_OPTIONS,
    languageOptions,
    translateCourseType,
    translateGradeLevel,
    formatWeekday,
    formatWeek,
    formatWeekRange,
    formatDateISO,
    formatTime24
  };
}
