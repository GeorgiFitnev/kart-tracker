import { memo, useMemo } from 'react'
import { LineChart, Line, XAxis, YAxis, Tooltip, ReferenceLine, ResponsiveContainer } from 'recharts'
import styles from './LapChart.module.css'
import { formatMs } from '../utils/format'
import { buildLapChartData, selectChartLaps } from '../utils/lapChart'

function LapChartComponent({ laps, pitStops, avgLapMs, limit }) {
  const chartLaps = useMemo(() => selectChartLaps(laps, limit), [laps, limit])
  const chartData = useMemo(() => buildLapChartData(chartLaps), [chartLaps])

  const cleanLapTimes = chartLaps
    .filter(lap => !lap.pitLap)
    .map(lap => lap.lapTimeMs)
    .filter(time => Number.isFinite(time) && time >= 0)
  const minLapTime = cleanLapTimes.length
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

  if (chartData.length === 0) {
    return <div className={styles.empty}>Lap pace will appear after the first lap.</div>
  }

  return (
    <div className={styles.chart}>
      <ResponsiveContainer width="100%" height={180}>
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
            tickFormatter={value => formatMs(value)}
            tick={{ fill: '#6b7a99', fontSize: 10, fontFamily: 'JetBrains Mono' }}
            tickLine={false}
            axisLine={false}
            width={68}
          />
          <Tooltip
            contentStyle={{ background: '#161a21', border: '1px solid #252c3a', borderRadius: 4, fontFamily: 'JetBrains Mono', fontSize: 12 }}
            labelStyle={{ color: '#6b7a99' }}
            formatter={(value, name) => [formatMs(value), name === 'time' ? 'Lap' : 'Pit lap']}
            labelFormatter={lap => `Lap ${lap}`}
          />
          {(pitStops || []).map(stop => (
            <ReferenceLine
              key={stop.id ?? stop.entryLapNumber}
              x={stop.entryLapNumber}
              stroke="#ef4444"
              strokeWidth={1}
              strokeDasharray="3 3"
            />
          ))}
          <Line type="monotone" dataKey="time" stroke="#f5a623" strokeWidth={1.5} dot={false} connectNulls={false} />
          <Line type="monotone" dataKey="pit" stroke="#ef4444" strokeWidth={0} dot={{ r: 3, fill: '#ef4444' }} />
        </LineChart>
      </ResponsiveContainer>
    </div>
  )
}

export const LapChart = memo(LapChartComponent)
