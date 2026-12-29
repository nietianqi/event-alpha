import assert from 'node:assert/strict';
import test from 'node:test';
import { dealMetrics } from '../src/lib/arbitrage.js';

const EMPTY = { price: null, cash: null, ratio: null, acquirerPrice: null, breakPrice: null, days: null, probability: null };
const near = (actual, expected) => assert.ok(Math.abs(actual - expected) < 1e-9, `${actual} is not ${expected}`);

test('cash and stock add up', () => {
  const result = dealMetrics({ ...EMPTY, price: 9, cash: 4, ratio: 0.5, acquirerPrice: 12 });
  assert.equal(result.offer, 10);
  near(result.gross, 1 / 9);
  assert.equal(result.missing, null);
});

test('a missing acquirer price is not a price of zero', () => {
  for (const acquirerPrice of [null, 0, NaN]) {
    const result = dealMetrics({ ...EMPTY, price: 9, cash: 4, ratio: 0.5, acquirerPrice, breakPrice: 3, days: 30, probability: 90 });
    assert.equal(result.missing, '收购方现价');
    const { missing, ...figures } = result;
    // breakPrice against price needs no offer, but a loss without its gain would mislead.
    assert.deepEqual(Object.values(figures), Array(7).fill(null));
  }
});

test('an acquirer price without a ratio, or an unreadable amount, is incomplete too', () => {
  assert.equal(dealMetrics({ ...EMPTY, price: 9, cash: 4, acquirerPrice: 12 }).missing, '换股比例');
  assert.equal(dealMetrics({ ...EMPTY, price: 9, cash: NaN, ratio: 0.5, acquirerPrice: 12 }).missing, '每股现金对价');
});

test('cash deal from the business document', () => {
  const result = dealMetrics({ ...EMPTY, price: 9.6, cash: 10, breakPrice: 7, days: 75, probability: 90 });
  near(result.gross, 0.4 / 9.6);
  near(result.breakEven, 2.6 / 3);
  near(result.annualized, (0.4 / 9.6) * (365 / 75));
});

test('no completion probability above the offer', () => {
  assert.equal(dealMetrics({ ...EMPTY, price: 10.5, cash: 10, breakPrice: 7 }).breakEven, null);
});
