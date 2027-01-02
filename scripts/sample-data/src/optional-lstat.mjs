import { lstat } from 'node:fs/promises';

// Node 24's promise API rejects missing paths even with throwIfNoEntry: false.
/** @param {string} path */
export async function optionalLstat(path) {
  try {
    return await lstat(path);
  } catch (error) {
    if (error instanceof Error && 'code' in error && error.code === 'ENOENT') return undefined;
    throw error;
  }
}
