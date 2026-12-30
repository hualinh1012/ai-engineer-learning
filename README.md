# ShopAssist, Day 1

A chat page that calls a language model with one plain HTTP request. No AI framework yet.

## You need

- JDK 25, with `JAVA_HOME` pointing to it (the Gradle wrapper downloads Gradle for you)
- Node.js 22.12 or newer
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

1. `backend/.../llm/LlmClient.java`: the HTTP call
2. `backend/.../chat/ChatController.java`: the system prompt and input checks
3. `frontend/src/App.tsx`: the line that decides what the model "remembers"
