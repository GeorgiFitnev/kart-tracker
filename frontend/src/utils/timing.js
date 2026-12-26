export function detectTimingProvider(link) {
  if (!link?.trim()) return null
  try {
    const url = new URL(link.trim())
    const scheme = url.protocol.toLowerCase()
    const host = url.hostname.toLowerCase()
    if (!['http:', 'https:', 'ws:', 'wss:'].includes(scheme)) return null
    if (host === 'apex-timing.com' || host.endsWith('.apex-timing.com')) return 'APEX_TIMING'
    if (host === 'hammertiming.com' || host.endsWith('.hammertiming.com')) return 'HAMMER_TIMING'
  } catch {
    return null
  }
  return null
}
