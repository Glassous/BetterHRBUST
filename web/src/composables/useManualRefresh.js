import { useAcademicData } from '@/composables/useAcademicData.js';
import { useSession } from '@/composables/useSession.js';
import { useToast } from '@/composables/useToast.js';

/**
 * 手动刷新教务数据
 *
 * 顶栏同步按钮与下拉刷新共用同一套逻辑：成功后 toast 提示，
 * 会话失效时提示并跳转登录页。
 */
export function useManualRefresh() {
  const { syncing, lastSyncText, refreshAll } = useAcademicData();
  const { navigateTo } = useSession();
  const { showToast } = useToast();

  async function refresh({ silent = false } = {}) {
    const res = await refreshAll();

    if (res.expired) {
      showToast({
        title: '登录状态已失效',
        message: '请重新登录教务在线后再刷新数据',
        type: 'warning'
      });
      navigateTo('login');
      return res;
    }

    if (!silent) {
      showToast({
        title: res.success ? '数据已同步' : '部分数据同步失败',
        message: res.message,
        type: res.success ? 'success' : 'warning'
      });
    }

    return res;
  }

  return { syncing, lastSyncText, refresh };
}
