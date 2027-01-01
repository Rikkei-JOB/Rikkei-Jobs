import assert from 'node:assert/strict';
import test from 'node:test';
import { withStack } from '../support/stack.mjs';
import { sharedControl } from '../support/control.mjs';

test('independentOffers protects shared totals, offers and Campus', () =>
  withStack({ web: true, alongsideRuns: true, size: process.env.ACCEPTANCE_SIZE ?? 'compact' }, async stack => {
    const { snapshot, browse } = await sharedControl(stack);
    const sharedBefore = await snapshot();
    await browse();
    const sharedAfter = await snapshot();
    assert.deepEqual(sharedAfter, sharedBefore);
  }));
