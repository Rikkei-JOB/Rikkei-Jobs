/** @import { Group, Size } from './types.mjs' */

/** @type {readonly Group[]} */
export const groups = ['demo', 'testing', 'bulk'];

// Each row follows groups. Each candidate also owns one profile and one CV.
// The single shared staff account is independent of the group quotas.
export const quotas = {
  compact: {
    candidate: [10, 30, 60],
    company: [1, 2, 2],
    hr: [2, 4, 4],
    job: [6, 12, 12],
    application: [15, 35, 50],
    interview: [4, 10, 6],
    mentor: [1, 2, 2],
    course: [2, 4, 4],
  },
  full: {
    candidate: [50, 150, 800],
    company: [3, 5, 12],
    hr: [6, 10, 24],
    job: [20, 40, 90],
    application: [80, 220, 500],
    interview: [20, 70, 110],
    mentor: [3, 5, 7],
    course: [5, 10, 15],
  },
};

/** @type {Record<Size, Record<string, number>>} */
export const profileLevels = {
  compact: { student: 30, intern: 20, fresher: 25, junior: 15, middle: 8, senior: 2 },
  full: { student: 300, intern: 200, fresher: 250, junior: 150, middle: 80, senior: 20 },
};
