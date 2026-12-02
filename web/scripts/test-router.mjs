import assert from 'node:assert/strict';
import test from 'node:test';
import {
  DEFAULT_TAB,
  isValidTab,
  parseTabFromPath,
  pathForTab,
  resolveInitialTab,
  subscribeRouteChange,
  syncBrowserUrl
} from '../src/utils/router.js';
import { TAB_TITLES } from '../src/utils/tabTitles.js';

function createMockWindow(initialPath = '/') {
  const listeners = new Map();
  const calls = [];
  const win = {
    location: { pathname: initialPath },
    history: {
      pushState(state, title, url) {
        calls.push({ method: 'pushState', state, title, url });
        win.location.pathname = url;
      },
      replaceState(state, title, url) {
        calls.push({ method: 'replaceState', state, title, url });
        win.location.pathname = url;
      }
    },
    addEventListener(type, fn) {
      if (!listeners.has(type)) listeners.set(type, new Set());
      listeners.get(type).add(fn);
    },
    removeEventListener(type, fn) {
      listeners.get(type)?.delete(fn);
    },
    dispatchPopState(pathname) {
      win.location.pathname = pathname;
      for (const fn of listeners.get('popstate') || []) {
        fn({ type: 'popstate' });
      }
    },
    calls,
    listeners
  };
  return win;
}

test('parseTabFromPath 与 pathForTab 双向映射正确', () => {
  assert.equal(parseTabFromPath('/'), DEFAULT_TAB);
  assert.equal(parseTabFromPath('/dashboard'), DEFAULT_TAB);
  assert.equal(parseTabFromPath('/dashboard/'), DEFAULT_TAB);
  assert.equal(parseTabFromPath('/timetable'), 'timetable');
  assert.equal(parseTabFromPath('/course-search/'), 'course-search');
  assert.equal(parseTabFromPath('/not-a-tab'), DEFAULT_TAB);

  assert.equal(pathForTab('dashboard'), '/');
  assert.equal(pathForTab('timetable'), '/timetable');
  assert.equal(pathForTab('course-search'), '/course-search');
  assert.equal(pathForTab('unknown'), '/');

  // 所有 TAB_TITLES 键都能往返映射
  for (const tab of Object.keys(TAB_TITLES)) {
    assert.equal(isValidTab(tab), true);
    assert.equal(parseTabFromPath(pathForTab(tab)), tab);
  }
});

test('支持自定义 BASE_URL 前缀', () => {
  assert.equal(parseTabFromPath('/sub/', '/sub/'), DEFAULT_TAB);
  assert.equal(parseTabFromPath('/sub/score', '/sub/'), 'score');
  assert.equal(pathForTab('dashboard', '/sub/'), '/sub/');
  assert.equal(pathForTab('score', '/sub/'), '/sub/score');
});

test('resolveInitialTab 保留当前页面并在无效或 /dashboard 路径时 replaceState 归一', () => {
  const prevWindow = globalThis.window;
  try {
    globalThis.window = createMockWindow('/exam');
    assert.equal(resolveInitialTab(), 'exam');
    assert.equal(globalThis.window.calls.length, 0);

    globalThis.window = createMockWindow('/dashboard');
    assert.equal(resolveInitialTab(), 'dashboard');
    assert.deepEqual(globalThis.window.calls, [
      { method: 'replaceState', state: { tab: 'dashboard' }, title: '', url: '/' }
    ]);

    globalThis.window = createMockWindow('/invalid-route');
    assert.equal(resolveInitialTab(), 'dashboard');
    assert.deepEqual(globalThis.window.calls, [
      { method: 'replaceState', state: { tab: 'dashboard' }, title: '', url: '/' }
    ]);
  } finally {
    globalThis.window = prevWindow;
  }
});

test('syncBrowserUrl 与 subscribeRouteChange 协同处理切换与浏览器前进后退', () => {
  const prevWindow = globalThis.window;
  try {
    const win = createMockWindow('/');
    globalThis.window = win;

    syncBrowserUrl('timetable');
    assert.equal(win.location.pathname, '/timetable');
    assert.equal(win.calls.length, 1);
    assert.equal(win.calls[0].method, 'pushState');

    // 重复同步同一路由不再 pushState
    syncBrowserUrl('timetable');
    assert.equal(win.calls.length, 1);

    const observed = [];
    const unsubscribe = subscribeRouteChange((tab) => observed.push(tab));
    win.dispatchPopState('/');
    win.dispatchPopState('/score');
    assert.deepEqual(observed, ['dashboard', 'score']);

    unsubscribe();
    win.dispatchPopState('/exam');
    assert.deepEqual(observed, ['dashboard', 'score']);
  } finally {
    globalThis.window = prevWindow;
  }
});
