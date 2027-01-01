import { sampleId } from './people.mjs';
import { protect, registerRows } from './learning-store.mjs';

/** @import { Adapters } from '../engine/verify.mjs' */
/** @import { SqlClient } from '../store/registry.mjs' */
/** @import { Finding, Item } from '../types.mjs' */

const template = `FROM assessment.evaluation_templates t WHERE t.active AND t.context='INTERNSHIP'
  AND t.target_position_code=$3`;

/** @param {Adapters} registry */
export function registerAssessment(registry) {
  registerRows(registry, 'selfAssessment', 'assessment.self_assessments', 'id',
    'user_id,template_id,submitted_at', '$2,t.id,$4 ' + template,
    ({ data: d }) => [d.user, d.position, d.selfAt]);
  registerRows(registry, 'selfScores', 'assessment.self_assessment_scores', 'assessment_id',
    'skill_id,score,note', `s.id,$2,'Đã thực hành trong dự án nhóm'
      FROM assessment.self_assessments a JOIN assessment.evaluation_criteria c ON c.template_id=a.template_id
      JOIN profile.skills s ON s.code=c.skill_code AND s.active WHERE a.id=$1`,
    () => [76], true);
  registerRows(registry, 'evaluation', 'assessment.evaluations', 'id',
    'user_id,template_id,mentor_id,context,status,overall_comment,submitted_at,created_at,updated_at',
    `$2,t.id,$4,t.context,'SUBMITTED',$5,$6,$6,$6 ` + template,
    ({ data: d }) => [d.user, d.position, d.mentor,
      d.qualified ? 'Vận dụng Java tốt, cần luyện thêm thiết kế lớp.' : 'Cần luyện thêm với bài tập thực hành.', d.mentorAt]);
  registerRows(registry, 'evaluationScores', 'assessment.evaluation_scores', 'evaluation_id',
    'criterion_id,score', `c.id,$2 FROM assessment.evaluations e
      JOIN assessment.evaluation_criteria c ON c.template_id=e.template_id WHERE e.id=$1`,
    ({ data: d }) => [d.qualified ? 96 : 38], true);
  protect(registry, 'evaluation', [
    ['profile.skill_evidences', "split_part(source_ref,':',2)", 'profile', 'user_id',
      "$1::text AND source='MENTOR' AND source_ref LIKE 'eval:%'"],
  ]);
  protect(registry, 'mentor', [['assessment.evaluations', 'mentor_id', 'evaluation']]);
  protect(registry, 'candidate', [
    ['assessment.self_assessments', 'user_id', 'selfAssessment'], ['assessment.evaluations', 'user_id', 'evaluation'],
    ['assessment.self_assessment_locks', 'user_id'], ['assessment.evaluation_links', 'user_id'],
  ]);
}

// The generated history has one verified observation per skill and source.
// Match CompositeScoreCalculator, renormalizing the current weights over present sources.
const totals = `SELECT e.skill_id,sum(e.score*w.weight)/nullif(sum(w.weight),0) AS value,
  count(DISTINCT e.source) AS sources FROM profile.skill_evidences e
  JOIN profile.score_weights w ON w.source=e.source WHERE e.user_id=$1 AND e.verified GROUP BY e.skill_id`;
const eligible = `SELECT b.id FROM profile.badges b JOIN profile.skills s ON s.code=b.rule->>'skillCode'
  JOIN (${totals}) v ON v.skill_id=s.id WHERE b.code='JAVA_PROFICIENT' AND b.rule->>'type'='SKILL_SCORE'
  AND round(v.value,6)>=(b.rule->>'minScore')::numeric AND v.sources>=(b.rule->>'minSources')::int`;

/** Written within the profile aggregate before fingerprinting its evidence and badges.
 * @param {SqlClient} client @param {Item} item @param {string} user */
