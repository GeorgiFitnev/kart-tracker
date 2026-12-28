import styles from './TimingMessages.module.css'
import { isTimingMessageHistorical } from '../utils/timingMessages'

export function TimingMessages({ messages, session, timeZone, onDismiss }) {
  const visibleMessages = (messages ?? []).filter(message => !message.dismissed)
  if (visibleMessages.length === 0) return null

  return (
    <section className={styles.list} aria-label="Live timing messages">
      {visibleMessages.map(message => {
        const penalty = message.type === 'PENALTY'
        const historical = penalty && isTimingMessageHistorical(message, session, timeZone)
        const tone = penalty ? (historical ? styles.historical : styles.current) : styles.info
        return (
          <article className={`${styles.message} ${tone}`} key={message.id}>
            <div className={styles.heading}>
              <strong>
                {penalty ? (historical ? 'Historical penalty' : 'Penalty') : 'Race information'}
                {message.kartNumber && ` · Kart #${message.kartNumber}`}
                {message.providerTime && ` · ${message.providerTime}`}
              </strong>
              <button type="button" onClick={() => onDismiss(message.id)} aria-label="Dismiss message">
                Dismiss
              </button>
            </div>
            <div>{message.text}</div>
            {penalty && (
              <small>
                {message.lapPenaltyCount > 0 && `${message.lapPenaltyCount} lap${message.lapPenaltyCount === 1 ? '' : 's'} deducted`}
                {message.lapPenaltyCount > 0 && message.timePenaltySeconds > 0 && ' · '}
                {message.timePenaltySeconds > 0 && `${message.timePenaltySeconds}s added to minimum pit time`}
                {message.timePenaltyServed && ' · time penalty served'}
              </small>
            )}
          </article>
        )
      })}
    </section>
  )
}
