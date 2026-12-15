/**
 * GitHub Contributors 数据服务回归：
 *  1. 分页聚合（满 100 条继续下一页，不足 100 停止）；
 *  2. 过滤机器人（type=Bot / login 以 [bot] 结尾）；
 *  3. 按 contributions 降序且保留 owner；
 *  4. 缓存命中不发请求；
 *  5. 请求失败回退过期缓存并标注 stale；
 *  6. 无缓存时请求失败抛错；
 *  7. 头像 URL 尺寸参数处理。
 */
import assert from 'node:assert/strict';

import {
  CONTRIBUTORS_CACHE_KEY,
  CONTRIBUTORS_CACHE_TTL,
  CONTRIBUTORS_MAX_PAGES,
  CONTRIBUTORS_PER_PAGE,
  filterBot,
  loadContributors,
  mergePages,
  normalizeContributors,
  withAvatarSize
} from '../src/services/githubContributors.js';

function makeStorage(initial = {}) {
  const map = new Map(Object.entries(initial));
  return {
    map,
    getItem(key) {
      return map.has(key) ? map.get(key) : null;
    },
    setItem(key, value) {
      map.set(key, String(value));
    }
  };
}

function rawContributor(login, contributions, extra = {}) {
  return {
    id: extra.id ?? login,
    login,
    avatar_url: `https://avatars.githubusercontent.com/u/${extra.u ?? 1}?v=4`,
    html_url: `https://github.com/${login}`,
    type: extra.type ?? 'User',
    contributions,
    ...extra
  };
}

// ---- 1. 过滤机器人 ----
{
  const list = [
    rawContributor('dependabot[bot]', 10, { type: 'Bot' }),
    rawContributor('github-actions[bot]', 5, { type: 'User' }),
    rawContributor('some-BOT[Bot]', 3, { type: 'User' }),
    rawContributor('Glassous', 20),
    rawContributor('contributor-a', 8, { type: 'User' })
  ];
  const filtered = filterBot(list);
  assert.deepEqual(
    filtered.map((item) => item.login),
    ['Glassous', 'contributor-a'],
    '应过滤 type=Bot 及 login 以 [bot] 结尾（大小写不敏感）'
  );

  const normalized = normalizeContributors(list);
  assert.deepEqual(
    normalized.map((item) => item.login),
    ['Glassous', 'contributor-a'],
    'normalizeContributors 同样过滤机器人'
  );
}

// ---- 2. 按贡献数降序且保留 owner ----
{
  const normalized = normalizeContributors([
    rawContributor('alice', 3),
    rawContributor('Glassous', 1),
    rawContributor('bob', 12),
    rawContributor('carol', 7),
    rawContributor('alice', 5) // 重复 login：保留更高贡献数
  ]);
  assert.deepEqual(
    normalized.map((item) => [item.login, item.contributions]),
    [['bob', 12], ['carol', 7], ['alice', 5], ['Glassous', 1]],
    '按 contributions 降序、去重且不排除仓库 owner'
  );
  const owner = normalized.find((item) => item.login === 'Glassous');
  assert.ok(owner, '仓库所有者必须保留');
  assert.equal(owner.htmlUrl, 'https://github.com/Glassous');
  assert.equal(
    owner.avatarUrl,
    'https://avatars.githubusercontent.com/u/1?v=4&s=96',
    '已有 query 的头像追加 &s=96'
  );
}

// ---- 3. 分页聚合 ----
{
  const page1 = Array.from({ length: CONTRIBUTORS_PER_PAGE }, (_, index) =>
    rawContributor(`user-${String(index).padStart(3, '0')}`, index + 1)
  );
  const page2 = [
    rawContributor('tiny-contributor', 2),
    rawContributor('Glassous', 1),
    rawContributor('other[bot]', 99, { type: 'Bot' })
  ];

  assert.deepEqual(
    mergePages([page1, page2]).map((item) => item.login)[0],
    'user-099',
    'mergePages 聚合后按贡献数降序'
  );

  const calls = [];
  const storage = makeStorage();
  const nowValue = 1_700_000_000_000;
  const fetchImpl = async (url, options) => {
    calls.push({ url, options });
    const page = new URL(url).searchParams.get('page');
    const data = page === '1' ? page1 : page2;
    return {
      ok: true,
      status: 200,
      json: async () => data
    };
  };

  const result = await loadContributors({
    fetchImpl,
    storage,
    now: () => nowValue,
    timeoutMs: 0
  });

  assert.equal(calls.length, 2, '第一页满 100 条后请求第二页，第二页不足 100 条即停止');
  assert.match(calls[0].url, new RegExp(`per_page=${CONTRIBUTORS_PER_PAGE}&page=1`));
  assert.match(calls[1].url, new RegExp(`per_page=${CONTRIBUTORS_PER_PAGE}&page=2`));
  assert.equal(calls[0].options.headers.Accept, 'application/vnd.github+json');
  assert.equal(result.fromCache, false);
  assert.equal(result.stale, false);
  assert.equal(result.contributors.length, CONTRIBUTORS_PER_PAGE + 2, '保留 owner 与普通贡献者，过滤机器人');
  assert.equal(result.contributors[0].login, 'user-099');
  assert.equal(result.contributors.find((item) => item.login === 'Glassous').contributions, 1);
  assert.equal(result.contributors.some((item) => item.login.includes('[bot]')), false);

  const stored = JSON.parse(storage.map.get(CONTRIBUTORS_CACHE_KEY));
  assert.equal(stored.fetchedAt, nowValue);
  assert.equal(stored.contributors.length, result.contributors.length, '成功结果写入本地缓存');
}

