import { useEffect, useRef } from 'react'
import styles from './LiveLapTicker.module.css'
import { formatMs } from '../utils/format'

export function LiveLapTicker({ laps, bestLapMs, avgLapMs, onPitLapChange }) {
  const listRef = useRef(null)

  // Auto-scroll to latest lap
  useEffect(() => {
    if (listRef.current) {
      listRef.current.scrollTop = listRef.current.scrollHeight
    }
  }, [laps.length])

  if (laps.length === 0) {
    return (
      <div className={styles.empty}>
        <span>Waiting for timing data…</span>
      </div>
    )
  }

  return (
    <div className={styles.wrap}>
      <div className={styles.header}>
        <span>Lap</span>
        <span>Time</span>
        <span>Delta avg</span>
        <span>Source</span>
        <span>Pit</span>
      </div>
      <div className={styles.list} ref={listRef}>
        {laps.map((lap, i) => {
          const delta = avgLapMs ? lap.lapTimeMs - avgLapMs : null
          const isBest = lap.lapTimeMs === bestLapMs && !lap.pitLap
          const isPit  = lap.pitLap

          return (
            <div
              key={`${lap.kartNumber ?? lap.id ?? 'lap'}-${lap.lapNumber}`}
              className={`${styles.row}
                ${isBest ? styles.best : ''}
                ${isPit  ? styles.pit  : ''}
                ${i === laps.length - 1 ? styles.latest : ''}
              `}
            >
              <span className={styles.lapNum}>{lap.lapNumber}</span>
              <span className={styles.lapTime}>
                {formatMs(lap.lapTimeMs)}
                {isBest && <span className={styles.bestTag}>BEST</span>}
              </span>
              <span className={`${styles.delta} ${delta > 0 ? styles.slower : delta < 0 ? styles.faster : ''}`}>
                {delta !== null && !isPit ? (delta >= 0 ? '+' : '') + (delta / 1000).toFixed(3) : '—'}
              </span>
              <span className={styles.source}>
                {sourceLabel(lap.source)}
              </span>
              <button
                type="button"
                className={`${styles.pitToggle} ${isPit ? styles.pitToggleActive : ''}`}
                aria-label={isPit ? `Remove pit exclusion from lap ${lap.lapNumber}` : `Exclude lap ${lap.lapNumber} as pit`}
                aria-pressed={isPit}
                disabled={lap.id == null}
                onClick={() => onPitLapChange?.(lap, !isPit)}
              >
                {isPit ? 'PIT' : 'Mark'}
              </button>
            </div>
          )
        })}
      </div>
    </div>
  )
}

function sourceLabel(source) {
  switch (source) {
    case 'APEX_TIMING':   return 'APX'
    case 'HAMMER_TIMING': return 'HMR'
    case 'MANUAL':        return 'MAN'
    default:              return '—'
  }
}
