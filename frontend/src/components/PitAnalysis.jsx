import styles from './PitAnalysis.module.css'
import { formatMs, formatDelta, formatDuration, formatTime } from '../utils/format'
import { classifyPitStopDuration } from '../utils/pitStopGrade'

export function PitAnalysis({
  windows,
  pitStops,
  laps,
  avgLapMs,
  reportedPitStopCount,
  minimumPitSeconds,
}) {
  if (windows.length === 0) {
    return (
      <div className={styles.empty}>
        No pit-stop analysis data is available yet.
        {reportedPitStopCount != null && ` Apex reports ${reportedPitStopCount} total stops.`}
      </div>
    )
  }

  return (
    <div className={styles.wrap}>
      {/* Pit stop windows */}
      <div className={styles.windowList}>
        <div className={styles.sectionTitle}>Pit Stop Analysis</div>
        {reportedPitStopCount > windows.length && (
          <div className={styles.notes}>
            Timing reports {reportedPitStopCount} total pit stops; detailed analysis is available for {windows.length}.
          </div>
        )}
        {windows.map((w, i) => {
          const matchStop = pitStops.find(p => p.id === w.pitStopId)
          const boxDuration = matchStop?.boxDurationMs
          const measuredDuration = Number.isFinite(Number(boxDuration)) && Number(boxDuration) > 0
          const grade = measuredDuration
            ? classifyPitStopDuration(Number(boxDuration), minimumPitSeconds)
            : null

          return (
            <div key={w.pitStopId ?? i} className={styles.window}>
              <div className={styles.windowHeader}>
                <span className={styles.stopNum}>PIT {i + 1}</span>
                <span className={styles.stopLap}>Lap {w.pitEntryLap}</span>
                {measuredDuration && (
                  <span className={styles.boxTime}>{formatDuration(Number(boxDuration))} in box</span>
                )}
                {grade && (
                  <span
                    className={`${styles.pitGrade} ${styles[grade.tone]}`}
                    title={`Minimum ${minimumPitSeconds}s. Below minimum: less than minimum. On the edge: [minimum, +0.5s). Perfect: [+0.5, +1.0s). Good: [+1.0, +1.5s). Slow: [+1.5, +2.0s). Bad: +2.0s or more.`}
                  >
                    {grade.label}
                  </span>
                )}
                {matchStop?.exitTime && !measuredDuration && (
                  <span
                    className={`${styles.pitGrade} ${styles.durationUnavailable}`}
                    title="No measurable entry-to-exit duration is available for this historical stop."
                  >
                    Duration unavailable
                  </span>
                )}
                {matchStop && !matchStop.exitTime && (
                  <span className={styles.boxTime}>In progress</span>
                )}
                {matchStop?.entryTime && (
                  <span className={styles.wallTime}>{formatTime(matchStop.entryTime)}</span>
                )}
              </div>

              <div className={styles.avgRow}>
                <AvgCell label="Before" laps={w.prePitLaps} avg={w.prePitAvgFormatted} />
                <div className={styles.arrow}>→</div>
                <AvgCell label="After" laps={w.postPitLaps} avg={w.postPitAvgFormatted} />
                <div className={`${styles.delta} ${w.deltaMs > 0 ? styles.slower : w.deltaMs < 0 ? styles.faster : ''}`}>
                  <span className={styles.deltaLabel}>Δ</span>
                  {formatDelta(w.deltaMs)}
                </div>
              </div>

              {matchStop?.notes && (
                <div className={styles.notes}>{matchStop.notes}</div>
              )}
            </div>
          )
        })}
      </div>
    </div>
  )
}

function AvgCell({ label, laps, avg }) {
  return (
    <div className={styles.avgCell}>
      <span className={styles.avgLabel}>{label} ({laps?.length ?? 0} laps)</span>
      <span className={styles.avgTime}>{avg ?? '—'}</span>
      <div className={styles.lapMini}>
        {laps?.map(l => (
          <span key={l.lapNumber} className={styles.miniLap}>
            L{l.lapNumber}: {formatMs(l.lapTimeMs)}
          </span>
        ))}
      </div>
    </div>
  )
}