// ---- 4. 缓存命中不发请求 ----
{
  const cachedPayload = {
    fetchedAt: 1_000_000,
    contributors: [
      { id: 1, login: 'Glassous', avatarUrl: 'https://avatars.githubusercontent.com/u/1?v=4&s=96', htmlUrl: 'https://github.com/Glassous', contributions: 9 }
    ]
  };
  const storage = makeStorage({ [CONTRIBUTORS_CACHE_KEY]: JSON.stringify(cachedPayload) });
  let fetchCalls = 0;
  const result = await loadContributors({
    storage,
    now: () => cachedPayload.fetchedAt + CONTRIBUTORS_CACHE_TTL - 1000,
    fetchImpl: async () => {
      fetchCalls += 1;
      return { ok: true, status: 200, json: async () => [] };
    }
  });
  assert.equal(fetchCalls, 0, '缓存有效期内不得发起请求');
  assert.equal(result.fromCache, true);
  assert.equal(result.stale, false);
  assert.equal(result.contributors.length, 1);
  assert.equal(result.contributors[0].login, 'Glassous');
  assert.equal(result.contributors[0].avatarUrl, 'https://avatars.githubusercontent.com/u/1?v=4&s=96', '缓存头像不重复拼接参数');
}

// ---- 5. 请求失败回退过期缓存 ----
{
  const expiredAt = 2_000_000;
  const storage = makeStorage({
    [CONTRIBUTORS_CACHE_KEY]: JSON.stringify({
      fetchedAt: expiredAt,
      contributors: [
        { id: 2, login: 'cached-user', avatarUrl: 'https://avatars.githubusercontent.com/u/2?s=96', htmlUrl: 'https://github.com/cached-user', contributions: 4 }
      ]
    })
  });
  let fetchCalls = 0;
  const result = await loadContributors({
    storage,
    now: () => expiredAt + CONTRIBUTORS_CACHE_TTL + 1,
    fetchImpl: async () => {
      fetchCalls += 1;
      return { ok: false, status: 403, json: async () => ({ message: 'rate limit' }) };
    },
    timeoutMs: 0
  });
  assert.equal(fetchCalls, 1, '过期缓存应尝试刷新');
  assert.equal(result.fromCache, true);
  assert.equal(result.stale, true, '失败回退缓存标记 stale');
  assert.deepEqual(result.contributors.map((item) => item.login), ['cached-user']);

  // 网络异常（fetch reject）同样回退缓存，不抛错
  const networkFallback = await loadContributors({
    storage,
    now: () => expiredAt + CONTRIBUTORS_CACHE_TTL + 1,
    fetchImpl: async () => {
      throw new TypeError('Failed to fetch');
    },
    timeoutMs: 0
  });
  assert.equal(networkFallback.stale, true);
  assert.equal(networkFallback.contributors[0].login, 'cached-user');
}

// ---- 6. 无缓存且请求失败抛错 ----
{
  const storage = makeStorage();
  await assert.rejects(
    () =>
      loadContributors({
        storage,
        now: () => 5_000_000,
        fetchImpl: async () => {
          throw new TypeError('Failed to fetch');
        },
        timeoutMs: 0
      }),
    /Failed to fetch|GitHub API/,
    '无缓存时错误向上抛出'
  );

  await assert.rejects(
    () =>
      loadContributors({
        storage,
        now: () => 5_000_000,
        fetchImpl: async () => ({ ok: false, status: 500, json: async () => ({}) }),
        timeoutMs: 0
      }),
    /500/,
    '非 2xx 响应视为失败'
  );
}

// ---- 7. 缓存损坏安全忽略 + 头像 URL 处理 ----
{
  const storage = makeStorage({ [CONTRIBUTORS_CACHE_KEY]: '{not json' });
  let fetchCalls = 0;
  const result = await loadContributors({
    storage,
    now: () => 1000,
    fetchImpl: async () => {
      fetchCalls += 1;
      return {
        ok: true,
        status: 200,
        json: async () => [rawContributor('Glassous', 1)]
      };
    },
    timeoutMs: 0
  });
  assert.equal(fetchCalls, 1, '损坏缓存被忽略并重新请求');
  assert.equal(result.contributors[0].login, 'Glassous');

  assert.equal(withAvatarSize('https://a.example/u/1?v=4', 96), 'https://a.example/u/1?v=4&s=96');
  assert.equal(withAvatarSize('https://a.example/u/1', 96), 'https://a.example/u/1?s=96');
  assert.equal(withAvatarSize('https://a.example/u/1?s=64', 96), 'https://a.example/u/1?s=96');

  const noAvatar = normalizeContributors([
    { login: 'fallback-user', contributions: 2 }
  ]);
  assert.equal(
    noAvatar[0].avatarUrl,
    'https://github.com/fallback-user.png?size=96',
    '缺少 avatar_url 时使用 GitHub 头像后备地址'
  );
  assert.equal(CONTRIBUTORS_MAX_PAGES, 10);
}

console.log('PASS: Contributors 分页聚合、机器人过滤、排序、缓存与容错');
