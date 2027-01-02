import { sampleId } from './people.mjs';
import { protect, registerRows } from './learning-store.mjs';

/** @import { Adapters } from '../engine/verify.mjs' */
/** @import { Manifest, Item } from '../types.mjs' */

/** @param {string} key */
const courseId = key => 'LMS-SAMPLE-' + key.replaceAll('/', '-');

/** @param {Manifest} manifest */
function resources({ items, anchor }) {
  /** @type {Item[]} */
  const extra = [];
  const courses = items.filter(i => i.kind === 'course');
  for (const course of courses) {
    const java = Number(course.key.slice(-4)) % 2;
    const topic = java ? 'Lập trình hướng đối tượng' : 'JavaScript thực hành';
    Object.assign(course.data, { courseId: courseId(course.key), skill: java ? 'OOP' : 'JAVASCRIPT',
      name: topic + ' • ' + course.group + ' ' + Number(course.key.slice(-4)) });
  }
  for (const profile of items.filter(i => i.kind === 'profile')) {
    const { group, data, key } = profile;
    const java = data.targetPosition === 'JAVA_BACKEND_FRESHER';
    if (!java && data.targetPosition !== 'FRONTEND_REACT_FRESHER') continue;
    const options = courses.filter(c => c.group === group && c.data.skill === (java ? 'OOP' : 'JAVASCRIPT'));
    const index = Math.floor((Number(key.slice(-4)) - 1) / 10);
    const course = options[index % options.length];
    if (!course) throw new Error('MISSING_COURSE');
    const [mentor] = course.dependsOn;
    const [candidate] = profile.dependsOn;
    const user = String(data.id);
    const when = (days = 0) => new Date(Date.parse(anchor + 'T09:00:00+07:00') -
      (days + index % 12 * 28) * 86400000).toISOString();
    const qualified = java && index % 2 === 0;
    const status = ['IN_PROGRESS', 'COMPLETED', 'ENROLLED'][(index + (java ? 0 : 1)) % 3];
    const common = { user, mentor: sampleId(mentor), position: data.targetPosition, qualified,
      courseId: course.data.courseId, at: when(), selfAt: when(24), mentorAt: when(20), start: when(15), examAt: when(26),
      enrolledAt: when(13), status, progress: status === 'COMPLETED' ? 100 : status === 'ENROLLED' ? 0 : 45,
      score: status === 'COMPLETED' ? 82 : null, completed: status === 'COMPLETED' ? when(2) : null };
    /** @param {string} kind @param {string[]} deps @param {string} [owner] */
    function add(kind, deps, owner) {
      const name = key.replace('/profile/', '/' + kind + '/');
      const id = owner ?? sampleId(name);
      extra.push({ key: name, group, kind, dependsOn: [candidate, ...deps], data: { ...common, id } });
      return name;
    }
    const self = add('selfAssessment', []);
    const evaluation = add('evaluation', [mentor]);
    const enrollment = add('enrollment', [course.key]);
    profile.dependsOn.push(evaluation, add('selfScores', [self], sampleId(self)),
      add('evaluationScores', [evaluation], sampleId(evaluation)), enrollment);
    Object.assign(data, { selfId: sampleId(self), evaluationId: sampleId(evaluation),
      enrollmentId: sampleId(enrollment), qualified, at: when(), examAt: common.examAt });
    const target = add('target', [key], user);
    add('cohort', [key], user);
    const gap = add('gap', [target, key], user);
    const path = add('learningPath', [target, gap]);
    add('pathSteps', [path, course.key, enrollment], sampleId(path));
  }
  return extra;
}

