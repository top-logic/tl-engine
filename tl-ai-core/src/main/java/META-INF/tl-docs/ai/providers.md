---
description: Read before configuring or changing how agent runs reach language models - the two configuration services LLMProviderService and AgentService, the provider implementations (LLMProvider, Anthropic, OpenAI, Mistral, xAI, Bedrock, Google Vertex AI with VertexProviderConfig, chat completions with OpenAICompatibleProviderConfig for local servers and gateways), the API family that gives Claude its options on anthropic, bedrock and vertex, Claude on Amazon Bedrock (thinking as reasoningContent, effort, top_k and cache TTL in additionalModelRequestFields, catalog-provider-id amazon-bedrock), a provider that accepts only some tool choices (tool-choice), the providers tl-ai-core ships and when a provider without its key is inactive, model references written provider/model (ModelRef, ModelRefFormat) with the provider entry name as prefix and when a model name alone is enough, the default model of a run without one (defaultTarget), the model catalog, model health and failover (ModelAvailability, <failover> with <chains> and <fallbacks>, aiModelHealth, aiModelHealthReset), and migrating a configuration of the former LLMService.
order: 62
---

# Providers and failover

## Two configuration services

An agent run reads its configuration from two services:

| Service (service editor) | Package | Sections |
|---|---|---|
| `LLMProviderService` (*LLM providers*) | `provider/` | `<providers>`, `<model-catalog>`, `<failover>` (including `rate-limit-wait-seconds`): which models exist and how to reach them |
| `AgentService` (*Agents*) | `agent/` | How the agents run: `default-model`, `<agent-overrides>`, `max-turns` (the turn limit of an agent whose override names none, 60 when unset), `chat-entry-point`, `<capacity>`, `approval-timeout-minutes`, `question-timeout-minutes`, `<security-context>`, `<run-observers>`. What a run may cost and what an agent may keep about a person: `<budget>`, `<user-memory>`, `user-preferences`, `max-preferences-length`. What an agent knows about the application: `<environment>` (`<application>`, `<template>`), `<object-ids>`, `<prompt-contributors>`, `<subject-types>`, `<citation-marker-syntaxes>`. Which agents and skills exist: `<agents>`, `<skills>` |

