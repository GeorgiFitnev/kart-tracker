import test from 'node:test'
import assert from 'node:assert/strict'
import { isKebBlueprintEligible } from './kebBlueprint.js'

test('allows KEB blueprint loading only for its designated timing page', () => {
  assert.equal(isKebBlueprintEligible(
    'https://www.apex-timing.com/live-timing/karting-events-bulgaria/'), true)
  assert.equal(isKebBlueprintEligible(
    'https://www.apex-timing.com/live-timing/karting-events-bulgaria?event=1'), true)
  assert.equal(isKebBlueprintEligible(
    'https://www.apex-timing.com/live-timing/another-track/'), false)
  assert.equal(isKebBlueprintEligible('https://live.hammertiming.com/event/123'), false)
  assert.equal(isKebBlueprintEligible(
    'https://www.apex-timing.com.evil.example/live-timing/karting-events-bulgaria/'), false)
  assert.equal(isKebBlueprintEligible('wss://live-data.apex-timing.com:8013/'), false)
})
