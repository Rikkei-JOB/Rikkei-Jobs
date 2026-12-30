import { registerIdentity } from './identity.mjs';

/** @returns {import('../engine/verify.mjs').Adapters} */
export function adapters() {
  const registry = new Map();
  registerIdentity(registry);
  return registry;
}
