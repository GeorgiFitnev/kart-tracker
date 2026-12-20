import styles from './StatsBar.module.css'
import { formatMs } from '../utils/format'

export function StatsBar({ session, laps, pitStops, avgLapMs, bestLapMs }) {
  const totalLaps  = laps.filter(l => !l.pitLap).length
  const pitCount   = Math.max(session?.reportedPitStopCount ?? 0, pitStops.length)

  return (
    <div className={styles.bar}>
      <div className={styles.kartId}>
        <span className={styles.kartLabel}>TRANSPONDER</span>
        <span className={styles.kartNum}>#{session?.kartNumber ?? '—'}</span>
      </div>

      <Stat label="Laps" value={totalLaps || '—'} />
      <Stat label="Best lap" value={formatMs(bestLapMs)} highlight />
      <Stat label="Avg lap" value={formatMs(avgLapMs)} />
      <Stat label="Pit stops" value={pitCount} />

      <div className={styles.source}>
        <span className={styles.sourceLabel}>Source</span>
        <span className={styles.sourceVal}>{session?.timingSource?.replace('_', ' ') ?? '—'}</span>
      </div>

      <div className={`${styles.sessionStatus} ${session?.status === 'ACTIVE' ? styles.active : ''}`}>
        {session?.status === 'ACTIVE' ? '● LIVE' : session?.status ?? 'NO SESSION'}
      </div>
    </div>
  )
}

function Stat({ label, value, highlight }) {
  return (
    <div className={styles.stat}>
      <span className={styles.statLabel}>{label}</span>
      <span className={`${styles.statValue} ${highlight ? styles.highlight : ''}`}>{value}</span>
    </div>
  )
}
