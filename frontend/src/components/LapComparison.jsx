import styles from './LapComparison.module.css'
import { formatDelta, formatMs } from '../utils/format'

const TOP_COUNTS = [3, 5, 10]

export function LapComparison({
  comparison,
  topCount,
  onTopCountChange,
  loading,
  timingSource,
}) {
  const delta = comparison?.deltaMs
  const deltaClass = delta > 0 ? styles.slower : delta < 0 ? styles.faster : styles.even

  return (
    <div className={styles.wrap}>
      <header className={styles.header}>
        <div>
          <div className={styles.eyebrow}>Live pace check</div>
          <h2>Your last lap vs the class</h2>
          <p>Compared with the fastest latest laps from other karts in your table’s color category.</p>
        </div>
        <div className={styles.selector} aria-label="Reference group size">
          {TOP_COUNTS.map(count => (
            <button
              key={count}
              type="button"
              className={count === topCount ? styles.selected : ''}
              onClick={() => onTopCountChange(count)}
            >
              Top {count}
            </button>
          ))}
        </div>
      </header>

      {timingSource !== 'APEX_TIMING' || comparison?.supported === false ? (
        <div className={styles.message}>Lap comparison is available with Apex Timing.</div>
      ) : loading ? (
        <div className={styles.message}>Loading category lap data…</div>
      ) : !comparison?.ownLastLapMs ? (
        <div className={styles.message}>Waiting for your first lap and category color from live timing.</div>
      ) : !comparison.categoryColor ? (
        <div className={styles.message}>Your category color has not been detected in the timing table yet.</div>
      ) : comparison.competitorsIncluded === 0 ? (
        <div className={styles.message}>Waiting for other karts in your color category to complete a lap.</div>
      ) : (
        <>
          <section className={styles.summary}>
            <article className={styles.metric}>
              <span>Your latest lap</span>
              <strong>{formatMs(comparison.ownLastLapMs)}</strong>
            </article>
            <article className={styles.metric}>
              <span>Top {comparison.competitorsIncluded}/{comparison.requestedTopCount} average</span>
              <strong>{formatMs(comparison.referenceAverageLapMs)}</strong>
            </article>
            <article className={`${styles.metric} ${styles.deltaMetric}`}>
              <span>Difference</span>
              <strong className={deltaClass}>
                {formatDelta(delta)}
                <small>{delta > 0 ? 'slower' : delta < 0 ? 'faster' : 'on pace'}</small>
              </strong>
            </article>
          </section>

          <section className={styles.competitors}>
            <div className={styles.listTitle}>Fastest latest laps · same color category</div>
            {comparison.competitors.map((competitor, index) => (
              <div className={styles.row} key={competitor.kartNumber}>
                <span className={styles.rank}>{index + 1}</span>
                <span className={styles.kart}>Kart #{competitor.kartNumber}</span>
                <strong>{formatMs(competitor.lapTimeMs)}</strong>
              </div>
            ))}
          </section>
          <p className={styles.note}>
            Positive difference means your lap was slower than the group average.
          </p>
        </>
      )}
    </div>
  )
}
