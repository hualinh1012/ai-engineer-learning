import assert from 'node:assert/strict'
import { afterEach, test } from 'node:test'
import * as api from '../src/api.ts'

const realFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = realFetch
})

test('sends the message and returns the details', async () => {
  const extraction = { request: { intent: 'REFUND' }, attempts: 1 }
  let sent
  globalThis.fetch = async (url, init) => {
    sent = { url, body: JSON.parse(init.body) }
    return Response.json(extraction)
  }
  assert.deepEqual(await api.extractRequest('Money back please'), extraction)
  assert.deepEqual(sent, { url: '/api/extract', body: { message: 'Money back please' } })
})

test('explains when the model gave nothing usable', async () => {
  globalThis.fetch = async () => new Response(null, { status: 422 })
  await assert.rejects(api.extractRequest('?'), /could not read the details/)
})