/** @param {Adapters} registry */
export function registerLearning(registry) {
  registerRows(registry, 'course', 'learning.skill_course_mappings', 'id',
    'skill_id,lms_course_id,course_name,lesson_hint,level_from,level_to',
    `s.id,$2,$3,'Hoàn thành bài tập và nộp mã nguồn','BASIC','GOOD' FROM profile.skills s WHERE s.active AND s.code=$4`,
    ({ data: d }) => [d.courseId, d.name, d.skill], false, item => ['OR lms_course_id=$2', [courseId(item.key)]]);
  const course = registry.get('course');
  if (!course) throw new Error('MISSING_ADAPTER');
  course.resources = resources;
  const linked = ['enrollments', 'learning_path_steps'];
  course.rule.sources = linked.map(name => ({ schema: 'learning', name }));
  course.rule.crossDomain = async (client, entry) => (await client.query(`
    SELECT 'learning.enrollments' AS relation,'enrollment' AS kind,id::text AS "realId"
    FROM learning.enrollments WHERE lms_course_id=$1
    UNION ALL SELECT 'learning.learning_path_steps','pathSteps',path_id::text
    FROM learning.learning_path_steps WHERE lms_course_id=$1`, [courseId(entry.key)])).rows;

  registerRows(registry, 'enrollment', 'learning.enrollments', 'id',
    'user_id,lms_course_id,skill_id,status,progress,score,enrolled_at,completed_at,evidence_synced_at',
    '$2,m.lms_course_id,m.skill_id,$4,$5,$6,$7,$8,$8 FROM learning.skill_course_mappings m WHERE m.lms_course_id=$3',
    ({ data: d }) => [d.user, d.courseId, d.status, d.progress, d.score, d.enrolledAt, d.completed], false,
    item => ['OR (user_id=$2 AND lms_course_id=$3)', [sampleId(item.dependsOn[0]), courseId(item.dependsOn[1])]]);
  registerRows(registry, 'target', 'learning.candidate_targets', 'user_id',
    'position_id,chosen_at', 'p.id,$3 FROM learning.target_positions p WHERE p.code=$2',
    ({ data: d }) => [d.position, d.start]);
  registerRows(registry, 'cohort', 'learning.candidate_cohorts', 'user_id',
    'full_name,class_code,course_name,synced_at',
    'p.full_name,p.class_code,p.course_name,$2 FROM profile.candidate_profiles p WHERE p.user_id=$1',
    ({ data: d }) => [d.at]);
  registerRows(registry, 'gap', 'learning.gap_results', 'user_id',
    'target_type,target_id,skill_id,mandatory,required,"current",gap,computed_at',
    `'POSITION',t.position_id,p.skill_id,p.mandatory,p.min_score,coalesce(round(s.verified_score,2),0),
      greatest(0,p.min_score-coalesce(round(s.verified_score,2),0)),$2 FROM learning.candidate_targets t
      JOIN learning.position_skills p ON p.position_id=t.position_id
      LEFT JOIN profile.skill_scores s ON s.user_id=t.user_id AND s.skill_id=p.skill_id WHERE t.user_id=$1`,
    ({ data: d }) => [d.at], true);
  registerRows(registry, 'learningPath', 'learning.learning_paths', 'id',
    'user_id,target_type,target_id,readiness_at_start,status,created_at,active_user_id',
    `g.user_id,g.target_type,g.target_id,round(100.0*count(*) FILTER (WHERE gap=0 AND g.skill_id<>e.skill_id)/count(*)),
      'ACTIVE',$3,g.user_id FROM learning.gap_results g JOIN learning.enrollments e ON e.user_id=g.user_id
      AND e.lms_course_id=$4 WHERE g.user_id=$2 GROUP BY g.user_id,g.target_type,g.target_id`,
    ({ data: d }) => [d.user, d.start, d.courseId], false, item => ['OR active_user_id=$2', [sampleId(item.dependsOn[0])]]);
  registerRows(registry, 'pathSteps', 'learning.learning_path_steps', 'path_id',
    'step_order,skill_id,lms_course_id,mandatory,status,done_at',
    `1,e.skill_id,e.lms_course_id,g.mandatory,CASE WHEN e.status='COMPLETED' THEN 'DONE' ELSE 'DOING' END,
      e.completed_at FROM learning.enrollments e JOIN learning.gap_results g USING(user_id,skill_id)
      WHERE e.user_id=$2 AND e.lms_course_id=$3 AND (g.gap>0 OR e.status='COMPLETED')`,
    ({ data: d }) => [d.user, d.courseId], true);
  // An enrollment or evaluation may be referenced by another user's evidence.
  protect(registry, 'enrollment', [
    ['profile.skill_evidences', 'source_ref', 'profile', 'user_id', "'DT02:'||$1::text"],
  ]);
  protect(registry, 'candidate', [
    ['learning.enrollments', 'user_id', 'enrollment'], ['learning.candidate_targets', 'user_id', 'target', 'user_id'],
    ['learning.gap_results', 'user_id', 'gap', 'user_id'], ['learning.candidate_cohorts', 'user_id', 'cohort', 'user_id'],
    ['learning.learning_paths', 'user_id', 'learningPath'],
  ]);
  protect(registry, 'job', [['learning.gap_results', 'target_id'], ['learning.learning_paths', 'target_id']]);
}
