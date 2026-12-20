import { useState } from 'react'
import styles from './SessionSetup.module.css'
import { LaneSettings } from './LaneSettings'

export function SessionSetup({ onStart, laneNames, onSaveLaneNames }) {
  const [kartNumber,   setKartNumber]   = useState('')
  const [sessionName,  setSessionName]  = useState('')
  const [timingSource, setTimingSource] = useState('APEX_TIMING')
  const [timingUrl,    setTimingUrl]    = useState('')
  const [loading,      setLoading]      = useState(false)
  const [error,        setError]        = useState(null)
  const [showLaneSettings, setShowLaneSettings] = useState(false)

  async function handleStart(e) {
    e.preventDefault()
    if (!kartNumber.trim()) return
    setLoading(true)
    setError(null)
    try {
      await onStart(
        kartNumber.trim(),
        sessionName.trim() || `Session — Transponder #${kartNumber}`,
        timingSource,
        timingUrl.trim()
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
            <label>Timing Source</label>
            <select value={timingSource} onChange={e => setTimingSource(e.target.value)}>
              <option value="APEX_TIMING">ApexTiming</option>
              <option value="HAMMER_TIMING">HammerTiming</option>
              <option value="MANUAL">Manual entry</option>
            </select>
          </div>

          {timingSource !== 'MANUAL' && (
            <div className={styles.field}>
              <label>Timing feed</label>
              <input
                type="text"
                value={timingUrl}
                onChange={e => setTimingUrl(e.target.value)}
                placeholder={timingSource === 'HAMMER_TIMING'
                  ? 'https://live.hammertiming.com/track?session=…'
                  : '8013  ·  wss://…  ·  live-timing link'}
                required
              />
              <small>
                {timingSource === 'HAMMER_TIMING'
                  ? 'Paste the HammerTiming live session page URL, including its ?session=… value.'
                  : 'A port (e.g. 8013), a full wss:// URL, or the live-timing page link — the port is then looked up automatically. Apex uses a different port per track.'}
              </small>
            </div>
          )}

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
