import assert from 'node:assert/strict'
import test from 'node:test'
import { fetchLatestReleaseInfo, releaseAsset, releasePageUrl, releaseStatus } from '../src/release-service.js'
import { GITHUB_RELEASE_API, MIRROR_RELEASE_API, RELEASES } from '../src/links.js'

const tag = 'v2.99.0'
const apk = 'BetterHRBUST-2.99.0-android.apk'
const url = 'https://fixture.example/' + apk
const mirror = (stale = false, assets = [{ name: apk, downloadUrl: url }]) => ({
  code: 0, data: { tagName: tag, version: '2.99.0', stale, assets }
})
const github = { tag_name: 'v2.100.0', assets: [{ name: apk, browser_download_url: url }] }

async function mockFetch(t, mirrorPayload, githubPayload) {
  const visited = []
  t.mock.method(globalThis, 'fetch', async request => {
    visited.push(request)
    const payload = request === MIRROR_RELEASE_API ? mirrorPayload : githubPayload
    if (!payload) throw new Error('offline')
    return { ok: true, json: async () => payload }
  })
  return { result: await fetchLatestReleaseInfo(), visited }
}

test('fresh mirror avoids unnecessary GitHub request', async t => {
  const { result, visited } = await mockFetch(t, mirror(), github)
  assert.equal(result.source, 'mirror')
  assert.deepEqual(visited, [MIRROR_RELEASE_API])
  assert.equal(releaseAsset(result.release, /-android\.apk$/i).browser_download_url, url)
})
test('stale mirror selects GitHub when reachable', async t => {
  const { result, visited } = await mockFetch(t, mirror(true), github)
  assert.equal(result.source, 'github')
  assert.equal(result.release.tag_name, github.tag_name)
  assert.deepEqual(visited, [MIRROR_RELEASE_API, GITHUB_RELEASE_API])
})
test('stale mirror remains usable and labelled when GitHub is offline', async t => {
  const { result } = await mockFetch(t, mirror(true), null)
  assert.equal(result.source, 'mirror')
  assert.match(releaseStatus(result.release, result.source), /可能不是最新/)
})
test('invalid mirror metadata falls back and both offline returns null', async t => {
  const { result, visited } = await mockFetch(t, { code: 0, data: { tagName: tag } }, null)
  assert.equal(result, null)
  assert.deepEqual(visited, [MIRROR_RELEASE_API, GITHUB_RELEASE_API])
  assert.equal(releasePageUrl(result), RELEASES + '/latest')
  assert.match(releaseStatus(result, 'fallback'), /未能获取/)
  assert.match(releaseStatus(result, 'loading'), /正在核对/)
})
test('mirror uses safe HTTPS fallback URL and filters malformed entries', async t => {
  const { result } = await mockFetch(t, mirror(false, [
    null, { name: apk, downloadUrl: 'javascript:alert(1)', githubUrl: url },
    { name: 'Other.exe', downloadUrl: 'http://fixture.example/Other.exe' },
    { name: 'Other.zip', downloadUrl: 'https://user:secret@fixture.example/Other.zip' },
    { name: null, downloadUrl: url }
  ]), null)
  assert.equal(result.release.assets.length, 1)
  assert.equal(result.release.assets[0].browser_download_url, url)
})
test('official APK/IPA selection ignores debug and unrelated filenames and invalid URLs', () => {
  const assets = [
    null,
    { name: 'BetterHRBUST-2.99.0-android-debug.apk', browser_download_url: url },
    { name: apk, browser_download_url: 'data:text/html,invalid' },
    { name: apk, browser_download_url: url },
    { name: 'AnotherApp.ipa', browser_download_url: url }
  ]
  assert.equal(releaseAsset({ assets }, /-android\.apk$/i), assets[3])
  assert.equal(releaseAsset({ assets }, /-ios-unsigned\.ipa$/i), null)
  assert.equal(releasePageUrl({ tag_name: tag, html_url: 'javascript:invalid' }), RELEASES + '/tag/' + tag)
})
