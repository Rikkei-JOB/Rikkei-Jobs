import { registerProfile } from './profile.mjs';
import { registerIdentity } from './identity.mjs';

/** @returns {import('../engine/verify.mjs').Adapters} */
export function adapters() {
  const registry = new Map();
  registerIdentity(registry);
  registerProfile(registry);
  return registry;
}
