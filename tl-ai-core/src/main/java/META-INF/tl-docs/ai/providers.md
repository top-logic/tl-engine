---
description: Read before configuring or changing how agent runs reach language models - the four configuration services LLMProviderService, AgentRuntimeService, AgentApplicationService and AgentPolicyService, the provider implementations (LLMProvider, Anthropic, OpenAI, Mistral, xAI, Bedrock, Google Vertex AI with VertexProviderConfig, chat completions, local), adding a provider from the model catalog (ProviderOptions, CatalogApi, CatalogProviderTemplate, the prefilled API key entry of the authentication and models), the models of a provider with an empty models list (discovered chat models, ModelDiscoveryHelper), the API family that gives Claude its options on anthropic, bedrock and vertex, Claude on Amazon Bedrock (thinking as reasoningContent, effort, top_k and cache TTL in additionalModelRequestFields, catalog-provider-id amazon-bedrock), the output limit of a request and the context window of a model (OutputLimit, LLMProvider requiresOutputLimit, which protocols send no limit, max-output and context-window in <model-overrides> left unset or for a model the catalog does not list, FINISH_MAX_TOKENS and FINISH_CONTEXT_WINDOW), a provider that accepts only some tool choices (tool-choice), how the tools of skills get into the requests (tool-loading deferred, upfront or append, ToolLoading, defer_loading, an Anthropic-compatible server without deferred tools), how a PDF reaches the model (pdf-input file or convert, pdf-max-pages, PdfInput, the page-by-page conversion into text and images for a Chat Completions provider, PDF support of a model in ModelPerception), how the model learns the file names of attached PDFs and images (AttachmentNames, the line `Attachment "<name>":`) and the document names in a request to Amazon Bedrock, the providers tl-ai-core ships and when a provider without its key is inactive, model references written provider/model (ModelRef, ModelRefFormat) with the provider entry name as prefix and when a model name alone is enough, the default model of a run without one (defaultTarget), the model catalog (the bundled copy of models.dev, the metadata of a model per provider with getModel(ModelRef), getCatalogEntry(ModelRef) and aiModelCatalog, model-overrides, the reasoning options of a model with ReasoningOptions, reasoning-levels, reasoning-switch, reasoning-min-budget and reasoning-max-budget, the reasoning effort of a request with ReasoningEffort and ReasoningSetting, switching the reasoning off in Chat Completions with reasoning-off-parameters, the update an administrator stores in the database with aiModelCatalogUpdate or removes with aiModelCatalogReset, ModelCatalogStore, CatalogStatus), model health and failover (ModelAvailability, <failover> with <chains> and <fallbacks>, aiModelHealth, aiModelHealthReset), and migrating a configuration of the former LLMService.
order: 62
---

# Providers and failover

## Four configuration services

An agent run reads its configuration from four services, cut by who sets them, so that saving one in the service editor (which writes a snapshot of its whole configuration) and restarting it touches only what its owner tunes:

| Service (service editor) | Package | Sections | Set by |
|---|---|---|---|
| `LLMProviderService` (*LLM providers*) | `provider/` | `<providers>`, `<model-catalog>`, `<failover>` (including `rate-limit-wait-seconds`) - which models exist and how to reach them | operations |
| `AgentRuntimeService` (*Agent runtime*) | `agent/` | `default-model`, `<agent-overrides>`, `max-turns` (the turn limit of an agent whose override names none, 60 when unset), `chat-entry-point`, `<capacity>`, `<security-context>`, `<run-observers>` | operations, development |
| `AgentApplicationService` (*Agent application knowledge*) | `agent/` | `<environment>` (`<application>`, `<template>`), `<object-ids>`, `<prompt-contributors>` - development material, kept in the application's source | development |
| `AgentPolicyService` (*Agent policy*) | `agent/` | `<budget>`, `<user-memory>`, `user-preferences`, `max-preferences-length` - what a run may cost and what an agent may keep about a person | administration |

