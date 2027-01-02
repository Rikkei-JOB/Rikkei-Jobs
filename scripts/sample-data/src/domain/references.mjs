import { registryInstalled } from '../store/registry.mjs';
import { protect } from './learning-store.mjs';

/** @import { Adapters } from '../engine/verify.mjs' */
/** @import { SqlClient } from '../store/registry.mjs' */

// Reviewed ownership keys, including aggregates keyed by their parent.
const ownership = `candidate public.users.id
mentor public.users.id
staff public.users.id
hr public.users.id
profile profile.candidate_profiles.user_id
workProfile profile.work_profiles.user_id
cv profile.cvs.id
cvSections profile.cv_sections.cv_id
profileImage file
profilePdf file
company company.companies.id
branch company.company_branch.id
membership company.company_hr.user_id
hrRequest public.google_hr_requests.id
job company.jobs.id
jobSkills company.job_skills.job_id
jobProvince company.job_provinces.job_id
jobViews company.job_views.job_id
companyLogo file
application recruitment.applications.id
applicationHistory recruitment.application_status_history.id
interviewRound recruitment.interview_rounds.id
interviewSlot recruitment.interview_slots.id
interview recruitment.interview_schedules.id
offer recruitment.offers.id
employment recruitment.employment_records.id
contactRequest recruitment.contact_requests.id
jobInvitation recruitment.job_invitations.id
candidateNotification recruitment.candidate_notifications.id
snapshot file
selfAssessment assessment.self_assessments.id
selfScores assessment.self_assessment_scores.assessment_id
evaluation assessment.evaluations.id
evaluationScores assessment.evaluation_scores.evaluation_id
course learning.skill_course_mappings.id
enrollment learning.enrollments.id
target learning.candidate_targets.user_id
cohort learning.candidate_cohorts.user_id
gap learning.gap_results.user_id
learningPath learning.learning_paths.id
pathSteps learning.learning_path_steps.path_id
internshipBatch assessment.internship_batch_links.evaluation_batch_id
placement recruitment.internship_placements.id
internship profile.internships.id
internshipTasks profile.internship_tasks.internship_id
recommendation ai.job_recommendations.user_id
draft ai.ai_drafts.id
practice ai.interview_practices.id
questions ai.practice_questions.practice_id
conversation ai.chat_conversations.id
messages ai.chat_messages.conversation_id
aiLogs ai.ai_logs.user_id
aiUsage ai.ai_usage.user_id`.split('\n');

