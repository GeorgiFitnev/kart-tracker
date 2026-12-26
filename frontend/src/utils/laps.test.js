import test from 'node:test'
import assert from 'node:assert/strict'
import { dedupeLaps, mergeLaps } from './laps.js'

test('dedupeLaps removes repeated lap numbers across duplicate ids', () => {
  const laps = [
    { id: 1, kartNumber: '42', lapNumber: 3, lapTimeMs: 60000 },
    { id: 2, kartNumber: '42', lapNumber: 3, lapTimeMs: 60001 },
  ]

  assert.deepEqual(dedupeLaps(laps).map(lap => lap.id), [2])
})

test('mergeLaps replaces an SSE lap with the same session lap key', () => {
  const existing = { id: 1, kartNumber: '42', lapNumber: 4, pitLap: false }
  const incoming = { id: 2, kartNumber: '42', lapNumber: 4, pitLap: true }

  assert.deepEqual(mergeLaps([existing], incoming), [incoming])
})
