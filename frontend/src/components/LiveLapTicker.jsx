import { useEffect, useRef, useState } from 'react'
import styles from './LiveLapTicker.module.css'
import { formatMs } from '../utils/format'
import { LapChart } from './LapChart'

export function LiveLapTicker({ laps, pitStops, bestLapMs, avgLapMs, onPitLapChange }) {
  const listRef = useRef(null)
  const [chartLimit, setChartLimit] = useState(60)

  // Auto-scroll to latest lap
  useEffect(() => {
    if (listRef.current) {
      listRef.current.scrollTop = listRef.current.scrollHeight
    }
  }, [laps.length])

  return (
    <div className={styles.wrap}>
      <div className={styles.chartToolbar}>
        <span>Pace line</span>
        <label>
          <span>Show</span>
          <select value={chartLimit} onChange={event => setChartLimit(event.target.value === 'all' ? 'all' : Number(event.target.value))}>
            <option value={30}>30 laps</option>
            <option value={60}>60 laps</option>
            <option value="all">All laps</option>
          </select>
        </label>
      </div>
      <LapChart laps={laps} pitStops={pitStops} avgLapMs={avgLapMs} limit={chartLimit} />
      {laps.length === 0 ? (
        <div className={styles.empty}>
          <span>Waiting for timing data…</span>
        </div>
      ) : (
      <>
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
      </>
      )}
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
