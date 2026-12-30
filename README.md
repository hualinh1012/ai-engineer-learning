# ShopAssist, Day 4

A chat page that shows the answer of a language model while it is being written, and can stop it.
The model can look up an order: try “What did I buy in order #8841?”. Orders 9002 and 9107 exist too.
The Extract button turns a customer message into a typed Java record.
Plain HTTP, server-sent events and a JSON schema. No AI framework yet.

## You need

- JDK 25, with `JAVA_HOME` pointing to it (the Gradle wrapper downloads Gradle for you)
- Node.js 22.18 or newer
- [Ollama](https://ollama.com), or an API key for any OpenAI-compatible provider

## Run everything with one command

This needs the [Aspire CLI](https://aspire.dev) too, but not .NET. From this folder:

```
npm install
aspire run
```

You need `npm install` only the first time. Aspire downloads the model if it is missing (about 5 GB),
then starts the backend and the frontend. Open http://localhost:5173 for the chat, or the dashboard link
it prints for logs. Ctrl+C stops the backend and the frontend. `apphost.mts` describes the setup.

If you set `LLM_BASE_URL` (see below), Aspire skips Ollama.

## Run each part yourself

1. Get a model (about 5 GB). With little memory, use `qwen3:4b` and set `LLM_MODEL=qwen3:4b`.

   ```
   ollama pull qwen3:8b
   ```

2. Start the backend. The tests use a fake model, so they run without Ollama.

   ```
   cd backend
   ./gradlew test
   ./gradlew bootRun
   ```

3. Start the frontend in a second terminal, then open http://localhost:5173.

   ```
   cd frontend
   npm install
   npm test
   npm run dev
   ```

## Use a cloud model instead

Set these before you start the backend. Never commit the key.

| Variable | Meaning |
| --- | --- |
| `LLM_BASE_URL` | The provider's OpenAI-compatible URL, up to and including `/v1` |
| `LLM_API_KEY` | Your key |
| `LLM_MODEL` | The model name |
| `LLM_REASONING_EFFORT` | Set it to empty if the provider rejects `none` |

## Read the code in this order

1. `backend/.../llm/LlmClient.java`: `complete` waits for the whole answer, `stream` reads it piece by piece
2. `backend/.../llm/StreamWatchdog.java`: the two timeouts of a stream
3. `backend/.../chat/ChatController.java`: the system prompt, input checks and the events for the browser
4. `backend/.../tool/ToolLoop.java`: runs the tools that the model asks for, and calls it again
5. `backend/.../order/OrderLookupTool.java`: the first tool
6. `backend/.../extract/RequestExtractor.java`: the schema, the checks and the retry
7. `backend/.../extract/ExtractController.java`: which failure gets which status
8. `frontend/src/api.ts`: reads the events and calls the extraction
9. `frontend/src/App.tsx`: shows the growing answer, and decides what the model "remembers"

## Timeouts

Both are in `backend/src/main/resources/application.yml`.

| Setting | Meaning |
| --- | --- |
| `llm.timeout` | The longest one model call may take, including loading the model. An answer that uses tools needs several calls |
| `llm.idle-timeout` | The longest silence once the model has started to respond |
