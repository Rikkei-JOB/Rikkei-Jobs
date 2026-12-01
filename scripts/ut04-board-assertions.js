// Pass this file's text to postman request --script-post-request.
pm.test('Board responds successfully', () => pm.response.to.have.status(200));
const board = pm.response.json();
const statuses = ['SUBMITTED', 'SCREENING', 'INTERVIEW', 'OFFER', 'HIRED', 'REJECTED'];
pm.test('Default board has all six ordered columns', () => {
  pm.expect(board.columns.map(column => column.status)).to.eql(statuses);
});
pm.test('Permissions, withdrawn count and match availability are explicit', () => {
  pm.expect(board.readOnly).to.be.a('boolean');
  pm.expect(board.withdrawnCount).to.be.a('number').and.at.least(0);
  pm.expect(board.matchDataAvailable).to.be.a('boolean');
});
pm.test('Column totals cover the returned page and cursors are consistent', () => {
  for (const column of board.columns) {
    pm.expect(column.count).to.be.at.least(column.items.length);
    pm.expect(column.items.length).to.be.at.most(30);
    pm.expect(column.hasMore).to.be.a('boolean');
    if (column.hasMore) pm.expect(column.nextCursor).to.be.a('string').and.not.empty;
  }
});
pm.test('Application appears once and cards contain the documented metadata', () => {
  const ids = new Set();
  for (const item of board.columns.flatMap(column => column.items)) {
    pm.expect(ids.has(item.applicationId)).to.equal(false);
    ids.add(item.applicationId);
    pm.expect(item.applicationId).to.be.a('string');
    pm.expect(item.candidateName).to.be.a('string').and.not.empty;
    pm.expect(Number.isNaN(Date.parse(item.appliedAt))).to.equal(false);
    pm.expect(item.matchStale).to.be.a('boolean');
    if (item.nextInterviewAt !== null) pm.expect(Number.isNaN(Date.parse(item.nextInterviewAt))).to.equal(false);
  }
});
pm.test('Missing scores are null and zero remains a valid score', () => {
  for (const item of board.columns.flatMap(column => column.items)) {
    if (item.matchScore === null) continue;
    pm.expect(item.matchScore).to.be.a('number').and.at.least(0).and.at.most(100);
    pm.expect(Number.isNaN(Date.parse(item.matchComputedAt))).to.equal(false);
  }
});
