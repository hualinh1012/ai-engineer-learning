export type ChatMessage = { role: 'user' | 'assistant'; content: string }

/** One tool that the backend ran. The arguments and the result are JSON text. */
export type ToolUse = { name: string; arguments: string; result: string }

export type ChatReply = {
  content: string
  finishReason: string
  promptTokens: number
  completionTokens: number
  latencyMs: number
}

/**
 * Calls onText with each piece of the answer, then returns the whole reply.
 * Aborting the signal closes the connection, and the backend then stops the model.
 */
export async function streamChat(
  messages: ChatMessage[],
  temperature: number,
  signal: AbortSignal,
  onText: (text: string) => void,
  onTool: (tool: ToolUse) => void = () => {},
): Promise<ChatReply> {
  const response = await fetch('/api/chat/stream', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ messages, temperature }),
    signal,
  })
  if (!response.ok || !response.body) {
    throw new Error(describe(response.status))
  }

  // The browser's EventSource can only send GET requests, so we read the events ourselves.
  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  while (true) {
    const { value, done } = await reader.read()
    if (done) break
    // A network chunk can end anywhere, even inside a character. Keep the rest for the next one.
    buffer += decoder.decode(value, { stream: true })
    const events = buffer.split('\n\n')
    buffer = events.pop() ?? ''
    for (const event of events) {
      const { name, data } = parseEvent(event)
      if (name === 'delta') onText(data.text)
      if (name === 'tool') onTool(data)
      if (name === 'done') return data
      if (name === 'error') throw new Error(data.message)
    }
  }
  throw new Error('The answer broke off before it was finished.')
}

function parseEvent(event: string) {
  let name = ''
  let data = ''
  for (const line of event.split('\n')) {
    if (line.startsWith('event: ')) name = line.slice('event: '.length)
    if (line.startsWith('data: ')) data = line.slice('data: '.length)
  }
  return { name, data: JSON.parse(data) }
}

function describe(status: number): string {
  if (status === 502) {
    return 'The backend could not reach the model. Is Ollama running, and is the model pulled?'
  }
  if (status === 504) {
    return 'The model took too long to answer. Try again.'
  }
  return `The request failed with status ${status}. Is the backend running on port 8080?`
}

export type Extraction = {
  request: {
    intent: 'REFUND' | 'ORDER_STATUS' | 'PRODUCT_PROBLEM' | 'POLICY_QUESTION' | 'OTHER'
    orderNumber: string | null
    product: string | null
    summary: string
  }
  attempts: number
  promptTokens: number
  completionTokens: number
}

export async function extractRequest(message: string): Promise<Extraction> {
  const response = await fetch('/api/extract', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ message }),
  })
  if (!response.ok) {
    throw new Error(
      response.status === 422
        ? 'The model could not read the details of this message. A person should look at it.'
        : describe(response.status),
    )
  }
  return response.json()
}
