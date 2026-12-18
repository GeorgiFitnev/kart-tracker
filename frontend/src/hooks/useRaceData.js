import { useState, useEffect, useCallback } from 'react'
import { SessionsAPI, TimingAPI, PitAPI } from '../services/api'
import { useSSE } from './useSSE'

export function useRaceData() {
  const [session, setSession]       = useState(null)
  const [laps, setLaps]             = useState([])
  const [pitStops, setPitStops]     = useState([])
  const [pitWindows, setPitWindows] = useState([])
  const [openPitStop, setOpenPitStop] = useState(null)
  const [loading, setLoading]       = useState(true)
  const [error, setError]           = useState(null)

  // ── Load active session on mount ─────────────────────────────────────────

  const loadSession = useCallback(async () => {
    try {
      setLoading(true)
      const active = await SessionsAPI.getActive().catch(() => null)
      setSession(active)

      if (active) {
        const [lapsData, stopsData] = await Promise.all([
          TimingAPI.getLaps(active.id, active.kartNumber),
          PitAPI.getStops(active.id, active.kartNumber),
        ])
        setLaps(lapsData || [])
        setPitStops(stopsData || [])

        // Check for open pit stop
        const open = await PitAPI.getOpen(active.id, active.kartNumber).catch(() => null)
        setOpenPitStop(open)

        // Load analysis windows
        if (stopsData?.length > 0) {
          const windows = await PitAPI.getWindows(active.id, active.kartNumber)
          setPitWindows(windows || [])
        }
      }
    } catch (e) {
      setError(e.message)
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => { loadSession() }, [loadSession])

  // ── SSE live updates ──────────────────────────────────────────────────────

  useSSE(session?.id, {
    onLap: (lap) => {
      setLaps(prev => {
        // Avoid duplicates
        if (prev.some(l => l.id === lap.id)) return prev
        return [...prev, lap].sort((a, b) => a.lapNumber - b.lapNumber)
      })
      // New laps change the "after the stop" averages, so refresh them
      if (session && pitStops.length > 0) {
        PitAPI.getWindows(session.id, session.kartNumber)
          .then(setPitWindows)
          .catch(() => {})
      }
    },
    onPitEntry: (data) => {
      setOpenPitStop(data)
      setPitStops(prev => prev.some(p => p.id === data.id) ? prev : [...prev, data])
    },
    onPitExit: () => {
      setOpenPitStop(null)
      // Refresh windows and stops after exit
      if (session) {
        PitAPI.getWindows(session.id, session.kartNumber)
          .then(setPitWindows)
          .catch(() => {})
        PitAPI.getStops(session.id, session.kartNumber)
          .then(setPitStops)
          .catch(() => {})
      }
    },
  })

  // ── Actions ───────────────────────────────────────────────────────────────

  const startSession = useCallback(async (kartNumber, sessionName, timingSource, timingUrl) => {
    const newSession = await SessionsAPI.start({ kartNumber, sessionName, timingSource, timingUrl })
    setSession(newSession)
    setLaps([])
    setPitStops([])
    setPitWindows([])
    setOpenPitStop(null)
    return newSession
  }, [])

  const finishSession = useCallback(async () => {
    if (!session) return
    await SessionsAPI.finish(session.id)
    setSession(prev => ({ ...prev, status: 'FINISHED' }))
  }, [session])

  // Manual pit control: only used when the timing source cannot report the pit (manual entry sessions)
  const enterBox = useCallback(async (notes = '') => {
    if (!session) return
    const pitStop = await PitAPI.enter({ sessionId: session.id, notes })
    setOpenPitStop(pitStop)
    setPitStops(prev => prev.some(p => p.id === pitStop.id) ? prev : [...prev, pitStop])
    return pitStop
  }, [session])

  const exitBox = useCallback(async (notes = '') => {
    if (!session) return
    const window = await PitAPI.exit({ sessionId: session.id, notes })
    setOpenPitStop(null)
    setPitWindows(prev => {
      const filtered = prev.filter(w => w.pitStopId !== window.pitStopId)
      return [...filtered, window]
    })
    const stops = await PitAPI.getStops(session.id, session.kartNumber)
    setPitStops(stops)
    return window
  }, [session])

  const addManualLap = useCallback(async (lapTimeMs) => {
    return TimingAPI.addManualLap({ lapTimeMs })
  }, [])

  // ── Derived data ──────────────────────────────────────────────────────────

  const cleanLaps = laps.filter(l => !l.pitLap)
  const avgLapMs = cleanLaps.length > 0
    ? Math.round(cleanLaps.reduce((s, l) => s + l.lapTimeMs, 0) / cleanLaps.length)
    : null
  const bestLapMs = cleanLaps.length > 0
    ? Math.min(...cleanLaps.map(l => l.lapTimeMs))
    : null

  return {
    session, laps, pitStops, pitWindows, openPitStop,
    loading, error,
    // derived
    avgLapMs, bestLapMs, cleanLaps,
    // actions
    startSession, finishSession, enterBox, exitBox, addManualLap,
    reload: loadSession,
  }
}
