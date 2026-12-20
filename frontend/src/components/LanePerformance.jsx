import { useState } from 'react'
import styles from './LanePerformance.module.css'
import { formatMs } from '../utils/format'

export function LanePerformance({ lanes, pitStops, openPitStop, onAssign }) {
  const [selectedLanes, setSelectedLanes] = useState({})
  const [savingStopId, setSavingStopId] = useState(null)
  const [error, setError] = useState('')

  const laneNames = [...new Set([
    ...lanes,
    ...pitStops.map(stop => stop.laneName).filter(Boolean),
  ])]
  const unassignedStops = pitStops.filter(stop => !stop.laneName)

  async function assign(stop, laneName) {
    setSavingStopId(stop.id)
    setError('')
    try {
      await onAssign(stop.id, laneName)
    } catch (e) {
      setError(e.message)
    } finally {
      setSavingStopId(null)
    }
  }

  return (
    <div className={styles.wrap}>
      <section className={styles.section}>
        <div className={styles.heading}>
          <div>
            <div className={styles.eyebrow}>Pit crew</div>
            <h2>Stint lane assignment</h2>
          </div>
          <span className={styles.count}>{unassignedStops.length} awaiting assignment</span>
        </div>

        {unassignedStops.length === 0 ? (
          <p className={styles.empty}>
            {openPitStop?.laneName
              ? `This pit stop is assigned to ${openPitStop.laneName}.`
              : 'No pit stops are waiting for a lane assignment.'}
          </p>
        ) : (
          <div className={styles.assignmentList}>
            {unassignedStops.map((stop, index) => {
              const isCurrent = stop.id === openPitStop?.id
              const isOpen = stop.exitTime == null
              const selected = selectedLanes[stop.id] || lanes[0] || ''
              return (
                <div key={stop.id} className={`${styles.assignment} ${isCurrent ? styles.current : ''}`}>
                  <div>
                    <strong>{`Kart #${stop.kartNumber}${isOpen ? ' is in the box' : ` · pit stop ${index + 1}`}`}</strong>
                    <span>Stint ended on lap {stop.entryLapNumber}</span>
                  </div>
                  <div className={styles.assignControls}>
                    <select
                      aria-label={`Lane for pit stop at lap ${stop.entryLapNumber}`}
                      value={selected}
                      onChange={event => setSelectedLanes(prev => ({ ...prev, [stop.id]: event.target.value }))}
                    >
                      {lanes.map(lane => <option key={lane} value={lane}>{lane}</option>)}
                    </select>
                    <button
                      type="button"
                      onClick={() => assign(stop, selected)}
                      disabled={!selected || savingStopId === stop.id}
                    >
                      {savingStopId === stop.id ? 'Saving…' : 'Assign lane'}
                    </button>
                  </div>
                </div>
              )
            })}
          </div>
        )}
        {error && <div className={styles.error}>{error}</div>}
      </section>

      <section className={styles.section}>
        <div className={styles.heading}>
          <div>
            <div className={styles.eyebrow}>Completed stints</div>
            <h2>Lane performance</h2>
          </div>
        </div>
        <div className={styles.laneGrid}>
          {laneNames.map(lane => {
            const assignedStints = pitStops.filter(stop =>
              stop.laneName?.toLowerCase() === lane.toLowerCase()
              && stop.stintAvgLapMs != null
              && stop.stintLapCount != null
            )
            const averageLapMs = assignedStints.length
              ? Math.round(assignedStints.reduce((sum, stop) => sum + stop.stintAvgLapMs, 0) / assignedStints.length)
              : null
            const averageLapCount = assignedStints.length
              ? (assignedStints.reduce((sum, stop) => sum + stop.stintLapCount, 0) / assignedStints.length).toFixed(1)
              : null

            return (
              <article key={lane} className={styles.laneCard}>
                <div className={styles.laneTitle}>{lane}</div>
                {assignedStints.length ? (
                  <>
                    <div className={styles.metric}>
                      <span>Avg lap time</span>
                      <strong>{formatMs(averageLapMs)}</strong>
                    </div>
                    <div className={styles.metric}>
                      <span>Avg laps / stint</span>
                      <strong>{averageLapCount}</strong>
                    </div>
                    <div className={styles.sampleCount}>
                      Based on {assignedStints.length} completed {assignedStints.length === 1 ? 'stint' : 'stints'}
                    </div>
                  </>
                ) : (
                  <p className={styles.noData}>No assigned stint data yet</p>
                )}
              </article>
            )
          })}
        </div>
      </section>
    </div>
  )
}