`AgentService` depends on `LLMProviderService`, and its start refuses a default or override model that does not [resolve](#model-references): one no provider exposes, an abbreviated one more than one provider exposes, or one the provider named for it does not expose. Restarting `LLMProviderService` restarts `AgentService`. No run is started while `AgentService` is down. `chat-workers` and `chat-queue` take effect only at an application restart.

The form of *Agents* in the service editor displays the properties in the order an administrator works in, under these labels: *Default model*, *Agent for new chats* (`chat-entry-point`), *Maximum turns* and the two timeouts. Two groups follow (`@PropertyGroup`, see [groups of properties](doc:config-form-controls#groups-of-properties)). The group *Context of the agents* (`AgentService.AgentContextGroup`) holds what every agent learns in addition to its own instructions: *Personal instructions of users* (`user-preferences`), *Memory* (`<user-memory>`), *Instructions for all agents* (`<prompt-contributors>`), *Knowledge per object type* (`<subject-types>`), *Environment* and *Own identifiers* (`<object-ids>`). The group *Agents and skills* (`AgentService.AgentsAndSkillsGroup`) holds *Agents*, *Skills* and *Agent overrides*; it is closed when the form is opened, because these lists are long. The rarely needed properties are in the closed group *Advanced* (`@Advanced`): *Budget*, *Capacity*, `max-preferences-length`, `<security-context>`, `<run-observers>` and `<citation-marker-syntaxes>`, and inside *Memory* the two limits and the three word lists. `<run-observers>` and `<citation-marker-syntaxes>` are displayed only while the application has an implementation to choose, or an entry is stored; the link syntax `LinkMarkers` is always active and is no choice (`@Hidden`). The sections *Capacity*, *Budget*, *Memory*, *Environment* and *Own identifiers* are displayed with the shipped values while the configuration does not set them (`@ItemDefault`).

A save in the service editor stores only the properties that differ from the configuration the modules ship. So a save of one setting does not freeze the other settings, and the agents and skills of a later release still arrive.

A configuration that names the service `com.top_logic.ai.core.provider.LLMService`, which held all of this before, stops the application at the start of `LLMProviderService`, with a message naming the file and where each section it sets belongs; [migrating from `LLMService`](#migrating-from-llmservice) lists where every property went. Code reaches the providers through `LLMProviderService.getInstance()`; `resolveModelAssignment` and `getDefaultModel` are on `AgentService`. `TestAgentServiceRuntime`, `TestAgentServiceApplication`, `TestAgentServicePolicy` and `TestOldLLMServiceConfiguration` pin it.

## The provider system

`LLMProvider` (package `com.top_logic.ai.core.provider`) is a streaming-first interface: every provider streams, there are no blocking request/response calls. Implementations, each with a `...ProviderConfig` that is a `<provider>` of `LLMProviderService`:

- `anthropic/` - the Anthropic Messages API,
- `openai/` - OpenAI, Azure OpenAI and, with `OpenAICompatibleProviderConfig`, every other server that speaks the OpenAI chat-completions protocol at a configurable base URL: a local model server (Ollama, LM Studio, vLLM) or a gateway, with an optional `api-key`,
- `mistral/` - Mistral,
- `xai/` - xAI,
- `bedrock/` - Amazon Bedrock (Converse API), see [Claude on Amazon Bedrock](#claude-on-amazon-bedrock),
- `vertex/` - Google Vertex AI, for Claude (publisher `anthropic`), see [Claude on Google Vertex AI](#claude-on-google-vertex-ai),
- `chatcompletions/` - the chat-completions protocol itself (`ChatCompletionsProvider`), which the OpenAI-compatible, Azure OpenAI and xAI configurations create and Mistral extends.

All use the Java `HttpClient` and msgbuf JSON (`AbstractStreamingProvider`, `SSEReader`, `StreamHandler`). A provider's models are discovered from its endpoint (`ModelDiscoveryHelper`) or listed in its `models` attribute. The model catalog (`<model-catalog/>`) supplies model metadata - context window, output limit, prices - from a bundled copy of models.dev, refreshed from the remote catalog (`catalog-url`) in the background only with `fetch-remote-catalog="true"`; `<model-overrides>` (in the form: "Own model data") add what the catalog does not know. A configuration without the element has the catalog with its default settings (`@ItemDefault`). The resolved metadata is state of the running service, not part of its configuration: `LLMProviderService#catalog()` answers it as an immutable snapshot, each model with its origin (bundled, remote, own data) and the state of the remote load (disabled, loading, loaded, failed). A model without metadata runs with the default limits `ModelCatalogEntry.DEFAULT_CONTEXT_WINDOW` and `DEFAULT_MAX_OUTPUT`, with tool calls and temperature, without reasoning, without a price and without a statement about attachments (`AgentFactory.defaultModelInfo`).

The view *AI models* of the administration (`tl-ai-core/admin/model-catalog.view.xml`, added to `admin/admin.view.xml` by an overlay) is the place that shows and changes the model data: a table of the configured models with the data the running service uses and its source (`aiModelCatalog()`), switchable to every model of the catalog in use (`aiModelCatalogEntries()`, read from the catalog with each call by `LLMProviderService#wholeCatalog()`; for a loaded current catalog the service keeps the compressed answer, about a tenth of the parsed catalog), and the state of the current catalog (`aiModelCatalogStatus()`). "Change model data" opens a configuration form over one `OverrideConfig` (`aiModelDataEntry`: the stored entry, or the limits and capabilities in use without prices and without a statement about attachments) and stores it with `aiModelDataStore`, "Remove own data" calls `aiModelDataRemove` (`ModelDataFunctions`, admin only). Both store the changed `<model-overrides>` through `TLServiceUtils.storeServiceConfiguration` and hand them to the running service with `LLMProviderService#useModelOverrides`, which replaces the catalog snapshot: the change applies without a restart, and the module reports no pending configuration change unless one was pending before. An own entry replaces the limits and the capabilities reasoning, tool call and temperature; what it cannot name (structured output, dates) stays as the catalog entry says (`ModelCatalogEntry.overrideToModelInfo`).

Whether a model takes attachments (images, PDF) is the three-valued `attachment` of an own entry (`OverrideConfig#getAttachment()`, an `AttachmentStatement`). `true` and `false` decide for images and for PDF and drop the input modalities of the catalog, which could say otherwise for one kind. Without the attribute the catalog entry decides, with its modalities; without a catalog entry nothing is known: `ModelInfo.ModelCapabilities#attachment()` is `null`, and the table shows an empty cell. `ModelPerception.support(Modality)` is the one rule that reads this - input modalities first, then the attachment value, `PerceptionSupport.UNKNOWN` for `null` or a model without metadata - and unknown counts as permitted (`PerceptionSupport.permitted()`), so that own data that only names a context window for a local model does not switch its image and PDF input off. The chat asks the same rule before it sends a message with files, see [attachments](doc:ai/chat-ui#attachments).

The configuration form displays `fetch-remote-catalog`, the read-only `catalog-url` and the list "Own model data" in the group "Advanced" of the section "Model catalog". Each provider authenticates its requests through one `CredentialProvider` held by `AbstractStreamingProvider` and used by `ModelDiscoveryHelper`: the configured `<credentials>`, else its `api-key` (a `SecretSource`, usually the name of the secret) in the header of its API, else none. On HTTP 401 the provider calls `invalidate()` and repeats the request once - nothing has been streamed at that point. See [the chapter introduction](doc:ai#configuring-the-llm-providers) for the environment variables and examples.

The catalog looks a model up in the entries of its provider's `catalog-provider-id` under the model name, then under the name with the suffix `@default` - the form in which models.dev lists the models of some providers (`claude-sonnet-5-5@default` on `google-vertex`). An entry under the plain name takes precedence; either way the metadata is stored under the configured model name. A provider without a `catalog-provider-id` (or with an empty one) gets no catalog data.

`ProviderException.Kind` classifies a failure (`ErrorClassifier`): `RATE_LIMITED`, `BILLING`, `OVERLOADED`, `CONTEXT_WINDOW_EXCEEDED`, `AUTHENTICATION` (credentials rejected), `NO_CREDENTIALS` (none available, the provider was not called), `INVALID_REQUEST`, `UNKNOWN`; the chat turns the kind into the message the user reads.

### The API family of a model

Which vendor-specific options a model is given is decided by its **API family** (`LLMProviderConfig#getApiFamily(String)`, constants in `ApiFamilies`), not by the provider that serves it: a provider of one vendor answers its `catalog-provider-id`, `bedrock` answers `anthropic` for a model ID containing `claude`, `vertex` answers `anthropic` for a model of the publisher `anthropic`. Claude therefore gets `thinking_effort`, `top_k` and `cacheTtl` on `anthropic`, `bedrock` and `vertex` alike (`AgentFactory`, `ModelOptions.forTarget`, `EffortLevels`, the provider-specific fields of the agent override).

A provider stamps the thinking blocks it produces with its configured `catalog-provider-id`; `MessageHistorySanitizer` replays a block to a provider of the same ID only, because its signature means nothing elsewhere.

### Restricted tool choice

`LLMProviderConfig#getToolChoices(String)` says which tool choices a provider accepts, all of them by default. A request with another one is restricted before it is sent (`ToolChoice.restrict`): `none` becomes `auto` - the tools stay in the request and the model decides -, `required` fails with `INVALID_REQUEST` without a request. The final turn of a run, which asks for `none`, is therefore sent with `auto` to such a provider. The agent settings (`tool-choice` of an agent override) warn when an agent forces a tool call on a model whose provider does not accept that (`ModelToolChoiceConstraint`). `vertex` takes the accepted tool choices from its attribute `tool-choice`.

### Claude on Amazon Bedrock

`BedrockConverseProviderConfig` reaches the models of Amazon Bedrock through the Converse API (`{base-url}/model/{model}/converse-stream`), directly at `https://bedrock-runtime.{region}.amazonaws.com` or through a gateway. Bedrock has no endpoint that lists models, so the provider lists them in `models`, with their Bedrock model IDs, e.g. `eu.anthropic.claude-opus-5-5` (a cross-region inference profile):

```xml
<provider class="com.top_logic.ai.core.provider.bedrock.BedrockConverseProviderConfig"
	name="bedrock"
	base-url="https://bedrock-runtime.eu-central-1.amazonaws.com"
	models="eu.anthropic.claude-opus-5-5,eu.anthropic.claude-sonnet-5-5"
>
	<api-key name="tl_bedrock_api_key"/>
</provider>
```

A model whose ID contains `claude` is of the API family `anthropic` (`BedrockConverseProviderConfig#isClaude`) and is asked as the Anthropic API asks it (`BedrockConverseRequestBuilder`): the thinking configuration, the effort and `top_k` travel in `additionalModelRequestFields` in the Messages API's spelling (`thinking`, `output_config.effort`, `top_k`), decided by the same rules as on `anthropic` (`AnthropicRequestBuilder#thinkingParams`) - a Claude model that thinks unasked thinks on Bedrock too -, and `cacheTtl` becomes the `ttl` of every `cachePoint`. Another model gets none of these fields.

Bedrock streams Claude's thinking as `reasoningContent` deltas (text and signature); the response carries it as a thinking block, which is sent back in the next request as a `reasoningContent` block (`reasoningText` with text and signature) in front of the text and tool calls of its message. A `redactedContent` is not kept, like a `redacted_thinking` block of the Anthropic API.

The default `catalog-provider-id` is `amazon-bedrock`, under which models.dev lists the Bedrock model IDs, so `eu.anthropic.claude-opus-5-5` gets its catalog data without further configuration. A gateway that exposes other model names sets the ID whose entries list them, or `catalog-provider-id=""` and describes its models in `<model-overrides>`.

### Claude on Google Vertex AI

`VertexProviderConfig` reaches the models of Google Vertex AI, directly or through a gateway, and speaks the dialect of each model's publisher; the publisher `anthropic` (Claude) is supported. An application configures it as a provider of the `LLMProviderService`:

```xml
<provider class="com.top_logic.ai.core.provider.vertex.VertexProviderConfig"
	name="vertex"
	base-url="https://gateway.example.com/v1"
	project="my-project"
	location="eu"
	tool-choice="auto"
	models="claude-sonnet-5-5,claude-opus-5-5,claude-haiku-5-5"
>
	<api-key name="tl_vertex_api_key"/>
</provider>
```

| Attribute | Default | Meaning |
|---|---|---|
| `project` | - (mandatory) | the Google Cloud project |
| `location` | `global` | `global`, a multi-region (`us`, `eu`) or a region (`europe-west4`) |
| `base-url` | - | everything before `/projects/...`, including the API version, e.g. `https://gw.example.com/v1` for a gateway in front of Vertex AI. Without it, it follows from `location` with `/v1`: `https://aiplatform.googleapis.com/v1` for `global`, `https://aiplatform.{location}.rep.googleapis.com/v1` for `us` and `eu`, `https://{location}-aiplatform.googleapis.com/v1` for a region |
| `api-key` / `credentials` | - | the key as `Authorization: Bearer`, or a `CredentialProvider`; a Google sign-in (service account, application default credentials) is not built in |
| `models` | - | the model names |
| `catalog-provider-id` | `google-vertex` | where the catalog looks the models up |
| `anthropic-version` | `vertex-2023-10-16` | the `anthropic_version` in the body of a Claude request |
| `tool-choice` | `auto,required,none` | the tool choices the endpoint accepts, see [restricted tool choice](#restricted-tool-choice) |

A model is called at `{base-url}/projects/{project}/locations/{location}/publishers/{publisher}/models/{model}:streamRawPredict`. For a Claude model the body is the Anthropic Messages body without `model` and with `anthropic_version`; the stream is the Anthropic API's (`VertexAnthropicProvider` extends `AnthropicMessagesProvider`). An error is classified in Anthropic's form (`error.type`) and in Google's (`error.status`, e.g. `RESOURCE_EXHAUSTED` as `RATE_LIMITED`).

The publisher of a model whose name starts with `claude-` is `anthropic`; another model names its publisher in `<model-settings><model name="my-model" publisher="anthropic"/></model-settings>`. A model whose publisher is unknown or not supported refuses the start.

**Name collision with `anthropic`.** The shipped provider `anthropic` exposes the Claude models under the same names - also without its key -, so a `claude-sonnet-5-5` of `vertex` is exposed twice, and `AgentService` refuses an abbreviated reference to it at its start. Name the provider in the [model reference](#model-references): `default-model="vertex/claude-sonnet-5-5"` (or `tl_ai_default_model=vertex/claude-sonnet-5-5`), the same on an agent override and on a `<fallback>`; or replace the shipped list with `<providers config:override="true">`.

## Model references

Every setting that selects a model takes a **model reference** (`ModelRef`, configuration format `ModelRefFormat`): `default-model` of `AgentService` and the variable `tl_ai_default_model` behind it, `model` of an agent override, `model` of a `<fallback>`, the model argument of `aiChat`, and the models of tl-ai-eval (`model` of an arm and of an `<agent-model>`, `judge-model`). A reference is written `provider/model`, e.g. `vertex/claude-opus-5-5`, or only `model`.

- **The provider is the name of a provider entry** - the `name` of a `<provider>` of `LLMProviderService` -, not the vendor. Two entries of the same class with different names are two providers, each with its own endpoint, account and data location:

  ```xml
  <providers>
  	<provider class="com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig"
  		name="anthropic"
  		models="claude-opus-5-5"
  	>
  		<api-key name="tl_anthropic_api_key"/>
  	</provider>
  	<provider class="com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig"
  		name="anthropic-eu"
  		base-url="https://gateway-eu.example.com"
  		models="claude-opus-5-5"
  	>
  		<api-key name="tl_anthropic_eu_api_key"/>
  	</provider>
  </providers>
  ```

  An agent that must run through the gateway names it: `model="anthropic-eu/claude-opus-5-5"`.
- **A model name alone is an abbreviation.** It is valid as long as exactly one provider exposes the model. A model two providers expose must be referenced with its provider: the configuration decides which account pays and where the data goes, so no reference is resolved by configuration order.
- **Model names may contain `/`** (e.g. `meta-llama/llama-4` at an OpenAI-compatible gateway). The part before the first `/` is a provider only if a provider of that name is configured; otherwise the whole value is the model name. `gateway/meta-llama/llama-4` names the provider explicitly.

`LLMProviderService#resolve(ModelRef)` turns a reference into the provider entry and the model name that provider knows; `#refusal(ModelRef)` says why one does not resolve, naming the references that would, e.g. "The model claude-opus-5-5 is offered by several providers. Reference it together with one of them: anthropic/claude-opus-5-5, vertex/claude-opus-5-5." Every configured reference is resolved when its service starts - fallbacks by `LLMProviderService`, the default model and the agent overrides by `AgentService` - and one that does not resolve refuses that start with this message. The service editor shows the same message at the field (`ModelRefConstraint`) and offers each model once for each provider that exposes it, as `provider/model` (`LLMProviderService#getModelReferences()`); a stored model name alone stays as it is and is displayed as the value of the field. An empty default model field displays the model a run uses then, e.g. "First model of the first available provider (currently anthropic/claude-opus-5-5)" (`@ConfiguredModel(firstAvailableIfEmpty = true)`). `TestModelRefResolution`, `TestProviderRouting` and `TestAgentServiceRuntime` pin the rules.

## The shipped providers

`tl-ai-core.conf.config.xml` configures `anthropic`, `openai`, `mistral` and `xai`, in this order, each with its key as the named secret `tl_<provider>_api_key` and its models from the alias `%<PROVIDER>_MODELS%` (variable `tl_<provider>_models`, with a default list of `tl-ai-core.conf.xml`); `default-model` of `AgentService` is the alias `%AI_DEFAULT_MODEL%` (variable `tl_ai_default_model`, empty by default). `fetch-remote-catalog` of the `<model-catalog/>` is the alias `%AI_FETCH_MODEL_CATALOG%` (variable `tl_ai_fetch_model_catalog`, `false` by default). [The chapter introduction](doc:ai#configuring-the-llm-providers) lists the defaults and shows how an application changes them. `TestShippedProviders` pins that every shipped model is in the bundled catalog and can call tools.

A provider is **available** when its credentials can authenticate now (`LLMProviderConfig#isAvailable()`, answered by `CredentialProvider#isAvailable()` from its secret sources, without a request). An unavailable provider is configured and exposes its models - routing, the startup checks and the access policy see them - but it is **inactive**: the chat's model picker leaves its models out (`LLMProviderService#isServable(String)`, asked for each request; a model of several providers is offered while one of them has its key), `AgentLoop` never calls it, failover passes over it without a mark, and a run left with no model of an available provider ends with a provider error of the kind `NO_CREDENTIALS` - distinct from `AUTHENTICATION`, a key the provider rejected - whose message is a resource key naming the secret to provide (`LLMProviderService#unavailableReason(ModelRef)`, or `#noProviderAvailable()` for a model several providers expose), shown in the user's language. `NO_CREDENTIALS` sets no health mark. A run assigned no model while no provider is available fails before it starts, with a `TopLogicException` naming the missing secrets (`AgentService#defaultTarget()`). Availability is asked for each run, so a key provided later serves the next run without a restart.

A run that is assigned no model - no `default-model` (an empty one counts as none) and no model in its agent's override - takes `LLMProviderService#defaultTarget()`: the first model of the first available provider, in configuration order (`AgentService#defaultTarget()`). The startup check of `AgentService` therefore has nothing to refuse for an empty default model.

## Model health and failover

A model that could not answer is remembered (package `provider/health/`), and a configured chain says where a run goes instead. The two are useful separately: `ModelAvailability` is always on and writes marks the monitor reads; the `<failover>` chain is **empty** by default, and a run whose model has no chain behaves as without failover - one model, the loop's own retries, then failure.

The loop's own retries ask a rate-limited or overloaded model `maxRetries` times (`AgentParams`, `max-retries` of an agent override, default 3) with doubling pauses, never sooner than the provider's `Retry-After`. A **rate-limited** run with no fallback ahead - every rate-limited run without a chain - keeps asking for up to `rate-limit-wait-seconds` (default 180), because what holds the model is usually another request of the same key. A plain server error (500, 503) counts as overloaded and is not waited out that long.

### Marks

`ModelAvailability.causeOf` maps the `ProviderException.Kind` the providers produce:

| Kind | Cause | Effect | Lifetime |
|---|---|---|---|
| `BILLING`, `AUTHENTICATION` | `QUOTA` | the model is not called | `quota-ttl-seconds`, default 1 day |
| `RATE_LIMITED`, `OVERLOADED` | `CAPACITY` | the model is not called | `capacity-ttl-seconds`, default 30 s |
| `UNKNOWN` | `TRANSIENT` | the model keeps one attempt per turn | `transient-ttl-seconds`, default 5 min |
| `INVALID_REQUEST`, `CONTEXT_WINDOW_EXCEEDED` | none | nothing is marked | - |
| `NO_CREDENTIALS` | none | nothing is marked; the provider was not called | - |

A malformed request would fail on the next model too, and a context overflow is answered by compaction, so neither marks a model; both are rethrown, and a run with a chain fails on them like one without. **A weaker cause never replaces a stronger mark that still holds** (`TRANSIENT < CAPACITY < QUOTA`, the order of `HealthCause`); equal causes replace, refreshing the lifetime. The single attempt a `TRANSIENT` mark leaves is per turn and claimed atomically. `0` as a lifetime means "until an administrator resets it". `ModelAvailability` is a component of `LLMProviderService` (`LLMProviderService.modelHealth()`), keyed by the model names that service routes and taking its `Clock` from its caller; restarting `LLMProviderService` clears every mark.

### The chain

```xml
<failover quota-ttl-seconds="86400" capacity-ttl-seconds="30" transient-ttl-seconds="300" rate-limit-wait-seconds="180">
	<chains>
		<model name="claude-sonnet-4-6">
			<fallbacks>
				<fallback model="gpt-5.5"/>
				<fallback model="bedrock/claude-sonnet-4-6"/>
			</fallbacks>
		</model>
	</chains>
</failover>
```

- A chain is keyed by the model **name**, whichever provider serves it: the agents that ask for the same model want the same way out.
- A `<fallback>` is a [model reference](#model-references) and may name its provider, which a model exposed by two providers needs, and which makes the same model served by two accounts or two vendors a fallback for itself.
- A fallback that cannot be routed **refuses the start**, like every other model reference; otherwise it would be found out on the day the primary is down.
- An entry repeating one already in the chain is dropped when the chain is built; the same model on another provider is no repeat.

The configuration form of the React UI displays `<chains>` as the list "Fallback models": one open entry for each model (`@OpenEntries`), with the model and its fallback models as two fields. The fallback models are one field that holds several references in order (`ConfiguredModelControlProvider.createStructureControl`), the file keeps one `<fallback>` for each. Every field that names a model carries `@ConfiguredModel`: the form offers the models of the providers (in the form of `LLMProviderService` those of the providers under edit, elsewhere those of the running service) and accepts a name that is not offered. A field holding a model reference is offered `provider/model` for each provider and model, a field holding the name of a model (the model of a chain, the model of own model data) the model names without provider. The four times are in the group "Advanced" (`@Advanced`).

### What the run does

`AgentLoop.callRouted` wraps the retry-and-compact stack: before each attempt it asks `ModelAvailability` whether the chain's current entry may be called, after a failure it reports it and moves one entry on. A chain of one calls the provider directly. **A switch lasts for the rest of the run**, not for the turn, because every provider caches by prefix; the next run starts at the configured model and is routed by the marks then in force. For the target, `LLMProviderService.buildProvider(ModelRef)` builds the provider, `maxOutputTokens` and `contextWindowTokens` become the lower of the run's and the target's, and `ModelOptions.forTarget` rebuilds the sampling options (`thinking_effort` does not reach an OpenAI model, `reasoning_effort` not an Anthropic one, a model without temperature gets none). Tool schemas and the response format travel unchanged - the target's request builder renders them. The conversation memory's budget is not changed: a run that fails over to a smaller context window relies on the reactive compaction of `callProviderWithReactiveCompaction`.

| Where | What an operator sees |
|---|---|
| `AgentEvent.ModelSwitched` | `fromModel`, `toModel` - each a model reference `provider/model` -, and a `reason` naming every model skipped and why |
| the transcript | a `Part.SystemEventType.MODEL_CHANGED` part `from -> to: reason`, worded like the chat's notice |
| `AgentExecution.model` / `.provider`, `RunInfo.model()` | corrected to the model that answered |
| the chat | a quiet notice line above the answer |
| the log | one WARN per model passed over, one INFO per switch |
| a run that ran out of chain | a `ProviderError` with the kind of the last model called and a message naming every model and reason |

`aiModelHealth()` returns every mark that still holds, newest first, one map per model with `model`, `cause`, `kind`, `terminal`, `detail`, `markedAt` and `expiresAt` (absent for a mark held until reset); it needs no permission. `aiModelHealthReset("gpt-5.5")` drops one mark, `aiModelHealthReset(null)` all - administrators only; it is the way out of a sticky `QUOTA` mark after a key or budget was fixed outside the application. `TestModelAvailability` pins the lifetimes against an injected clock, `TestModelOptions` the rebuilt options, and `TestModelFailover` the switch on a real `LLMProviderService` with scripted providers, including that a configuration without a chain behaves as without failover.

## Migrating from `LLMService`

Early releases of `tl-ai` configured everything an agent run reads on one service, `com.top_logic.ai.core.provider.LLMService`. The engine has no alias for a renamed service, so a configuration that still names it is read only to be refused: `LLMProviderService` and with it the application do not start, with a message naming the file and, for every section the file sets, where it belongs now (`LLMService.refusal`). A file that sets nothing (only empty elements such as `<model-catalog/>`) is not refused but read by nobody: delete it. An application that lists the module key in `ModuleSystem` renames `com.top_logic.ai.core.provider.LLMService$Module` to `com.top_logic.ai.core.provider.LLMProviderService$Module`.

| `LLMService` | now |
|---|---|
| `<providers>`, `<model-catalog>` (`catalog-url`, `<model-overrides>`), `<failover>` | the same sections of `LLMProviderService` |
| `<model-catalog><llm-configuration>` | nowhere - the resolved metadata is state of the running service (`LLMProviderService#catalog()`); a file that still contains it fails at startup |
| `<agent-execution default-model / chat-entry-point>` | `AgentService` `default-model`, `chat-entry-point` |
| `<agent-execution><agent-overrides>` | `AgentService` `<agent-overrides>`, entries unchanged |
| `<run-limits chat-workers / chat-queue / concurrent-runs-per-account>` | `AgentService` `<capacity ...>` |
| `<security-context>` | `AgentService` `<security-context>` |
| `<environment><application>`, `<environment><template>`, `<object-ids>`, `<prompt-contributors>` | the same sections of `AgentService` |
| `<run-limits token-budget / budget-window-hours>`, `<run-limits><role-budgets>` | `AgentService` `<budget ...>`; a `<role-budget>` without `tokens` and `money` is refused, write `tokens="0"` for an unlimited token budget |
| `<user-memory>` | `AgentService` `<user-memory>` |
| `<environment user-preferences / max-preferences-length>` | `AgentService` `user-preferences`, `max-preferences-length` |

Write one file per service, named as the service editor names it (`WEB-INF/autoconf/<service class>.config.xml`) and **without** `config:override`: every map of the two services is keyed and merges by key, so the application's file adds to what `tl-ai-core` ships. Name a provider's key as a secret (`<api-key name="tl_anthropic_api_key"/>`); `tl-ai-core` defines no alias for a key ([migration](doc:credentials/migration#aliases-referencing-a-key)).

| Java API of `LLMService` | now |
|---|---|
| `LLMService`, `LLMService.Module`, `LLMService.getInstance()` | `LLMProviderService`, its `Module` and `getInstance()` (`getModel`, `getConfiguredModelNames`, `modelHealth`; `buildProvider`, `failoverChain` and `getProviderId` of a model reference take a [`ModelRef`](#model-references)) |
| `resolveModelAssignment(agent)`, `resolveModel(agent)`, `getDefaultModel()` | the same methods of `AgentService.getInstance()`; the assignment and the default model are a `ModelRef` |
| `getEntryPointAgentName()` | `AgentService.chatEntryPoint()` |
| `promptContributors()` | `AgentService.promptContributors()` |
| `LLMService.AgentOverride`, `LLMService.AllAgentNameOptions` | `AgentService.AgentOverride`, `AgentService.AllAgentNameOptions` |
| `RunLimitsConfig` | `CapacityConfig` and `BudgetConfig`; `RunLimitsConfig` is their union, for `RunLimitSettings.override` in tests |
| `AgentParams.DEFAULT_MAX_TURNS` as the run's limit | `AgentService.maxTurns()`, whose default the constant is |
