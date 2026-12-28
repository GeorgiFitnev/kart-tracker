import { useState } from 'react'
import styles from './LanePerformance.module.css'
import { formatMs } from '../utils/format'
import { LaneSettings } from './LaneSettings'

const LANE_BUTTON_STYLES = {
  blue: styles.laneBlue,
  green: styles.laneGreen,
  red: styles.laneRed,
}

export function LanePerformance({
  lanes,
  pitStops,
  laneKarts,
  kartPerformance,
  openPitStop,
  onAssign,
  onAddKart,
  onRemoveKart,
  onSaveLaneNames,
  showSettings = true,
  shareLink = '',
  shareActive = false,
  shareBusy = false,
  shareError = '',
  onCreateShare,
  onCopyShare,
  onRevokeShare,
}) {
  const [savingStopId, setSavingStopId] = useState(null)
  const [savingLane, setSavingLane] = useState(null)
  const [removingKartId, setRemovingKartId] = useState(null)
  const [error, setError] = useState('')
  const [settingsOpen, setSettingsOpen] = useState(lanes.length === 0)

  const laneNames = lanes
  const waitingStops = pitStops.filter(stop =>
    stop.exitTime == null && !stop.assignedLaneKartId && !stop.assignedPhysicalKartNumber)
  const performanceByKart = new Map(kartPerformance.map(performance => [performance.laneKartId, performance]))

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

  async function addKart(laneName) {
    setSavingLane(laneName)
    setError('')
    try {
      await onAddKart(laneName)
    } catch (e) {
      setError(e.message)
    } finally {
      setSavingLane(null)
    }
  }

  async function removeKart(kart) {
    setRemovingKartId(kart.id)
    setError('')
    try {
      await onRemoveKart(kart.id)
    } catch (e) {
      setError(e.message)
    } finally {
      setRemovingKartId(null)
    }
  }

  return (
    <div className={styles.wrap}>
      {onCreateShare && (
        <section className={styles.sharePanel}>
          <div>
            <strong>Share lane counting</strong>
            <span>Create a link for a teammate on another device. Access is limited to this session’s lanes.</span>
          </div>
          <div className={styles.shareActions}>
            <button type="button" onClick={onCreateShare} disabled={shareBusy}>
              {shareBusy ? 'Working…' : shareActive ? 'Create new link' : 'Create share link'}
            </button>
            {shareActive && (
              <button type="button" onClick={onRevokeShare} disabled={shareBusy}>
                Revoke link
              </button>
            )}
          </div>
          {shareActive && !shareLink && (
            <small>A share link is active. Create a new link to display it here; this will invalidate the previous link.</small>
          )}
          {shareLink && (
            <div className={styles.shareUrl}>
              <input aria-label="Session lane share link" readOnly value={shareLink} onFocus={event => event.target.select()} />
              <button type="button" onClick={onCopyShare}>Copy link</button>
            </div>
          )}
          {shareError && <span className={styles.error} role="alert">{shareError}</span>}
        </section>
      )}
      {showSettings && <section className={styles.settingsPanel}>
        <button
          type="button"
          className={styles.settingsToggle}
          aria-expanded={settingsOpen}
          aria-controls="pit-lines-settings"
          onClick={() => setSettingsOpen(current => !current)}
        >
          <span>
            <small>Pit configuration</small>
            <strong>Pit lines</strong>
          </span>
          <span aria-hidden="true">{settingsOpen ? '−' : '+'}</span>
        </button>
        {settingsOpen && (
          <div id="pit-lines-settings" className={styles.settingsContent}>
            <LaneSettings laneNames={lanes} onSave={onSaveLaneNames} />
          </div>
        )}
      </section>}
      <section className={styles.section}>
        <div className={styles.heading}>
          <div>
            <div className={styles.eyebrow}>Pit crew</div>
            <h2>Assign the next kart</h2>
          </div>
          <span className={styles.count}>{waitingStops.length} transponder{waitingStops.length === 1 ? '' : 's'} waiting</span>
        </div>
        <p className={styles.queueHelp}>
          Add untracked karts to each lane below. On pit-in, a kart returns to its lane’s FIFO queue under the
          team name and transponder number that last drove it. Assigning a lane gives the waiting transponder
          the first available kart.
          Tracking starts with that first assigned kart.
        </p>

        {waitingStops.length === 0 ? (
          <p className={styles.empty}>
            {openPitStop?.assignedLaneKartId || openPitStop?.assignedPhysicalKartNumber
              ? `Transponder #${openPitStop.kartNumber} is assigned to ${openPitStop.assignedLaneKartTeamName
                ? `${openPitStop.assignedLaneKartTeamName} (#${openPitStop.assignedLaneKartTransponderNumber})`
                : openPitStop.assignedLaneKartTransponderNumber
                  ? `the kart last driven by transponder #${openPitStop.assignedLaneKartTransponderNumber}`
                  : 'a kart in the lane queue'}.`
              : 'No transponders are waiting for a kart.'}
          </p>
        ) : (
          <div className={styles.assignmentList}>
            {waitingStops.map(stop => (
              <div key={stop.id} className={`${styles.assignment} ${stop.id === openPitStop?.id ? styles.current : ''}`}>
                <div>
                  <strong>{`Transponder #${stop.kartNumber} is in the box`}</strong>
                  <span>
                    {stop.completedLaneKartId || stop.completedPhysicalKartNumber
                      ? stop.completedKartTeamName
                        ? `Returned a kart last driven by ${stop.completedKartTeamName} (#${stop.completedKartTransponderNumber})`
                        : stop.completedKartTransponderNumber
                          ? `Returned a kart last driven by transponder #${stop.completedKartTransponderNumber}`
                          : 'Returned the previously assigned kart'
                      : 'Initial swap: tracking starts when a lane kart is assigned'}
                  </span>
                </div>
                <div className={styles.assignControls}>
                  {lanes.map(lane => {
                    const nextKart = laneKarts.find(kart =>
                      kart.available && kart.laneName.toLowerCase() === lane.toLowerCase())
                    return (
                      <button
                        key={lane}
                        type="button"
                        className={`${styles.laneAssignButton} ${LANE_BUTTON_STYLES[lane.trim().toLowerCase()] ?? styles.laneDefault}`}
                        onClick={() => assign(stop, lane)}
                        disabled={savingStopId === stop.id || !nextKart}
                      >
                        {savingStopId === stop.id
                          ? 'Assigning…'
                          : nextKart
                            ? `Assign next from ${lane}`
                            : `Assign from ${lane} (empty)`}
                      </button>
                    )
                  })}
                </div>
              </div>
            ))}
          </div>
        )}
        {error && <div className={styles.error}>{error}</div>}
      </section>

      <section className={styles.section}>
        <div className={styles.heading}>
          <div>
            <div className={styles.eyebrow}>First-in, first-out</div>
            <h2>Available karts and performance</h2>
          </div>
        </div>
        <div className={styles.laneGrid}>
          {laneNames.map(lane => {
            const queue = laneKarts.filter(kart =>
              kart.available && kart.laneName.toLowerCase() === lane.toLowerCase())
            const assignedInBox = laneKarts.filter(kart =>
              !kart.available && kart.inBox && kart.laneName.toLowerCase() === lane.toLowerCase())
            return (
              <article key={lane} className={styles.laneCard}>
                <div className={styles.laneTitle}>{lane} line</div>
                {queue.length ? (
                  <ol className={styles.queue}>
                    {queue.map((kart, index) => {
                      const performance = performanceByKart.get(kart.id)
                      const lastDriver = kart.lastTeamName && kart.lastTransponderNumber
                        ? `${kart.lastTeamName} (#${kart.lastTransponderNumber})`
                        : kart.lastTransponderNumber
                          ? `transponder #${kart.lastTransponderNumber}`
                          : kart.lastTeamName || null
                      return (
                        <li key={kart.id} className={styles.queueItem}>
                          <span className={styles.queuePosition}>{index + 1}</span>
                          <div className={styles.queueKartDetails}>
                            <div className={styles.queueKartHeader}>
                              <strong>
                                {lastDriver ? `Last driven by ${lastDriver}` : 'No previous driver recorded'}
                              </strong>
                              <span className={styles.queueStatus}>{index === 0 ? 'NEXT' : 'WAITING'}</span>
                            </div>
                            {performance ? (
                              <div className={styles.queueMetrics}>
                                <span>Avg lap {formatMs(performance.averageLapTimeMs)}</span>
                                <span>{performance.latestStintLapCount} laps in latest stint</span>
                              </div>
                            ) : (
                              <small className={styles.noHistory}>No completed stint history yet</small>
                            )}
                          </div>
                          <button
                            type="button"
                            className={styles.queueRemove}
                            onClick={() => removeKart(kart)}
                            disabled={removingKartId === kart.id}
                            aria-label={`Remove kart last driven by ${lastDriver || 'an unknown driver'} from ${lane} queue`}
                          >
                            {removingKartId === kart.id ? '…' : '×'}
                          </button>
                        </li>
                      )
                    })}
                  </ol>
                ) : (
                  <p className={styles.noData}>No karts waiting in this line</p>
                )}
                {assignedInBox.length > 0 && (
                  <div className={styles.assignedList}>
                    <div className={styles.assignedTitle}>Assigned · waiting for pit exit</div>
                    {assignedInBox.map(kart => (
                      <div key={kart.id} className={styles.assignedKart}>
                        {kart.lastTeamName && kart.lastTransponderNumber
                          ? `${kart.lastTeamName} (#${kart.lastTransponderNumber})`
                          : kart.lastTransponderNumber
                            ? `Transponder #${kart.lastTransponderNumber}`
                            : 'Kart without previous driver data'}
                      </div>
                    ))}
                  </div>
                )}
                <div className={styles.kartQueueForm}>
                  <button type="button" onClick={() => addKart(lane)} disabled={savingLane === lane}>
                    {savingLane === lane ? 'Adding…' : 'Add untracked kart'}
                  </button>
                </div>
              </article>
            )
          })}
        </div>
      </section>
    </div>
  )
}
