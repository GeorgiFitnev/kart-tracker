import test from 'node:test'
import assert from 'node:assert/strict'
import { dedupeLaps, getHighestLapNumber, mergeLaps } from './laps.js'
import { buildLapChartData, selectChartLaps } from './lapChart.js'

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

test('getHighestLapNumber reports lap progress when a lap record is missing', () => {
  assert.equal(getHighestLapNumber([
    { lapNumber: 153 },
    { lapNumber: 154 },
    { lapNumber: 156 },
  ]), 156)
  assert.equal(getHighestLapNumber([]), 0)
})

test('lap chart limits and pit markers are deterministic', () => {
  const laps = [
    { lapNumber: 1, lapTimeMs: 60000, pitLap: false },
    { lapNumber: 2, lapTimeMs: 61000, pitLap: true },
  ]
  assert.deepEqual(selectChartLaps(laps, 1), [laps[1]])
  assert.deepEqual(buildLapChartData(laps), [
    { lap: 1, time: 60000, pit: null },
    { lap: 2, time: null, pit: 61000 },
  ])
})