`AgentRuntimeService` depends on `LLMProviderService`, and its start refuses a default or override model that does not [resolve](#model-references): one no provider exposes, an abbreviated one more than one provider exposes, or one the provider named for it does not expose. Restarting `LLMProviderService` restarts `AgentRuntimeService`; restarting any of the other three touches nothing else. `chat-workers` and `chat-queue` take effect only at an application restart.

A configuration that names the service `com.top_logic.ai.core.provider.LLMService`, which these four services split up, stops the application at the start of `LLMProviderService`, with a message naming the file and where each section it sets belongs; [migrating from `LLMService`](#migrating-from-llmservice) lists where every property went. Code reaches the providers through `LLMProviderService.getInstance()`; `resolveModelAssignment` and `getDefaultModel` are on `AgentRuntimeService`. `TestAgentRuntimeService`, `TestAgentApplicationService`, `TestAgentPolicyService` and `TestOldLLMServiceConfiguration` pin it.

## The provider system

`LLMProvider` (package `com.top_logic.ai.core.provider`) is a streaming-first interface: every provider streams, there are no blocking request/response calls. Implementations, each with a `...ProviderConfig` that is a `<provider>` of `LLMProviderService`:

- `anthropic/` - the Anthropic Messages API,
- `openai/` - the OpenAI Responses API (`ResponsesProviderConfig`, e.g. OpenAI and xAI), the OpenAI Chat Completions API (`ChatCompletionsProviderConfig`, for every server offering it: gateways, other providers, local models) and Azure OpenAI (`AzureOpenAIProviderConfig`),
- `mistral/` - Mistral, the Chat Completions API with the deviations of Mistral,
- `bedrock/` - Amazon Bedrock (Converse API), see [Claude on Amazon Bedrock](#claude-on-amazon-bedrock),
- `vertex/` - Google Vertex AI, for Claude (publisher `anthropic`), see [Claude on Google Vertex AI](#claude-on-google-vertex-ai),
- `chatcompletions/` - the client of the Chat Completions API, which the Chat Completions, Azure OpenAI and Mistral providers use.

The configurations share their properties (authentication, timeouts, model list) and their code through `AbstractLLMProviderConfig`; a class adds only what its API needs.

All use the Java `HttpClient` and msgbuf JSON (`AbstractStreamingProvider`, `SSEReader`, `StreamHandler`).

The `base-url` of the OpenAI-style classes (`ChatCompletionsProviderConfig`, `ResponsesProviderConfig`, `MistralProviderConfig`) is the root of the API including its version, as the catalog and the OpenAI SDKs give it: `https://api.openai.com/v1`, `https://inference.hetzner.com/v1`, `https://open.bigmodel.cn/api/paas/v4`, `https://api.upstage.ai/v1/solar`. The class appends only the path of the operation: `/chat/completions`, `/responses`, and `/models` for the discovery. A `base-url` with a path is used as given (trailing slashes left out); one without path, e.g. `https://api.openai.com`, gets `/v1` (`ModelDiscoveryHelper#apiRoot(String)`). A gateway route in front of such an API therefore ends with the version, e.g. `https://gw.example.com/openai/v1`. `AnthropicProviderConfig` and `AzureOpenAIProviderConfig` keep the URL of the server without version (a trailing `/v1` is ignored) and append their versioned paths (`/v1/messages`, `/openai/deployments/{model}/chat/completions`); Bedrock and Vertex AI are described below. A provider offers the models listed in its `models` attribute, in that order; with an empty list it offers the models its endpoint lists (`LLMProviderConfig#discoverModels()`, `ModelDiscoveryHelper`), without those the catalog knows as models of another kind than chat for its `catalog-provider-id` (embedding, image, speech); a model the catalog does not know, e.g. one of a local server, is offered (`LLMProviderService#getModelsOf(String)`). The endpoint is asked only while the provider is available, within 5 s for the connection and 10 s for the answer, and every answer, also the empty one of an endpoint that cannot be reached, is kept for 5 minutes, so a failing endpoint is asked and logged once in that time. Azure OpenAI, Bedrock and Vertex AI list no models: with an empty list they offer none. `LLMProviderService#getModelNames()` is the union of all offered models (the chat's model picker, `aiModels()`), `getConfiguredModelNames()` only the listed ones; while a provider offers discovered models, the check of the access policy for unknown model names is skipped (`AiToolAccessService.knownNames`). The model catalog (`<model-catalog/>`) supplies model metadata - context window, output limit, prices, see [the model catalog](#the-model-catalog). Each provider takes its authentication as one list `<authentication>` (`AuthenticationConfig`, instantiated by `AbstractLLMProviderConfig` through `LLMProviderConfig.createAuthentication` and `Authentications.create`, see [the authentication list](doc:credentials/credential-providers#the-authentication-list)): an `<api-key>` entry is sent in the header of its API, every other entry in its own header, a `<client-tls>` entry secures the connection; an empty list sends no credentials. The credentials of all entries form one `CredentialProvider` held by `AbstractStreamingProvider` and used by `ModelDiscoveryHelper`, the client TLS configures their HTTP client. On HTTP 401 the provider calls `invalidate()` and repeats the request once - nothing has been streamed at that point. See [the chapter introduction](doc:ai#configuring-the-llm-providers) for the environment variables and examples.

The catalog looks a model up in the entries of its provider's `catalog-provider-id` under the model name, then under the name with the suffix `@default` - the form in which models.dev lists the models of some providers (`claude-sonnet-5-5@default` on `google-vertex`). An entry under the plain name takes precedence; either way the metadata is stored under the configured model name. A provider without a `catalog-provider-id` (or with an empty one) gets no catalog data.

### Adding a provider

In the service editor, the "+" of `<providers>` offers the providers of the [model catalog](#the-model-catalog) that a provider class serves, labelled with their names, and for every provider class a provider configured from scratch ("Custom provider: OpenAI Chat Completions"); options whose name is already a provider are left out (`ProviderOptions`, `@Options` of `LLMProviderService.Config#getProviders()`). A provider class declares the API interfaces it serves with `@CatalogApi(npm = ...)`, the `npm` value of a catalog provider (`CatalogProvider`):

| Class | API interfaces |
|--|--|
| `ChatCompletionsProviderConfig` | `@ai-sdk/openai-compatible` |
| `ResponsesProviderConfig` | `@ai-sdk/openai` (without base URL in the catalog: `https://api.openai.com/v1`), `@ai-sdk/xai` (`https://api.x.ai/v1`) |
| `AnthropicProviderConfig` | `@ai-sdk/anthropic` |
| `MistralProviderConfig` | `@ai-sdk/mistral` |
| `AzureOpenAIProviderConfig` | `@ai-sdk/azure` |
| `BedrockConverseProviderConfig` | `@ai-sdk/amazon-bedrock` |
| `VertexProviderConfig` | `@ai-sdk/google-vertex/anthropic` |

A catalog provider is offered with the first class that serves it and knows its address (`CatalogProviderTemplate.of`): the catalog's `api`, stored unchanged as `base-url`, else the `url` the class declares for the interface, else none where the class needs no base URL (a default, or derived from the location). A catalog provider that has no `api` for a class with a mandatory `base-url` (Azure, Bedrock) is not offered: it is added as a custom provider.

Picking a catalog provider creates its entry prefilled (`CatalogProviderTemplate#create()`): `name` and `catalog-provider-id` are the catalog ID, `base-url` the address, `authentication` one `<api-key>` entry with the named secret `<secret name="tl_<ID>_api_key"/>` (the ID in lower case, other characters than letters and digits as `_`; only where the catalog names a variable `*_API_KEY`), the form of the [shipped providers](#the-shipped-providers). `models` are the models the endpoint lists when asked without credentials, without the ones the catalog knows as models of another kind than chat; where the endpoint does not answer (it needs the key, or cannot be reached), the chat models of the catalog, without the suffix `@default`. The list stays editable text; an empty list offers the discovered models at runtime, see above. The editor decides which options to show from `OptionMapping#previewSelection(Object)`, which leaves the request out. `TestProviderOptions` pins the options, the prefill and the models at runtime.

### The model catalog

The metadata of a model comes from three sources:

1. an entry of `<model-overrides>` in the `<model-catalog>` of the service configuration, see [overrides](#model-overrides),
2. the updated catalog, if an administrator has updated one,
3. the copy of the [models.dev](https://models.dev) catalog bundled with the release (`ModelsDevFetcher#loadSnapshot`).

What an override states wins. Everything else comes from the updated catalog, or from the bundled copy for a model the updated catalog does not list.

**The metadata belongs to a model at a provider.** Two providers can serve a model of the same name with different limits, prices and reasoning options. `LLMProviderService#getModel(ModelRef)` and `#getCatalogEntry(ModelRef)` answer what the catalog says about the model at the provider of the reference, and `null` for a reference that does not [resolve](#model-references). They never answer with the data of another provider: a model of a provider without `catalog-provider-id` has the metadata of its override, or none. `#getModel(String)` and `#getCatalogEntry(String)` take a model name alone. They answer the entry of the first provider, in configuration order, that offers the model and whose catalog lists it. Code that knows the provider passes the `ModelRef`. `aiModelCatalog()` has one row per provider and model.

No request leaves the application for the catalog on its own: the bundled copy applies until an administrator updates the catalog - *Update catalog* in the view *AI models* of the administration, the TL-Script function `aiModelCatalogUpdate()`, `LLMProviderService#updateCatalog()`. The update downloads the catalog from `catalog-url` (`https://models.dev/api.json` by default, about 7 MB, within at most a minute), which the operation of the installation must allow at that moment, checks it and only then stores it in the global properties of the database (`DBProperties`): one property per provider of the catalog under the key `tl.ai.model-catalog.provider.<provider ID>` and the property `tl.ai.model-catalog` telling when and from where the catalog was downloaded (`ModelCatalogStore`). A download that fails changes nothing and reports why. The service applies the updated catalog at once, and at every later start reads it from the database, for the providers it then has configured. *Use bundled catalog* (`aiModelCatalogReset()`, `LLMProviderService#resetCatalog()`) removes the stored catalog, so that the bundled copy applies again. Both are reserved to administrators. In a cluster, the other nodes apply a stored or removed catalog from the next start of their `LLMProviderService`.

The resolved metadata is state of the running service, not part of its configuration: `LLMProviderService#catalog()` answers it as an immutable snapshot, each model with its origin (`ResolvedModel.Origin`: bundled, updated catalog, override), and `catalogStatus()` (TL-Script `aiModelCatalogStatus()`) tells which catalog applies (`CatalogStatus.Source`), when it was downloaded and from where.

`ProviderException.Kind` classifies a failure (`ErrorClassifier`): `RATE_LIMITED`, `BILLING`, `USAGE_LIMIT` (the usage limit of the account is exhausted), `OVERLOADED`, `CONTEXT_WINDOW_EXCEEDED`, `AUTHENTICATION` (credentials rejected), `NO_CREDENTIALS` (none available, the provider was not called), `INVALID_REQUEST`, `UNKNOWN`; the chat turns the kind into the message the user reads.

`USAGE_LIMIT` is a spend limit or quota over a longer period, not a rate limit: every call fails until the limit is renewed or raised at the provider, so the loop does not ask again, and the message for the user (`ProviderException#errorKey()`) says so, with the time of the renewal if the provider names it (`#limitEnd()`). The adapters recognise it by the code or type of the error, and by the words of the provider only where it sends nothing else:

| Provider | Recognised by |
|---|---|
| Anthropic, Claude on Vertex | `error.details.error_code` `enforced_spend_limit_reached`; for a limit the organization set itself the start of the message, *You have reached your specified API usage limits*. The end of the limit is read from the message |
| *OpenAI* protocols (Responses, Chat Completions, Azure) | `error.code` or `error.type`: `organization_spend_limit_exceeded`, `project_spend_limit_exceeded`, `api_key_spend_limit_exceeded`, `organization_usage_limit_exceeded`, `insufficient_quota` (`credit_balance_exhausted` is `BILLING`) |
| Mistral | in addition the types `billing_spend_limit_*`, `billing_customer_monthly_spending_limit_reached` and `billing_api_budget_exhausted` |
| Bedrock | a `ThrottlingException` whose message names the *tokens per day* |

A failed call writes one line to the application log, see [logging](doc:ai/logging#levels).

#### Reasoning options

`ModelCapabilities#reasoningOptions()` (`ReasoningOptions`) says how the reasoning of a model can be controlled at its provider, as the catalog states it in `reasoning_options`:

| Component | Meaning | `reasoning_options` |
|--|--|--|
| `levels()` | the effort levels, spelled as the provider expects them, e.g. `none`, `low`, `xhigh`, `default` | `effort` with `values` |
| `toggle()` | the reasoning can be switched on and off | `toggle` |
| `budget()` | the model takes a number of tokens as budget (`TokenBudget`), each bound `null` where the catalog names none | `budget_tokens` with `min` and `max` |

A model can offer several of them. `ReasoningOptions.NONE` means that the reasoning cannot be controlled, `null` that the options are not known. An option of a type the engine does not know is left out. The view *AI models* and `aiModelCatalog()` show the options.

#### Reasoning effort

An agent states its wish with `reasoning-effort` in the agent overrides, whichever provider serves its model:

```xml
<agent name="TL_SingleAgent" model="claude-opus-5-5" reasoning-effort="high"/>
```

A call of `aiChat` states its wish with the argument `reasoningEffort` ([`aiChat`](doc:ai/script-and-scheduled-runs#aichat-one-exchange-with-a-model)):

```
aiChat(["Is this message a complaint? Answer only with yes or no.", $text], reasoningEffort: "none")
```

In the chat, the user can choose another effort for the next turns. Without a wish, the request does not mention the reasoning, and the model decides. The picker offers this as *Default*, followed by the efforts of the model (`LLMProviderService#getSelectableEfforts`): its levels, or `low`, `medium`, `high` and `max` for a Claude model with a token budget, and `none` if it is a level or the reasoning can be switched off. What a request to the provider cannot express is not offered (`LLMProviderConfig#expressibleReasoning`): for a model with a switch, `none` is missing with OpenAI Responses, with GLM on Bedrock, and with Chat Completions as long as the [fields for it](#switching-the-reasoning-off-in-chat-completions) are not known. For a model whose reasoning cannot be controlled, there is no picker. A choice the selected model does not offer goes back to the default.

How much a model reasons is wished on a scale that is the same for every model (`ReasoningEffort`): `none`, `minimal`, `low`, `medium`, `high`, `xhigh`, `max`. A value outside the scale is a configuration error at an agent and an error of the call in `aiChat`; a chat client that sends one is treated as having chosen nothing. `ReasoningSetting#forModel` decides what the wish means for a model by its reasoning options. A wish never makes a request fail, and the log says when a model does not get exactly what is wished.

| The model offers | `none` | another wish |
|--|--|--|
| effort levels | the level `none`, else the switch if there is one, else the least level; also the least level if the request cannot express the switch | the nearest level, of two equally near ones the lower, never `none` |
| only a switch | switched off | nothing is sent, the model decides |
| a token budget | the switch if there is one, else the least budget; also the least budget if the request cannot express the switch | a share of the output limit of the request: 10 % for `minimal`, 25 % for `low`, 50 % for `medium`, 75 % for `high`, 90 % for `xhigh`, all for `max`, within the bounds of the model and below the limit |
| nothing, or the options are not known | nothing is sent | nothing is sent |

Levels outside the scale, such as `default`, are not used. The result is the model option `ProviderRequest#REASONING` of the request; a request without it leaves the reasoning to the model. A switch to a [fallback model](#the-chain) resolves the wish again (`ModelOptions#forTarget`).

Each protocol expresses the result in its own way:

| Protocol | Level | Switched off | Budget |
|--|--|--|--|
| Chat Completions | `reasoning_effort` | the [fields of the vendor](#switching-the-reasoning-off-in-chat-completions), else the least level | not sent |
| OpenAI Responses | `reasoning.effort` | the least level | not sent |
| Claude on every provider | `thinking` of type `adaptive` and `output_config.effort`; before version 4.6 `thinking` of type `enabled` with a budget, on Opus 4.5 with the effort beside it | `thinking` of type `disabled` | `thinking` of type `enabled` with `budget_tokens`, at least 1024 |
| Bedrock Converse, Nova 2 | `reasoningConfig` with `maxReasoningEffort` | `reasoningConfig` of type `disabled` | not sent |
| Bedrock Converse, GLM 5.3 and 5.4 | `reasoning_effort` | the least level | not sent |
| Bedrock Converse, other models | not sent | not sent | not sent |

Where a request cannot express the switch, `ReasoningSetting#withoutSwitch` decides what applies instead (`Off#otherwise`), and the log names the level used. What cannot be sent is left out and logged once. Some models refuse other settings while they reason, which are then left out too:

- Claude takes no `temperature`, `top_p` and `top_k` when the wish switches the thinking on. A Claude model that thinks unasked gets them as configured.
- Claude takes no thinking budget with an output limit up to the least budget, nor with a forced tool call. The request is then sent without the budget.
- Nova 2 takes no output limit, `temperature` and `top_p` with the level `high`.

#### Switching the reasoning off in Chat Completions

The Chat Completions API has no common field to switch the reasoning of a model off. `reasoning-off-parameters` states the fields as a JSON object, which is added to the request body. It can be set on a provider that speaks Chat Completions (`ChatCompletionsProviderConfig`, `AzureOpenAIProviderConfig`, `MistralProviderConfig`) and on an entry of `<model-overrides>`, which wins:

```xml
<model name="my-local-model"
	reasoning-off-parameters='{"chat_template_kwargs": {"enable_thinking": false}}'
/>
```

An entry of `<model-overrides>` with this property says that the reasoning of the model can be switched off: it needs no `reasoning-switch="true"`. If it states no other reasoning option, the levels and the budget of the catalog stay.

A value that is no JSON object, or that contains a field the engine writes itself (`model`, `messages`, `max_tokens`, `reasoning_effort` and so on), is a configuration error. Without the property, the fields the vendor documents apply, by the `catalog-provider-id` of the provider (`ReasoningOffParameters`):

| `catalog-provider-id` | Fields |
|--|--|
| `zai`, `zhipuai`, `deepseek`, `moonshotai`, `moonshotai-cn` | `{"thinking": {"type": "disabled"}}` |
| `alibaba`, `alibaba-cn` | `{"enable_thinking": false}` |
| `openrouter` | `{"reasoning": {"effort": "none"}}` |

For another provider, the wish `none` of an agent becomes the least level of the model until the property is configured; on a model with only a switch it is not sent. The chat does not offer `none` until then, unless it is a level of the model.

#### Reasoning tokens

`TokenUsage#thinkingTokens` is a share of `outputTokens`. Chat Completions reports it as `completion_tokens_details.reasoning_tokens`. Where a provider counts the reasoning beside `completion_tokens`, which its `total_tokens` shows, it is added to the output tokens.

#### Model overrides

An entry of `<model-overrides>` describes a model the catalog does not list, or corrects what the catalog says:

```xml
<model-overrides>
	<model name="my-local-model"
		context-window="32000"
		reasoning-levels="none, low, high"
	/>
</model-overrides>
```

The entry is found by the model name and applies at every provider that serves the model. What it does not state is taken from the catalog entry of the respective provider. For a model without catalog entry, `tool-call` and `temperature` are then `true` and `reasoning` is `false`.

- `reasoning-levels`, `reasoning-switch`, `reasoning-min-budget` and `reasoning-max-budget` state the reasoning options. An entry with one of them replaces all reasoning options of the catalog. `reasoning-switch="false"` alone says that the reasoning cannot be controlled.
- `reasoning-off-parameters` states how the reasoning is [switched off in Chat Completions](#switching-the-reasoning-off-in-chat-completions) and implies `reasoning-switch="true"`, unless the entry says `reasoning-switch="false"`. Alone, it keeps the other reasoning options of the catalog.
- An entry with reasoning options or `reasoning-off-parameters` describes a reasoning model, unless it says `reasoning="false"`.
- An entry with `input-price` or `output-price` replaces all prices of the catalog.
- For `context-window` and `max-output` see [output limit and context window](#output-limit-and-context-window).

### The API family of a model

Which vendor-specific options a model is given is decided by its **API family** (`LLMProviderConfig#getApiFamily(String)`, constants in `ApiFamilies`), not by the provider that serves it: a provider of one vendor answers its `catalog-provider-id`, `bedrock` answers `anthropic` for a model ID containing `claude`, `vertex` answers `anthropic` for a model of the publisher `anthropic`. Claude therefore gets `top_k` and `cacheTtl` on `anthropic`, `bedrock` and `vertex` alike (`AgentFactory`, `ModelOptions.forTarget`, the provider-specific fields of the agent override).

A provider stamps the thinking blocks it produces with its configured `catalog-provider-id`; `MessageHistorySanitizer` replays a block to a provider of the same ID only, because its signature means nothing elsewhere.

Anthropic also binds the signature to everything the request contained before the block: the system prompt, the tools, all earlier messages and their thinking. `AgentLoop` therefore stamps the thinking of each answer with the `PrefixFingerprint` of its request (`ThinkingContent#prefixFingerprint`, stored in the conversation log), and `MessageHistorySanitizer` gives a model of the family `anthropic` the thinking of an answer only where the fingerprint is the same. Thinking behind a changed tool list, system prompt or message is left out, and the conversation continues without it; the thinking of answers given since is kept. The log names the messages (`THINKING_LEFT_OUT`, see [logging](doc:ai/logging)). Loading a skill changes none of this, see [tool loading](#tool-loading), and neither does a new day, another model or an edited agent prompt, because [the system prompt is fixed for a conversation](doc:ai/environment#the-prompt-is-fixed-for-a-conversation).

### Output limit and context window

The output limit of a request - the most tokens the model may answer with, its thinking included - is decided by `OutputLimit.of`, the one rule `AgentFactory` (for an agent) and `aiChat` share, when `AgentLoop` builds the request:

1. an explicit limit - `max-tokens` of the agent, or the argument `maxTokens` of `aiChat` - capped at the output limit of the model where the catalog knows one,
2. else the output limit of the model in the catalog,
3. else none (`OutputLimit.NONE`): the engine invents no number that would silently cut answers off.

A request without limit is sent without the field where the protocol allows it - chat completions (neither `max_tokens` nor `max_completion_tokens`), OpenAI Responses (no `max_output_tokens`) and Bedrock Converse for a model other than Claude (no `maxTokens`). A provider whose protocol requires the field answers `LLMProvider#requiresOutputLimit(String)` with `true` - Anthropic Messages, and Bedrock Converse for Claude; for it the loop sends the context window of the model minus the estimated size of the request (system prompt, tools, messages), at least 1024 tokens. The thinking budget of a Claude model that takes one is computed from that limit and stays below it.

The catalog knows both numbers for the models models.dev lists. For another one - a local model, a gateway's own name - `<model-overrides>` of `<model-catalog>` give them:

```xml
<model-overrides>
	<model name="qwen3-32b" context-window="32000" max-output="8000"/>
</model-overrides>
```

An attribute left out of an override keeps the catalog's value of a listed model. For a model the catalog does not list, a missing `context-window` is 128 000 tokens and a missing `max-output` an unknown output limit; the log warns once that the model is not in the catalog. A value of zero or less is a configuration error. A context window assumed too large matters for a protocol that requires a limit: the request asks for more than fits, and a strict Anthropic-compatible server refuses it until `context-window` is entered.

How a run that reaches a limit ends - the stop reason `OUTPUT_LIMIT`, also for a reply cut off by the context window - is described in [the agent loop](doc:ai/agent-loop#the-end-at-the-output-limit). The providers report both ends under one name each: `AssistantMessage#FINISH_MAX_TOKENS` for the output limit (`max_tokens` of Anthropic and Bedrock, `length` of chat completions, an incomplete OpenAI response with reason `max_output_tokens`) and `AssistantMessage#FINISH_CONTEXT_WINDOW` for the context window (`model_context_window_exceeded` of Anthropic and Bedrock).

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
	<authentication>
		<api-key>
			<secret name="tl_bedrock_api_key"/>
		</api-key>
	</authentication>
</provider>
```

A model whose ID contains `claude` is of the API family `anthropic` (`BedrockConverseProviderConfig#isClaude`) and is asked as the Anthropic API asks it (`BedrockConverseRequestBuilder`): the thinking configuration, the effort and `top_k` travel in `additionalModelRequestFields` in the Messages API's spelling (`thinking`, `output_config.effort`, `top_k`), decided by the same rules as on `anthropic` (`AnthropicRequestBuilder#thinkingParams`) - a Claude model that thinks unasked thinks on Bedrock too -, and `cacheTtl` becomes the `ttl` of every `cachePoint`. Another model gets none of these fields; how its [reasoning effort](#reasoning-effort) is sent depends on the model.

Bedrock streams Claude's thinking as `reasoningContent` deltas (text and signature); the response carries it as a thinking block, which is sent back in the next request as a `reasoningContent` block (`reasoningText` with text and signature) in front of the text and tool calls of its message. Reasoning the provider keeps to itself (`redactedContent`, a `redacted_thinking` block of the Anthropic API) becomes a thinking block without text (`ThinkingContent#redacted`): it is recorded and sent back unchanged at its position in the answer under the same rules as other thinking, no stream event announces it, and no transcript shows it.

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
	<authentication>
		<api-key>
			<secret name="tl_vertex_api_key"/>
		</api-key>
	</authentication>
</provider>
```

| Attribute | Default | Meaning |
|---|---|---|
| `project` | - (mandatory) | the Google Cloud project |
| `location` | `global` | `global`, a multi-region (`us`, `eu`) or a region (`europe-west4`) |
| `base-url` | - | everything before `/projects/...`, including the API version, e.g. `https://gw.example.com/v1` for a gateway in front of Vertex AI. Without it, it follows from `location` with `/v1`: `https://aiplatform.googleapis.com/v1` for `global`, `https://aiplatform.{location}.rep.googleapis.com/v1` for `us` and `eu`, `https://{location}-aiplatform.googleapis.com/v1` for a region |
| `<authentication>` | - | an `<api-key>` entry as `Authorization: Bearer`, or other entries such as a token provider; a Google sign-in (service account, application default credentials) is not built in |
| `models` | - | the model names |
| `catalog-provider-id` | `google-vertex` | where the catalog looks the models up |
| `anthropic-version` | `vertex-2023-10-16` | the `anthropic_version` in the body of a Claude request |
| `tool-choice` | `auto,required,none` | the tool choices the endpoint accepts, see [restricted tool choice](#restricted-tool-choice) |

A model is called at `{base-url}/projects/{project}/locations/{location}/publishers/{publisher}/models/{model}:streamRawPredict`. For a Claude model the body is the Anthropic Messages body without `model` and with `anthropic_version`; the stream is the Anthropic API's (`VertexAnthropicProvider` extends `AnthropicMessagesProvider`). An error is classified in Anthropic's form (`error.type`) and in Google's (`error.status`, e.g. `RESOURCE_EXHAUSTED` as `RATE_LIMITED`).

The publisher of a model whose name starts with `claude-` is `anthropic`; another model names its publisher in `<model-settings><model name="my-model" publisher="anthropic"/></model-settings>`. A model whose publisher is unknown or not supported refuses the start.

**Name collision with `anthropic`.** The shipped provider `anthropic` exposes the Claude models under the same names - also without its key -, so a `claude-sonnet-5-5` of `vertex` is exposed twice, and `AgentRuntimeService` refuses an abbreviated reference to it at its start. Name the provider in the [model reference](#model-references): `default-model="vertex/claude-sonnet-5-5"` (or `tl_ai_default_model=vertex/claude-sonnet-5-5`), the same on an agent override and on a `<fallback>`; or replace the shipped list with `<providers config:override="true">`.

The Converse API requires a name for every document of a request, allows only letters, digits, whitespace, hyphens, parentheses and square brackets in it, and rejects a request with duplicate names (`Messages can't contain duplicate document names`). `BedrockConverseRequestBuilder` therefore numbers the PDFs of the whole request in the order of the conversation, those of user messages and of tool results alike: `attachment 1`, `attachment 2`, ... A PDF keeps its number when messages are appended, so the cached prefix of the prompt stays valid. The file name is not used here, because it guarantees neither the characters nor the uniqueness; the model gets it as [text in front of the attachment](#file-names-of-attachments).

### File names of attachments

In front of every PDF and every image whose file name is known, the request of every provider contains a line of text with that name, so that the model can tell which file is which when the user writes "compare `offer.pdf` with `invoice.pdf`":

```
Attachment "offer.pdf":
```

An attachment that is a stored file (`tl.ai.execution:AgentFile`) is named with its identifier, also if its name is not known. The model passes the identifier to a tool that accepts a file:

```
Attachment "offer.pdf" (AgentFile:5371):
```

- **Where the name comes from** - the files attached to a chat message, and the binary data a script passes to `aiChat`, `aiAgentChat` or `aiAgentChatAsync` ([attachments in a script](doc:ai/script-and-scheduled-runs#attachments-in-a-message)). `PdfContent#name()` and `ImageContent#name()` hold it; it is `null` for an empty or blank name and for data without a name. `PdfContent#fileId()` and `ImageContent#fileId()` hold the identifier, `null` for data that is no stored file. Without a name and an identifier there is no line.
- **Files no model reads** - a stored file of any other type is a `FileContent`. The request contains a text in its place, with name, identifier, type and size and the statement that the content is not visible.
- **How it is written** (`AttachmentNames`) - a line break in the name becomes a space and a double quote a single one, so the line stays one line.
- **Where it is added** - `AbstractStreamingProvider` adds the line when the request is built. The stored user message holds the name at the attachment and not as text, because its text counts as the user's own words, e.g. for the [consent to a memory](doc:ai/environment#user-memories). With `pdf-input="convert"`, the line stands once in front of the pages of the PDF.
- **Tool results** - a PDF or image a tool returns has no name of its own and gets no line; the tool names the file in the text of its result (`BinaryPerception`).

### PDF input

A PDF attached to a chat message or returned by a tool (`PdfContent`) reaches the model in one of two ways, set by the attribute `pdf-input` of the provider entry (`PdfInput`):

| Value | The model receives |
|---|---|
| `file` | the PDF itself, as a document of the request |
| `convert` | the PDF page by page as text and images, for a server that takes only text and images |

Without the attribute, the API of the provider decides (`LLMProviderConfig#pdfInput()`): the providers speaking the Chat Completions API (`ChatCompletionsProviderConfig`, `AzureOpenAIProviderConfig`, `MistralProviderConfig`) convert, all others send the file. The shipped providers take the attribute from the variable `tl_<provider>_pdf_input` (`tl_anthropic_pdf_input`, `tl_openai_pdf_input`, `tl_mistral_pdf_input`, `tl_xai_pdf_input`), so `tl_anthropic_pdf_input=convert` switches the conversion on without a configuration of the application. `pdf-max-pages` (default 20) limits the pages of one PDF that are converted.

With `convert`, the model receives for each page (`PdfPages`):

- a page marker `--- Page 3 of 12 ---` followed by the text of the page; columns keep their place, so the cells of a table row stay side by side in one line,
- an image of the page, rendered at 110 dpi, or at 170 dpi for a page with fewer than 50 characters of text (a scan), its longest edge at most 2000 pixels.

A PDF with more pages than `pdf-max-pages` ends with a note saying how many pages it has and which ones are shown. A PDF that cannot be read becomes a note saying why. A model the catalog knows to read no images gets the text of the pages only. The conversion happens when the request is built: the stored conversation keeps the PDF, so a later change of the setting or of the model applies to it as well. The converted pages are kept in memory by `LLMProviderService`, so that a PDF is converted once although every turn sends the history again: `pdf-cache-size` of the service (default 16777216) is the most characters of text and image data it keeps; the conversions used least recently are dropped, and a dropped PDF is converted again when it is sent the next time.

Whether a tool shows a PDF to the model (`ModelPerception#support(Modality)`, used by `BinaryPerception` for documents a tool reads) is answered by the provider serving the model first: with `convert`, every model of that provider is given the PDF, whatever the catalog says about its input. With `file` - or for a model no provider or several disagreeing providers expose - the catalog decides.

```xml
<provider class="com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig"
	name="anthropic-gateway"
	base-url="https://gateway.example.com"
	models="claude-opus-5-5"
	pdf-input="convert"
	pdf-max-pages="40"
>
	<authentication>
		<api-key>
			<secret name="tl_anthropic_gateway_api_key"/>
		</api-key>
	</authentication>
</provider>
```

### Tool loading

The tools of an agent's skills get into the requests in one of three ways (`ToolLoading`, `LLMProviderConfig#getToolLoading(String)`):

| Value | The request contains | Used for |
|---|---|---|
| `deferred` | the tools of all skills, marked with `defer_loading`; the model sees a tool after loading its skill | Claude since version 4.5 on `anthropic` and `vertex` |
| `upfront` | the tools of all skills, visible from the start | Claude on `bedrock`, whose Converse API has no deferred tools |
| `append` | the tools of the loaded skills, appended by the load | every other model |

With `deferred` and `upfront` a load does not change the tools, so Claude keeps its thinking. `upfront` pays for it with the tokens of all these tools in every request. See [how a model gets the tools of skills](doc:ai/tools-and-skills#how-a-model-gets-the-tools-of-skills).

The attribute `tool-loading` of an `anthropic` or `vertex` provider entry sets the way for all its models. Without it, the name of the model decides. A self-hosted server or gateway behind `base-url` that offers Claude models but refuses `defer_loading` needs `append`:

```xml
<provider class="com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig"
	name="anthropic-gateway"
	base-url="https://gateway.example.com"
	models="claude-opus-5-5"
	tool-loading="append"
>
	<authentication>
		<api-key>
			<secret name="tl_anthropic_gateway_api_key"/>
		</api-key>
	</authentication>
</provider>
```

The shipped provider `anthropic` takes the attribute from the variable `tl_anthropic_tool_loading`. A gateway that offers Claude under names of its own sets `deferred`.

## Model references

Every setting that selects a model takes a **model reference** (`ModelRef`, configuration format `ModelRefFormat`): `default-model` of `AgentRuntimeService` and the variable `tl_ai_default_model` behind it, `model` of an agent override, `model` of a `<fallback>`, the model argument of `aiChat`, and the models of tl-ai-eval (`model` of an arm and of an `<agent-model>`, `judge-model`). A reference is written `provider/model`, e.g. `vertex/claude-opus-5-5`, or only `model`.

- **The provider is the name of a provider entry** - the `name` of a `<provider>` of `LLMProviderService` -, not the vendor. Two entries of the same class with different names are two providers, each with its own endpoint, account and data location:

  ```xml
  <providers>
  	<provider class="com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig"
  		name="anthropic"
  		models="claude-opus-5-5"
  	>
  		<authentication>
  			<api-key>
  				<secret name="tl_anthropic_api_key"/>
  			</api-key>
  		</authentication>
  	</provider>
  	<provider class="com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig"
  		name="anthropic-eu"
  		base-url="https://gateway-eu.example.com"
  		models="claude-opus-5-5"
  	>
  		<authentication>
  			<api-key>
  				<secret name="tl_anthropic_eu_api_key"/>
  			</api-key>
  		</authentication>
  	</provider>
  </providers>
  ```

  An agent that must run through the gateway names it: `model="anthropic-eu/claude-opus-5-5"`.
- **A model name alone is an abbreviation.** It is valid as long as exactly one provider exposes the model. A model two providers expose must be referenced with its provider: the configuration decides which account pays and where the data goes, so no reference is resolved by configuration order.
- **Model names may contain `/`** (e.g. `meta-llama/llama-4` at an OpenAI-compatible gateway). The part before the first `/` is a provider only if a provider of that name is configured; otherwise the whole value is the model name. `gateway/meta-llama/llama-4` names the provider explicitly.

`LLMProviderService#resolve(ModelRef)` turns a reference into the provider entry and the model name that provider knows; `#refusal(ModelRef)` says why one does not resolve, naming the references that would, e.g. "The model claude-opus-5-5 is offered by several providers. Reference it together with one of them: anthropic/claude-opus-5-5, vertex/claude-opus-5-5." Every configured reference is resolved when its service starts - fallbacks by `LLMProviderService`, the default model and the agent overrides by `AgentRuntimeService` - and one that does not resolve refuses that start with this message. The service editor shows the same message at the field (`ModelRefConstraint`) and offers the references that resolve (`LLMProviderService#getModelReferences()`). `TestModelRefResolution`, `TestProviderRouting` and `TestAgentRuntimeService` pin the rules.

## The shipped providers

`tl-ai-core.conf.config.xml` configures `anthropic`, `openai`, `mistral` and `xai`, in this order, each with its key as the named secret `tl_<provider>_api_key` and its models from the alias `%<PROVIDER>_MODELS%` (variable `tl_<provider>_models`, with a default list of `tl-ai-core.conf.xml`); `default-model` of `AgentRuntimeService` is the alias `%AI_DEFAULT_MODEL%` (variable `tl_ai_default_model`, empty by default). [The chapter introduction](doc:ai#configuring-the-llm-providers) lists the defaults and shows how an application changes them. `TestShippedProviders` pins that every shipped model is in the bundled catalog and can call tools.

A provider is **available** when its credentials can authenticate now (`LLMProviderConfig#isAvailable()`, answered by `CredentialProvider#isAvailable()` from its secret sources, without a request). An unavailable provider is configured and exposes its models - routing, the startup checks and the access policy see them - but it is **inactive**: the chat's model picker leaves its models out (`LLMProviderService#isServable(String)`, asked for each request; a model of several providers is offered while one of them has its key), `AgentLoop` never calls it, failover passes over it without a mark, and a run left with no model of an available provider ends with a provider error of the kind `NO_CREDENTIALS` - distinct from `AUTHENTICATION`, a key the provider rejected - whose message is a resource key naming the secret to provide (`LLMProviderService#unavailableReason(ModelRef)`, or `#noProviderAvailable()` for a model several providers expose), shown in the user's language. `NO_CREDENTIALS` sets no health mark. A run assigned no model while no provider is available fails before it starts, with a `TopLogicException` naming the missing secrets (`AgentRuntimeService#defaultTarget()`). Availability is asked for each run, so a key provided later serves the next run without a restart.

A run that is assigned no model - no `default-model` (an empty one counts as none) and no model in its agent's override - takes `LLMProviderService#defaultTarget()`: the first model of the first available provider, in configuration order (`AgentRuntimeService#defaultTarget()`). The startup check of `AgentRuntimeService` therefore has nothing to refuse for an empty default model.

## Model health and failover

A model that could not answer is remembered (package `provider/health/`), and a configured chain says where a run goes instead. The two are useful separately: `ModelAvailability` is always on and writes marks the monitor reads; the `<failover>` chain is **empty** by default, and a run whose model has no chain behaves as without failover - one model, the loop's own retries, then failure.

The loop's own retries ask a rate-limited or overloaded model `maxRetries` times (`AgentParams`, `max-retries` of an agent override, default 3) with doubling pauses, never sooner than the provider's `Retry-After`. A **rate-limited** run with no fallback ahead - every rate-limited run without a chain - keeps asking for up to `rate-limit-wait-seconds` (default 180), because what holds the model is usually another request of the same key. A plain server error (500, 503) counts as overloaded and is not waited out that long.

### Marks

`ModelAvailability.causeOf` maps the `ProviderException.Kind` the providers produce:

| Kind | Cause | Effect | Lifetime |
|---|---|---|---|
| `BILLING`, `USAGE_LIMIT`, `AUTHENTICATION` | `QUOTA` | the model is not called | `quota-ttl-seconds`, default 1 day; for `USAGE_LIMIT` at most until the limit is renewed, if the provider names the time |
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

### What the run does

`AgentLoop.callRouted` wraps the retry-and-compact stack: before each attempt it asks `ModelAvailability` whether the chain's current entry may be called - and passes over a fallback whose [usage limit](doc:ai/limits-and-caching#usage-limits) is spent - after a failure it reports it and moves one entry on. A chain of one calls the provider directly. **A switch lasts for the rest of the run**, not for the turn, because every provider caches by prefix; the next run starts at the configured model and is routed by the marks then in force. For the target, `LLMProviderService.buildProvider(ModelRef)` builds the provider, `maxOutputTokens` and `contextWindowTokens` become the lower of the run's and the target's, and `ModelOptions.forTarget` rebuilds the model options (the wished [reasoning effort](#reasoning-effort) is resolved for the target, `top_k` reaches only Claude, a model without temperature gets none). Tool schemas and the response format travel unchanged - the target's request builder renders them. The conversation memory's budget is not changed: a run that fails over to a smaller context window relies on the reactive compaction of `callProviderWithReactiveCompaction`.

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

Releases of `tl-ai` before its split configured everything an agent run reads on one service, `com.top_logic.ai.core.provider.LLMService`. The engine has no alias for a renamed service, so a configuration that still names it is read only to be refused: `LLMProviderService` and with it the application do not start, with a message naming the file and, for every section the file sets, where it belongs now (`LLMService.refusal`). A file that sets nothing (only empty elements such as `<model-catalog/>`) is not refused but read by nobody: delete it. An application that lists the module key in `ModuleSystem` renames `com.top_logic.ai.core.provider.LLMService$Module` to `com.top_logic.ai.core.provider.LLMProviderService$Module`.

| `LLMService` | now |
|---|---|
| `<providers>`, `<model-catalog>` (`catalog-url`, `<model-overrides>`), `<failover>` | the same sections of `LLMProviderService` |
| `<model-catalog><llm-configuration>` | nowhere - the resolved metadata is state of the running service (`LLMProviderService#catalog()`); a file that still contains it fails at startup |
| `<agent-execution default-model / chat-entry-point>` | `AgentRuntimeService` `default-model`, `chat-entry-point` |
| `<agent-execution><agent-overrides>` | `AgentRuntimeService` `<agent-overrides>`, entries unchanged |
| `<run-limits chat-workers / chat-queue / concurrent-runs-per-account>` | `AgentRuntimeService` `<capacity ...>` |
| `<security-context>` | `AgentRuntimeService` `<security-context>` |
| `<environment><application>`, `<environment><template>`, `<object-ids>`, `<prompt-contributors>` | the same sections of `AgentApplicationService` |
| `<run-limits token-budget / budget-window-hours>`, `<run-limits><role-budgets>` | `AgentPolicyService` `<budget ...>`; a `<role-budget>` without `tokens` and `money` is refused, write `tokens="0"` for an unlimited token budget |
| `<user-memory>` | `AgentPolicyService` `<user-memory>` |
| `<environment user-preferences / max-preferences-length>` | `AgentPolicyService` `user-preferences`, `max-preferences-length` |

Write one file per service, named as the service editor names it (`WEB-INF/autoconf/<service class>.config.xml`) and **without** `config:override`: every map of the four services is keyed and merges by key, so the application's file adds to what `tl-ai-core` ships. Name a provider's key as a secret in an `<api-key>` entry of its `<authentication>` (`<secret name="tl_anthropic_api_key"/>`); `tl-ai-core` defines no alias for a key ([migration](doc:credentials/migration#aliases-referencing-a-key)).

| Java API of `LLMService` | now |
|---|---|
| `LLMService`, `LLMService.Module`, `LLMService.getInstance()` | `LLMProviderService`, its `Module` and `getInstance()` (`getModel`, `getConfiguredModelNames`, `modelHealth`; `buildProvider`, `failoverChain` and `getProviderId` of a model reference take a [`ModelRef`](#model-references)) |
| `resolveModelAssignment(agent)`, `resolveModel(agent)`, `getDefaultModel()` | the same methods of `AgentRuntimeService.getInstance()`; the assignment and the default model are a `ModelRef` |
| `getEntryPointAgentName()` | `AgentRuntimeService.chatEntryPoint()` |
| `promptContributors()` | `AgentApplicationService.promptContributors()` |
| `LLMService.AgentOverride`, `LLMService.AllAgentNameOptions` | `AgentRuntimeService.AgentOverride`, `AgentRuntimeService.AllAgentNameOptions` |
| `RunLimitsConfig` | `CapacityConfig` (runtime) and `BudgetConfig` (policy); `RunLimitsConfig` is their union, for `RunLimitSettings.override` in tests |
| `AgentParams.DEFAULT_MAX_TURNS` as the run's limit | `AgentRuntimeService.maxTurns()`, whose default the constant is |
