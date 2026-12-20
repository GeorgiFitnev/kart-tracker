import { useState, useEffect } from 'react'
import styles from './PitBoxButton.module.css'
import { formatDuration } from '../utils/format'

/**
 * Pit status of the kart.
 * auto = true  → the live timing reports the pit; this only shows the status (no buttons).
 * auto = false → manual sessions: ENTER BOX / EXIT BOX buttons for the crew.
 */
export function PitBoxButton({ isInBox, onEnter, onExit, openPitStop, auto = false }) {
  const [notes,   setNotes]   = useState('')
  const [loading, setLoading] = useState(false)
  const [elapsed, setElapsed] = useState(null)
  const [error, setError] = useState('')

  // Tick box duration while in pit
  useEffect(() => {
    if (!isInBox || !openPitStop?.entryTime) { setElapsed(null); return }
    const start = new Date(openPitStop.entryTime).getTime()
    const tick = () => setElapsed(Date.now() - start)
    tick()
    const iv = setInterval(tick, 1000)
    return () => clearInterval(iv)
  }, [isInBox, openPitStop?.entryTime])

  async function handleEnter() {
    setLoading(true)
    setError('')
    try { await onEnter(notes); setNotes('') }
    catch (e) { setError(e.message) }
    finally { setLoading(false) }
  }

  async function handleExit() {
    setLoading(true)
    setError('')
    try { await onExit(notes); setNotes('') }
    catch (e) { setError(e.message) }
    finally { setLoading(false) }
  }

  return (
    <div className={`${styles.wrap} ${isInBox ? styles.inBox : ''}`}>
      <div className={styles.status}>
        {isInBox ? (
          <>
            <span className={styles.indicator} />
            <span className={styles.statusLabel}>KART IN BOX</span>
            {elapsed != null && <span className={styles.elapsed}>{formatDuration(elapsed)}</span>}
          </>
        ) : (
          <>
            <span className={`${styles.indicator} ${styles.out}`} />
            <span className={styles.statusLabel}>ON TRACK</span>
          </>
        )}
      </div>

      {error && <div className={styles.error}>{error}</div>}

      {auto ? (
        <p style={{ fontSize: '0.8rem', color: 'var(--text-muted)', lineHeight: 1.4 }}>
          Pit entries and exits are taken from the live timing.
        </p>
      ) : (
        <>
          <textarea
            className={styles.notes}
            value={notes}
            onChange={e => setNotes(e.target.value)}
            placeholder="Notes (fuel, tyres, driver change…)"
            rows={2}
          />

          {isInBox ? (
            <button
              className={`${styles.btn} ${styles.exitBtn}`}
              onClick={handleExit}
              disabled={loading}
            >
              {loading ? '…' : '▶ EXIT BOX'}
            </button>
          ) : (
            <button
              className={`${styles.btn} ${styles.enterBtn}`}
              onClick={handleEnter}
              disabled={loading}
            >
              {loading ? '…' : '⬛ ENTER BOX'}
            </button>
          )}
        </>
      )}
    </div>
  )
}
