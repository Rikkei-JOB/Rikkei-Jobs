import { setTimeout as pause } from 'node:timers/promises';
import { fingerprint } from '../engine/plan.mjs';
import { sampleId } from './people.mjs';

/** @import { Receipt } from '../types.mjs' */
/** @import { Adapters } from '../engine/verify.mjs' */
/** @import { SqlClient } from '../store/registry.mjs' */

/** @param {{client: SqlClient, internal: {urls: Record<string,string>, password: string},
 * env: string, scopeId: string, generation: number}} ctx
 * @param {string} companyId @returns {Promise<Receipt>} */
export async function syncSearch(ctx, companyId) {
  const { client, internal, env, scopeId, generation } = ctx;
  const { rows: [target] } = await client.query(`WITH owned AS (
    SELECT kind,key,real_id FROM sample_data.entries WHERE env=$1 AND scope_id=$2 AND generation=$3
  )
  SELECT j.id,j.created_by,u.email,a.key AS actor,b.key AS job,c.key AS company,
    (SELECT checked_at::text FROM company.candidate_sync_state WHERE id='PUBLIC') AS previous
  FROM company.jobs j JOIN public.users u ON u.id=j.created_by AND u.company_id=j.company_id
  JOIN company.company_hr h ON h.company_id=j.company_id AND h.user_id=u.id
  JOIN owned a ON a.kind='hr' AND a.real_id=u.id::text
  JOIN owned b ON b.kind='job' AND b.real_id=j.id::text
  JOIN owned c ON c.kind='company' AND c.real_id=j.company_id::text
  WHERE j.company_id=$4 AND j.status='APPROVED' AND u.role='HR' AND u.status='ACTIVE'
    AND h.locked_at IS NULL ORDER BY b.key LIMIT 1`, [env, scopeId, generation, companyId]);
  if (!target || sampleId(target.company) !== companyId || sampleId(target.job) !== target.id ||
      sampleId(target.actor) !== target.created_by ||
      target.email !== target.actor.replaceAll('/', '-') + '@sample.rikkeijobs.test') throw new Error('NO_SAMPLE_HR');
  const base = internal.urls['api-gateway'] + '/api/v1';
  const signal = AbortSignal.timeout(30000);
  const login = await fetch(base + '/auth/login', { signal, redirect: 'error', method: 'POST',
    headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ email: target.email, password: internal.password }) });
  if (!login.ok) throw new Error('HR_LOGIN_FAILED');
  const { accessToken, user } = await login.json();
  if (!accessToken || user?.id !== target.created_by || user.role !== 'HR' || user.companyId !== companyId) {
    throw new Error('HR_SCOPE_MISMATCH');
  }
  // The first call may schedule an async pull. A later call recalculates stale scores from the new index.
  while (!signal.aborted) {
    const response = await fetch(base + '/jobs/' + target.id + '/candidates?size=1', {
      signal, redirect: 'error', headers: { Authorization: 'Bearer ' + accessToken },
    });
    if (!response.ok) throw new Error('SEARCH_FAILED_' + response.status);
    const page = await response.json();
    if (page.noSkills || !Array.isArray(page.items) || page.items.some((/** @type {object} */ card) =>
      'email' in card || 'phone' in card)) throw new Error('INVALID_SEARCH_RESULT');
    const { rows: [state] } = await client.query(`SELECT synced_until,last_user_id FROM company.candidate_sync_state s
      WHERE id='PUBLIC' AND checked_at>coalesce($1::timestamptz,'-infinity')
      AND NOT EXISTS (
        SELECT 1 FROM profile.candidate_profiles p
        LEFT JOIN profile.skill_profile_states t USING(user_id)
        LEFT JOIN profile.public_candidate_ids v USING(user_id)
        LEFT JOIN company.candidate_index i USING(user_id)
        LEFT JOIN company.match_scores m ON m.user_id=p.user_id AND m.job_id=$2
        WHERE (v.user_id IS NULL)<>(i.user_id IS NULL)
          OR (v.user_id IS NOT NULL AND (i.changed_at<greatest(p.updated_at,t.skills_changed_at)
            OR m.stale IS DISTINCT FROM false))
          OR s.synced_until<greatest(p.updated_at,t.skills_changed_at)
      )`, [target.previous, target.id]);
    if (state) return { realId: target.id, fingerprint: fingerprint({ companyId, ...state }) };
    await pause(400, undefined, { signal });
  }
  throw new Error('SEARCH_TIMEOUT');
}

