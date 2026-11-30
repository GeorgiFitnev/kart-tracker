import { useEffect, useState } from 'react'
import styles from './SessionSetup.module.css'

function locationLabel(location) {
  return [location.name, location.admin1, location.country].filter(Boolean).join(', ')
}

function parseLocationResult(result) {
  if (!result || typeof result !== 'object' || (
    typeof result.name !== 'string'
    || !Number.isFinite(result.latitude)
    || !Number.isFinite(result.longitude)
    || typeof result.timezone !== 'string'
  )) return null

  return {
    id: result.id,
    name: result.name,
    admin1: result.admin1 ?? '',
    country: result.country ?? '',
    latitude: result.latitude,
    longitude: result.longitude,
    timeZone: result.timezone,
  }
}

function isApexTimingUrl(value) {
  try {
    const url = new URL(value)
    return url.protocol === 'https:'
      && !url.username
      && !url.password
      && (url.hostname === 'apex-timing.com' || url.hostname.endsWith('.apex-timing.com'))
  } catch {
    return false
  }
}

export function SessionSetup({ onStart }) {
  const [liveTimingUrl, setLiveTimingUrl] = useState('')
  const [teamNumber, setTeamNumber] = useState('')
  const [cityQuery, setCityQuery] = useState('')
  const [location, setLocation] = useState(null)
  const [cityResults, setCityResults] = useState([])
  const [cityStatus, setCityStatus] = useState('idle')
  const [cityError, setCityError] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    const query = cityQuery.trim()
    if (location && query === locationLabel(location)) return undefined
    if (query.length < 2) {
      setCityResults([])
      setCityStatus('idle')
      setCityError('')
      return undefined
    }

    const controller = new AbortController()
    const timeout = setTimeout(async () => {
      setCityStatus('loading')
      setCityError('')
      try {
        const url = new URL('https://geocoding-api.open-meteo.com/v1/search')
        url.searchParams.set('name', query)
        url.searchParams.set('count', '6')
        url.searchParams.set('language', 'en')
        url.searchParams.set('format', 'json')
        const response = await fetch(url, { signal: controller.signal })
        if (!response.ok) throw new Error(`City search failed (${response.status}).`)
        const data = await response.json()
        if (data.error) throw new Error(data.reason || 'The city search service returned an error.')

        const results = Array.isArray(data.results)
          ? data.results.map(parseLocationResult).filter(Boolean)
          : []
        setCityResults(results)
        setCityStatus(results.length > 0 ? 'results' : 'empty')
      } catch (searchError) {
        if (searchError.name === 'AbortError') return
        setCityStatus('error')
        setCityError(searchError.message)
      }
    }, 350)

    return () => {
      clearTimeout(timeout)
      controller.abort()
    }
  }, [cityQuery, location])

  async function handleStart(event) {
    event.preventDefault()
    setError('')
    if (!isApexTimingUrl(liveTimingUrl.trim())) {
      setError('Enter a secure public ApexTiming live-timing URL.')
      return
    }
    if (!location) {
      setError('Search for and select the race city.')
      return
    }

    setLoading(true)
    try {
      const cleanTeamNumber = teamNumber.trim()
      const sessionName = `Race — Team #${cleanTeamNumber} · ${location.name}`
      await onStart(cleanTeamNumber, sessionName, 'APEX_TIMING', liveTimingUrl.trim(), location)
    } catch (startError) {
      setError(startError.message)
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className={styles.wrap}>
      <div className={styles.card}>
        <div className={styles.logo}>
          <span className={styles.flag}>⬛🟧⬛🟧</span>
          <h1>KART<span>TRACKER</span></h1>
          <p>Endurance race management</p>
        </div>

        <form onSubmit={handleStart} className={styles.form}>
          <div className={styles.field}>
            <label htmlFor="live-timing-url">Live timing link</label>
            <input
              id="live-timing-url"
              type="url"
              value={liveTimingUrl}
              onChange={event => setLiveTimingUrl(event.target.value)}
              placeholder="https://www.apex-timing.com/live-timing/…"
              autoComplete="url"
              required
              autoFocus
            />
          </div>

          <div className={styles.field}>
            <label htmlFor="team-number">Team number</label>
            <input
              id="team-number"
              type="text"
              value={teamNumber}
              onChange={event => setTeamNumber(event.target.value)}
              placeholder="42"
              autoComplete="off"
              required
            />
          </div>

          <div className={styles.field}>
            <label htmlFor="race-city">Race city</label>
            <input
              id="race-city"
              type="search"
              value={cityQuery}
              onChange={event => {
                setCityQuery(event.target.value)
                setLocation(null)
              }}
              placeholder="Search for a city"
              autoComplete="off"
              role="combobox"
              aria-autocomplete="list"
              aria-expanded={cityResults.length > 0 && !location}
              aria-controls="race-city-results"
              required
            />
            {cityStatus === 'loading' && <span className={styles.cityStatus}>Searching cities…</span>}
            {cityStatus === 'empty' && <span className={styles.cityStatus}>No matching city found.</span>}
            {cityStatus === 'error' && <span className={styles.cityError} role="alert">{cityError}</span>}
            {location && <span className={styles.cityStatus}>Selected: {locationLabel(location)}</span>}
            {cityResults.length > 0 && !location && (
              <ul id="race-city-results" className={styles.cityResults} role="listbox">
                {cityResults.map(result => {
                  const parsed = parseLocationResult(result)
                  if (!parsed) return null
                  return (
                    <li key={parsed.id}>
                      <button
                        type="button"
                        role="option"
                        aria-selected="false"
                        onClick={() => {
                          setLocation(parsed)
                          setCityQuery(locationLabel(parsed))
                          setCityResults([])
                          setCityStatus('idle')
                        }}
                      >
                        {locationLabel(parsed)}
                      </button>
                    </li>
                  )
                })}
              </ul>
            )}
          </div>

          <p className={styles.helper}>
            Choose the city where the race takes place. Driver names will only be imported when the active timing page makes the team roster available.
          </p>

          {error && <div className={styles.error} role="alert">{error}</div>}

          <button type="submit" className={styles.startBtn} disabled={loading || !location}>
            {loading ? 'Connecting…' : 'Start Session'}
          </button>
        </form>
      </div>
    </div>
  )
}
