import { useState } from 'react'
import styles from './AuthScreen.module.css'

export function AuthScreen({ onAuthenticate }) {
  const [mode, setMode] = useState('login')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')

  async function submit(event) {
    event.preventDefault()
    setLoading(true)
    setError('')
    try {
      await onAuthenticate(mode, { email: email.trim(), password })
    } catch (requestError) {
      setError(requestError.message)
    } finally {
      setLoading(false)
    }
  }

  return (
    <main className={styles.wrap}>
      <form className={styles.card} onSubmit={submit}>
        <div className={styles.brand}>KART <span>TRACKER</span></div>
        <p>{mode === 'login' ? 'Sign in to manage your race sessions.' : 'Create an account to get started.'}</p>
        <label>
          Email
          <input
            type="email"
            autoComplete="email"
            value={email}
            onChange={event => setEmail(event.target.value)}
            maxLength={254}
            required
          />
        </label>
        <label>
          Password
          <input
            type="password"
            autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
            value={password}
            onChange={event => setPassword(event.target.value)}
            minLength={12}
            maxLength={72}
            required
          />
          {mode === 'register' && <small>Use at least 12 characters.</small>}
        </label>
        {error && <div className={styles.error} role="alert">{error}</div>}
        <button type="submit" disabled={loading}>
          {loading ? 'Please wait…' : mode === 'login' ? 'Sign in' : 'Create account'}
        </button>
        <button
          type="button"
          className={styles.switch}
          onClick={() => {
            setMode(current => current === 'login' ? 'register' : 'login')
            setError('')
          }}
        >
          {mode === 'login' ? 'New here? Create an account' : 'Already have an account? Sign in'}
        </button>
      </form>
    </main>
  )
}
