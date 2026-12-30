# ShopAssist, Day 5

A chat page that shows the answer of a language model while it is being written, and can stop it.
The model can look up an order: try “What did I buy in order #8841?”. Orders 9002 and 9107 exist too.
The Extract button turns a customer message into a typed Java record.
Built on Spring AI. The version written by hand is in the Git history: `git show 483732b`.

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

1. `backend/src/main/resources/application.yml`: the model, the limits and the timeouts
2. `backend/.../chat/Assistant.java`: the system prompt, `ChatClient`, and what Spring AI leaves to us
3. `backend/.../order/OrderLookupTool.java`: the first tool, with `@Tool`
4. `backend/.../chat/ReportingTool.java`: what the page and the model hear about a tool
5. `backend/.../llm/ModelCalls.java`: how Stop reaches the model
6. `backend/.../chat/ChatController.java`: the input checks and the events for the browser
7. `backend/.../extract/RequestExtractor.java`: the schema from a record, the checks and the retry
8. `backend/.../extract/ExtractController.java`: which failure gets which status
9. `frontend/src/api.ts`: reads the events and calls the extraction
10. `frontend/src/App.tsx`: shows the growing answer, and decides what the model "remembers"

## Timeouts

Both are in `backend/src/main/resources/application.yml`.

| Setting | Meaning |
| --- | --- |
| `llm.timeout` | The longest a whole answer may take, including loading the model and running tools |
| `llm.idle-timeout` | The longest silence after the first sign of life |
