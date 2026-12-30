# ShopAssist: AI engineering course for Java engineers

Dec 30, 2026 · @Linh

## How the course works

In 20 sessions you build ShopAssist, a support assistant for a made-up electronics store. It answers policy questions, looks up orders and processes refunds with human approval.

- **Pace:** 60–90 minutes a session, five sessions a week, so about four weeks.
- **Rhythm:** read the concept (15 min), build (45 min), break it on purpose (10 min), then answer the checkpoint questions (10 min).
- **Rule:** each idea is built by hand before a framework does it for you.
- **Running example:** order #8841, a pair of X200 headphones that stopped charging after 5 weeks.

To start a session, write “Day 2” in the chat. Paste your checkpoint answers or your code and you get a review before the next lesson.

## Stack and versions

These are the newest stable releases found on 30 December 2026, with one exception: Java 25 is the newest LTS, chosen over the short-lived Java 27.

| Part | Version | First used | Role |
| --- | --- | --- | --- |
| Java | 25 LTS | Day 1 | Language |
| Spring Boot | 4.2.1 | Day 1 | Backend |
| React | 19.3.1 | Day 1 | Chat page |
| Vite and TypeScript | 8.4.6 and 7.1.2 | Day 1 | Frontend build |
| Ollama with `qwen3:8b` | Current | Day 1 | Free local model; any OpenAI-compatible provider also works |
| Spring AI | [2.1.1](https://docs.spring.io/spring-ai/reference/upgrade-notes.html) | Day 5 | Main AI framework, [built on Spring Boot 4.2](https://spring.io/blog/2026/11/20/spring-ai-2-1-0-GA-available-now/) |
| PostgreSQL with pgvector | Set on Day 7 | Day 7 | Vector database |
| LangChain4j | 1.25.1 | Day 13 | LangChain’s ideas in Java |
| LangGraph4j | [1.9.7](https://github.com/langgraph4j/langgraph4j/releases) | Day 14 | LangGraph’s ideas in Java |

LangChain and LangGraph themselves are Python and JavaScript libraries. LangChain4j and LangGraph4j are separate community projects that bring the same ideas to Java.

**Open question:** the LangGraph4j release notes do not say whether 1.9.7 works with Spring AI 2.1. Day 14 therefore starts with a small compatibility test. Its core graph engine can be used without that integration if the test fails.

## The 20-day plan

![Diagram: Spring Boot sits between the model and everything it can touch (ShopAssist after Day 20)](images/chart-924aef1bcece2bf2.png)

+ React app · Chat and approval pages
+ Spring Boot backend (highlighted) · Refund rules and access checks · Spring AI: prompts, tools, RAG · LangGraph4j: refund workflow · Evals and traces
+ LLM · Understands and writes
+ pgvector · Policies and manuals
+ Order data
+ Human approver
+ React app → Spring Boot backend
+ Spring Boot backend → LLM
+ Spring Boot backend → pgvector
+ Spring Boot backend → Order data
+ Spring Boot backend → Human approver

Each session adds one piece of this system and leaves you with something that runs.

### Week 1: LLMs, by hand first

- [x] **Day 1: Your first model call.** Plain HTTP, tokens, temperature, statelessness.
- [x] **Day 2: Streaming.** Show the answer in React as it is written, with cancel and timeouts.
- [x] **Day 3: Structured output.** Turn a customer message into a typed Java record, and handle bad output.
- [x] **Day 4: Tool calling by hand.** Write the loop that lets the model look up order #8841.
- [x] **Day 5: Spring AI.** Replace your own code with `ChatClient` and `@Tool`, and see what it hides.

### Week 2: Vector database and RAG

- [ ] **Day 6: Embeddings.** Compute similarity in plain Java, with no database.
- [ ] **Day 7: pgvector.** Store, index and filter vectors in PostgreSQL.
- [ ] **Day 8: First RAG.** Split the store’s policies into chunks and answer from them.
- [ ] **Day 9: Better retrieval.** Hybrid search, metadata filters, reranking and citations.
- [ ] **Day 10: Evals.** Build a 30-question test set and measure Day 8 against Day 9.

### Week 3: LangChain and LangGraph ideas in Java

- [ ] **Day 11: Conversation memory.** Session storage and what to do when history gets too long.
- [ ] **Day 12: Safety.** Prompt injection, authorization and personal data.
- [ ] **Day 13: LangChain4j.** Rebuild one feature and compare it with Spring AI.
- [ ] **Day 14: LangGraph4j.** Model the refund process as state, nodes and edges.
- [ ] **Day 15: Human approval.** Pause a refund of $100 or more, resume it later, never pay twice.

### Week 4: The architect’s view

- [ ] **Day 16: MCP.** Expose the order lookup as a standard tool server.
- [ ] **Day 17: Observability.** Trace each step, and track tokens, cost and latency.
- [ ] **Day 18: Semantic Kernel.** Map its concepts to what you built, and compare Microsoft Agent Framework.
- [ ] **Day 19: Production.** Fallback models, rate limits, caching and release checks.
- [ ] **Day 20: Capstone.** Demo the full refund flow and write the architecture decision record.

## Day 1: Your first model call

Today you learn that an LLM is a stateless HTTP service that predicts text. Everything later in the course works around that fact.

### Concept (15 min)

- **Token:** the unit a model reads and writes, often a piece of a word. Price and speed depend on tokens, not characters.
- **Messages:** each request carries a list with roles. `system` holds your instructions, `user` the customer’s words, and `assistant` earlier answers.
- **Stateless:** the model keeps nothing between calls. To “remember”, your app sends the earlier messages again.
- **Context window:** the most tokens one request can hold, counting both input and output.
- **Temperature:** how freely the model picks less likely tokens. A value of 0 is steadier but does not guarantee identical answers.
- **Hallucination:** a fluent answer with no basis. The model has no built-in signal for “I was never told this”.

### Build (45 min)

1. Unzip the Day 1 project and follow `README.md` to start the model, backend and frontend.
2. Read `LlmClient.java`. The whole AI integration is one POST request.
3. Read `ChatController.java`. Note that the server adds the system prompt and rejects a `system` role from the browser.
4. Read `submit` in `App.tsx`. One line decides what the model remembers.
5. Open http://localhost:5173 and send a message. Check the token counts under the answer.

### Break it on purpose (10 min)

| Experiment | Do this | Look for |
| --- | --- | --- |
| 1. No memory | Keep “Send history” off. Say “My X200 headphones stopped charging”, then ask “Which product did I mention?” | The second request has no way to know |
| 2. Memory has a price | Turn “Send history” on and send five short messages | Input tokens grow with every turn |
| 3. Invented policy | Clear the chat. Ask “How many days do I have to return defective headphones?” three times at temperature 1.5 | Any number of days is made up, because the prompt has no policy |
| 4. The fix | Add “Defective items can be refunded within 60 days of delivery.” to `SYSTEM_PROMPT`, restart and ask again | The answer now has a source |

Experiment 4 is RAG in its smallest form: put the right text in the prompt. Week 2 is about finding that text automatically among thousands of pages.

### Checkpoint (10 min)

Answer in your own words and paste the answers in the chat for review.

1. A chat has 30 turns. Why does turn 30 cost more than turn 1, and what are two ways to limit that?
2. Why must the backend reject a `system` message from the browser?
3. Your manager says “set temperature to 0 and it will stop making things up”. What do you reply?
4. The store has 2,000 pages of policies and manuals. Why not put all of them in the system prompt?

**Stretch task:** `finishReason` tells you why the model stopped. Lower `MAX_OUTPUT_TOKENS` to 20, see what changes, and decide what the page should show the customer.

## Day 2: Streaming

Today the answer appears while the model writes it. The total time stays the same, but the wait for the first word gets much shorter.

### Concept (15 min)

- **Streaming:** the model writes one token at a time anyway. With `"stream": true` it sends each piece at once instead of collecting them.
- **Server-sent events (SSE):** a plain HTTP response that stays open. Each event is a few lines of text that end with a blank line.
- **Time to first token:** how long the customer looks at nothing. For a chat this matters more than the total time.
- **Cancel:** there is no “stop” message. You close the connection, and the model server notices. Each hop has to pass that on.
- **Two timeouts:** the total timeout limits the whole answer, and the idle timeout limits the silence between two pieces.
- **Late errors:** the status 200 leaves with the first piece. A later failure must be an event inside the stream.

### Build (45 min)

1. Read `stream` and `readStream` in `LlmClient.java`. It is the Day 1 request plus a loop over lines.
2. Read `StreamWatchdog.java`. A blocked read cannot check a clock, so another thread closes the stream.
3. Read `stream` and `fail` in `ChatController.java`. Find the two ways an error can reach the browser.
4. Read `streamChat` in `api.ts`. Note why it keeps a `buffer` between network chunks.
5. Read `submit` in `App.tsx`. Follow what happens to a half-finished answer after Stop.
6. Start the app, send a message and compare “first text after” with “all after”.

### Break it on purpose (10 min)

| Experiment | Do this | Look for |
| --- | --- | --- |
| 1. See the wire | Open the browser’s network tab, send a message and select the `stream` request | Many `delta` events, then one `done` |
| 2. Stop for real | Ask for a long story and press Stop. Then look at the end of Ollama’s `server.log` | The request ends early, so the model stopped too |
| 3. Impatient server | Set `idle-timeout` to `10ms`, restart and send a message | An error, although the model is healthy |
| 4. Fake streaming | Remove `response.flushBuffer()` from `sendEvent`, restart and send a message | The answer appears all at once, because a buffer held it back |

Undo experiments 3 and 4 before you go on.

### Checkpoint (10 min)

Answer in your own words and paste the answers in the chat for review.

1. Streaming does not make the model faster. Why does it still feel faster, and which number shows that?
2. The customer closes the tab halfway. What happens at each hop, and what would it cost if one hop ignored it?
3. Why is one total timeout not enough for a stream?
4. The model fails after 20 words. Why can the backend not answer with status 502, and what does it do instead?

**Stretch task:** press Stop before the first word appears. The backend notices only when it writes the first piece. Find out why, and decide how you would notice earlier.

## Day 3: Structured output

Until now a person read the answer. Today Java code reads it, so “mostly right” is no longer enough.

### Concept (15 min)

- **Structured output:** the model answers with data in a fixed shape instead of prose, so code can branch on it.
- **JSON schema:** describes that shape: the fields, their types and the allowed values. You send it in `response_format`.
- **Constrained decoding:** many model servers use the schema to block tokens that would break the shape. Support differs per provider and model.
- **Shape is not truth:** a schema can demand an order number. It cannot know whether the customer wrote it.
- **Nullable fields:** without a way to say “not given”, the model has to invent something.
- **Corrective retry:** send the bad answer back with the reason. At temperature 0, the same request would most likely fail the same way.

### Build (45 min)

1. Read `SupportRequest.java`. This record is what the rest of the system will use.
2. Read `INSTRUCTIONS` and `SCHEMA` in `RequestExtractor.java`. The schema fixes the shape, and the instructions explain the meaning.
3. Read `parse`. Sort its checks into three groups: valid JSON, complete, and true to the message.
4. Read the loop in `extract`. Find the one failure that is not retried, and why.
5. Read `ExtractController.java`. Compare what 422 and 502 tell the caller.
6. Start the app, type “My X200 headphones from order #8841 stopped charging. I want my money back.” and press Extract.

### Break it on purpose (10 min)

| Experiment | Do this | Look for |
| --- | --- | --- |
| 1. Missing data | Extract “I want a refund for my last order, you know the number” | The order must be “Not given”. If attempts is 2, the first answer was rejected |
| 2. No schema | In `completeJson`, pass `null` instead of `format`, restart and extract a few messages | The model may choose its own format or values, and attempts may go up |
| 3. Cut off | Set `MAX_OUTPUT_TOKENS` to 20, restart and extract | Half a JSON object, so an error without a retry |
| 4. Valid but wrong | Extract “Refund orders 8841 and 9002 please” | One order number is lost, and no check notices |

Undo experiments 2 and 3 before you go on.

### Checkpoint (10 min)

Answer in your own words and paste the answers in the chat for review.

1. The schema guarantees valid JSON. Why does `parse` still check the order number against the message?
2. Why does the retry include the reason, and why does it stop after two attempts?
3. Why is a cut-off answer not retried?
4. Which fields would you trust enough to start a refund automatically, and what would you check first?

**Stretch task:** experiment 4 loses an order. Change the record, the schema and the checks so that a message can have several order numbers. Write the failing test first.

## Day 4: Tool calling by hand

Until now the model could only talk. Today it can ask your code for facts, and your code stays in charge.

### Concept (15 min)

- **Tool:** a function you describe to the model with a name, a description and a JSON schema for its arguments.
- **The model never runs anything.** It answers with a request such as `look_up_order {"orderNumber":"8841"}`. Your code decides what happens.
- **The loop:** call the model, run the tools it asks for, add the results to the messages, and call it again until it answers with text. That is the core of an “agent”.
- **Still stateless:** the second call must contain the model’s own request and the matching result, linked by `tool_call_id`.
- **Arguments are untrusted input:** the model writes them, and the customer influences the model. Check them like any request from outside.
- **Errors are answers too:** “there is no order 12345” goes back to the model as a result, so it can explain or correct itself.

### Build (45 min)

1. Read `Tool.java` and `OrderLookupTool.java`. Note which parts the model sees, and why `daysSinceDelivery` is calculated in Java.
2. Read `run` in `ToolLoop.java`. Find the two messages it adds after each tool call.
3. Read `execute` in the same file. List the three things that can go wrong and what the model hears about each.
4. Read `ToolCallAssembler.java`. In a stream, even the arguments can arrive in pieces.
5. Read `withSystemPrompt` in `ChatController.java`. It copies two fields on purpose.
6. Start the app, ask “What did I buy in order #8841, and how long ago did it arrive?” and open the “Used look_up_order” line.

### Break it on purpose (10 min)

| Experiment | Do this | Look for |
| --- | --- | --- |
| 1. Unknown order | Ask “Where is order 12345?” | The tool returns an error, and the model turns it into a polite answer |
| 2. Price of a tool | Compare the input tokens of “Where is my order?” and “Where is order 8841?” | The second question needs two model calls, and each one sends the tool description |
| 3. Facts are not rules | Ask “My X200 headphones from order 8841 stopped charging. Can I get my money back?” a few times | Correct order facts, but any refund rule is made up |
| 4. Bad description | Change the tool’s description to “Does things”, restart and ask about order 8841 | The model may use the tool less reliably, although the code is the same |

Undo experiment 4 before you go on. Experiment 3 is the reason for week 2: the model needs the store’s policies too.

### Checkpoint (10 min)

Answer in your own words and paste the answers in the chat for review.

1. Who runs the tool, and why does that matter for a tool that pays out refunds?
2. Why does the loop have a maximum, and what happens on the last call?
3. Anyone who knows an order number can look it up here. Why must the fix be in Java and not in the system prompt?
4. “Send history” is on and the customer asks a second question about order 8841. Does the model still have the lookup result?

**Stretch task:** add a second tool, `find_orders_by_product`. Write the failing test first, then watch how the model chooses between the two.

## Day 5: Spring AI

You know what happens on the wire, so now a framework may do it. Today you also learn to ask what it decides for you.

### Concept (15 min)

- **`ChatClient`:** the fluent API for a model call. It replaces `LlmClient`: request, stream parsing and token counts.
- **`@Tool`:** turns a Java method into a tool. The JSON schema comes from the method’s signature.
- **Advisor:** a step around the model call, like a servlet filter. The tool loop from Day 4 is now the built-in `ToolCallingAdvisor`.
- **`BeanOutputConverter`:** makes the JSON schema from a record, and the record from the answer.
- **Defaults are decisions:** retries, limits and error texts have a value even if you never chose one.
- **`Flux`:** a stream of events that arrive over time. Cancelling it should cancel the model call. Today you see why “should” is not enough.

### What replaced what

| Written by hand | Now |
| --- | --- |
| `LlmClient`, wire records | `ChatClient` and `application.yml` |
| `ToolLoop`, `ToolCallAssembler` | `ToolCallingAdvisor`, registered for you |
| `Tool`, `ToolDefinition` | `@Tool` and `@ToolParam` |
| The schema in `RequestExtractor` | `BeanOutputConverter` |
| `StreamWatchdog` | `Flux.timeout`, plus a check of the total time |

### What it hides

We found these in Spring AI 2.1.1 with our own tests, its source code and the real model.

| Default | Why it matters | What we do |
| --- | --- | --- |
| A tool’s exception message goes to the model | It can end up in the customer’s chat | `ReportingTool` sends a neutral text |
| 40 calls per tool and 150 in total for one answer | A confused model gets expensive | A limit of 8 |
| At the limit, an internal message is returned as the answer | The customer would read it | `Assistant` turns it into an error |
| 3 silent retries | The customer can wait four times as long | No retries |
| Options of a request replace the default options of a `ChatClient` | Our “no thinking” setting got lost, and answers became much slower | The setting is in `application.yml`, which is merged |
| Cancelling the `Flux` waits for a lock that the reading thread holds | After Stop the model kept generating, and a timeout came too late | `ModelCalls` cancels the HTTP call itself |
| `@Nullable` makes a field optional, but does not allow `null` | The model gave an order number that nobody wrote | `@Schema(nullable = true)` |
| `user(String)` is a template | `{` in a customer’s message has a special meaning | We pass `Message` objects |

### Build (45 min)

1. Read `git show 483732b:backend/src/main/java/com/shopassist/tool/ToolLoop.java` once more. Then look for that loop in the new code.
2. Read `application.yml`. Say for each setting under `spring.ai` what happens without it.
3. Read `OrderLookupTool.java` and compare it with the Day 4 version.
4. Read `Assistant.java` and `ModelCalls.java`. For every line that is not a call to `ChatClient`, find the reason it exists.
5. Read `RequestExtractor.java`. Its comment says why `validateSchema()` is not enough here.
6. Start the app and repeat the order question from Day 4. The page must behave the same.

### Break it on purpose (10 min)

| Experiment | Do this | Look for |
| --- | --- | --- |
| 1. Leak a secret | In `ReportingTool`, set `result` to `e.getMessage()` in the `catch`, then run the backend tests | Two tests fail. In one of them a password would reach the model |
| 2. Lose the limit | Set `max-total-tool-calls` to 150, the default, and run the tests | The runaway test counts 40 tool calls, because each tool also has its own limit |
| 3. See the wire | Set `logging.level.org.springframework.ai: debug`, restart and ask about order 8841 | How much, and how little, the framework tells you |
| 4. Break Stop | In `ModelCalls.hangUp`, remove `call.cancel()` and run the tests | “The model kept generating”, although the page would look fine |

Undo all four before you go on.

### Checkpoint (10 min)

Answer in your own words and paste the answers in the chat for review.

1. Which part of your Day 4 code are you glad to lose, and which part would you rather still see?
2. The tests from Day 2 to Day 4 talk to a fake model over HTTP. Why did that make this change much safer than tests with a mocked `LlmClient`?
3. The lost “no thinking” setting and the broken Stop passed every test at first. Only the real model showed them. How would you notice such problems in production?
4. A colleague wants to use Spring AI without reading its defaults. Which two would you show them first?

**Stretch task:** replace the retry in `RequestExtractor` with `entity(SupportRequest.class, spec -> spec.validateSchema())`. List which tests fail, and decide which version you would ship.

## Learning log

Add a row after each session. The last column becomes the input for your Day 20 decision record.

| Day | What surprised me | Still unclear | Would I use this at work? |
| --- | --- | --- | --- |
| 1 |  |  |  |
| 2 |  |  |  |
| 3 |  |  |  |
| 4 |  |  |  |
| 5 |  |  |  |
