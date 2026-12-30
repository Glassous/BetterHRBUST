import { computed, ref, onMounted, onUnmounted, watch } from 'vue';
import { storageGetItem, storageSetItem } from '@/services/storage.js';
import { useAiChat } from '@/composables/useAiChat.js';
import { useSession } from '@/composables/useSession.js';
import { hasExamWithoutRoom, upcomingExamOverlap } from '@/utils/examRoomReminder.js';
import { useAcademicData } from '@/composables/useAcademicData.js';
import { HINT_STORAGE_KEY, HINTS, chooseMascotHint, parseHintPreference, recordMascotHint } from '@/utils/mascotHintPolicy.js';

function readPreference() {
  try { return parseHintPreference(storageGetItem(HINT_STORAGE_KEY)); }
  catch { return parseHintPreference(null); }
}
const preference = ref(readPreference());
const storageError = ref(false);

// Storage facade may silently ignore a failed write; do not show reminders repeatedly in that case.
function persist(next) {
  preference.value = next;
  try {
    const json = JSON.stringify(next);
    storageSetItem(HINT_STORAGE_KEY, json);
    storageError.value = storageGetItem(HINT_STORAGE_KEY) !== json;
  } catch { storageError.value = true; }
  return !storageError.value;
}

export function useMascotHintPreference() {
  return {
    enabled: computed(() => preference.value.enabled),
    storageError,
    setEnabled(enabled) { persist({ ...preference.value, enabled: Boolean(enabled) }); }
  };
}

// Exactly one controller is mounted in AppLayout. It never sends a message to an LLM.
export function useMascotHints(readContext) {
  const current = ref(null);
  const { isLoggedIn, authChecked, isCheckingAuth, isLoggingIn, isPreparingAccount, isSessionExpired } = useSession();
  const { syncing, timetableCombine, exams, syncMeta } = useAcademicData();
  const overlap = () => upcomingExamOverlap(exams.value,syncMeta.lastSyncAt,syncMeta.lastError,Date.now());
  const roomMissing = () => hasExamWithoutRoom(exams.value,syncMeta.lastSyncAt,syncMeta.lastError,Date.now());
  const { open: aiOpen } = useAiChat();
  let tickTimer, observer;
  // Wait for a quiet moment after startup or the last interaction.
  const IDLE_MS = 8_000;
  let interactionAt = Date.now();

  function occupied() {
    const context = readContext();
    return context.blocked || aiOpen.value || syncing.value || !isLoggedIn.value
      || !authChecked.value || isCheckingAuth.value || isLoggingIn.value || isPreparingAccount.value
      || isSessionExpired.value || document.visibilityState !== 'visible'
      || Boolean(document.querySelector('dialog[open], [role="dialog"][aria-modal="true"], [role="menu"], [data-bth-hints-block]'));
  }

  function dismiss() { current.value = null; }

  function irrelevant() {
    return occupied() || !preference.value.enabled || current.value?.tab !== readContext().tab
      || (current.value?.needsMissingRoom && !roomMissing())
      || (current.value?.needsOverlap && current.value.text !== overlap()?.text)
      || (current.value?.requiresTimetable && !timetableCombine.value?.cells?.length);
  }

  function refresh() {
    if (current.value) {
      if (irrelevant()) dismiss();
      return;
    }
    if (!preference.value.enabled || preference.value.seen.length === HINTS.length || storageError.value || occupied() || !document.hasFocus() || Date.now() - interactionAt < IDLE_MS) return;
    if (document.activeElement?.matches('input, textarea, select, [contenteditable="true"]')) return;
    const hint = chooseMascotHint(preference.value, {
      ...readContext(),
      overlap: overlap(), missingRoom: roomMissing(), hasTimetable: Boolean(timetableCombine.value?.cells?.length)
    }, Date.now());
    if (!hint) return;
    // Re-read prior to claiming the hint, so a later-opened tab respects other tabs' choices.
    const latest = readPreference();
    const candidate = chooseMascotHint(latest, {
      ...readContext(),
      overlap: overlap(), missingRoom: roomMissing(), hasTimetable: Boolean(timetableCombine.value?.cells?.length)
    }, Date.now());
    if (!candidate) { preference.value = latest; return; }
    if (persist(recordMascotHint(latest, candidate.id, Date.now()))) current.value = candidate;
  }

  function onInteraction() { interactionAt = Date.now(); }
  function onVisibility() { onInteraction(); refresh(); }
  function onStorage(event) {
    if (event.key !== HINT_STORAGE_KEY && event.key !== null) return;
    preference.value = readPreference();
    dismiss();
    onInteraction();
  }

  // Observe auth, AI and navigation immediately; dialog mutations are observed only to dismiss an open hint.
  watch(() => [readContext().tab, readContext().blocked, aiOpen.value, syncing.value,
    isLoggedIn.value, authChecked.value, isCheckingAuth.value, isLoggingIn.value,
    isPreparingAccount.value, isSessionExpired.value, preference.value.enabled, timetableCombine.value?.cells?.length], () => {
    if (current.value && irrelevant()) dismiss();
    onInteraction();
  });

  onMounted(() => {
    tickTimer = window.setInterval(refresh, 2_000);
    window.addEventListener('storage', onStorage);
    window.addEventListener('pointerdown', onInteraction, { passive: true });
    window.addEventListener('keydown', onInteraction);
    window.addEventListener('wheel', onInteraction, { passive: true });
    document.addEventListener('visibilitychange', onVisibility);
    observer = new MutationObserver(() => { if (current.value && irrelevant()) dismiss(); });
  });
  watch(current, hint => {
    observer?.disconnect();
    if (hint) {
      if (irrelevant()) dismiss();
      else observer?.observe(document.body, {
        subtree: true, childList: true, attributes: true, attributeFilter: ['open', 'aria-modal']
      });
    }
  });
  onUnmounted(() => {
    window.clearInterval(tickTimer);
    window.removeEventListener('storage', onStorage);
    window.removeEventListener('pointerdown', onInteraction);
    window.removeEventListener('keydown', onInteraction);
    window.removeEventListener('wheel', onInteraction);
    document.removeEventListener('visibilitychange', onVisibility);
    observer?.disconnect();
  });
  return { current, dismiss };
}