/** @param {Adapters} registry */
export function registerSearch(registry) {
  // Only registered children with a direct edge are internal. Derived index rows, invitations,
  // shortlists and foreign-team actions are never adopted into this dataset by matching IDs.
  const links = {
    company: [
      ['public.users', 'company_id', 'hr'], ['public.google_hr_requests', 'company_id', 'hrRequest'],
      ['recruitment.applications', 'company_id', 'application'], ['recruitment.job_invitations', 'company_id', 'jobInvitation'],
      ['recruitment.contact_requests', 'company_id', 'contactRequest'], ['recruitment.contact_access_logs', 'company_id'],
      ['recruitment.invitation_blocks', 'company_id'], ['recruitment.company_google_connections', 'company_id'],
      ['recruitment.google_oauth_attempts', 'company_id'], ['recruitment.google_oauth_audit', 'company_id'],
      ['recruitment.meet_room_provisions', 'company_id'],
    ],
    job: [['recruitment.applications', 'job_id', 'application'], ['recruitment.job_invitations', 'job_id', 'jobInvitation'],
      ['recruitment.contact_requests', 'job_id', 'contactRequest'], ['company.company_actions', 'target_id'],
      ['recruitment.internship_placements', 'job_id', 'placement'],
      ['ai.chat_conversations', 'job_id', 'conversation'], ['ai.interview_practices', 'job_id', 'practice'],
      ['ai.ai_drafts', 'target_job_id', 'draft'], ['ai.job_recommendations', 'job_id', 'recommendation', 'user_id'],
      ['learning.candidate_targets', 'job_id', 'target', 'user_id']],
    candidate: [['company.shortlists', 'user_id'], ['company.candidate_index', 'user_id'],
      ['company.match_scores', 'user_id'], ['company.job_views', 'user_id'], ['recruitment.job_invitations', 'user_id', 'jobInvitation'],
      ['recruitment.contact_requests', 'user_id', 'contactRequest'], ['recruitment.contact_access_logs', 'user_id']],
    hr: [['company.company_hr', 'user_id', 'membership', 'user_id'], ['company.jobs', 'created_by', 'job'],
      ['company.shortlists', 'created_by'], ['recruitment.job_invitations', 'invited_by', 'jobInvitation'],
      ['recruitment.contact_requests', 'created_by', 'contactRequest'], ['recruitment.contact_access_logs', 'hr_id']],
    staff: [['company.companies', 'created_by', 'company'], ['company.jobs', 'reviewed_by', 'job'],
      ['company.company_actions', 'staff_id']],
  };
  for (const [kind, probes] of Object.entries(links)) {
    const adapter = registry.get(kind);
    if (!adapter) throw new Error('MISSING_ADAPTER');
    const { rule } = adapter;
    const sources = probes.map(([table]) => {
      const [schema, name] = table.split('.');
      return { schema, name };
    });
    const sql = probes.map(([table, column, child, id = 'id']) =>
      `SELECT '${table}' AS relation,${child ? "'" + child + "'" : 'NULL'} AS kind,
       ${child ? id + '::text' : 'NULL'} AS "realId" FROM ${table} WHERE ${column}=$1`).join(' UNION ALL ');
    adapter.rule = { ...rule, sources: [...rule.sources, ...sources],
      async crossDomain(client, entry) {
        return [...await rule.crossDomain(client, entry), ...(await client.query(sql, [entry.realId])).rows];
      },
    };
  }
}
