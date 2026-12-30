import { registerRecruitment } from './recruitment.mjs';
import { registerCompany } from './company.mjs';
import { registerSearch } from './search.mjs';
import { registerProfile } from './profile.mjs';
import { registerIdentity } from './identity.mjs';

/** @returns {import('../engine/verify.mjs').Adapters} */
export function adapters() {
  const registry = new Map();
  registerIdentity(registry);
  registerProfile(registry);
  registerCompany(registry);
  registerSearch(registry);
  registerRecruitment(registry);
  return registry;
}
