import test from 'node:test'
import assert from 'node:assert/strict'
import { createServer } from './server.js'

test('protects internal endpoints with the configured token', async t => {
  const server = createServer('service-secret')
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve))
  t.after(() => server.close())
  const address = server.address()
  const response = await fetch(`http://127.0.0.1:${address.port}/internal/strategy/validate`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ plan: {} }),
  })
  assert.equal(response.status, 401)
})

test('returns validation data with serializable driver totals', async t => {
  const server = createServer('service-secret')
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve))
  t.after(() => server.close())
  const address = server.address()
  const response = await fetch(`http://127.0.0.1:${address.port}/internal/strategy/validate`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'X-Internal-Service-Token': 'service-secret',
    },
    body: JSON.stringify({
      plan: {
        durationHours: 4,
        category: 'PRO',
        trackId: 'haskovo',
        shortestStintMinutes: 10,
        directionRestartMinutes: 120,
        drivers: [{ id: 'd1', name: 'Alex' }, { id: 'd2', name: 'Sam' }],
        stints: [],
      },
    }),
  })
  const result = await response.json()
  assert.equal(response.status, 200)
  assert.equal(typeof result.driverTotals.d1, 'number')
  assert.ok(Array.isArray(result.errors))
})

test('generates schedules through the service endpoint', async t => {
  const server = createServer('service-secret')
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve))
  t.after(() => server.close())
  const address = server.address()
  const response = await fetch(`http://127.0.0.1:${address.port}/internal/strategy/generate`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'X-Internal-Service-Token': 'service-secret',
    },
    body: JSON.stringify({
      plan: {
        durationHours: 4,
        category: 'PRO',
        trackId: 'haskovo',
        shortestStintMinutes: 10,
        directionRestartMinutes: 120,
        drivers: [{ id: 'd1', name: 'Alex' }, { id: 'd2', name: 'Sam' }],
        stints: [],
      },
    }),
  })
  const result = await response.json()
  assert.equal(response.status, 200)
  assert.equal(result.stints.length, 9)
})
