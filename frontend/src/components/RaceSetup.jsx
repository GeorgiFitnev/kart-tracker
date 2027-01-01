import { useEffect, useState } from 'react'
import styles from './RaceSetup.module.css'

export function RaceSetup({ setup, onSave }) {
  const [durationHours, setDurationHours] = useState(setup?.durationHours ?? 6)
  const [trackId, setTrackId] = useState(setup?.trackId ?? '')
  const [categoryOverrides, setCategoryOverrides] = useState(setup?.categoryOverrides ?? {})
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [saved, setSaved] = useState(false)

  useEffect(() => {
    if (!setup) return
    setDurationHours(setup.durationHours)
    setTrackId(setup.trackId ?? '')
    setCategoryOverrides(setup.categoryOverrides ?? {})
  }, [setup])

  function updateCategory(category, field, value) {
    setCategoryOverrides(current => ({
      ...current,
      [category]: {
        ...current[category],
        [field]: Number(value),
      },
    }))
    setSaved(false)
  }

  async function save(event) {
    event.preventDefault()
    setSaving(true)
    setError('')
    setSaved(false)
    try {
      await onSave({
        durationHours,
        trackId: trackId || null,
        categoryOverrides,
      })
      setSaved(true)
    } catch (e) {
      setError(e.message)
    } finally {
      setSaving(false)
    }
  }

  if (!setup) {
    return <div className={styles.empty}>Race setup is unavailable until a session starts.</div>
  }

  const durationOptions = [3, 4, 6, 7, 8, 12, 24]
  const tracks = setup.tracks ?? []
  const isManual = setup.blueprintId !== 'keb-2025'

  return (
    <form className={styles.wrap} onSubmit={save}>
      <div className={styles.header}>
        <div>
          <small>{isManual ? 'Manual setup' : 'KEB 2025 blueprint'}</small>
          <h2>Race setup</h2>
        </div>
        <button type="submit" disabled={saving}>{saving ? 'Saving…' : 'Save setup'}</button>
      </div>
      {isManual && (
        <div className={styles.note}>
          No KEB rules are prefilled. Set the duration, venue, and category limits for this race.
        </div>
      )}

      <div className={styles.basicGrid}>
        <label>
          <span>Race duration</span>
          {isManual ? (
            <input
              type="number"
              min="1"
              max="48"
              value={durationHours}
              onChange={event => setDurationHours(Number(event.target.value))}
              required
            />
          ) : (
            <select value={durationHours} onChange={event => setDurationHours(Number(event.target.value))}>
              {durationOptions.map(hours => <option key={hours} value={hours}>{hours} hours</option>)}
            </select>
          )}
        </label>
        <label>
          <span>Track</span>
          <select value={trackId} onChange={event => setTrackId(event.target.value)}>
            <option value="">Not selected</option>
            {tracks.map(track => <option key={track.id} value={track.id}>{track.name}</option>)}
          </select>
        </label>
      </div>

      <div className={styles.categoryGrid}>
        {['PRO', 'GOLD', 'SILVER'].map(category => {
          const values = categoryOverrides[category] ?? {}
          return (
            <section key={category} className={styles.category}>
              <h3>{category}</h3>
              <label>
                <span>Mandatory pit stops</span>
                <input type="number" min="0" value={values.mandatoryStops ?? 0}
                  onChange={event => updateCategory(category, 'mandatoryStops', event.target.value)} />
              </label>
              <label>
                <span>Maximum stint (min)</span>
                <input type="number" min="0" value={values.maxStintMinutes ?? 0}
                  onChange={event => updateCategory(category, 'maxStintMinutes', event.target.value)} />
              </label>
              <label>
                <span>First stint limit (min)</span>
                <input type="number" min="0" value={values.firstStintMaxMinutes ?? 0}
                  onChange={event => updateCategory(category, 'firstStintMaxMinutes', event.target.value)} />
              </label>
            </section>
          )
        })}
      </div>

      {error && <div className={styles.error}>{error}</div>}
      {saved && <div className={styles.success}>Race setup saved.</div>}
    </form>
  )
}
