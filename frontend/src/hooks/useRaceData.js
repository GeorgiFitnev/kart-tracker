import { useState, useEffect, useCallback } from 'react'
import { SessionsAPI, TimingAPI, PitAPI, LaneAPI } from '../services/api'
import { useSSE } from './useSSE'

export function useRaceData() {
  const [session, setSession]       = useState(null)
  const [laps, setLaps]             = useState([])
  const [pitStops, setPitStops]     = useState([])
  const [allPitStops, setAllPitStops] = useState([])
  const [kartPerformance, setKartPerformance] = useState([])
  const [laneKarts, setLaneKarts] = useState([])
  const [pitWindows, setPitWindows] = useState([])
  const [openPitStop, setOpenPitStop] = useState(null)
  const [laneNames, setLaneNames] = useState(['Blue', 'Green', 'Red'])
  const [comparisonTopCount, setComparisonTopCount] = useState(3)
  const [lapComparison, setLapComparison] = useState(null)
  const [comparisonLoading, setComparisonLoading] = useState(false)
  const [loading, setLoading]       = useState(true)
  const [error, setError]           = useState(null)

  const refreshPitStops = useCallback(async (sessionId, kartNumber) => {
    const [ownStops, allStops] = await Promise.all([
      PitAPI.getStops(sessionId, kartNumber),
      PitAPI.getStops(sessionId),
    ])
    setPitStops(ownStops || [])
    setAllPitStops(allStops || [])
  }, [])

  const refreshKartPerformance = useCallback(async () => {
    try {
      setKartPerformance(await PitAPI.getLatestKartPerformance() || [])
    } catch (e) {
      setError(e.message)
    }
  }, [])

  const refreshLaneQueue = useCallback(async () => {
    setLaneKarts(await LaneAPI.getQueue() || [])
  }, [])

  // ── Load active session on mount ─────────────────────────────────────────

  const loadSession = useCallback(async () => {
    try {
      setLoading(true)
      const [active, configuredLanes, latestKartPerformance, availableKarts] = await Promise.all([
        SessionsAPI.getActive().catch(() => null),
        LaneAPI.get(),
        PitAPI.getLatestKartPerformance(),
        LaneAPI.getQueue(),
      ])
      setSession(active)
      setLaneNames(configuredLanes)
      setKartPerformance(latestKartPerformance || [])
      setLaneKarts(availableKarts || [])

      if (active) {
        const [lapsData, stopsData, allStopsData] = await Promise.all([
          TimingAPI.getLaps(active.id, active.kartNumber),
          PitAPI.getStops(active.id, active.kartNumber),
          PitAPI.getStops(active.id),
        ])
        setLaps(lapsData || [])
        setPitStops(stopsData || [])
        setAllPitStops(allStopsData || [])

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

  const refreshLapComparison = useCallback(async () => {
    if (!session || session.timingSource === 'MANUAL') return
    try {
      setLapComparison(await TimingAPI.getLapComparison(session.id, comparisonTopCount))
    } catch (e) {
      setError(e.message)
    }
  }, [session, comparisonTopCount])

  useEffect(() => {
    if (!session || session.timingSource === 'MANUAL') {
      setLapComparison(null)
      setComparisonLoading(false)
      return
    }

    let active = true
    setComparisonLoading(true)
    TimingAPI.getLapComparison(session.id, comparisonTopCount)
      .then(data => { if (active) setLapComparison(data) })
      .catch(e => { if (active) setError(e.message) })
      .finally(() => { if (active) setComparisonLoading(false) })

    return () => { active = false }
  }, [session?.id, session?.timingSource, comparisonTopCount])

  const setLapPitFlag = useCallback(async (lap, pitLap) => {
    if (!session || lap.id == null) return
    try {
      const updatedLap = await TimingAPI.setLapPitFlag(session.id, lap.id, pitLap)
      setLaps(prev => prev.map(item => item.id === updatedLap.id ? updatedLap : item))
      refreshLapComparison()
    } catch (e) {
      setError(e.message)
    }
  }, [session, refreshLapComparison])

  // ── SSE live updates ──────────────────────────────────────────────────────

  useSSE(session?.id, {
    onLap: (lap) => {
      setLaps(prev => {
        const existingIndex = lap.id == null ? -1 : prev.findIndex(l => l.id === lap.id)
        if (existingIndex >= 0) {
          const updated = [...prev]
          updated[existingIndex] = lap
          return updated.sort((a, b) => a.lapNumber - b.lapNumber)
        }
        return [...prev, lap].sort((a, b) => a.lapNumber - b.lapNumber)
      })
      refreshLapComparison()
      // New laps change the "after the stop" averages, so refresh them
      if (session && pitStops.length > 0) {
        PitAPI.getWindows(session.id, session.kartNumber)
          .then(setPitWindows)
          .catch(() => {})
      }
    },
    onCompetitorLap: refreshLapComparison,
    onPitEntry: (data) => {
      if (session && data.kartNumber === session.kartNumber) setOpenPitStop(data)
      if (session) {
        refreshPitStops(session.id, session.kartNumber).catch(e => setError(e.message))
        refreshKartPerformance()
        refreshLaneQueue().catch(e => setError(e.message))
      }
    },
    onPitExit: (data) => {
      if (session) {
        refreshPitStops(session.id, session.kartNumber)
          .catch(e => setError(e.message))
        refreshKartPerformance()
        refreshLaneQueue().catch(e => setError(e.message))
        if (data.kartNumber === session.kartNumber) {
          setOpenPitStop(null)
          PitAPI.getWindows(session.id, session.kartNumber)
            .then(setPitWindows)
            .catch(e => setError(e.message))
        }
      }
    },
    onPitCount: (data) => {
      if (data.kartNumber === session?.kartNumber) {
        setSession(prev => prev ? { ...prev, reportedPitStopCount: data.count } : prev)
      }
    },
  })

  // ── Actions ───────────────────────────────────────────────────────────────

  const startSession = useCallback(async (kartNumber, sessionName, timingSource, timingUrl) => {
    const newSession = await SessionsAPI.start({ kartNumber, sessionName, timingSource, timingUrl })
    setSession(newSession)
    setLaps([])
    setPitStops([])
    setAllPitStops([])
    setPitWindows([])
    setOpenPitStop(null)
    setLapComparison(null)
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
    setAllPitStops(prev => prev.some(p => p.id === pitStop.id) ? prev : [...prev, pitStop])
    await Promise.all([refreshLaneQueue(), refreshKartPerformance()])
    return pitStop
  }, [session, refreshKartPerformance, refreshLaneQueue])

  const exitBox = useCallback(async (notes = '') => {
    if (!session) return
    const window = await PitAPI.exit({ sessionId: session.id, notes })
    setOpenPitStop(null)
    setPitWindows(prev => {
      const filtered = prev.filter(w => w.pitStopId !== window.pitStopId)
      return [...filtered, window]
    })
    await refreshPitStops(session.id, session.kartNumber)
    return window
  }, [session, refreshPitStops])

  const assignLane = useCallback(async (pitStopId, laneName) => {
    if (!session) return
    const updatedStop = await PitAPI.assignLane(session.id, pitStopId, laneName)
    setPitStops(prev => prev.map(stop => stop.id === updatedStop.id ? updatedStop : stop))
    setAllPitStops(prev => prev.map(stop => stop.id === updatedStop.id ? updatedStop : stop))
    setOpenPitStop(prev => prev?.id === updatedStop.id ? updatedStop : prev)
    await Promise.all([refreshKartPerformance(), refreshLaneQueue()])
    return updatedStop
  }, [session, refreshKartPerformance, refreshLaneQueue])

  const addLaneKart = useCallback(async (laneName) => {
    const added = await LaneAPI.addKart({ laneName })
    await refreshLaneQueue()
    return added
  }, [refreshLaneQueue])

  const removeLaneKart = useCallback(async (id) => {
    await LaneAPI.removeKart(id)
    setLaneKarts(prev => prev.filter(kart => kart.id !== id))
  }, [])

  const saveLaneNames = useCallback(async (names) => {
    const savedNames = await LaneAPI.save(names)
    setLaneNames(savedNames)
    return savedNames
  }, [])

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
    session, laps, pitStops, allPitStops, pitWindows, openPitStop, kartPerformance, laneKarts,
    loading, error,
    // derived
    avgLapMs, bestLapMs, cleanLaps,
    lapComparison, comparisonTopCount, setComparisonTopCount, comparisonLoading,
    // actions
    startSession, finishSession, enterBox, exitBox, addManualLap,
    assignLane, saveLaneNames, addLaneKart, removeLaneKart,
    setLapPitFlag,
    laneNames,
    reload: loadSession,
  }
}
