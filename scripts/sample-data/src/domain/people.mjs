import { createHash } from 'node:crypto';
import { campusIdentity } from '../campus.mjs';

/** @import { Item } from '../types.mjs' */

// Codes come from profile V2/V4/V20. Learning V2 only has four target positions.
// Other tracks use the job as the learning target, never an invented catalog code.
const careers = [
  ['Java Developer', 'JAVA SPRING_BOOT SQL', 'Quản lý kho', 'xây dựng dịch vụ kiểm kê', 'JAVA_BACKEND_FRESHER'],
  ['Frontend Developer', 'REACTJS TYPESCRIPT HTML_CSS', 'Cổng sinh viên', 'phát triển giao diện tra cứu', 'FRONTEND_REACT_FRESHER'],
  ['Backend Developer', 'NODEJS POSTGRESQL REST_API', 'Đặt lịch khám', 'thiết kế API đặt lịch'],
  ['Fullstack Developer', 'JAVA REACTJS REST_API', 'Sàn thương mại', 'tích hợp giỏ hàng với API', 'FULLSTACK'],
  ['Mobile Developer', 'KOTLIN_ANDROID REST_API GIT', 'Vé xe điện tử', 'phát triển ứng dụng Android'],
  ['AI/Data Engineer', 'PYTHON SQL DSA', 'Dự báo nhu cầu', 'xử lý dữ liệu và đánh giá mô hình'],
  ['Tester', 'TESTING SQL REST_API', 'Kiểm thử thanh toán', 'tự động hóa kiểm thử API', 'TESTER'],
  ['DevOps Engineer', 'LINUX DOCKER CI_CD', 'Hạ tầng lớp học', 'tự động hóa triển khai'],
  ['UI/UX Designer', 'HTML_CSS COMMUNICATION TEAMWORK', 'Thư viện số', 'thiết kế và thử nghiệm giao diện'],
  ['Business Analyst', 'COMMUNICATION SQL PROBLEM_SOLVING', 'Quản lý đặt phòng', 'phân tích yêu cầu và quy trình'],
];
const salary = new Map(Object.entries({
  student: [2, 4], intern: [4, 7], fresher: [8, 12], junior: [13, 19], middle: [20, 32], senior: [33, 55],
}));

/** Stable UUIDv8, independent of random seed, group selection and version.
 * @param {string} key */
export function sampleId(key) {
  // Profile V5 uses the Identity user UUID as its primary key.
  const source = key.replace('/profile/', '/candidate/');
  const bytes = createHash('sha256').update('rikkei-jobs/sample/' + source).digest();
  bytes[6] = 0x80 | (bytes[6] & 15);
  bytes[8] = 0x80 | (bytes[8] & 63);
  return [0, 4, 6, 8, 10].map((start, i) => bytes.toString('hex', start, [4, 6, 8, 10, 16][i])).join('-');
}

/** @param {Item} item */
function person(item) {
  const { email, role, lmsUserId } = campusIdentity(item);
  const bytes = createHash('sha256').update(item.key).digest();
  const first = ['Nguyễn', 'Trần', 'Lê', 'Phạm', 'Hoàng', 'Đỗ', 'Vũ', 'Bùi', 'Đặng', 'Cao', 'Lý', 'Võ'];
  const middle = ['Minh', 'Gia', 'Thanh', 'Bảo', 'Ngọc', 'Hải', 'An', 'Khánh', 'Kim', 'Quỳnh'];
  const last = ['Anh', 'Hà', 'Huy', 'Phương', 'Tú', 'Linh', 'Duy', 'Thảo', 'Châu', 'Quân', 'Mai', 'Vy'];
  const fullName = [first, middle, last].map((names, i) => names[bytes[i] % names.length]).join(' ');
  return { email, role, fullName, lmsCode: lmsUserId, status: 'ACTIVE' };
}

/** @param {number} index @param {string} level */
function career(index, level) {
  const [position, codes, project, responsibility, targetPosition] = careers[index % careers.length];
  const salaryRange = salary.get(level);
  if (!salaryRange) throw new Error('INVALID_LEVEL');
  const [min, max] = salaryRange;
  return {
    position, project, skills: codes.split(' '), level, targetPosition: targetPosition ?? null,
    salaryMin: min * 1_000_000, salaryMax: max * 1_000_000,
    jd: `${position} (${level}) tham gia dự án ${project}, phụ trách ${responsibility}.`,
  };
}

/** @param {Item[]} items */
export function populatePeople(items) {
  const index = new Map(items.map(item => [item.key, item]));
  for (const item of items) {
    item.data.id = sampleId(item.key);
    if (item.kind === 'hr') {
      const [group, , n] = item.key.split('/');
      const names = ['Nguyễn Ánh Dương', 'Lê Thanh Hằng', 'Trần Ngọc Hà', 'Đỗ Mai Linh'];
      Object.assign(item.data, { companyId: sampleId(item.dependsOn[0]), role: 'HR', status: 'ACTIVE',
        fullName: names[(Number(n) - 1) % names.length], email: group + '-hr-' + n + '@sample.rikkeijobs.test' });
    }
    if (item.kind === 'company' || item.kind === 'job') {
      const key = item.kind === 'company' ? item.key : item.dependsOn[0];
      item.data.companyId = sampleId(key);
      item.data.branchId = sampleId(key.replace('/company/', '/branch/'));
      if (item.kind === 'job') item.data.jobId = item.data.id;
    }
    if (['candidate', 'mentor', 'staff'].includes(item.kind)) Object.assign(item.data, person(item));
  }
  for (const item of items) {
    if (item.kind !== 'profile' && item.kind !== 'job') continue;
    const number = Number(item.key.split('/')[2]) - 1;
    if (item.kind === 'job') {
      const profile = index.get(item.key.replace('/job/', '/profile/'));
      if (!profile) throw new Error('MISSING_PROFILE');
      Object.assign(item.data, career(number, String(profile.data.level)));
    } else {
      const owner = index.get(item.dependsOn[0]);
      const cv = index.get(item.key.replace('/profile/', '/cv/'));
      if (!owner || !cv) throw new Error('MISSING_OWNER_OR_CV');
      for (const target of [owner, item, cv]) {
        target.data.fullName = owner.data.fullName;
        Object.assign(target.data, career(number, String(item.data.level)));
      }
    }
  }
}
