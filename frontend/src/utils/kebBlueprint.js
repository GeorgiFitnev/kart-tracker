const KEB_TIMING_HOST = 'www.apex-timing.com'
const KEB_TIMING_PATH = '/live-timing/karting-events-bulgaria'

export function isKebBlueprintEligible(timingUrl) {
  if (!timingUrl?.trim()) return false
  try {
    const url = new URL(timingUrl.trim())
    const path = url.pathname.replace(/\/+$/, '')
    return url.protocol === 'https:'
      && url.hostname.toLowerCase() === KEB_TIMING_HOST
      && path === KEB_TIMING_PATH
  } catch {
    return false
  }
}
