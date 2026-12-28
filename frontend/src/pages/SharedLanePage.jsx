import { useCallback, useEffect, useState } from 'react'
import { LaneAPI, createSharedLaneStream } from '../services/api'
import { LanePerformance } from '../components/LanePerformance'
import styles from './SharedLanePage.module.css'

export function SharedLanePage() {
  const [token] = useState(() => window.location.hash.slice(1))
  const [state, setState] = useState(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  const refresh = useCallback(async () => {
    try {
      const next = await LaneAPI.getSharedState(token)
      setState(next)
      setError('')
      return true
    } catch (requestError) {
      setState(null)
      setError(requestError.message.includes('404')
        ? 'This lane link is no longer active. The session may have ended or the owner may have revoked the link.'
        : requestError.message)
      return false
    } finally {
      setLoading(false)
    }
  }, [token])

  useEffect(() => {
    let mounted = true
    LaneAPI.getSharedState(token)
      .then(next => {
        if (mounted) {
          setState(next)
          setError('')
        }
      })
      .catch(requestError => {
        if (mounted) {
          setState(null)
          setError(requestError.message.includes('404')
            ? 'This lane link is no longer active. The session may have ended or the owner may have revoked the link.'
            : requestError.message)
        }
      })
      .finally(() => { if (mounted) setLoading(false) })

    const close = createSharedLaneStream(token, {
      onUpdate: () => { refresh() },
      onClosed: () => {
        setState(null)
        setError('This race session has ended. Ask the manager for a link to the current session.')
      },
    })
    return () => {
      mounted = false
      close()
    }
  }, [refresh, token])

  if (loading) {
    return <main className={styles.status}>Loading lane queue…</main>
  }

  if (!state) {
    return (
      <main className={styles.status}>
        <h1>Lane access unavailable</h1>
        <p role="alert">{error}</p>
      </main>
    )
  }

  return (
    <main className={styles.page}>
      <header className={styles.header}>
        <div>
          <span className={styles.eyebrow}>SESSION LANE CREW</span>
          <h1>{state.sessionName}</h1>
          <p>Lane assignments and kart counts update live for the team manager.</p>
        </div>
        <span className={styles.live}>LIVE SYNC</span>
      </header>
      <LanePerformance
        lanes={state.lanes}
        pitStops={state.pitStops}
        laneKarts={state.laneKarts}
        kartPerformance={state.kartPerformance}
        openPitStop={state.pitStops.find(stop => stop.exitTime == null) ?? null}
        onAssign={async (stopId, laneName) => {
          await LaneAPI.assignSharedLane(token, stopId, laneName)
          await refresh()
        }}
        onAddKart={async laneName => {
          await LaneAPI.addSharedKart(token, laneName)
          await refresh()
        }}
        onRemoveKart={async kartId => {
          await LaneAPI.removeSharedKart(token, kartId)
          await refresh()
        }}
        showSettings={false}
      />
    </main>
  )
}