// Pin UUID columns even across services without database foreign keys.
// Review new sources before permitting another seed, reset or clean.
const reviewed = `ai.ai_config:updated_by
ai.ai_drafts:cv_id,id,project_id,target_job_id,user_id
ai.ai_logs:user_id
ai.ai_usage:user_id
ai.chat_conversations:id,job_id,practice_id,user_id
ai.chat_messages:conversation_id
ai.interview_practices:id,job_id,user_id
ai.job_recommendations:job_id,user_id
ai.practice_questions:id,practice_id
assessment.evaluation_criteria:id,template_id
assessment.evaluation_links:batch_id,evaluation_id,id,user_id
assessment.evaluation_scores:criterion_id,evaluation_id
assessment.evaluation_task_cancellations:batch_id,cancelled_by,evaluation_id,id,mentor_id,user_id
assessment.evaluation_templates:id
assessment.evaluations:batch_id,id,internship_batch_key,interview_round_id,mentor_id,template_id,user_id
assessment.internship_batch_links:evaluation_batch_id,template_id
assessment.legacy_internship_evaluation_duplicates:canonical_evaluation_id,evaluation_id,original_batch_id
assessment.self_assessment_locks:user_id
assessment.self_assessment_scores:assessment_id,skill_id
assessment.self_assessments:id,template_id,user_id
company.candidate_index:user_id
company.candidate_index_skills:skill_id,user_id
company.candidate_sync_state:last_user_id
company.companies:created_by,id
company.company_actions:company_id,id,staff_id,target_id
company.company_branch:company_id,id
company.company_hr:company_id,user_id
company.job_provinces:job_id
company.job_skills:job_id,skill_id
company.job_views:id,job_id,user_id
company.jobs:branch_id,company_id,created_by,id,reviewed_by
company.match_scores:job_id,user_id
company.shortlists:created_by,id,job_id,user_id
learning.candidate_cohorts:user_id
learning.candidate_targets:job_id,position_id,user_id
learning.enrollments:id,skill_id,user_id
learning.gap_results:skill_id,target_id,user_id
learning.learning_path_steps:path_id,skill_id
learning.learning_paths:active_user_id,id,target_id,user_id
learning.position_skills:position_id,skill_id
learning.skill_course_mappings:id,skill_id
learning.target_positions:id
profile.badges:id
profile.candidate_profiles:user_id
profile.certificates:id,user_id
profile.change_logs:admin_id,id
profile.cv_sections:cv_id
profile.cv_texts:cv_id,target_id
profile.cvs:id,user_id
profile.data_reports:evidence_id,id,resolved_by,user_id
profile.educations:id,user_id
profile.external_records:id,user_id
profile.internship_tasks:id,internship_id
profile.internships:id,user_id
profile.languages:id,user_id
profile.manual_overrides:id,record_id,staff_id
profile.portfolio_media:id,project_id
profile.portfolio_projects:id,internship_id,user_id
profile.profile_edits:staff_id,user_id
profile.profile_reviews:actor_id,user_id
profile.public_candidate_ids:user_id
profile.score_adjustments:admin_id,id,removed_by,skill_id,user_id
profile.score_weights:updated_by
profile.skill_evidences:external_record_id,id,skill_id,user_id
profile.skill_mappings:id,skill_id
profile.skill_profile_states:user_id
profile.skill_scores:skill_id,user_id
profile.skills:id
profile.sync_runs:id,triggered_by,user_id
profile.uploaded_files:id,user_id
profile.user_badges:badge_id,id,user_id
profile.work_profiles:user_id
public.google_hr_requests:company_id,id,linked_user_id,reviewed_by
public.login_sessions:company_id,id,user_id
public.password_reset_tokens:id,user_id
public.spent_refresh_tokens:session_id
public.users:company_id,id
recruitment.application_notification_outbox:application_id,id
recruitment.application_status_history:actor_id,application_id,id
recruitment.application_status_notification_outbox:application_id,id,status_history_id,user_id
recruitment.applications:company_id,cv_id,id,job_id,user_id
recruitment.candidate_notifications:application_id,id,invitation_id,user_id
recruitment.company_google_connections:company_id,connection_id
recruitment.contact_access_logs:company_id,hr_id,id,user_id
recruitment.contact_requests:company_id,created_by,id,job_id,reviewed_by,user_id
recruitment.employment_records:application_id,company_id,id,job_id,user_id
recruitment.google_oauth_attempts:actor_id,company_id
recruitment.google_oauth_audit:actor_id,company_id,id
recruitment.google_oauth_settings:updated_by
recruitment.internship_placements:application_id,cancelled_by,id,job_id,placed_by,user_id
recruitment.interview_notification_outbox:claim_token,id,round_id,schedule_id
recruitment.interview_round_revisions:actor_id,application_id,id,round_id
recruitment.interview_rounds:application_id,id,slot_mutation_id
recruitment.interview_schedules:cancelled_by,candidate_id,id,round_id,slot_id
recruitment.interview_slots:cancelled_by,created_by,id,proposal_id,replaced_by,round_id
recruitment.invitation_blocks:company_id,user_id
recruitment.invitation_notification_outbox:id,invitation_id,user_id
recruitment.invitation_pref_levels:user_id
recruitment.invitation_prefs:user_id
recruitment.job_invitations:application_id,company_id,id,invited_by,job_id,user_id
recruitment.meet_room_provisions:attempt_id,company_id,connection_id,slot_id
recruitment.offers:application_id,id,revoked_by,sent_history_id`;

/** @param {SqlClient} client */
export async function auditSchema(client) {
  const { rows } = await client.query(`SELECT table_schema||'.'||table_name||':'||string_agg(column_name,',' order by column_name collate "C") as line
    FROM information_schema.columns
    WHERE table_schema IN ('ai','profile','company','assessment','recruitment','learning','public')
      AND data_type='uuid' GROUP BY table_schema,table_name`);
  if (rows.map(row => row.line).sort().join('\n') !== reviewed) throw new Error('UNREVIEWED_REFERENCE_SCHEMA');
}

/** @param {Adapters} registry */
export function auditRules(registry) {
  if (registry.size !== ownership.length) throw new Error('MISSING_REFERENCE_RULE');
  for (const line of ownership) {
    const [kind, storage] = line.split(' ');
    const adapter = registry.get(kind);
    const rule = adapter?.rule;
    const table = rule?.table;
    const actual = table ? [table.schema, table.name, table.id].join('.') : 'file';
    if (!rule || actual !== storage || (!table && !(adapter?.fileOnly && table === null)) ||
        !Array.isArray(rule.sources) || [rule.crossDomain, rule.campus, rule.files, rule.runs,
          adapter?.apply, adapter?.inspect, adapter?.verify].some(fn => typeof fn !== 'function')) {
      throw new Error('MISSING_REFERENCE_RULE');
    }
  }
}

