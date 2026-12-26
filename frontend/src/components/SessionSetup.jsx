import { useEffect, useState } from 'react'
import styles from './SessionSetup.module.css'
import { LaneSettings } from './LaneSettings'
import { detectTimingProvider } from '../utils/timing'
import { RaceAPI } from '../services/api'

export function SessionSetup({ onStart, laneNames, onSaveLaneNames, account, onLogout, authError }) {
  const [kartNumber,   setKartNumber]   = useState('')
  const [sessionName,  setSessionName]  = useState('')
  const [timingUrl,    setTimingUrl]    = useState('')
  const [loading,      setLoading]      = useState(false)
  const [error,        setError]        = useState(null)
  const [showLaneSettings, setShowLaneSettings] = useState(false)
  const timingProvider = detectTimingProvider(timingUrl)
  const [raceDurations, setRaceDurations] = useState([])
  const [raceDurationHours, setRaceDurationHours] = useState(6)

  useEffect(() => {
    RaceAPI.getBlueprints()
      .then(document => setRaceDurations(document.races?.map(race => race.durationHours) || []))
      .catch(() => setRaceDurations([3, 4, 6, 7, 8, 12, 24]))
  }, [])

  async function handleStart(e) {
    e.preventDefault()
    if (!kartNumber.trim()) return
    setLoading(true)
    setError(null)
    try {
      await onStart(
        kartNumber.trim(),
        sessionName.trim() || `Session — Transponder #${kartNumber}`,
        timingUrl.trim(),
        raceDurationHours
      )
    } catch (err) {
      setError(err.message)
    } finally {
      setLoading(false)
    }
  }

  if (showLaneSettings) {
    return (
      <LaneSettings
        laneNames={laneNames}
        onSave={onSaveLaneNames}
        onBack={() => setShowLaneSettings(false)}
      />
    )
  }

  return (
    <div className={styles.wrap}>
      <div className={styles.card}>
        <div className={styles.logo}>
          <div className={styles.brand}>
            <img className={styles.mark} src="/karttracker-mark.svg" alt="" />
            <h1>KART <span>TRACKER</span></h1>
          </div>
          <p>Endurance race management</p>
        </div>
        {account && (
          <div className={styles.accountBar}>
            <span>{account.email}</span>
            <button type="button" onClick={onLogout}>Sign out</button>
          </div>
        )}
        {authError && <div className={styles.error} role="alert">{authError}</div>}

        <form onSubmit={handleStart} className={styles.form}>
          <div className={styles.field}>
            <label>Transponder Number</label>
            <input
              type="text"
              value={kartNumber}
              onChange={e => setKartNumber(e.target.value)}
              placeholder="42"
              required
              autoFocus
            />
          </div>

          <div className={styles.field}>
            <label>Session Name <span>(optional)</span></label>
            <input
              type="text"
              value={sessionName}
              onChange={e => setSessionName(e.target.value)}
              placeholder="Race 1 — 6h Endurance"
            />
          </div>

          <div className={styles.field}>
            <label>Live timing link</label>
            <input
              type="url"
              value={timingUrl}
              onChange={e => setTimingUrl(e.target.value)}
              placeholder="https://live.hammertiming.com/track?session=… or wss://live-data.apex-timing.com:PORT/"
              required
            />
            {timingProvider === 'APEX_TIMING' && <small>Apex Timing detected</small>}
            {timingProvider === 'HAMMER_TIMING' && <small>HammerTiming detected</small>}
            {timingUrl.trim() && !timingProvider && (
              <small>Unsupported timing link. Use an Apex Timing or HammerTiming live link.</small>
            )}
          </div>
          <div className={styles.field}>
            <label>Race duration</label>
            <select value={raceDurationHours} onChange={event => setRaceDurationHours(Number(event.target.value))}>
              {raceDurations.map(hours => (
                <option key={hours} value={hours}>{hours} hours</option>
              ))}
            </select>
            <small>Loads the KEB 2025 pit-stop and stint blueprint.</small>
          </div>

          {error && <div className={styles.error}>{error}</div>}

          <button type="submit" className={styles.startBtn} disabled={loading}>
            {loading ? 'Connecting…' : 'Start Session'}
          </button>
        </form>
        <button
          type="button"
          className={styles.laneSettingsBtn}
          onClick={() => setShowLaneSettings(true)}
        >
          Configure pit lanes
        </button>
      </div>
    </div>
  )
}
