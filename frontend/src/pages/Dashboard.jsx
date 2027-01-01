import { lazy, Suspense, useEffect, useState } from 'react'
import styles from './Dashboard.module.css'
import { useRaceData } from '../hooks/useRaceData'
import { AuthAPI, LaneAPI } from '../services/api'
import { AuthScreen } from '../components/AuthScreen'
import { SessionSetup } from '../components/SessionSetup'
import { StatsBar } from '../components/StatsBar'
import { PitBoxButton } from '../components/PitBoxButton'
import { PitAnalysis } from '../components/PitAnalysis'
import { LanePerformance } from '../components/LanePerformance'
import { LapComparison } from '../components/LapComparison'
import { AdjustedOrder } from '../components/AdjustedOrder'
import { RaceSetup } from '../components/RaceSetup'
import { TimingMessages } from '../components/TimingMessages'
import { TRACKS } from '../utils/strategy'
import { getPendingTimePenaltySeconds } from '../utils/timingMessages'

const LiveLapTicker = lazy(() => import('../components/LiveLapTicker')
  .then(module => ({ default: module.LiveLapTicker })))
const StrategyPlanner = lazy(() => import('./StrategyPlanner')
  .then(module => ({ default: module.StrategyPlanner })))

export function Dashboard() {
  const [account, setAccount] = useState(null)
  const [authLoading, setAuthLoading] = useState(true)
  const [authError, setAuthError] = useState('')

  useEffect(() => {
    AuthAPI.me()
      .then(setAccount)
      .catch(error => {
        if (!error.message.includes('Sign in')) setAuthError(error.message)
      })
      .finally(() => setAuthLoading(false))
  }, [])

  async function authenticate(mode, credentials) {
    const loggedIn = mode === 'register'
      ? await AuthAPI.register(credentials)
      : await AuthAPI.login(credentials)
    setAuthError('')
    setAccount(loggedIn)
  }

  async function logout() {
    try {
      await AuthAPI.logout()
      setAccount(null)
      setAuthError('')
    } catch (error) {
      if (error.message.includes('Sign in')) {
        setAccount(null)
        setAuthError('')
      } else {
        setAuthError(error.message)
      }
    }
  }

  if (authLoading) {
    return <div className={styles.loadingWrap}>Checking sign-in…</div>
  }
  if (!account) {
    return (
      <>
        {authError && <div className={styles.authError} role="alert">{authError}</div>}
        <AuthScreen onAuthenticate={authenticate} />
      </>
    )
  }
  return <AuthenticatedDashboard account={account} onLogout={logout} authError={authError} />
}

