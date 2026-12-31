import { registerReferences } from './references.mjs';
import { registerInternships } from './internships.mjs';
import { registerAi } from './ai.mjs';
import { registerAssessment } from './assessment.mjs';
import { registerLearning } from './learning.mjs';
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
  registerAssessment(registry);
  registerLearning(registry);
  registerInternships(registry);
  registerAi(registry);
  registerReferences(registry);
  return registry;
}
