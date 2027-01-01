// Relative to minimum: below minimum; On the edge [0, 0.5s), Perfect [0.5, 1s),
// Good [1, 1.5s), Slow [1.5, 2s), and Bad at 2s or more.
export function classifyPitStopDuration(durationMs, minimumPitSeconds) {
  const duration = Number(durationMs)
  const minimumMs = Number(minimumPitSeconds) * 1000
  if (!Number.isFinite(duration) || duration <= 0
      || !Number.isFinite(minimumMs) || minimumMs <= 0) {
    return null
  }

  const extraMs = duration - minimumMs
  if (extraMs < 0) return { label: 'Below minimum', tone: 'belowMinimum' }
  if (extraMs < 500) return { label: 'On the edge', tone: 'onTheEdge' }
  if (extraMs < 1000) return { label: 'Perfect', tone: 'perfect' }
  if (extraMs < 1500) return { label: 'Good', tone: 'good' }
  if (extraMs < 2000) return { label: 'Slow', tone: 'slow' }
  return { label: 'Bad', tone: 'bad' }
}
