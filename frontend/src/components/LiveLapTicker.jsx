import { useEffect, useMemo, useRef, useState } from 'react'
import styles from './LiveLapTicker.module.css'
import { formatMs } from '../utils/format'
import { LapChart } from './LapChart'
import {
  findLapByKartAndNumber,
  getLapDeltaMs,
  getLapReferenceMs,
} from '../utils/lapReference'

export function LiveLapTicker({
  laps,
  competitorLaps = [],
  fieldParticipants = [],
  ownKartNumber,
  pitStops,
  bestLapMs,
  avgLapMs,
  onPitLapChange,
}) {
  const listRef = useRef(null)
  const [chartLimit, setChartLimit] = useState(60)
  const [referenceMode, setReferenceMode] = useState('average')
  const [customLapSeconds, setCustomLapSeconds] = useState('')
  const [rivalKartNumber, setRivalKartNumber] = useState('')
  const referenceLapMs = getLapReferenceMs(
    referenceMode, avgLapMs, bestLapMs, customLapSeconds)
  const rivalOptions = useMemo(() => {
    const byKart = new Map()
    for (const team of fieldParticipants) {
      const transponder = team.transponder ?? team.kartNumber
      if (transponder != null && String(transponder) !== String(ownKartNumber)) {
        byKart.set(String(transponder), team.teamName || `Kart ${transponder}`)
      }
    }
    for (const lap of competitorLaps) {
      const transponder = lap.kartNumber
      if (transponder != null && String(transponder) !== String(ownKartNumber)
          && !byKart.has(String(transponder))) {
        byKart.set(String(transponder), `Kart ${transponder}`)
      }
    }
    return [...byKart.entries()].sort(([left], [right]) => left.localeCompare(right))
  }, [competitorLaps, fieldParticipants, ownKartNumber])

  // Auto-scroll to latest lap
  useEffect(() => {
    if (listRef.current) {
      listRef.current.scrollTop = listRef.current.scrollHeight
    }
  }, [laps.length])

  return (
    <div className={styles.wrap}>
      <div className={styles.comparisonToolbar}>
        <label>
          <span>Delta reference</span>
          <select value={referenceMode} onChange={event => setReferenceMode(event.target.value)}>
            <option value="average">Team average lap</option>
            <option value="best">Team best lap</option>
            <option value="custom">Custom lap time</option>
          </select>
        </label>
        {referenceMode === 'custom' && (
          <label>
            <span>Custom (seconds)</span>
            <input
              aria-label="Custom reference lap time in seconds"
              type="number"
              min="1"
              step="0.001"
              value={customLapSeconds}
              onChange={event => setCustomLapSeconds(event.target.value)}
              placeholder="e.g. 54.500"
            />
          </label>
        )}
        <label>
          <span>Compare rival</span>
          <select value={rivalKartNumber} onChange={event => setRivalKartNumber(event.target.value)}>
            <option value="">No rival selected</option>
            {rivalOptions.map(([transponder, teamName]) => (
              <option key={transponder} value={transponder}>
                #{transponder} · {teamName}
              </option>
            ))}
          </select>
        </label>
      </div>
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
        <span>Your lap</span>
        <span>Δ ref</span>
        <span>Rival lap</span>
        <span>Δ rival</span>
        <span>Source</span>
        <span>Pit</span>
      </div>
      <div className={styles.list} ref={listRef}>
        {laps.map((lap, i) => {
          const delta = getLapDeltaMs(lap, referenceLapMs)
          const isBest = lap.lapTimeMs === bestLapMs && !lap.pitLap
          const isPit  = lap.pitLap
          const rivalLap = rivalKartNumber
            ? findLapByKartAndNumber(competitorLaps, rivalKartNumber, lap.lapNumber)
            : null
          const rivalDelta = rivalLap && !rivalLap.pitLap && !isPit
            ? getLapDeltaMs(lap, rivalLap.lapTimeMs)
            : null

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
                {formatDelta(delta)}
              </span>
              <span className={`${styles.rivalTime} ${rivalLap?.pitLap ? styles.rivalPit : ''}`}>
                {rivalLap ? `${rivalLap.pitLap ? 'PIT ' : ''}${formatMs(rivalLap.lapTimeMs)}` : '—'}
              </span>
              <span className={`${styles.delta} ${rivalDelta > 0 ? styles.slower : rivalDelta < 0 ? styles.faster : ''}`}>
                {formatDelta(rivalDelta)}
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

function formatDelta(delta) {
  if (!Number.isFinite(delta)) return '—'
  return `${delta >= 0 ? '+' : ''}${(delta / 1000).toFixed(3)}`
}

function sourceLabel(source) {
  switch (source) {
    case 'APEX_TIMING':   return 'APX'
    case 'HAMMER_TIMING': return 'HMR'
    case 'MANUAL':        return 'MAN'
    default:              return '—'
  }
}
