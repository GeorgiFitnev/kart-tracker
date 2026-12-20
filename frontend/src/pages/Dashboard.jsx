import { useEffect, useState } from 'react'
import styles from './Dashboard.module.css'
import { useRaceData } from '../hooks/useRaceData'
import { SessionSetup } from '../components/SessionSetup'
import { StatsBar } from '../components/StatsBar'
import { LiveLapTicker } from '../components/LiveLapTicker'
import { PitBoxButton } from '../components/PitBoxButton'
import { PitAnalysis } from '../components/PitAnalysis'
import { LanePerformance } from '../components/LanePerformance'
import { LaneSettings } from '../components/LaneSettings'
import { LapComparison } from '../components/LapComparison'

export function Dashboard() {
  const {
    session, laps, pitStops, allPitStops, pitWindows, openPitStop,
    loading, error,
    avgLapMs, bestLapMs,
    startSession, finishSession, enterBox, exitBox, reload,
    assignLane, laneNames, saveLaneNames,
    lapComparison, comparisonTopCount, setComparisonTopCount, comparisonLoading,
  } = useRaceData()

  const [tab, setTab] = useState('live')

  useEffect(() => {
    if (openPitStop && !openPitStop.laneName) setTab('lanes')
  }, [openPitStop])

  if (loading) {
    return (
      <div className={styles.loadingWrap}>
        <div className={styles.loadingDot} />
        <span>Loading session…</span>
      </div>
    )
  }

  if (!session) {
    return (
      <SessionSetup
        onStart={startSession}
        laneNames={laneNames}
        onSaveLaneNames={saveLaneNames}
      />
    )
  }

  // Both live timing feeds report pit entries/exits; manual timing needs the pit crew.
  const autoPit = session.timingSource !== 'MANUAL'

  return (
    <div className={styles.root}>
      {/* Top stats strip */}
      <StatsBar
        session={session}
        laps={laps}
        pitStops={pitStops}
        avgLapMs={avgLapMs}
        bestLapMs={bestLapMs}
      />

      {/* Main layout */}
      <div className={styles.body}>
        {/* Left: lap ticker + tabs */}
        <div className={styles.left}>
          <div className={styles.tabs}>
            <button
              className={`${styles.tab} ${tab === 'live' ? styles.activeTab : ''}`}
              onClick={() => setTab('live')}
            >
              Live Laps
            </button>
            <button
              className={`${styles.tab} ${tab === 'analysis' ? styles.activeTab : ''}`}
              onClick={() => setTab('analysis')}
            >
              Pit Analysis
              {pitStops.length > 0 && (
                <span className={styles.badge}>{pitStops.length}</span>
              )}
            </button>
            <button
              className={`${styles.tab} ${tab === 'lanes' ? styles.activeTab : ''}`}
              onClick={() => setTab('lanes')}
            >
              Lane Performance
              {allPitStops.some(stop => !stop.laneName) && (
                <span className={styles.badge}>{allPitStops.filter(stop => !stop.laneName).length}</span>
              )}
            </button>
            <button
              className={`${styles.tab} ${tab === 'settings' ? styles.activeTab : ''}`}
              onClick={() => setTab('settings')}
            >
              Lane Settings
            </button>
            <button
              className={`${styles.tab} ${tab === 'comparison' ? styles.activeTab : ''}`}
              onClick={() => setTab('comparison')}
            >
              Pace Comparison
            </button>
          </div>

          <div className={styles.tabContent}>
            {tab === 'live' && (
              <LiveLapTicker
                laps={laps}
                bestLapMs={bestLapMs}
                avgLapMs={avgLapMs}
              />
            )}
            {tab === 'analysis' && (
              <div className={styles.analysisScroll}>
                <PitAnalysis
                  windows={pitWindows}
                  pitStops={pitStops}
                  laps={laps}
                />
              </div>
            )}
            {tab === 'lanes' && (
              <LanePerformance
                lanes={laneNames}
                pitStops={allPitStops}
                openPitStop={openPitStop}
                onAssign={assignLane}
              />
            )}
            {tab === 'settings' && (
              <LaneSettings laneNames={laneNames} onSave={saveLaneNames} />
            )}
            {tab === 'comparison' && (
              <LapComparison
                comparison={lapComparison}
                topCount={comparisonTopCount}
                onTopCountChange={setComparisonTopCount}
                loading={comparisonLoading}
                timingSource={session.timingSource}
              />
            )}
          </div>
        </div>

        {/* Right: pit status panel */}
        <div className={styles.right}>
          <div className={styles.panelTitle}>{autoPit ? 'Pit status' : 'Pit Crew'}</div>

          <PitBoxButton
            auto={autoPit}
            isInBox={!!openPitStop}
            openPitStop={openPitStop}
            onEnter={enterBox}
            onExit={exitBox}
          />

          {/* Session controls */}
          <div className={styles.sessionInfo}>
            <div className={styles.infoRow}>
              <span className={styles.infoLabel}>Session</span>
              <span className={styles.infoVal}>{session.name}</span>
            </div>
            <div className={styles.infoRow}>
              <span className={styles.infoLabel}>Kart</span>
              <span className={styles.infoVal}>#{session.kartNumber}</span>
            </div>
            {session.timingUrl && (
              <div className={styles.infoRow}>
                <span className={styles.infoLabel}>Feed</span>
                <span className={styles.infoVal} title={session.timingUrl}>
                  {session.timingUrl.replace(/^wss?:\/\//, '')}
                </span>
              </div>
            )}
            <div className={styles.infoRow}>
              <span className={styles.infoLabel}>Total pit stops</span>
              <span className={styles.infoVal}>{pitStops.length}</span>
            </div>
          </div>

          {session.status === 'ACTIVE' && (
            <button className={styles.finishBtn} onClick={finishSession}>
              End Session
            </button>
          )}

          {session.status === 'FINISHED' && (
            <>
              <div className={styles.finishedBanner}>Session finished</div>
              <button className={styles.finishBtn} onClick={reload}>New Session</button>
            </>
          )}

          {error && <div className={styles.error}>{error}</div>}
        </div>
      </div>
    </div>
  )
}
