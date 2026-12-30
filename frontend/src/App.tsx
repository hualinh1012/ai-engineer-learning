import { useState, type FormEvent } from 'react'
import { sendChat, type ChatMessage, type ChatReply } from './api'

type Turn = ChatMessage & { stats?: Omit<ChatReply, 'content'> }

export function App() {
  const [turns, setTurns] = useState<Turn[]>([])
  const [draft, setDraft] = useState('')
  const [sendHistory, setSendHistory] = useState(false)
  const [temperature, setTemperature] = useState(0.2)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  async function submit(event: FormEvent) {
    event.preventDefault()
    const content = draft.trim()
    if (!content || busy) return

    const question: Turn = { role: 'user', content }
    // The model remembers nothing. "Memory" is only what this line sends again.
    const toSend = (sendHistory ? [...turns, question] : [question]).map(
      ({ role, content }) => ({ role, content }),
    )

    setBusy(true)
    setError('')
    try {
      const { content: answer, ...stats } = await sendChat(toSend, temperature)
      setTurns([...turns, question, { role: 'assistant', content: answer, stats }])
      setDraft('')
    } catch (e) {
      setError(e instanceof Error ? e.message : 'The request failed.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <main>
      <header>
        <h1>ShopAssist</h1>
        <p>Volt &amp; Wire support</p>
      </header>

      <section className="controls" aria-label="Experiment settings">
        <label>
          <input
            type="checkbox"
            checked={sendHistory}
            onChange={(e) => setSendHistory(e.target.checked)}
          />
          Send history
        </label>
        <label>
          Temperature {temperature.toFixed(1)}
          <input
            type="range"
            min="0"
            max="2"
            step="0.1"
            value={temperature}
            onChange={(e) => setTemperature(Number(e.target.value))}
          />
        </label>
        <button type="button" disabled={busy} onClick={() => setTurns([])}>
          Clear chat
        </button>
      </section>

      <ol className="chat" aria-live="polite">
        {turns.map((turn, i) => (
          <li key={i} className={turn.role}>
            <p>{turn.content}</p>
            {turn.stats && (
              <small>
                {turn.stats.promptTokens} tokens in, {turn.stats.completionTokens} out,{' '}
                {(turn.stats.latencyMs / 1000).toFixed(1)} s, finish: {turn.stats.finishReason}
              </small>
            )}
          </li>
        ))}
      </ol>

      {error && <p role="alert">{error}</p>}

      <form onSubmit={submit}>
        <input
          aria-label="Your message"
          placeholder="My X200 headphones stopped charging…"
          maxLength={4000}
          value={draft}
          onChange={(e) => setDraft(e.target.value)}
        />
        <button disabled={busy || !draft.trim()}>{busy ? 'Waiting…' : 'Send'}</button>
      </form>
    </main>
  )
}
