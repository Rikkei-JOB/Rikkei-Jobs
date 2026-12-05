const { test } = require('node:test');
const assert = require('node:assert/strict');
const data = require('../data.json');
test('IOC fixture has stable topic/task identities and three accepted tasks', () => {
  const periods = data.internships['lms-sv-001'];
  assert.equal(periods.length, 1);
  assert.equal(periods[0].topicCode, 'JAVA_BACKEND');
  assert.equal(periods[0].finalScore, 8.5);
  const tasks = periods[0].tasks;
  assert.equal(tasks.length, 3);
  assert.equal(new Set(tasks.map(t => t.taskId)).size, 3);
  assert.ok(tasks.every(t => typeof t.taskId === 'string' && t.taskId && t.acceptedAt));
  assert.deepEqual(data.internships['lms-sv-002'], []);
});
