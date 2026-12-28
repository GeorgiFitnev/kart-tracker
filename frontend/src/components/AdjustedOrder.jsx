import { useEffect, useState } from 'react'
import styles from './AdjustedOrder.module.css'

const ADJUSTMENT_TOOLTIP = [
  'Stops owed = max(0, mandatory stops for the team category - stops made). Unknown categories use the field stop maximum. Only teams in our category are shown; teams without category data are hidden.',
  'Pit cost is the track minimum, an override, or the median of at least five completed pit stops; measured cost never falls below the track minimum.',
  'For a team in the box, the current stop counts as made and its unspent pit-cost time is added to time owed.',
  'Reference lap is the median of clean laps from the last ten minutes; at least 20 samples are required. Choose manual when there are too few.',
  'Adjusted laps = laps - time owed / reference lap. Gaps are lap-equivalent estimates, so they are prefixed with ~.',
].join('\n')

function formatGap(seconds) {
  return seconds == null ? '—' : `~${seconds.toFixed(1)} s`
}

function sourceLabel(source) {
  return ({
    FIELD_MEDIAN: 'field median',
    CATEGORY_MEDIAN: 'our category median',
    FIELD_FALLBACK_UNKNOWN_CATEGORY: 'field median (category unknown)',
    INSUFFICIENT_SAMPLES: 'manual value needed',
    MANUAL: 'manual',
    TRACK_MINIMUM: 'track minimum',
    MEASURED: 'measured median',
    MEASURED_TRACK_MINIMUM: 'measured, clamped to track minimum',
    MEASURED_FALLBACK_TRACK_MINIMUM: 'track minimum (fewer than five stops)',
    OVERRIDE: 'override',
  })[source] ?? source ?? 'unavailable'
}

