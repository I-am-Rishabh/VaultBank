// Runs vitest from the project's canonical path. On Windows a terminal opened in "e:\..." (lower-case
// drive, as VS Code does) makes Node load two copies of vitest, one per spelling of the path, and every
// suite then fails with "Cannot read properties of undefined (reading 'config')".
import { spawnSync } from 'node:child_process';
import { realpathSync } from 'node:fs';
import { join } from 'node:path';

const root = realpathSync.native(process.cwd());
const bin = join(root, 'node_modules', 'vitest', 'vitest.mjs');
const { status } = spawnSync(process.execPath, [bin, ...process.argv.slice(2)], { cwd: root, stdio: 'inherit' });
process.exit(status ?? 1);
