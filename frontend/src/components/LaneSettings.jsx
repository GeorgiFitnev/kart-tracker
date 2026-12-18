import { useEffect, useState } from 'react'
import styles from './LaneSettings.module.css'

export function LaneSettings({ laneNames, onSave, onBack }) {
  const [names, setNames] = useState(laneNames)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [saved, setSaved] = useState(false)

  useEffect(() => setNames(laneNames), [laneNames])

  function updateName(index, name) {
    setNames(current => current.map((item, i) => i === index ? name : item))
    setSaved(false)
  }

  async function save(event) {
    event.preventDefault()
    setSaving(true)
    setError('')
    setSaved(false)
    try {
      await onSave(names)
      setSaved(true)
    } catch (e) {
      setError(e.message)
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className={styles.wrap}>
      <form className={styles.card} onSubmit={save}>
        {onBack && (
          <button type="button" className={styles.backButton} onClick={onBack}>
            ← Back to session setup
          </button>
        )}
        <div className={styles.eyebrow}>Race configuration</div>
        <h2>Lane settings</h2>
        <p>Set one to three reusable lane names. These are offered to the manager whenever a kart enters the box.</p>

        <div className={styles.lanes}>
          {names.map((name, index) => (
            <label key={index} className={styles.laneRow}>
              <span>Lane {index + 1}</span>
              <input
                type="text"
                value={name}
                maxLength={40}
                onChange={event => updateName(index, event.target.value)}
                required
              />
              {names.length > 1 && (
                <button type="button" onClick={() => {
                  setNames(current => current.filter((_, i) => i !== index))
                  setSaved(false)
                }}>
                  Remove
                </button>
              )}
            </label>
          ))}
        </div>

        {names.length < 3 && (
          <button type="button" className={styles.addButton} onClick={() => {
            setNames(current => [...current, `Lane ${current.length + 1}`])
            setSaved(false)
          }}>
            + Add lane
          </button>
        )}
        {error && <div className={styles.error}>{error}</div>}
        {saved && <div className={styles.success}>Lane settings saved.</div>}
        <button className={styles.saveButton} type="submit" disabled={saving}>
          {saving ? 'Saving…' : 'Save lane settings'}
        </button>
      </form>
    </div>
  )
}
