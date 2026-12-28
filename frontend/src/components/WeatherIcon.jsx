import { getWeatherCondition, getWeatherConditionLabel } from '../utils/weather'
import styles from './WeatherIcon.module.css'

export function WeatherIcon({ weatherCode }) {
  const condition = getWeatherCondition(weatherCode)
  return (
    <svg
      className={`${styles.icon} ${styles[condition]}`}
      viewBox="0 0 32 32"
      role="img"
      aria-label={getWeatherConditionLabel(weatherCode)}
    >
      {condition === 'sunny' && (
        <>
          <circle cx="16" cy="16" r="5" fill="currentColor" />
          <path d="M16 2v5M16 25v5M2 16h5M25 16h5M6.1 6.1l3.5 3.5m12.8 12.8 3.5 3.5m0-19.8-3.5 3.5M9.6 22.4l-3.5 3.5" />
        </>
      )}
      {condition === 'partly-cloudy' && (
        <>
          <circle cx="11" cy="11" r="5" fill="currentColor" />
          <path d="M11 2v3M2 11h3M4.6 4.6l2.1 2.1" />
          <path d="M10 24h15a4 4 0 0 0 .2-8 7 7 0 0 0-13.2-1.5A5 5 0 0 0 10 24Z" fill="currentColor" />
        </>
      )}
      {condition === 'cloudy' && (
        <path d="M8 25h16a5 5 0 0 0 .2-10 8 8 0 0 0-15.1-1.7A6 6 0 0 0 8 25Z" fill="currentColor" />
      )}
      {condition === 'fog' && (
        <>
          <path d="M8 18h16a4 4 0 0 0 .2-8 7 7 0 0 0-13.2-1.5A5 5 0 0 0 8 18Z" fill="currentColor" />
          <path d="M4 22h24M7 27h18" />
        </>
      )}
      {condition === 'drizzle' && (
        <>
          <path d="M8 20h16a4 4 0 0 0 .2-8 7 7 0 0 0-13.2-1.5A5 5 0 0 0 8 20Z" fill="currentColor" />
          <path d="m11 24-.5 2m6.5-2-.5 2m6.5-2-.5 2" />
        </>
      )}
      {condition === 'rain' && (
        <>
          <path d="M8 18h16a4 4 0 0 0 .2-8 7 7 0 0 0-13.2-1.5A5 5 0 0 0 8 18Z" fill="currentColor" />
          <path d="m10 22-1 3m7-3-1 3m7-3-1 3" />
        </>
      )}
      {condition === 'snow' && (
        <>
          <path d="M8 17h16a4 4 0 0 0 .2-8A7 7 0 0 0 11 7.5 5 5 0 0 0 8 17Z" fill="currentColor" />
          <path d="M10 23v5m-2.2-3.8 4.4 2.6m0-2.6-4.4 2.6m11.2-4.4v5m-2.2-3.8 4.4 2.6m0-2.6-4.4 2.6" />
        </>
      )}
      {condition === 'thunderstorm' && (
        <>
          <path d="M8 17h16a4 4 0 0 0 .2-8A7 7 0 0 0 11 7.5 5 5 0 0 0 8 17Z" fill="currentColor" />
          <path d="m17 18-5 7h4l-1 5 6-8h-4l2-4Z" fill="currentColor" />
        </>
      )}
      {condition === 'unknown' && (
        <>
          <circle cx="16" cy="16" r="12" />
          <path d="M12.8 12a3.3 3.3 0 1 1 5.8 2.1c-1.3 1.4-2.6 1.7-2.6 4m0 4v.1" />
        </>
      )}
    </svg>
  )
}
