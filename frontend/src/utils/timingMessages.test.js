import test from 'node:test'
import assert from 'node:assert/strict'
import {
  getEffectiveRaceStartTimestamp,
  getLapPenaltyCount,
  getPendingTimePenaltySeconds,
  isTimingMessageHistorical,
} from './timingMessages.js'
import { parseVenueLocalDateTime } from './weather.js'

test('uses the official local race start near the tracker session date', () => {
  const session = {
    startedAt: '2025-08-01T10:00:00.000Z',
    officialStartTime: '13:05:00',
  }

  assert.equal(
    getEffectiveRaceStartTimestamp(session, 'Europe/Sofia'),
    parseVenueLocalDateTime('2025-08-01T13:05', 'Europe/Sofia')
  )
})

test('classifies provider messages before tracker start as historical', () => {
  const session = { startedAt: '2025-08-01T10:00:00.000Z' }
  assert.equal(
    isTimingMessageHistorical({ providerTime: '12:59' }, session, 'Europe/Sofia'),
    true
  )
  assert.equal(
    isTimingMessageHistorical({ providerTime: '13:01' }, session, 'Europe/Sofia'),
    false
  )
})

test('counts lap penalties and only time penalties that have not been served', () => {
  const messages = [
    { type: 'PENALTY', lapPenaltyCount: 2, timePenaltySeconds: 30, timePenaltyServed: false },
    { type: 'PENALTY', lapPenaltyCount: 1, timePenaltySeconds: 15, timePenaltyServed: true },
    { type: 'INFO', lapPenaltyCount: 0, timePenaltySeconds: 0, timePenaltyServed: false },
  ]

  assert.equal(getLapPenaltyCount(messages), 3)
  assert.equal(getPendingTimePenaltySeconds(messages), 30)
})