export async function addEvidence(client, item, user) {
  const { selfId, evaluationId, enrollmentId, qualified } = item.data;
  const { rows } = await client.query(`SELECT s.id,c.id AS criterion,c.weight,t.name,a.score AS own,
    x.score AS mentor,e.submitted_at,m.submitted_at AS assessed
    FROM assessment.evaluations e JOIN assessment.evaluation_templates t ON t.id=e.template_id
    JOIN assessment.evaluation_criteria c ON c.template_id=t.id JOIN profile.skills s ON s.code=c.skill_code
    JOIN assessment.evaluation_scores x ON x.evaluation_id=e.id AND x.criterion_id=c.id
    JOIN assessment.self_assessments m ON m.template_id=t.id AND m.user_id=e.user_id
    JOIN assessment.self_assessment_scores a ON a.assessment_id=m.id AND a.skill_id=s.id
    WHERE e.user_id=$1 AND e.id=$2 AND m.id=$3 AND s.active`, [user, evaluationId, selfId]);
  if (!rows.length) throw new Error('MISSING_EVIDENCE');
  for (const r of rows) {
    await client.query(`INSERT INTO profile.skill_evidences
      (id,user_id,skill_id,source,source_ref,title,score,weight,recorded_at,verified) VALUES
      ($1,$2,$3,'SELF','self','Tự khai',$4,1,$5,false),($6,$2,$3,'MENTOR',$7,$8,$9,$10,$11,true)`,
    [sampleId(item.key + '/self/' + r.id), user, r.id, r.own, r.assessed,
      sampleId(item.key + '/mentor/' + r.id), 'eval:' + evaluationId + ':crit:' + r.criterion,
      r.name + ' (INTERNSHIP)', r.mentor, r.weight, r.submitted_at]);
  }
  await client.query(`INSERT INTO profile.skill_evidences
    (id,user_id,skill_id,source,source_ref,title,score,weight,recorded_at,verified)
    SELECT $1,e.user_id,e.skill_id,'LMS','DT02:'||e.id,'Khoá LMS: '||m.course_name,e.score,1,e.completed_at,true
    FROM learning.enrollments e JOIN learning.skill_course_mappings m USING(skill_id,lms_course_id)
    WHERE e.id=$2 AND e.user_id=$3 AND e.status='COMPLETED'`, [sampleId(item.key + '/lms'), enrollmentId, user]);
  await client.query(`INSERT INTO profile.skill_scores(user_id,skill_id,verified_score,self_score,level,updated_at)
    SELECT $1,v.skill_id,value,e.score,CASE WHEN value>=85 THEN 'EXCELLENT' WHEN value>=70 THEN 'GOOD'
      WHEN value>=40 THEN 'FAIR' WHEN value IS NOT NULL THEN 'BASIC' END,$2
    FROM (${totals}) v LEFT JOIN profile.skill_evidences e ON e.skill_id=v.skill_id AND e.user_id=$1 AND e.source='SELF'
    WHERE true ON CONFLICT(user_id,skill_id) DO UPDATE SET verified_score=excluded.verified_score,
      self_score=excluded.self_score,level=excluded.level,updated_at=excluded.updated_at`, [user, item.data.at]);
  const granted = await client.query(`INSERT INTO profile.user_badges(id,user_id,badge_id,granted_at)
    SELECT $2,$1,b.id,$3 FROM (${eligible}) b`, [user, sampleId(item.key + '/badge'), item.data.at]);
  if (Boolean(granted.rowCount) !== qualified) throw new Error('UNEXPECTED_BADGE');
}

/** @param {{client:SqlClient}} ctx @param {string} userId @returns {Promise<Finding[]>} */
export async function verifyEvidence({ client }, userId) {
  const { rows: [check] } = await client.query(`SELECT
    EXISTS(SELECT 1 FROM (${totals}) v LEFT JOIN profile.skill_scores s ON s.user_id=$1 AND s.skill_id=v.skill_id
      WHERE s.skill_id IS NULL OR s.verified_score IS DISTINCT FROM round(v.value,6)) AS scores,
    EXISTS(${eligible}) <> EXISTS(SELECT 1 FROM profile.user_badges u JOIN profile.badges b ON b.id=u.badge_id
      WHERE u.user_id=$1 AND b.code='JAVA_PROFICIENT' AND u.revoked_at IS NULL) AS badge,
    EXISTS(SELECT 1 FROM assessment.evaluations e JOIN assessment.evaluation_criteria c ON c.template_id=e.template_id
      LEFT JOIN assessment.evaluation_scores x ON x.evaluation_id=e.id AND x.criterion_id=c.id
      LEFT JOIN profile.skills s ON s.code=c.skill_code
      LEFT JOIN profile.skill_evidences m ON m.user_id=e.user_id AND m.skill_id=s.id AND m.source='MENTOR'
        AND m.source_ref='eval:'||e.id||':crit:'||c.id
      WHERE e.user_id=$1 AND e.status='SUBMITTED' AND (m.id IS NULL OR m.score IS DISTINCT FROM x.score
        OR NOT m.verified OR m.weight<>c.weight)) AS mentor,
    EXISTS(SELECT 1 FROM assessment.self_assessments a JOIN assessment.self_assessment_scores x ON x.assessment_id=a.id
      LEFT JOIN profile.skill_scores s ON s.user_id=a.user_id AND s.skill_id=x.skill_id
      WHERE a.user_id=$1 AND s.self_score IS DISTINCT FROM x.score) AS own,
    EXISTS(SELECT 1 FROM learning.enrollments e LEFT JOIN profile.skill_evidences l
      ON l.user_id=e.user_id AND l.skill_id=e.skill_id AND l.source='LMS' AND l.source_ref='DT02:'||e.id
      WHERE e.user_id=$1 AND e.status='COMPLETED' AND (l.id IS NULL OR l.score<>e.score OR NOT l.verified)) AS lms`,
  [userId]);
  return Object.keys(check).filter(k => check[k]).map(k => ({ code: 'INVALID_' + k.toUpperCase() + '_EVIDENCE' }));
}
