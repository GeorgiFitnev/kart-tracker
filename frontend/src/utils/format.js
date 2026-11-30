export function formatMs(ms) {
  if (!ms || ms <= 0) return '—'
  const minutes = Math.floor(ms / 60000)
  const seconds = Math.floor((ms % 60000) / 1000)
  const millis  = ms % 1000
  return `${minutes}:${String(seconds).padStart(2, '0')}.${String(millis).padStart(3, '0')}`
}

export function formatDelta(ms) {
  if (!ms || ms === 0) return '±0.000'
  const sign = ms > 0 ? '+' : '-'
  const abs  = Math.abs(ms)
  const secs = Math.floor(abs / 1000)
  const mil  = abs % 1000
  return `${sign}${secs}.${String(mil).padStart(3, '0')}`
}

export function formatDuration(ms) {
  if (!ms) return '—'
  const secs = Math.floor(ms / 1000)
  const mins = Math.floor(secs / 60)
  const rem  = secs % 60
  return mins > 0 ? `${mins}m ${rem}s` : `${rem}s`
}

export function formatTime(epochMs) {
  if (!epochMs) return '—'
  return new Date(epochMs).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit', second: '2-digit' })
}
