// Starts the model, the backend and the frontend together: run `aspire run` in this folder.
import { createBuilder } from './.aspire/modules/aspire.mjs';

const builder = await createBuilder();
const onWindows = process.platform === 'win32';

// The backend inherits the LLM_* variables of your terminal, as it does without Aspire.
const backend = builder
  .addExecutable('backend', onWindows ? 'cmd' : './gradlew', './backend',
    [...(onWindows ? ['/c', '.\\gradlew.bat'] : []), 'bootRun', '--console=plain'])
  // The frontend's Vite proxy expects the backend on port 8080.
  .withHttpEndpoint({ port: 8080, targetPort: 8080, isProxied: false })
  // The app has no page at "/", so a 404 from there means that it is up.
  .withHttpHealthCheck({ path: '/', statusCode: 404 });

// With LLM_BASE_URL set you use another provider, so Ollama is not needed.
if (!process.env.LLM_BASE_URL) {
  const model = process.env.LLM_MODEL || 'qwen3:8b';
  // An empty prompt downloads the model if it is missing, loads it, and exits.
  const llm = builder.addExecutable('llm', 'ollama', '.', ['run', model, '']);
  await backend.withEnvironment('LLM_MODEL', model).waitForCompletion(llm);
}

await builder
  .addViteApp('frontend', './frontend')
  .withEndpointCallback('http', async (endpoint) => {
    await endpoint.port.set(5173);
  })
  .waitFor(backend);

await builder.build().run();
