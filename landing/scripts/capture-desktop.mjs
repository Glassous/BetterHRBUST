import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const landingDir = path.resolve(__dirname, '..');
const desktopDir = path.resolve(landingDir, '../desktop');
const outputDir = path.resolve(landingDir, 'public/screenshots');
fs.mkdirSync(outputDir, { recursive: true });

execFileSync('go', ['run', './cmd/preview-render', '-out', outputDir], {
  cwd: desktopDir,
  stdio: 'inherit'
});