export function AdjustedOrder({
  data,
  loading,
  saving,
  error,
  ourKartNumber,
  onSaveSettings,
}) {
  const [pitCostMode, setPitCostMode] = useState('minimum')
  const [pitCostOverride, setPitCostOverride] = useState('')
  const [referenceLapMode, setReferenceLapMode] = useState('field')
  const [manualReferenceLap, setManualReferenceLap] = useState('')
  const [formError, setFormError] = useState('')

  useEffect(() => {
    if (!data) return
    setPitCostMode(data.pitCostMode ?? 'minimum')
    setPitCostOverride(data.pitCostOverrideSeconds?.toString() ?? '')
    setReferenceLapMode(data.referenceLapMode ?? 'field')
    setManualReferenceLap(data.manualReferenceLapMs == null
      ? ''
      : (data.manualReferenceLapMs / 1000).toString())
  }, [data])

  async function saveSettings(event) {
    event.preventDefault()
    setFormError('')
    const pitOverride = pitCostOverride === '' ? null : Number(pitCostOverride)
    const manualLapMs = manualReferenceLap === '' ? null : Math.round(Number(manualReferenceLap) * 1000)
    if (pitCostMode === 'override' && (!Number.isFinite(pitOverride) || pitOverride <= 0)) {
      setFormError('Enter a positive pit-cost override in seconds.')
      return
    }
    if (referenceLapMode === 'manual' && (!Number.isFinite(manualLapMs) || manualLapMs <= 0)) {
      setFormError('Enter a positive manual reference lap in seconds.')
      return
    }
    try {
      await onSaveSettings({
        pitCostMode,
        pitCostOverrideSeconds: pitOverride,
        referenceLapMode,
        manualReferenceLapMs: manualLapMs,
      })
    } catch {
      // The request error is displayed by the parent.
    }
  }

  if (!data && loading) {
    return <div className={styles.status} role="status">Loading adjusted standings…</div>
  }

  return (
    <section className={styles.panel}>
      <header className={styles.header}>
        <div>
          <span className={styles.kicker}>LIVE FIELD ORDER</span>
          <h1>Adjusted order</h1>
          <p>Lap order corrected for the box time each team still owes.</p>
        </div>
        <span className={styles.scope}>
          Our category{data?.ourCategory ? ` · ${data.ourCategory}` : ''}
        </span>
      </header>

      <div className={styles.notice}>
        <span className={styles.help} title={ADJUSTMENT_TOOLTIP} aria-label="How adjusted order is calculated">?</span>
        <span>
          An estimate for comparing stops already made—not a projected finishing order. It does not apply
          penalties for missing stops.
        </span>
      </div>

      {error && <div className={styles.error} role="alert">{error}</div>}
      {loading && data && <div className={styles.status} role="status">Updating standings…</div>}
      {data?.referenceLapMs == null && (
        <div className={styles.status} role="status">
          {data?.referenceLapSamples ?? 0} clean laps in the last 10 minutes; 20 are required. Enter a manual
          reference lap below to calculate adjusted positions.
        </div>
      )}

      <div className={styles.tableWrap}>
        <table>
          <thead>
            <tr>
              <th title="Adjusted position (raw position)">Adj.</th>
              <th>Raw</th>
              <th>Change</th>
              <th>Transponder / team</th>
              <th>Category</th>
              <th>Laps</th>
              <th>Stops made / required</th>
              <th>Stops owed</th>
              <th>Time owed</th>
              <th>Gap to leader</th>
              <th>Gap to us</th>
            </tr>
          </thead>
          <tbody>
            {(data?.rows ?? []).map(row => (
              <tr
                key={row.transponder}
                className={row.transponder === ourKartNumber ? styles.ourTeam : ''}
              >
                <td className={styles.position}>{row.adjustedPosition}</td>
                <td>#{row.rawPosition}</td>
                <td>
                  {row.positionChange > 0
                    ? <span className={styles.gained} aria-label={`Up ${row.positionChange} places`}>↑{row.positionChange}</span>
                    : row.positionChange < 0
                      ? <span className={styles.lost} aria-label={`Down ${Math.abs(row.positionChange)} places`}>↓{Math.abs(row.positionChange)}</span>
                      : '—'}
                </td>
                <td className={styles.teamCell}>
                  <strong>#{row.transponder}{row.transponder === ourKartNumber ? ' · OUR TEAM' : ''}</strong>
                  <span>{row.team || 'Team name unavailable'}{row.inPit ? ' · IN PIT' : ''}</span>
                </td>
                <td>
                  {row.category || 'Unknown'}
                  {row.categoryUnknown && <small className={styles.fallback}>Field fallback</small>}
                </td>
                <td>{row.laps}</td>
                <td>{row.stopsMade} / {row.stopsRequired}</td>
                <td>{row.stopsOwed}</td>
                <td>{row.timeOwedSeconds.toFixed(1)} s</td>
                <td>{formatGap(row.adjustedGapToLeaderSeconds)}</td>
                <td>{formatGap(row.adjustedGapToOurTeamSeconds)}</td>
              </tr>
            ))}
          </tbody>
        </table>
        {data?.rows?.length === 0 && (
          <div className={styles.empty} role="status">
            {data.categoryUnavailable
              ? 'Waiting for timing to identify our category; teams in other categories are hidden.'
              : 'No teams in our category are currently reported.'}
          </div>
        )}
      </div>

      <footer className={styles.footer}>
        <div className={styles.currentValues}>
          <span>
            Reference lap: <strong>{data?.referenceLapMs == null
              ? 'Not available'
              : `${(data.referenceLapMs / 1000).toFixed(3)} s`}</strong>
            <small>{sourceLabel(data?.referenceLapSource)}{data?.referenceLapSamples
              ? ` · ${data.referenceLapSamples} samples`
              : ''}</small>
          </span>
          <span>
            Pit cost: <strong>{data?.pitCostSeconds?.toFixed(1) ?? '—'} s</strong>
            <small>{sourceLabel(data?.pitCostSource)}{data?.pitCostSource?.startsWith('MEASURED')
              ? ` · ${data.measuredPitStopSamples} completed stops`
              : ''}</small>
          </span>
          <small title={data?.observedAt ? new Date(data.observedAt).toLocaleString() : undefined}>
            Updated {data?.observedAt ? new Date(data.observedAt).toLocaleTimeString() : '—'}
          </small>
        </div>

        <form className={styles.settings} onSubmit={saveSettings}>
          <label>
            <span>Reference lap</span>
            <select value={referenceLapMode} onChange={event => setReferenceLapMode(event.target.value)}>
              <option value="field">Field median</option>
              <option value="category">Our category median</option>
              <option value="manual">Manual value</option>
            </select>
          </label>
          {referenceLapMode === 'manual' && (
            <label>
              <span>Seconds</span>
              <input
                type="number"
                min="0.001"
                step="0.001"
                value={manualReferenceLap}
                onChange={event => setManualReferenceLap(event.target.value)}
                aria-label="Manual reference lap in seconds"
              />
            </label>
          )}
          <label>
            <span>Pit cost</span>
            <select value={pitCostMode} onChange={event => setPitCostMode(event.target.value)}>
              <option value="minimum">Track minimum</option>
              <option value="measured">Measured median</option>
              <option value="override">Override</option>
            </select>
          </label>
          {pitCostMode === 'override' && (
            <label>
              <span>Seconds</span>
              <input
                type="number"
                min="1"
                step="0.1"
                value={pitCostOverride}
                onChange={event => setPitCostOverride(event.target.value)}
                aria-label="Pit cost override in seconds"
              />
            </label>
          )}
          <button type="submit" disabled={saving}>
            {saving ? 'Saving…' : 'Save settings'}
          </button>
          {(formError || error) && <span className={styles.formError} role="alert">{formError || error}</span>}
        </form>
      </footer>
    </section>
  )
}
