import { useState } from 'react'
import styles from './Dashboard.module.css'
import { useRaceData } from '../hooks/useRaceData'
import { SessionSetup } from '../components/SessionSetup'
import { StatsBar } from '../components/StatsBar'
import { LiveLapTicker } from '../components/LiveLapTicker'
import { PitBoxButton } from '../components/PitBoxButton'
import { PitAnalysis } from '../components/PitAnalysis'
import { StrategyPlanner } from './StrategyPlanner'

export function Dashboard() {
  const {
    session, laps, pitStops, pitWindows, openPitStop,
    loading, error,
    avgLapMs, bestLapMs,
    startSession, finishSession, enterBox, exitBox, reload,
  } = useRaceData()

  const [tab, setTab] = useState('live')
  const [page, setPage] = useState('live')

  return (
    <div className={styles.root}>
      <header className={styles.topbar}>
        <div className={styles.brand}>
          <span className={styles.brandMark}>KT</span>
          <span>KART<span>TRACKER</span></span>
        </div>
        <nav className={styles.pageTabs} aria-label="Main views">
          <button
            className={`${styles.pageTab} ${page === 'live' ? styles.pageTabActive : ''}`}
            aria-pressed={page === 'live'}
            onClick={() => setPage('live')}
          >
            Live timing
          </button>
          <button
            className={`${styles.pageTab} ${page === 'strategy' ? styles.pageTabActive : ''}`}
            aria-pressed={page === 'strategy'}
            onClick={() => setPage('strategy')}
          >
            Pit strategy
          </button>
        </nav>
        <div className={styles.topbarStatus}>
          <span className={session?.status === 'ACTIVE' ? styles.onlineDot : styles.offlineDot} />
          {session?.status === 'ACTIVE' ? 'RACE LIVE' : session ? 'SESSION FINISHED' : 'NO ACTIVE SESSION'}
        </div>
      </header>

      {page === 'strategy' ? (
        <StrategyPlanner raceLocation={session?.latitude != null ? session : null} />
      ) : loading ? (
        <div className={styles.loadingWrap}>
          <div className={styles.loadingDot} />
          <span>Loading session…</span>
        </div>
      ) : !session ? (
        <div className={styles.setupContent}>
          <SessionSetup onStart={startSession} />
        </div>
      ) : (
        <div className={styles.livePage}>
          <StatsBar
            session={session}
            laps={laps}
            pitStops={pitStops}
            avgLapMs={avgLapMs}
            bestLapMs={bestLapMs}
          />

          <div className={styles.body}>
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
              </div>
            </div>

            <div className={styles.right}>
              <div className={styles.panelTitle}>Pit Crew</div>

              <PitBoxButton
                isInBox={!!openPitStop}
                openPitStop={openPitStop}
                onEnter={enterBox}
                onExit={exitBox}
              />

              <div className={styles.sessionInfo}>
                <div className={styles.infoRow}>
                  <span className={styles.infoLabel}>Session</span>
                  <span className={styles.infoVal}>{session.name}</span>
                </div>
                <div className={styles.infoRow}>
                  <span className={styles.infoLabel}>Kart</span>
                  <span className={styles.infoVal}>#{session.kartNumber}</span>
                </div>
                {session.city && (
                  <div className={styles.infoRow}>
                    <span className={styles.infoLabel}>City</span>
                    <span className={styles.infoVal}>{session.city}</span>
                  </div>
                )}
                {session.liveTimingUrl && (
                  <a
                    className={styles.infoLink}
                    href={session.liveTimingUrl}
                    target="_blank"
                    rel="noreferrer"
                  >
                    Open live timing ↗
                  </a>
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
      )}
    </div>
  )
}