function AuthenticatedDashboard({ account, onLogout, authError }) {
  const {
    session, laps, competitorLaps, fieldParticipants, pitStops, allPitStops, pitWindows, openPitStop, kartPerformance, laneKarts,
    loading, error,
    avgLapMs, bestLapMs,
    startSession, finishSession, enterBox, exitBox, reload,
    assignLane, laneNames, saveLaneNames, addLaneKart, removeLaneKart, setLapPitFlag,
    lapComparison, comparisonTopCount, setComparisonTopCount, comparisonLoading,
    raceSetup, saveRaceSetup, timingMessages, dismissTimingMessage,
    adjustedStandings, adjustedStandingsLoading, adjustedStandingsSaving,
    adjustedStandingsError,
    saveAdjustedStandingsSettings,
  } = useRaceData()

  const [tab, setTab] = useState('live')
  const [laneShareLink, setLaneShareLink] = useState('')
  const [laneShareActive, setLaneShareActive] = useState(false)
  const [laneShareBusy, setLaneShareBusy] = useState(false)
  const [laneShareError, setLaneShareError] = useState('')
  const pitStopCount = Math.max(session?.reportedPitStopCount ?? 0, pitStops.length)
  const waitingTransponders = allPitStops.filter(
    stop => stop.exitTime == null && !stop.assignedLaneKartId && !stop.assignedPhysicalKartNumber
  )
  const setupTrack = TRACKS.find(track => track.id === raceSetup?.trackId)
  const pitTrack = setupTrack ?? TRACKS[0]
  const pendingTimePenaltySeconds = getPendingTimePenaltySeconds(timingMessages)
  const raceLocation = setupTrack
    ? {
        city: setupTrack.name,
        latitude: setupTrack.latitude,
        longitude: setupTrack.longitude,
        timeZone: setupTrack.timeZone,
      }
    : null

  useEffect(() => {
    setLaneShareLink('')
    setLaneShareError('')
    if (!session?.id || session.status !== 'ACTIVE') {
      setLaneShareActive(false)
      return undefined
    }
    let current = true
    LaneAPI.getShareStatus(session.id)
      .then(result => { if (current) setLaneShareActive(result.active) })
      .catch(error => { if (current) setLaneShareError(error.message) })
    return () => { current = false }
  }, [session?.id, session?.status])

  async function createLaneShare() {
    if (!session?.id) return
    setLaneShareBusy(true)
    setLaneShareError('')
    try {
      const { token } = await LaneAPI.createShare(session.id)
      const shareUrl = new URL('/shared-lanes', window.location.origin)
      shareUrl.hash = token
      setLaneShareLink(shareUrl.toString())
      setLaneShareActive(true)
    } catch (error) {
      setLaneShareError(error.message)
    } finally {
      setLaneShareBusy(false)
    }
  }

  async function revokeLaneShare() {
    if (!session?.id) return
    setLaneShareBusy(true)
    setLaneShareError('')
    try {
      await LaneAPI.revokeShare(session.id)
      setLaneShareLink('')
      setLaneShareActive(false)
    } catch (error) {
      setLaneShareError(error.message)
    } finally {
      setLaneShareBusy(false)
    }
  }

  async function copyLaneShare() {
    if (!navigator.clipboard?.writeText) {
      setLaneShareError('Clipboard access is unavailable. Select the link and copy it manually.')
      return
    }
    try {
      await navigator.clipboard.writeText(laneShareLink)
      setLaneShareError('')
    } catch (error) {
      setLaneShareError(`Could not copy link: ${error.message}`)
    }
  }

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
        account={account}
        onLogout={onLogout}
        authError={authError}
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
        timingMessages={timingMessages}
        adjustedStandings={adjustedStandings}
      />
      <TimingMessages
        messages={timingMessages}
        session={session}
        timeZone={pitTrack.timeZone}
        onDismiss={dismissTimingMessage}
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
              {pitStopCount > 0 && (
                <span className={styles.badge}>{pitStopCount}</span>
              )}
            </button>
            <button
              className={`${styles.tab} ${tab === 'lanes' ? styles.activeTab : ''}`}
              onClick={() => setTab('lanes')}
            >
              Lane Performance
              {waitingTransponders.length > 0 && (
                <span className={styles.badge}>{waitingTransponders.length}</span>
              )}
            </button>
            <button
              className={`${styles.tab} ${tab === 'race' ? styles.activeTab : ''}`}
              onClick={() => setTab('race')}
            >
              Race Setup
            </button>
            <button
              className={`${styles.tab} ${tab === 'strategy' ? styles.activeTab : ''}`}
              onClick={() => setTab('strategy')}
            >
              Strategy
            </button>
            <button
              className={`${styles.tab} ${tab === 'weather' ? styles.activeTab : ''}`}
              onClick={() => setTab('weather')}
            >
              Weather
            </button>
            <button
              className={`${styles.tab} ${tab === 'adjusted' ? styles.activeTab : ''}`}
              onClick={() => setTab('adjusted')}
            >
              Adjusted order
            </button>
            <button
              className={`${styles.tab} ${tab === 'timing' ? styles.activeTab : ''}`}
              onClick={() => setTab('timing')}
            >
              Live timing
            </button>
          </div>

          <div className={styles.tabContent}>
            {tab === 'live' && (
              <Suspense fallback={<div className={styles.tabLoading}>Loading live laps...</div>}>
                <LiveLapTicker
                  laps={laps}
                  competitorLaps={competitorLaps}
                  fieldParticipants={fieldParticipants}
                  ownKartNumber={session?.kartNumber}
                  pitStops={pitStops}
                  bestLapMs={bestLapMs}
                  avgLapMs={avgLapMs}
                  onPitLapChange={setLapPitFlag}
                />
              </Suspense>
            )}
            {tab === 'analysis' && (
              <div className={styles.analysisScroll}>
                <PitAnalysis
                  windows={pitWindows}
                  pitStops={pitStops}
                  laps={laps}
                  avgLapMs={avgLapMs}
                  reportedPitStopCount={pitStopCount}
                  minimumPitSeconds={pitTrack.minPitSeconds}
                />
              </div>
            )}
            {tab === 'lanes' && (
              <LanePerformance
                lanes={laneNames}
                pitStops={allPitStops}
                laneKarts={laneKarts}
                kartPerformance={kartPerformance}
                openPitStop={openPitStop}
                onAssign={assignLane}
                onAddKart={addLaneKart}
                onRemoveKart={removeLaneKart}
                onSaveLaneNames={saveLaneNames}
                shareLink={laneShareLink}
                shareActive={laneShareActive}
                shareBusy={laneShareBusy}
                shareError={laneShareError}
                onCreateShare={session.status === 'ACTIVE' ? createLaneShare : undefined}
                onCopyShare={copyLaneShare}
                onRevokeShare={revokeLaneShare}
              />
            )}
            {tab === 'race' && (
              <RaceSetup setup={raceSetup} onSave={saveRaceSetup} />
            )}
            {(tab === 'strategy' || tab === 'weather') && (
              <Suspense fallback={<div className={styles.tabLoading}>Loading {tab}...</div>}>
                <StrategyPlanner
                  view={tab}
                  raceLocation={raceLocation}
                  raceSetup={raceSetup}
                  raceSession={session}
                  racePitStops={pitStops}
                  openPitStop={openPitStop}
                  averageLapMs={avgLapMs}
                  raceLaps={laps}
                />
              </Suspense>
            )}
            {tab === 'adjusted' && (
              <AdjustedOrder
                data={adjustedStandings}
                loading={adjustedStandingsLoading}
                saving={adjustedStandingsSaving}
                error={adjustedStandingsError}
                ourKartNumber={session.kartNumber}
                onSaveSettings={saveAdjustedStandingsSettings}
              />
            )}
            {session?.originalPageUrl && (
              <iframe
                title="Original live timing"
                src={session.originalPageUrl}
                sandbox="allow-scripts allow-same-origin"
                referrerPolicy="strict-origin-when-cross-origin"
                style={{
                  display: tab === 'timing' ? 'block' : 'none',
                  width: '100%', height: '100%', minHeight: '600px', border: 0,
                }}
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
            minimumPitSeconds={pitTrack.minPitSeconds}
            timePenaltySeconds={pendingTimePenaltySeconds}
          />

          {/* Session controls */}
          <div className={styles.sessionInfo}>
            <div className={styles.infoRow}>
              <span className={styles.infoLabel}>Session</span>
              <span className={styles.infoVal}>{session.name}</span>
            </div>
            <div className={styles.infoRow}>
              <span className={styles.infoLabel}>Account</span>
              <span className={styles.infoVal}>{account.email}</span>
            </div>
            <div className={styles.infoRow}>
              <span className={styles.infoLabel}>Transponder</span>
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
              <span className={styles.infoVal}>{pitStopCount}</span>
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

          <button className={styles.finishBtn} onClick={onLogout}>Sign out</button>

          <LapComparison
            comparison={lapComparison}
            topCount={comparisonTopCount}
            onTopCountChange={setComparisonTopCount}
            loading={comparisonLoading}
            timingSource={session.timingSource}
          />

          {(error || authError) && <div className={styles.error}>{authError || error}</div>}
        </div>
      </div>
    </div>
  )
}
