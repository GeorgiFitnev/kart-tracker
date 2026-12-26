import test from 'node:test'
import assert from 'node:assert/strict'
import { detectTimingProvider } from './timing.js'

test('detects supported providers from links', () => {
  assert.equal(detectTimingProvider('wss://live-data.apex-timing.com:8013/'), 'APEX_TIMING')
  assert.equal(
    detectTimingProvider('https://live.hammertiming.com/kartvolan?session=0500ea49-b7c5-4e87-94e6-1166d6e297fe'),
    'HAMMER_TIMING')
})

test('rejects bare ports and unsupported providers', () => {
  assert.equal(detectTimingProvider('8013'), null)
  assert.equal(detectTimingProvider('https://example.com/live'), null)
})
