import { useEffect, useRef } from 'react'
import { createTimingStream } from '../services/api'

/**
 * Subscribe to the SSE timing stream for a session.
 * Handlers: { onLap, onCompetitorLap, onPitEntry, onPitExit, onError }
 */
export function useSSE(sessionId, handlers) {
  const handlersRef = useRef(handlers)
  handlersRef.current = handlers

  useEffect(() => {
    if (!sessionId) return

    const unsubscribe = createTimingStream(sessionId, {
      onLap:      (data) => handlersRef.current.onLap?.(data),
      onCompetitorLap: (data) => handlersRef.current.onCompetitorLap?.(data),
      onFieldState: (data) => handlersRef.current.onFieldState?.(data),
      onPitEntry: (data) => handlersRef.current.onPitEntry?.(data),
      onPitExit:  (data) => handlersRef.current.onPitExit?.(data),
      onPitCount: (data) => handlersRef.current.onPitCount?.(data),
      onTimingMessage: (data) => handlersRef.current.onTimingMessage?.(data),
      onOfficialRaceStart: (data) => handlersRef.current.onOfficialRaceStart?.(data),
      onAdjustedStandingsUpdate: (data) => handlersRef.current.onAdjustedStandingsUpdate?.(data),
      onLaneUpdate: (data) => handlersRef.current.onLaneUpdate?.(data),
      onError:    (err)  => handlersRef.current.onError?.(err),
    })

    return unsubscribe
  }, [sessionId])
}
