import { useState, useEffect } from 'react'
import styles from './PitBoxButton.module.css'
import { formatDuration } from '../utils/format'

export function PitBoxButton({ isInBox, onEnter, onExit, openPitStop }) {
  const [notes,   setNotes]   = useState('')
  const [loading, setLoading] = useState(false)
  const [elapsed, setElapsed] = useState(null)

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
    try { await onEnter(notes); setNotes('') }
    finally { setLoading(false) }
  }

  async function handleExit() {
    setLoading(true)
    try { await onExit(notes); setNotes('') }
    finally { setLoading(false) }
  }

  return (
    <div className={`${styles.wrap} ${isInBox ? styles.inBox : ''}`}>
      <div className={styles.status}>
        {isInBox ? (
          <>
            <span className={styles.indicator} />
            <span className={styles.statusLabel}>KART IN BOX</span>
            {elapsed && <span className={styles.elapsed}>{formatDuration(elapsed)}</span>}
          </>
        ) : (
          <>
            <span className={`${styles.indicator} ${styles.out}`} />
            <span className={styles.statusLabel}>ON TRACK</span>
          </>
        )}
      </div>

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
    </div>
  )
}
