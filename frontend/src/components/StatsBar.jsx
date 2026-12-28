import styles from './StatsBar.module.css'
import { formatMs } from '../utils/format'
import { getHighestLapNumber } from '../utils/laps'
import { getLapPenaltyCount } from '../utils/timingMessages'

export function StatsBar({
  session, laps, pitStops, avgLapMs, bestLapMs, timingMessages = [], adjustedStandings,
}) {
  const totalLaps  = getHighestLapNumber(laps)
  const lapsAfterPenalties = Math.max(0, totalLaps - getLapPenaltyCount(timingMessages))
  const pitCount   = Math.max(session?.reportedPitStopCount ?? 0, pitStops.length)
  const ourAdjustedStanding = adjustedStandings?.rows?.find(
    row => row.transponder === session?.kartNumber)

  return (
    <div className={styles.bar}>
      <div className={styles.kartId}>
        <span className={styles.kartLabel}>TRANSPONDER</span>
        <span className={styles.kartNum}>#{session?.kartNumber ?? '—'}</span>
        {ourAdjustedStanding && (
          <span className={styles.adjustedBadge}>
            Adjusted P{ourAdjustedStanding.adjustedPosition} (raw P{ourAdjustedStanding.rawPosition})
          </span>
        )}
      </div>

      <Stat label="Laps" value={totalLaps || '—'} />
      <Stat label="Laps after penalties" value={totalLaps ? lapsAfterPenalties : '—'} />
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
