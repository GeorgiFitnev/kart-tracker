import { LineChart, Line, XAxis, YAxis, Tooltip, ReferenceLine, ResponsiveContainer } from 'recharts'
import styles from './PitAnalysis.module.css'
import { formatMs, formatDelta, formatDuration, formatTime } from '../utils/format'

export function PitAnalysis({ windows, pitStops, laps, avgLapMs, reportedPitStopCount }) {
  const cleanLapTimes = laps
    .filter(lap => !lap.pitLap)
    .map(lap => lap.lapTimeMs)
    .filter(time => Number.isFinite(time) && time >= 0)
  const minLapTime = cleanLapTimes.length > 0
    ? Math.floor(Math.min(...cleanLapTimes) / 1000) * 1000
    : undefined
  const averageLapCeiling = Number.isFinite(avgLapMs)
    ? Math.ceil((avgLapMs + 1000) / 1000) * 1000
    : undefined
  const maxLapTime = minLapTime === undefined || averageLapCeiling === undefined
    ? undefined
    : Math.max(minLapTime + 1000, averageLapCeiling)
  const lapTimeDomain = minLapTime === undefined || maxLapTime === undefined
    ? ['auto', 'auto']
    : [minLapTime, maxLapTime]

  if (windows.length === 0) {
    return (
      <div className={styles.empty}>
        No pit-stop analysis data is available yet.
        {reportedPitStopCount != null && ` Apex reports ${reportedPitStopCount} total stops.`}
      </div>
    )
  }

  // Build chart data: all laps with pit markers
  const chartData = laps.map(lap => ({
    lap: lap.lapNumber,
    time: lap.pitLap ? null : lap.lapTimeMs,
    pit: lap.pitLap ? lap.lapTimeMs : null,
  }))

  const pitRefLines = pitStops.map(p => p.entryLapNumber)

  return (
    <div className={styles.wrap}>
      {/* Lap time chart */}
      <div className={styles.chartWrap}>
        <div className={styles.sectionTitle}>Lap Times</div>
        <ResponsiveContainer width="100%" height={160}>
          <LineChart data={chartData} margin={{ top: 4, right: 8, bottom: 0, left: 0 }}>
            <XAxis
              dataKey="lap"
              tick={{ fill: '#6b7a99', fontSize: 10, fontFamily: 'JetBrains Mono' }}
              tickLine={false}
              axisLine={{ stroke: '#252c3a' }}
            />
            <YAxis
              domain={lapTimeDomain}
              allowDataOverflow={minLapTime !== undefined && maxLapTime !== undefined}
              tickFormatter={v => formatMs(v)}
              tick={{ fill: '#6b7a99', fontSize: 10, fontFamily: 'JetBrains Mono' }}
              tickLine={false}
              axisLine={false}
              width={68}
            />
            <Tooltip
              contentStyle={{ background: '#161a21', border: '1px solid #252c3a', borderRadius: 4, fontFamily: 'JetBrains Mono', fontSize: 12 }}
              labelStyle={{ color: '#6b7a99' }}
              formatter={(v, name) => [formatMs(v), name === 'time' ? 'Lap' : 'Pit lap']}
              labelFormatter={l => `Lap ${l}`}
            />
            {pitRefLines.map(lap => (
              <ReferenceLine key={lap} x={lap} stroke="#ef4444" strokeWidth={1} strokeDasharray="3 3" />
            ))}
            <Line type="monotone" dataKey="time" stroke="#f5a623" strokeWidth={1.5} dot={false} connectNulls={false} />
            <Line type="monotone" dataKey="pit"  stroke="#ef4444" strokeWidth={0} dot={{ r: 3, fill: '#ef4444' }} />
          </LineChart>
        </ResponsiveContainer>
      </div>

      {/* Pit stop windows */}
      <div className={styles.windowList}>
        <div className={styles.sectionTitle}>Pit Stop Analysis</div>
        {reportedPitStopCount > windows.length && (
          <div className={styles.notes}>
            Timing reports {reportedPitStopCount} total pit stops; detailed analysis is available for {windows.length}.
          </div>
        )}
        {windows.map((w, i) => {
          const matchStop = pitStops.find(p => p.id === w.pitStopId)
          const boxDuration = matchStop?.boxDurationMs

          return (
            <div key={w.pitStopId ?? i} className={styles.window}>
              <div className={styles.windowHeader}>
                <span className={styles.stopNum}>PIT {i + 1}</span>
                <span className={styles.stopLap}>Lap {w.pitEntryLap}</span>
                {boxDuration && (
                  <span className={styles.boxTime}>{formatDuration(boxDuration)} in box</span>
                )}
                {matchStop?.entryTime && (
                  <span className={styles.wallTime}>{formatTime(matchStop.entryTime)}</span>
                )}
              </div>

              <div className={styles.avgRow}>
                <AvgCell label="Before" laps={w.prePitLaps} avg={w.prePitAvgFormatted} />
                <div className={styles.arrow}>→</div>
                <AvgCell label="After" laps={w.postPitLaps} avg={w.postPitAvgFormatted} />
                <div className={`${styles.delta} ${w.deltaMs > 0 ? styles.slower : w.deltaMs < 0 ? styles.faster : ''}`}>
                  <span className={styles.deltaLabel}>Δ</span>
                  {formatDelta(w.deltaMs)}
                </div>
              </div>

              {matchStop?.notes && (
                <div className={styles.notes}>{matchStop.notes}</div>
              )}
            </div>
          )
        })}
      </div>
    </div>
  )
}

function AvgCell({ label, laps, avg }) {
  return (
    <div className={styles.avgCell}>
      <span className={styles.avgLabel}>{label} ({laps?.length ?? 0} laps)</span>
      <span className={styles.avgTime}>{avg ?? '—'}</span>
      <div className={styles.lapMini}>
        {laps?.map(l => (
          <span key={l.lapNumber} className={styles.miniLap}>
            L{l.lapNumber}: {formatMs(l.lapTimeMs)}
          </span>
        ))}
      </div>
    </div>
  )
}
