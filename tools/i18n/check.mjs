#!/usr/bin/env node
/**
 * BetterHRBUST i18n dictionary & parity checker.
 * Verifies:
 * 1. Key parity between zh-CN.json and en.json (in shared/i18n and platform mirrors)
 * 2. Placeholder parity ({name}, %1$d, %s, etc.)
 * 3. Valid JSON syntax for iOS Localizable.xcstrings (if present)
 * 4. Inline L10n.t(zh, en) pairs in iOS Swift sources
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const root = path.resolve(__dirname, '../..');

function extractPlaceholders(str) {
  if (typeof str !== 'string') return [];
  const matches = new Set();
  for (const m of str.matchAll(/\{[a-zA-Z0-9_]+\}/g)) matches.add(m[0]);
  for (const m of str.matchAll(/%(?:\d+\$)?[sdif]/g)) matches.add(m[0]);
  return [...matches].sort();
}

function flatten(obj, prefix = '', out = {}) {
  for (const [k, v] of Object.entries(obj)) {
    const key = prefix ? `${prefix}.${k}` : k;
    if (v && typeof v === 'object' && !Array.isArray(v)) flatten(v, key, out);
    else out[key] = v;
  }
  return out;
}

function checkPair(label, zhRel, enRel) {
  const zhPath = path.join(root, zhRel);
  const enPath = path.join(root, enRel);
  if (!fs.existsSync(zhPath) && !fs.existsSync(enPath)) return 0;
  if (!fs.existsSync(zhPath) || !fs.existsSync(enPath)) {
    console.error(`[FAIL] ${label}: missing pair file (${zhRel} / ${enRel})`);
    return 1;
  }
  const zh = flatten(JSON.parse(fs.readFileSync(zhPath, 'utf8')));
  const en = flatten(JSON.parse(fs.readFileSync(enPath, 'utf8')));
  const zhKeys = new Set(Object.keys(zh));
  const enKeys = new Set(Object.keys(en));
  let errors = 0;

  for (const k of zhKeys) {
    if (!enKeys.has(k)) {
      console.error(`[FAIL] ${label}: missing en key "${k}"`);
      errors++;
    } else {
      const zp = extractPlaceholders(zh[k]);
      const ep = extractPlaceholders(en[k]);
      if (zp.join(',') !== ep.join(',')) {
        console.error(`[FAIL] ${label}: placeholder mismatch at "${k}" (zh: [${zp}] vs en: [${ep}])`);
        errors++;
      }
    }
  }
  for (const k of enKeys) {
    if (!zhKeys.has(k)) {
      console.error(`[FAIL] ${label}: extra en key "${k}"`);
      errors++;
    }
  }
  if (errors === 0) console.log(`[OK] ${label}: ${zhKeys.size} keys matched`);
  return errors;
}

function checkXcstrings(rel) {
  const p = path.join(root, rel);
  if (!fs.existsSync(p)) return 0;
  try {
    const data = JSON.parse(fs.readFileSync(p, 'utf8'));
    const strings = data.strings || {};
    let errors = 0;
    for (const [k, entry] of Object.entries(strings)) {
      const locs = entry.localizations || {};
      if (!locs.en || !locs['zh-Hans']) {
        console.error(`[FAIL] ${rel}: key "${k}" missing en or zh-Hans localization`);
        errors++;
      }
    }
    if (errors === 0) console.log(`[OK] ${rel}: ${Object.keys(strings).length} strings verified`);
    return errors;
  } catch (err) {
    console.error(`[FAIL] ${rel}: invalid JSON (${err.message})`);
    return 1;
  }
}

// iOS UI text lives in L10n.t("中文", "English") calls, so check those pairs directly.
function checkSwiftPairs(rel) {
  const dir = path.join(root, rel);
  if (!fs.existsSync(dir)) return 0;
  const files = fs.readdirSync(dir, { recursive: true }).filter((f) => f.endsWith('.swift'));
  const literal = '"((?:[^"\\\\\\n]|\\\\.)*)"';
  const pair = new RegExp(`L10n\\.t\\(\\s*${literal}\\s*,\\s*${literal}\\s*\\)`, 'g');
  let count = 0;
  let errors = 0;
  for (const file of files) {
    const src = fs.readFileSync(path.join(dir, file), 'utf8');
    for (const m of src.matchAll(pair)) {
      count++;
      const [, zh, en] = m;
      if (!en.trim() || /[\u4e00-\u9fff]/.test(en)) {
        const line = src.slice(0, m.index).split('\n').length;
        console.error(`[FAIL] ${rel}/${file}:${line}: invalid English for "${zh}": "${en}"`);
        errors++;
      }
    }
  }
  if (errors === 0) console.log(`[OK] ${rel}: ${count} L10n.t pairs verified`);
  return errors;
}

let totalErrors = 0;
totalErrors += checkPair('shared/i18n', 'shared/i18n/zh-CN.json', 'shared/i18n/en.json');
totalErrors += checkPair('core/i18n', 'core/i18n/locales/zh-CN.json', 'core/i18n/locales/en.json');
totalErrors += checkPair('web/src/i18n', 'web/src/i18n/zh-CN.json', 'web/src/i18n/en.json');
totalErrors += checkPair('admin/src/i18n', 'admin/src/i18n/zh-CN.json', 'admin/src/i18n/en.json');
totalErrors += checkPair('landing/src/i18n', 'landing/src/i18n/zh-CN.json', 'landing/src/i18n/en.json');
totalErrors += checkXcstrings('ios/BetterHRBUST/Resources/Localizable.xcstrings');
totalErrors += checkXcstrings('ios/BetterHRBUST/Resources/InfoPlist.xcstrings');
totalErrors += checkSwiftPairs('ios/BetterHRBUST');

if (totalErrors > 0) {
  console.error(`\ni18n check failed with ${totalErrors} error(s).`);
  process.exit(1);
}
console.log('\ni18n check passed.');
