import { createServer as createHttpServer } from 'node:http'
import { timingSafeEqual } from 'node:crypto'
import { pathToFileURL } from 'node:url'
import {
  applyRainAwareStrategy,
  generateStrategy,
  StrategyRequestError,
  validateStrategy,
} from './strategyEngine.js'

const MAX_BODY_BYTES = 1_000_000

class InvalidStrategyRequest extends Error { }

export function createServer(serviceToken = process.env.STRATEGY_INTERNAL_TOKEN ?? '') {
  return createHttpServer(async (request, response) => {
    const url = new URL(request.url ?? '/', 'http://localhost')
    if (request.method === 'GET' && url.pathname === '/internal/health') {
      return sendJson(response, 200, { status: 'UP' })
    }
    if (!hasValidToken(request.headers['x-internal-service-token'], serviceToken)) {
      return sendJson(response, 401, { error: 'Invalid internal service token' })
    }

    try {
      if (request.method !== 'POST') {
        return sendJson(response, 405, { error: 'Method not allowed' })
      }
      const body = requireRequestBody(await readJsonBody(request))
      if (url.pathname === '/internal/strategy/validate') {
        return sendJson(response, 200, serializeValidation(validateStrategy(requirePlan(body.plan))))
      }
      if (url.pathname === '/internal/strategy/generate') {
        const plan = requirePlan(body.plan)
        const stints = generateStrategy(plan)
        const result = body.forecast
          ? applyRainAwareStrategy({ ...plan, stints }, body.forecast, body.raceLocation)
          : { stints, adjustments: [] }
        return sendJson(response, 200, result)
      }
      if (url.pathname === '/internal/strategy/adjust-weather') {
        const plan = requirePlan(body.plan)
        if (!body.forecast) throw new InvalidStrategyRequest('A weather forecast is required')
        return sendJson(response, 200, applyRainAwareStrategy(plan, body.forecast, body.raceLocation))
      }
      return sendJson(response, 404, { error: 'Strategy endpoint was not found' })
    } catch (error) {
      const status = error instanceof SyntaxError
        || error instanceof InvalidStrategyRequest
        || error instanceof StrategyRequestError ? 400
        : error instanceof RangeError ? 413
          : 500
      if (status === 500) console.error('Strategy request failed', error)
      return sendJson(response, status, { error: error.message })
    }
  })
}

function requirePlan(plan) {
  if (!plan || typeof plan !== 'object' || Array.isArray(plan)) {
    throw new InvalidStrategyRequest('A strategy plan is required')
  }
  return plan
}

function requireRequestBody(body) {
  if (!body || typeof body !== 'object' || Array.isArray(body)) {
    throw new InvalidStrategyRequest('A JSON object request body is required')
  }
  return body
}

function serializeValidation(result) {
  return {
    ...result,
    driverTotals: Object.fromEntries(result.driverTotals),
  }
}

function hasValidToken(provided, expected) {
  if (typeof expected !== 'string' || !expected) return false
  if (typeof provided !== 'string') return false
  const actualBytes = Buffer.from(provided, 'utf8')
  const expectedBytes = Buffer.from(expected, 'utf8')
  return actualBytes.length === expectedBytes.length && timingSafeEqual(actualBytes, expectedBytes)
}

async function readJsonBody(request) {
  const chunks = []
  let totalBytes = 0
  for await (const chunk of request) {
    totalBytes += chunk.length
    if (totalBytes > MAX_BODY_BYTES) throw new RangeError('Request body is too large')
    chunks.push(chunk)
  }
  const body = Buffer.concat(chunks).toString('utf8')
  if (!body) throw new InvalidStrategyRequest('Request body is required')
  return JSON.parse(body)
}

function sendJson(response, status, value) {
  response.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8' })
  response.end(JSON.stringify(value))
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const port = Number(process.env.PORT ?? 8083)
  createServer().listen(port, '0.0.0.0', () => {
    console.log(`Strategy service listening on ${port}`)
  })
}
