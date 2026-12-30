import assert from 'node:assert/strict'
import { afterEach, test } from 'node:test'
import { streamChat } from '../src/api.ts'

const realFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = realFetch
})

const DONE =
  'event: done\ndata: {"content":"Café!","finishReason":"stop","promptTokens":12,"completionTokens":3,"latencyMs":9}\n\n'

/** Answers the next fetch with these bytes, cut into network chunks of the given size. */
function backendSends(text, chunkSize = 1000) {
  const bytes = new TextEncoder().encode(text)
  globalThis.fetch = async () =>
    new Response(
      new ReadableStream({
        start(controller) {
          for (let i = 0; i < bytes.length; i += chunkSize) {
            controller.enqueue(bytes.slice(i, i + chunkSize))
          }
          controller.close()
        },
      }),
    )
}

async function run() {
  const pieces = []
  const reply = await streamChat([], 0, new AbortController().signal, (text) => pieces.push(text))
  return { pieces, reply }
}

test('reads events even when the network cuts them anywhere', async () => {
  backendSends(`event: delta\ndata: {"text":"Caf"}\n\nevent: delta\ndata: {"text":"é!"}\n\n${DONE}`, 1)
  const { pieces, reply } = await run()
  assert.deepEqual(pieces, ['Caf', 'é!'])
  assert.equal(reply.finishReason, 'stop')
  assert.equal(reply.promptTokens, 12)
})

test('reads several events from one network chunk', async () => {
  backendSends(`event: delta\ndata: {"text":"a"}\n\nevent: delta\ndata: {"text":"b"}\n\n${DONE}`)
  assert.deepEqual((await run()).pieces, ['a', 'b'])
})

test('fails with the message of an error event', async () => {
  backendSends('event: delta\ndata: {"text":"a"}\n\nevent: error\ndata: {"message":"Too slow"}\n\n')
  await assert.rejects(run(), /Too slow/)
})

test('fails when the stream ends without a done event', async () => {
  backendSends('event: delta\ndata: {"text":"a"}\n\n')
  await assert.rejects(run(), /broke off/)
})

test('reports the tools that the backend used', async () => {
  const use = { name: 'look_up_order', arguments: '{}', result: '{}' }
  backendSends(`event: tool\ndata: ${JSON.stringify(use)}\n\n${DONE}`)
  const uses = []
  await streamChat([], 0, new AbortController().signal, () => {}, (tool) => uses.push(tool))
  assert.deepEqual(uses, [use])
})
