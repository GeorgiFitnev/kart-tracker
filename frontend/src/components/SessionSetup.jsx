import { useState } from 'react'
import styles from './SessionSetup.module.css'

export function SessionSetup({ onStart }) {
  const [kartNumber,   setKartNumber]   = useState('')
  const [sessionName,  setSessionName]  = useState('')
  const [timingSource, setTimingSource] = useState('APEX_TIMING')
  const [loading,      setLoading]      = useState(false)
  const [error,        setError]        = useState(null)

  async function handleStart(e) {
    e.preventDefault()
    if (!kartNumber.trim()) return
    setLoading(true)
    setError(null)
    try {
      await onStart(
        kartNumber.trim(),
        sessionName.trim() || `Session — Kart #${kartNumber}`,
        timingSource
      )
    } catch (err) {
      setError(err.message)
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
            <label>Kart Number</label>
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

          {error && <div className={styles.error}>{error}</div>}

          <button type="submit" className={styles.startBtn} disabled={loading}>
            {loading ? 'Connecting…' : 'Start Session'}
          </button>
        </form>
      </div>
    </div>
  )
}
