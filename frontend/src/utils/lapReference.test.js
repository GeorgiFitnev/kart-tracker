import test from 'node:test'
import assert from 'node:assert/strict'
import {
  findLapByKartAndNumber,
  getLapDeltaMs,
  getLapReferenceMs,
} from './lapReference.js'

test('selects average, best, or custom lap-time references', () => {
  assert.equal(getLapReferenceMs('average', 54_000, 53_000, ''), 54_000)
  assert.equal(getLapReferenceMs('best', 54_000, 53_000, ''), 53_000)
  assert.equal(getLapReferenceMs('custom', 54_000, 53_000, '54.5'), 54_500)
  assert.equal(getLapReferenceMs('custom', 54_000, 53_000, ''), null)
})

test('matches a rival by kart and lap number, not its position in the lap list', () => {
  const laps = [
    { kartNumber: '12', lapNumber: 29, lapTimeMs: 54_000 },
    { kartNumber: '12', lapNumber: 30, lapTimeMs: 55_000 },
    { kartNumber: '12', lapNumber: 31, lapTimeMs: 53_000 },
  ]
  assert.equal(findLapByKartAndNumber(laps, '12', 30).lapTimeMs, 55_000)
  assert.equal(findLapByKartAndNumber(laps, '12', 32), null)
})

test('does not calculate comparison deltas for pit laps', () => {
  assert.equal(getLapDeltaMs({ lapTimeMs: 54_000 }, 53_000), 1_000)
  assert.equal(getLapDeltaMs({ lapTimeMs: 54_000, pitLap: true }, 53_000), null)
})