export const audited = new WeakSet();
/** @param {Adapters} registry */
export function registerReferences(registry) {
  // The other domain adapters register their own direct children. These
  // actors and secondary references are not covered by FK introspection.
  for (const role of ['candidate', 'mentor', 'staff', 'hr']) {
    protect(registry, role, [
      ['assessment.evaluation_task_cancellations', 'user_id'],
      ['assessment.evaluation_task_cancellations', 'mentor_id'],
      ['assessment.evaluation_task_cancellations', 'cancelled_by'],
      ['profile.work_profiles', 'user_id', 'workProfile', 'user_id'],
      ['profile.sync_runs', 'triggered_by'], ['profile.data_reports', 'resolved_by'],
      ['profile.profile_reviews', 'actor_id'], ['profile.profile_edits', 'staff_id'],
      ['profile.manual_overrides', 'staff_id'], ['profile.change_logs', 'admin_id'],
      ['profile.score_adjustments', 'admin_id'], ['profile.score_adjustments', 'removed_by'],
      ['profile.score_weights', 'updated_by'], ['recruitment.google_oauth_settings', 'updated_by'],
      ['ai.ai_config', 'updated_by'], ['recruitment.application_status_notification_outbox', 'user_id'],
      ['recruitment.invitation_notification_outbox', 'user_id'],
    ]);
  }
  protect(registry, 'company', [['public.login_sessions', 'company_id']]);
  protect(registry, 'job', [['profile.cv_texts', 'target_id']]);
  protect(registry, 'candidate', [['learning.learning_paths', 'active_user_id', 'learningPath'],
    ['company.candidate_sync_state', 'last_user_id']]);
  protect(registry, 'internshipBatch', [['assessment.legacy_internship_evaluation_duplicates', 'original_batch_id']]);
  auditRules(registry);
  audited.add(registry);
}

/** One Campus snapshot and scoped registry scan per inspection. A teacher's
 * grade and an enrollment created by another learner must survive cleanup.
 * @param {import('../engine/verify.mjs').InspectionContext} ctx
 * @param {import('../types.mjs').Item[]} items */
export async function externalLinks(ctx, items) {
  const { client, env, scopeId, generation, entries } = ctx;
  const links = new Map();
  const scope = [env, scopeId, generation];
  if (entries.size || await registryInstalled(client)) {
    const { rows } = await client.query(`SELECT DISTINCT real_id FROM sample_data.entries
      WHERE env=$1 AND (scope_id<>$2 OR generation<>$3)`, scope);
    const outside = new Set(rows.map(r => r.real_id));
    for (const i of items) {
      if (outside.has(entries.get(i.key)?.realId ?? i.data.id)) {
        links.set(i.key, { channel: 'runs', relation: 'sample_data.entries' });
      }
    }
  }
  const users = new Map(items.filter(i => i.kind === 'candidate').map(i => [i.data.lmsCode, i.key]));
  const courses = new Map(items.filter(i => i.kind === 'course').map(i => [i.data.courseId, i.key]));
  if (!users.size && !courses.size) return links;
  const { campus } = /** @type {{campus: {snapshotCampus: () => Promise<Buffer>}}} */ (ctx.internal);
  const current = JSON.parse((await campus.snapshotCampus()).toString('utf8'));
  const published = new Set(current.catalog.users.map((/** @type {any} */ u) => u.lmsUserId));
  const available = new Set(current.catalog.courses.map((/** @type {any} */ c) => c.courseId));
  const owned = entries.size ? (await client.query(`SELECT u.lms_user_id AS "lmsUserId",
    e.lms_course_id AS "courseId", e.progress, e.status, (e.score/10)::float AS score,
    e.enrolled_at AS "enrolledAt"
    FROM sample_data.entries r JOIN learning.enrollments e ON e.id::text=r.real_id
    JOIN public.users u ON u.id=e.user_id
    WHERE r.env=$1 AND r.scope_id=$2 AND r.generation=$3 AND r.kind='enrollment'`, scope)).rows : [];
  /** @param {{lmsUserId:string, courseId:string}} row */
  const pair = row => JSON.stringify([row.lmsUserId, row.courseId]);
  const expected = new Map(owned.map(row => [pair(row), row]));
  /** @param {{lmsUserId:string, courseId:string}} row */
  function block(row) {
    for (const key of [users.get(row.lmsUserId), courses.get(row.courseId)]) {
      if (key) links.set(key, { channel: 'campus', relation: 'Campus.enrollments' });
    }
  }
  for (const row of current.rows) {
    const prior = expected.get(pair(row));
    if (!prior || prior.status !== row.status || prior.score !== row.score || prior.progress !== row.progress ||
        +new Date(prior.enrolledAt) !== Date.parse(row.enrolledAt)) block(row);
    expected.delete(pair(row));
  }
  for (const row of expected.values()) {
    if (published.has(row.lmsUserId) && available.has(row.courseId)) block(row);
  }
  return links;
}
