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
    <section className={styles.wrap} aria-label="Pace comparison widget">
      <header className={styles.header}>
        <div className={styles.heading}>
          <div className={styles.eyebrow}>Live pace</div>
          <h2>Pace comparison</h2>
          {comparison?.categoryLabel && <span className={styles.category}>{comparison.categoryLabel}</span>}
        </div>
        <div className={styles.selector} aria-label="Reference group size">
          {TOP_COUNTS.map(count => (
            <button
              key={count}
              type="button"
              className={count === topCount ? styles.selected : ''}
              onClick={() => onTopCountChange(count)}
              aria-pressed={count === topCount}
            >
              {count}
            </button>
          ))}
        </div>
      </header>

      {timingSource === 'MANUAL' || comparison?.supported === false ? (
        <div className={styles.message}>Live timing category data required.</div>
      ) : loading ? (
        <div className={styles.message}>Loading pace data…</div>
      ) : !comparison?.ownLastLapMs ? (
        <div className={styles.message}>Waiting for your first lap.</div>
      ) : !comparison.categoryColor ? (
        <div className={styles.message}>Category data not available for this transponder.</div>
      ) : comparison.competitorsIncluded === 0 ? (
        <div className={styles.message}>Waiting for other karts in this category.</div>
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
              <span>Top {comparison.competitorsIncluded} average</span>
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
            <div className={styles.listTitle}>Fastest competitors</div>
            {comparison.competitors.map((competitor, index) => (
              <div className={styles.row} key={competitor.kartNumber}>
                <span className={styles.rank}>{index + 1}</span>
                <span className={styles.kart}>
                  #{competitor.kartNumber}
                  {competitor.teamName && <small>{competitor.teamName}</small>}
                </span>
                <strong>{formatMs(competitor.lapTimeMs)}</strong>
              </div>
            ))}
          </section>
          <p className={styles.note}>Positive difference means slower than the group average.</p>
        </>
      )}
    </section>
  )
}
