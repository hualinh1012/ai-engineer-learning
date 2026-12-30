export type ChatMessage = { role: 'user' | 'assistant'; content: string }

export type ChatReply = {
  content: string
  finishReason: string
  promptTokens: number
  completionTokens: number
  latencyMs: number
}

export async function sendChat(messages: ChatMessage[], temperature: number): Promise<ChatReply> {
  const response = await fetch('/api/chat', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ messages, temperature }),
  })
  if (!response.ok) {
    throw new Error(
      response.status === 502
        ? 'The backend could not reach the model. Is Ollama running, and is the model pulled?'
        : `The request failed with status ${response.status}. Is the backend running on port 8080?`,
    )
  }
  return response.json()
}
