/**
 * AI 对话抽屉状态（模块级单例，与项目其它 composable 一致）
 *
 * 语义对齐 TUI 的聊天抽屉：
 *  - 抽屉关闭时事件仍写入 entries（用户在生成中途关掉再打开，不该看到残缺回答）；
 *  - ctrl+n 清空会同时丢弃会话历史；
 *  - 流式期间 assistant 条目置 pending，由渲染层决定"流式纯文本、完成后 Markdown"；
 *  - 未就绪时把 Ready 的原因作为错误条目展示，而不是静默不发。
 */

import { computed, ref } from 'vue';
import { aiReadiness, loadAiConfig, providerHost, resetAiConfig, saveAiConfig } from '@/services/ai/config.js';
import { applyTimetableProposal, buildToolset } from '@/services/ai/tools.js';
import { createSession } from '@/services/ai/session.js';
import { useAcademicData } from '@/composables/useAcademicData.js';
import { storageGetItem, storageSetItem } from '@/services/storage.js';

const SESSIONS_KEY = 'better_hrbust_ai_sessions';
const MAX_SAVED_SESSIONS = 30;

function loadStoredSessions() {
  try {
    const raw = storageGetItem(SESSIONS_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function saveStoredSessions(list) {
  try {
    storageSetItem(SESSIONS_KEY, JSON.stringify(list.slice(0, MAX_SAVED_SESSIONS)));
  } catch {
    // 忽略存储配额错误
  }
}

/** 抽屉开关 */
const open = ref(false);
/** 配置视图（{config, hasKey, mode, apiKey, apiKeyMasked, path}） */
const view = ref(null);
/** 对话条目：role = user / assistant / tool / error / notice / proposal；pending 表示流式中 */
const entries = ref([]);
const streaming = ref(false);
const round = ref(0);
const input = ref('');
const pendingImage = ref('');
const lastError = ref('');
/** 流式期间用于展示"思考中"的占位条目标记 */
const reasoningEntryId = ref(0);
/** 多会话历史列表 */
const sessions = ref(loadStoredSessions());
const activeSessionId = ref(sessions.value[0]?.id || '');

let session = null;
let toolsetSignature = '';
let controller = null;
let entryCounter = 0;

if (activeSessionId.value) {
  const initial = sessions.value.find(s => s.id === activeSessionId.value);
  if (initial && Array.isArray(initial.entries)) {
    entries.value = initial.entries.map(e => ({ ...e, id: ++entryCounter, pending: false }));
  }
}

const readiness = computed(() => aiReadiness(view.value));
const ready = computed(() => readiness.value.ready);
const provider = computed(() => providerHost(view.value?.config?.base_url));
const canChat = computed(() => ready.value && !streaming.value);

function entryId() {
  entryCounter += 1;
  return entryCounter;
}

function pushEntry(role, text, extra = {}) {
  const entry = { id: entryId(), role, text, pending: false, ...extra };
  entries.value.push(entry);
  return entry;
}

function lastEntry() {
  return entries.value[entries.value.length - 1];
}

/** 正文增量：接到末尾的 pending assistant 上，否则新开一条 */
function appendText(text) {
  if (!text) return;
  const last = lastEntry();
  if (last && last.role === 'assistant' && last.pending) {
    last.text += text;
    return;
  }
  pushEntry('assistant', text, { pending: true });
}

/** 推理内容只放一条"思考中…"占位，不展示原文（也不进入历史） */
function markReasoning() {
  if (reasoningEntryId.value) return;
  const entry = pushEntry('notice', '思考中…', { reasoning: true });
  reasoningEntryId.value = entry.id;
}

function dropReasoningPlaceholder() {
  if (!reasoningEntryId.value) return;
  entries.value = entries.value.filter(item => item.id !== reasoningEntryId.value);
  reasoningEntryId.value = 0;
}

/** 刷新配置（设置页保存后调用） */
async function refreshConfig() {
  view.value = await loadAiConfig();
  // 配置变化后工具集可能变化（发送学籍开关），让下一次提问重建会话
  session = null;
  toolsetSignature = '';
  return view.value;
}

async function ensureConfig() {
  if (!view.value) await refreshConfig();
  return view.value;
}

/** 保存配置并让对话侧立刻用上新值 */
async function applyConfig(patch) {
  view.value = await saveAiConfig(patch);
  session = null;
  toolsetSignature = '';
  return view.value;
}

async function clearConfig() {
  view.value = await resetAiConfig();
  session = null;
  toolsetSignature = '';
  reset();
  return view.value;
}

function persistActiveSession() {
  const cleanEntries = entries.value
    .filter(e => !e.reasoning && e.role !== 'notice')
    .map(e => ({
      role: e.role,
      text: e.text,
      hadImage: !!e.hadImage,
      proposal: e.proposal ? { ...e.proposal } : undefined
    }));
  if (cleanEntries.length === 0) return;

  const firstUser = cleanEntries.find(e => e.role === 'user')?.text || '新对话';
  const title = firstUser.replace(/\s+/g, ' ').trim().slice(0, 28) || '新对话';
  const wireMessages = session ? session.getMessages() : [];

  if (!activeSessionId.value) {
    activeSessionId.value = `ai_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`;
  }
  const record = {
    id: activeSessionId.value,
    title,
    updatedAt: Date.now(),
    entries: cleanEntries,
    wireMessages
  };
  const next = [record, ...sessions.value.filter(s => s.id !== activeSessionId.value)].slice(0, MAX_SAVED_SESSIONS);
  sessions.value = next;
  saveStoredSessions(next);
}

function ensureSession() {
  const config = view.value?.config || {};
  const signature = `${config.send_profile ? '1' : '0'}:${config.max_tool_rounds}`;
  if (session && signature === toolsetSignature) return session;
  const toolset = buildToolset({ sendProfile: !!config.send_profile });
  session = createSession({
    view: view.value,
    toolset,
    maxToolRounds: Number(config.max_tool_rounds) || 8
  });
  if (activeSessionId.value) {
    const saved = sessions.value.find(s => s.id === activeSessionId.value);
    if (saved && Array.isArray(saved.wireMessages)) {
      session.loadMessages(saved.wireMessages);
    }
  }
  toolsetSignature = signature;
  return session;
}

function newSession() {
  cancel();
  session = null;
  toolsetSignature = '';
  activeSessionId.value = '';
  entries.value = [];
  streaming.value = false;
  round.value = 0;
  lastError.value = '';
  reasoningEntryId.value = 0;
  input.value = '';
  pendingImage.value = '';
}

function switchSession(id) {
  if (!id || id === activeSessionId.value) return;
  cancel();
  const target = sessions.value.find(s => s.id === id);
  if (!target) return;
  session = null;
  toolsetSignature = '';
  activeSessionId.value = target.id;
  entries.value = (target.entries || []).map(e => ({ ...e, id: entryId(), pending: false }));
  streaming.value = false;
  round.value = 0;
  lastError.value = '';
  reasoningEntryId.value = 0;
  pendingImage.value = '';
}

function deleteSession(id) {
  if (!id) return;
  const next = sessions.value.filter(s => s.id !== id);
  sessions.value = next;
  saveStoredSessions(next);
  if (activeSessionId.value === id) {
    if (next.length > 0) {
      switchSession(next[0].id);
    } else {
      newSession();
    }
  }
}

function cancel() {
  if (controller) {
    controller.abort();
    controller = null;
  }
}

/** 清空当前对话（开启新会话） */
function reset() {
  newSession();
}

/** 打开/关闭抽屉 */
async function toggle(next) {
  const value = typeof next === 'boolean' ? next : !open.value;
  open.value = value;
  if (value) {
    await ensureConfig().catch(() => {});
  }
}

/** 发一条提问 */
async function send() {
  const prompt = String(input.value || '').trim();
  const imageDataUrl = String(pendingImage.value || '').trim();
  if ((!prompt && !imageDataUrl) || streaming.value) return;

  const current = await ensureConfig().catch(() => null);
  const state = aiReadiness(current);
  if (!state.ready) {
    pushEntry('error', state.reason);
    return;
  }

  input.value = '';
  pendingImage.value = '';
  lastError.value = '';
  pushEntry('user', prompt || '请分析这张图片', {
    hadImage: !!imageDataUrl,
    imagePreview: imageDataUrl || undefined
  });
  streaming.value = true;
  round.value = 0;

  const active = ensureSession();
  controller = new AbortController();

  try {
    await active.ask(prompt, {
      imageDataUrl,
      signal: controller.signal,
      onEvent: event => {
        // 抽屉关闭时也照常写入 entries：否则重开会看到残缺回答
        if (event.kind === 'round') {
          round.value = event.round || 0;
          return;
        }
        if (event.kind === 'text') {
          dropReasoningPlaceholder();
          appendText(event.text);
          return;
        }
        if (event.kind === 'reasoning') {
          markReasoning();
          return;
        }
        if (event.kind === 'proposal' && event.proposal) {
          dropReasoningPlaceholder();
          pushEntry('proposal', event.proposal.title, { proposal: event.proposal });
          return;
        }
        if (event.kind === 'tool_start') {
          dropReasoningPlaceholder();
          pushEntry('tool', event.text, { pending: true });
          return;
        }
        if (event.kind === 'tool_end') {
          const last = lastEntry();
          if (last && last.role === 'tool' && last.pending) {
            last.text = `${last.text} · ${event.text}`;
            last.pending = false;
          } else {
            pushEntry('tool', `工具${event.text}`);
          }
        }
      }
    });
  } catch (err) {
    lastError.value = String(err?.message || err);
    pushEntry('error', lastError.value);
  } finally {
    dropReasoningPlaceholder();
    const last = lastEntry();
    if (last && last.role === 'assistant' && last.pending) last.pending = false;
    streaming.value = false;
    round.value = 0;
    controller = null;
    persistActiveSession();
  }
}

function confirmProposal(id) {
  const entry = entries.value.find(e => e.id === id && e.role === 'proposal' && e.proposal);
  if (!entry || entry.proposal.status !== 'pending') return false;
  const academicData = useAcademicData();
  const ok = applyTimetableProposal(entry.proposal, academicData);
  if (ok) {
    entry.proposal = { ...entry.proposal, status: 'applied' };
    persistActiveSession();
  }
  return ok;
}

function rejectProposal(id) {
  const entry = entries.value.find(e => e.id === id && e.role === 'proposal' && e.proposal);
  if (!entry || entry.proposal.status !== 'pending') return;
  entry.proposal = { ...entry.proposal, status: 'cancelled' };
  persistActiveSession();
}

export function useAiChat() {
  return {
    // 状态
    open,
    view,
    entries,
    streaming,
    round,
    input,
    pendingImage,
    lastError,
    readiness,
    ready,
    provider,
    canChat,
    sessions,
    activeSessionId,
    // 行为
    toggle,
    send,
    cancel,
    reset,
    newSession,
    switchSession,
    deleteSession,
    confirmProposal,
    rejectProposal,
    refreshConfig,
    applyConfig,
    clearConfig
  };
}
