import { useRef, useState, type FormEvent } from 'react'
import {
  extractRequest,
  streamChat,
  type ChatMessage,
  type ChatReply,
  type Extraction,
  type ToolUse,
} from './api'
import { ExtractionCard } from './ExtractionCard'

type Stats = Omit<ChatReply, 'content'> & { firstTextMs: number }
type Turn = ChatMessage & { stats?: Stats; note?: string; tools?: ToolUse[] }

export function App() {
  const [turns, setTurns] = useState<Turn[]>([])
  const [draft, setDraft] = useState('')
  const [sendHistory, setSendHistory] = useState(false)
  const [temperature, setTemperature] = useState(0.2)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [extraction, setExtraction] = useState<Extraction>()
  const [extracting, setExtracting] = useState(false)
  const abort = useRef<AbortController>(null)

  async function submit(event: FormEvent) {
    event.preventDefault()
    const content = draft.trim()
    if (!content || busy || extracting) return

    const question: Turn = { role: 'user', content }
    // The model remembers nothing. "Memory" is only what this line sends again.
    const toSend = (sendHistory ? [...turns, question] : [question]).map(
      ({ role, content }) => ({ role, content }),
    )

    const controller = new AbortController()
    abort.current = controller
    const start = performance.now()
    let firstTextMs = 0
    let answer = ''
    let tools: ToolUse[] = []
    const showAnswer = (extra: Partial<Turn> = {}) =>
      setTurns([...turns, question, { role: 'assistant', content: answer, tools, ...extra }])

    setBusy(true)
    setError('')
    setDraft('')
    showAnswer()
    try {
      const { content: full, ...stats } = await streamChat(
        toSend,
        temperature,
        controller.signal,
        (text) => {
          if (!answer) firstTextMs = performance.now() - start
          answer += text
          showAnswer()
        },
        (tool) => {
          tools = [...tools, tool]
          showAnswer()
        },
      )
      answer = full
      showAnswer({ stats: { ...stats, firstTextMs } })
    } catch (e) {
      const stopped = controller.signal.aborted
      if (answer.trim()) {
        // Keep what the customer already read, and say that it is not complete.
        showAnswer({ note: stopped ? 'Stopped' : 'Incomplete answer' })
      } else {
        // Nothing arrived, so give the question back.
        setTurns(turns)
        setDraft(content)
      }
      if (!stopped) setError(e instanceof Error ? e.message : 'The request failed.')
    } finally {
      setBusy(false)
    }
  }

  /** Shows what the backend understands from the draft. It does not send the draft to the chat. */
  async function extract() {
    setExtracting(true)
    setError('')
    setExtraction(undefined)
    try {
      setExtraction(await extractRequest(draft.trim()))
    } catch (e) {
      setError(e instanceof Error ? e.message : 'The request failed.')
    } finally {
      setExtracting(false)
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
        <button
          type="button"
          disabled={busy}
          onClick={() => {
            setTurns([])
            setExtraction(undefined)
          }}
        >
          Clear chat
        </button>
      </section>

      <ol className="chat" aria-live="polite" aria-busy={busy}>
        {turns.map((turn, i) => (
          <li key={i} className={turn.role}>
            {turn.tools?.map((tool, n) => (
              <details key={n}>
                <summary>
                  Used {tool.name} {tool.arguments}
                </summary>
                <code>{tool.result}</code>
              </details>
            ))}
            <p>{turn.content || '…'}</p>
            {turn.stats && (
              <small>
                {turn.stats.promptTokens} tokens in, {turn.stats.completionTokens} out,{' '}
                first text after {(turn.stats.firstTextMs / 1000).toFixed(1)} s, all after{' '}
                {(turn.stats.latencyMs / 1000).toFixed(1)} s, finish: {turn.stats.finishReason}
              </small>
            )}
            {turn.note && <small>{turn.note}</small>}
          </li>
        ))}
      </ol>

      {extraction && <ExtractionCard extraction={extraction} />}
      {error && <p role="alert">{error}</p>}

      <form onSubmit={submit}>
        <input
          aria-label="Your message"
          placeholder="My X200 headphones stopped charging…"
          maxLength={4000}
          value={draft}
          onChange={(e) => setDraft(e.target.value)}
        />
        <button
          type="button"
          className="secondary"
          disabled={busy || extracting || !draft.trim()}
          onClick={extract}
        >
          {extracting ? 'Reading…' : 'Extract'}
        </button>
        {busy ? (
          <button key="stop" type="button" onClick={() => abort.current?.abort()}>
            Stop
          </button>
        ) : (
          <button key="send" disabled={extracting || !draft.trim()}>
            Send
          </button>
        )}
      </form>
    </main>
  )
}
