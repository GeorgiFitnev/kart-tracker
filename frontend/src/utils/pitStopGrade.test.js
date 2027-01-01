import test from 'node:test'
import assert from 'node:assert/strict'
import { classifyPitStopDuration } from './pitStopGrade.js'

test('classifies pit times at every inclusive lower boundary', () => {
  const minimumMs = 135_000
  assert.deepEqual(classifyPitStopDuration(minimumMs - 1, 135), {
    label: 'Below minimum',
    tone: 'belowMinimum',
  })
  assert.deepEqual(classifyPitStopDuration(minimumMs, 135), {
    label: 'On the edge',
    tone: 'onTheEdge',
  })
  assert.deepEqual(classifyPitStopDuration(minimumMs + 500, 135), {
    label: 'Perfect',
    tone: 'perfect',
  })
  assert.deepEqual(classifyPitStopDuration(minimumMs + 1000, 135), {
    label: 'Good',
    tone: 'good',
  })
  assert.deepEqual(classifyPitStopDuration(minimumMs + 1500, 135), {
    label: 'Slow',
    tone: 'slow',
  })
  assert.deepEqual(classifyPitStopDuration(minimumMs + 2000, 135), {
    label: 'Bad',
    tone: 'bad',
  })
  assert.deepEqual(classifyPitStopDuration(minimumMs + 60_000, 135), {
    label: 'Bad',
    tone: 'bad',
  })
})

test('does not classify unavailable, zero, or invalid pit times', () => {
  assert.equal(classifyPitStopDuration(null, 135), null)
  assert.equal(classifyPitStopDuration(0, 135), null)
  assert.equal(classifyPitStopDuration(136_000, 0), null)
})
