// Prints the build version shown in the app footer: <short commit>-DD-MM-YYYY.
// The commit comes from BUILD_COMMIT or, failing that, from the .git folder (read as files: the
// Docker build stage has no git binary). The date is today's date in BUILD_TIMEZONE.
// Usage: node scripts/build-version.mjs [path/to/.git]
import { existsSync, readFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const gitDir = process.argv[2] ?? resolve(dirname(fileURLToPath(import.meta.url)), '../../.git');
const timeZone = process.env.BUILD_TIMEZONE || 'America/Sao_Paulo';

function commitFromGit(dir) {
  const head = join(dir, 'HEAD');
  if (!existsSync(head)) return '';
  const content = readFileSync(head, 'utf8').trim();
  if (!content.startsWith('ref: ')) return content; // detached HEAD holds the hash itself
  const ref = content.slice(5);
  const loose = join(dir, ref);
  if (existsSync(loose)) return readFileSync(loose, 'utf8').trim();
  const packed = join(dir, 'packed-refs');
  if (!existsSync(packed)) return '';
  const line = readFileSync(packed, 'utf8').split('\n').find((l) => l.endsWith(` ${ref}`));
  return line ? line.split(' ')[0] : '';
}

const raw = (process.env.BUILD_COMMIT || commitFromGit(gitDir)).toLowerCase();
// Only hex goes out: the value is pasted into the bundle as a JS string.
const commit = /^[0-9a-f]{7,40}$/.test(raw) ? raw.slice(0, 7) : 'nocommit';

const parts = Object.fromEntries(
  new Intl.DateTimeFormat('en-GB', { timeZone, day: '2-digit', month: '2-digit', year: 'numeric' })
    .formatToParts(new Date())
    .map((p) => [p.type, p.value]),
);
process.stdout.write(`${commit}-${parts.day}-${parts.month}-${parts.year}`);
