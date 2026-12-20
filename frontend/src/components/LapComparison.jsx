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
          <div className={styles.eyebrow}>
            Live pace check{comparison?.categoryLabel ? ` · ${comparison.categoryLabel}` : ''}
          </div>
          <h2>Your last lap vs the class</h2>
          <p>Compared with the fastest latest laps from other karts in the same live-timing category.</p>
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

      {timingSource === 'MANUAL' || comparison?.supported === false ? (
        <div className={styles.message}>Lap comparison needs a live timing feed with category data.</div>
      ) : loading ? (
        <div className={styles.message}>Loading category lap data…</div>
      ) : !comparison?.ownLastLapMs ? (
        <div className={styles.message}>Waiting for your first lap and category from live timing.</div>
      ) : !comparison.categoryColor ? (
        <div className={styles.message}>This timing feed has not provided category data for your kart.</div>
      ) : comparison.competitorsIncluded === 0 ? (
        <div className={styles.message}>Waiting for other karts in your category to complete a lap.</div>
      ) : (
        <>
          <section className={styles.summary}>
            <article className={styles.metric}>
              <span>Your latest lap</span>
              <strong className={comparison.ownFastestInCategory ? styles.categoryFastest : ''}>
                {formatMs(comparison.ownLastLapMs)}
              </strong>
            </article>
            <article className={styles.metric}>
              <span>Top {comparison.competitorsIncluded}/{comparison.requestedTopCount} average</span>
              <strong>{formatMs(comparison.referenceAverageLapMs)}</strong>
            </article>
            <article className={`${styles.metric} ${styles.deltaMetric}`}>
              <span>Difference</span>
              <strong className={`${deltaClass} ${comparison.ownFastestInCategory ? styles.categoryFastest : ''}`}>
                {formatDelta(delta)}
                <small>{delta > 0 ? 'slower' : delta < 0 ? 'faster' : 'on pace'}</small>
              </strong>
            </article>
          </section>

          <section className={styles.competitors}>
            <div className={styles.listTitle}>Fastest latest laps · same category</div>
            {comparison.competitors.map((competitor, index) => (
              <div className={styles.row} key={competitor.kartNumber}>
                <span className={styles.rank}>{index + 1}</span>
                <span className={styles.kart}>
                  Kart #{competitor.kartNumber}
                  {competitor.teamName && <small>{competitor.teamName}</small>}
                </span>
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
