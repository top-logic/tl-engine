---
description: Read before adding AI agents to a TopLogic application or working on the AI modules (tl-ai-core, tl-ai-classic, tl-ai-tool-api, tl-ai-browser, tl-ai-feedback, tl-ai-mail, tl-chat, tl-ai-mcp-server, tl-ai-a2a, tl-ai-views, tl-ai-index, tl-ai-eval) - which module provides what, the LLM providers tl-ai-core ships (anthropic, openai, mistral, xai) with their API key secrets (tl_anthropic_api_key, tl_openai_api_key, tl_mistral_api_key, tl_xai_api_key), the model variables (tl_<provider>_models, tl_ai_default_model), the model catalog bundled from models.dev and its update by an administrator in the view AI models, inactive providers without a key, overriding the providers of LLMProviderService, and where each topic of the chapter is.
order: 50
---

# AI agents

The AI modules make a TopLogic application accessible to AI agents. An agent can understand the application - its model, its configuration, its data - work with it and configure it, much like an experienced consultant who knows the application. The same set of tools serves three forms of use: a copilot inside the application (the chat), external AI clients connecting over MCP or A2A, and agents that the application runs on its own, on a schedule or on an event. The [forms of use](doc:ai/forms-of-use) article describes them and their interplay.

The core of the modules is a purpose-built streaming agent loop with multi-provider LLM access (Anthropic, OpenAI, Mistral, xAI, Amazon Bedrock, Google Vertex AI and OpenAI-compatible endpoints), a tool system based on annotated Java methods and TL-Script, skills, multi-agent delegation, memory and compaction, and a layered security architecture that makes every run act as exactly one authenticated account.

## Modules

All modules are engine modules with the group id `com.top-logic` and the engine version (`${tl.version}`). An application gets a feature by depending on the module named in the last column; the dependencies of that module come with it.

| Module | Role | An application depends on it to get |
|---|---|---|
| `tl-ai-tool-api` | Shared tool contracts: `Tool`, `ToolResult`, `ToolMode`, `@ToolMethod`, `@P`, `ToolSchema`, `ToolGroups`, the `UntrustedEnvelope` and the service-level `ToolRegistryService`. No implementations. | the ability to define tools in a module that does not depend on the agent framework |
| `tl-ai-core` | The agent framework: the agent loop, the LLM providers, the tool dispatcher and the shipped tools, the MCP client, delegation and subagents, memory and compaction, the security layers, the TL-Script functions (`aiAgentChat`, `aiCallTool`, ...), and the section *AI* of the React administration. | agents run from TL-Script, from the scheduler or from code; the base of every other AI module |
| `tl-ai-classic` | The AI administration of the classic UI: the editor of agents and skills, the agent activity monitor and the *Agent security* view with the matrix editor of the tool access policy, and the tools reading and creating layouts. `tl-chat-classic` brings it along. | the AI administration in a classic layout application without the chat |
| `tl-ai-browser` | The browser tools `web-browser.*`: a real Chromium (through Playwright) that reads JavaScript-rendered pages, clicks, types, takes screenshots and keeps logins in encrypted cookie pools, and the skill `tl-web-browser`. A module of its own because Playwright brings its browser driver; its article `ai/browser` describes it. | agents that read and operate web pages a static fetch cannot |
| `tl-ai-feedback` | The tools `feedback.*` and the skill `tl-feedback`: an agent searches the issue tracker of the application, files an issue or writes a comment after the user confirmed it, with files of the chat and its log. Its article `ai/feedback` describes it. | users who report problems and wishes in the chat; add the `tl-tracker-*` module of the issue tracker |
| `tl-ai-mail` | The tools `mail.*` and the skill `tl-mail`: an agent searches and reads the mailboxes at which its user signed in, writes drafts, and sends mails after the user confirmed each. Its article `ai/mail` describes it. | users who ask about their mails in the chat; set up a mail provider |
| `tl-ai-mcp-server` | Model Context Protocol server at `/mcp/*`: the application's model and objects as MCP resources, and the tools an administrator publishes. Switched off by default, see [the MCP endpoint](doc:ai/security/mcp-endpoint). | external AI clients (Claude Code, Claude Desktop, Cursor) working with the application |
| `tl-ai-a2a` | The A2A protocol (JSON-RPC): configured agents served at `/a2a/{agent}`, and the client tools `a2a.*` for local agents. Closed until an application configures `<agents>` and `<authentications>`. | agents of other systems talking to this application's agents and vice versa |
| `tl-chat` | The agentic chat: the commands of the chat controls and the frames on the window's event stream, the React chat front end, chat sessions, human-in-the-loop approval, the view elements `<chat-conversation>`, `<chat-dock>`, `<chat-sources>`, `<presentation-pane>`. | the built-in assistant in React (`.view.xml`) pages |
| `tl-chat-classic` | The React chat in a classic LayoutServlet application: a `LayoutComponent` that writes a React view into a classic tab. | the assistant tab in a classic layout application |
| `tl-ai-views` | Living views: agents build and change the application's `.view.xml` views, checked by the engine before anything is written, recorded as change sets the agent can undo. | agents that design and adapt React views |
| `tl-ai-index` | The agents' access to the search index of the engine module `tl-search` (hybrid search: words by BM25, German and English, and meaning by vectors in one Lucene index of its own, kept in step with the knowledge base, filtered by the reader's rights inside the query): the tools answer under the rights of the run and put their hits on its reading list. | the tools `index.search` / `index.similar`; the TL-Script functions `searchIndex` / `searchSimilar` come from `tl-search`, see the article `search/index` of `tl-search` |
| `tl-ai-index-onnx` | An in-process embedder for the search index of `tl-search`: ONNX Runtime and the Hugging Face tokenizer on the CPU, no embedding server needed. A module of its own because of its native libraries. | hybrid search without an external embedding service |
| `tl-ai-eval` | The model eval harness: the same business tasks put to several models through the agent loop, graded against the database they leave behind. | nothing - it is a test harness, see [testing](doc:ai/testing#the-model-eval) |
| `tl-ai-demo` | The demo application of the AI modules: chat, reports of problems to an issue tracker, MCP server, A2A, living views, hybrid search and the security test bed. | nothing - it is an application |

The module dependency order is `tl-ai-tool-api` → `tl-ai-core` → `tl-ai-browser` / `tl-ai-feedback` / `tl-ai-mail` / `tl-ai-classic` / `tl-ai-mcp-server` / `tl-ai-a2a` / `tl-chat` / `tl-ai-index` / `tl-ai-eval`; `tl-chat` and `tl-ai-classic` → `tl-chat-classic`; `tl-search` → `tl-ai-index` and `tl-search` → `tl-ai-index-onnx`, which does not depend on an AI module; `tl-ai-core` → `tl-ai-views`; `tl-ai-feedback` also builds on `tl-tracker`, `tl-ai-mail` on `tl-service-sign-in` and `tl-mail-smtp`; `tl-ai-demo` depends on all of them but `tl-ai-eval`. The modules are built with the engine, e.g. `mvn install -pl tl-ai-core` from the engine root.

## Configuring the LLM providers

The providers are configured on `LLMProviderService` (service editor: *LLM providers*). `tl-ai-core` ships them in `tl-ai-core.conf.config.xml`, so an application that only needs the public APIs configures nothing and provides the keys:

| Provider | Class (API) | Base URL | API key (secret) | Models (variable) | Models without the variable |
|---|---|---|---|---|---|
| `anthropic` | `AnthropicProviderConfig` | `https://api.anthropic.com` | `tl_anthropic_api_key` | `tl_anthropic_models` | `claude-sonnet-5-5,claude-opus-5-5,claude-haiku-5-5` |
| `openai` | `ResponsesProviderConfig` | `https://api.openai.com/v1` | `tl_openai_api_key` | `tl_openai_models` | `gpt-5.5,gpt-5.4-mini` |
| `mistral` | `MistralProviderConfig` | `https://api.mistral.ai/v1` | `tl_mistral_api_key` | `tl_mistral_models` | `mistral-medium-latest,mistral-small-latest` |
| `xai` | `ResponsesProviderConfig` | `https://api.x.ai/v1` | `tl_xai_api_key` | `tl_xai_models` | `grok-4.7,grok-4.3` |

The class of a provider is the API it speaks, not its vendor: `ResponsesProviderConfig` for the OpenAI Responses API, `ChatCompletionsProviderConfig` for the OpenAI Chat Completions API that many providers, gateways and local servers (Ollama, LM Studio, vLLM) offer, `AzureOpenAIProviderConfig`, `AnthropicProviderConfig`, `MistralProviderConfig`, `BedrockConverseProviderConfig` and `VertexProviderConfig` for the APIs of their vendors. The two OpenAI classes have no default server: their entry names its `base-url` and, for the model catalog, its `catalog-provider-id`.

```bash
export tl_anthropic_api_key="sk-ant-..."
export tl_openai_models="gpt-5.5"           # optional: other models, comma separated
export tl_ai_default_model="gpt-5.5"        # optional: the model the agents run on
export tl_ai_chat_title_agent=""            # optional: empty switches off the titles a model gives the chats
export tl_ai_usage_retention_days="365"     # optional: how long the usage records are kept, 0 for ever
export tl_ai_run_retention_days="90"        # optional: how long the sessions of background and script runs are kept, 0 (default) for ever
```

The API keys are named secrets: the shipped providers carry an `<api-key>` entry in their `<authentication>` whose `<secret name="tl_anthropic_api_key"/>` and so on is a `NamedSecretSource`, which fetches the secret of that name at each request from the secret store of the installation (see [secret stores](doc:credentials/secret-stores)). The default store reads the system property or environment variable of that name, which holds the plain key; in development the key can also be a file of that name in `~/.top-logic/secrets` ([development secrets](doc:credentials/secret-stores#development-secrets)). The usage records are described in [the usage ledger](doc:ai/limits-and-caching#the-usage-ledger), the deletion of old sessions in [the retention of background and script runs](doc:ai/recorded-conversations#the-retention-of-background-and-script-runs). The model variables are read once at startup, through the aliases `%ANTHROPIC_MODELS%`, `%OPENAI_MODELS%`, `%MISTRAL_MODELS%` and `%XAI_MODELS%` of `tl-ai-core.conf.xml`.

A provider whose key is not set is **inactive**: the application starts, the provider is never called, the chat does not offer its models, failover passes over it, and a run that needs a model of it is refused with a message naming the missing secret. A key provided later is used from the next run on, without a restart. The agents run on `default-model` of `AgentRuntimeService`, which the variable `tl_ai_default_model` sets (alias `%AI_DEFAULT_MODEL%`), written `provider/model` or only `model` ([model references](doc:ai/providers#model-references)); left empty, each run takes the first model of the first available provider, in the order of the table. Without any key, a chat message is answered with the names of the secrets that would make a provider available. [Providers and failover](doc:ai/providers#the-shipped-providers) describes the rule.

The metadata of the models - context window, output limit, prices - comes from the copy of the [models.dev](https://models.dev) catalog bundled with the release. No request leaves the application for the catalog unless an administrator asks for one: *Update catalog* in the view *AI models* of the administration downloads the current catalog from `catalog-url` of the `<model-catalog>` (`https://models.dev/api.json` by default), which the operation of the installation must allow for that moment, and stores it in the database, so that it applies after a restart as well. [The model catalog](doc:ai/providers#the-model-catalog) describes how the two catalogs and the model overrides combine.

An application changes the providers in its own configuration of `LLMProviderService`, typically in `WEB-INF/autoconf/com.top_logic.ai.core.provider.LLMProviderService.config.xml`. The providers are keyed by name: an entry of a shipped name merges into the shipped one (what it sets wins), an entry of another name is added.

```xml
<config service-class="com.top_logic.ai.core.provider.LLMProviderService">
	<instance class="com.top_logic.ai.core.provider.LLMProviderService">
		<providers>
			<!-- Other models for the shipped provider; its key stays tl_anthropic_api_key. -->
			<provider class="com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig"
				name="anthropic"
				models="claude-haiku-4-5-20251001,claude-sonnet-4-6"
			/>
			<!-- An additional provider. -->
			<provider class="com.top_logic.ai.core.provider.openai.ChatCompletionsProviderConfig"
				name="local"
				base-url="http://localhost:8000/v1"
				models="qwen3-32b"
			/>
		</providers>
	</instance>
</config>
```

`<providers config:override="true">` replaces the shipped list by the application's own, for an application that must not offer the public providers; `config:override="true"` on the `<config service-class="...">` element replaces the whole service configuration, the model catalog included, which is also what the Service Editor writes when it saves the service. Since a shipped provider exposes its models also without a key, a model name alone that an additional provider exposes too is ambiguous and refuses the start of `AgentRuntimeService`: write the model with its provider, `provider/model` (e.g. `local/qwen3-32b` in `default-model`, `tl_ai_default_model` or the `model` of an agent override, see [model references](doc:ai/providers#model-references)), or replace the list.

This is the recommended form of a key, because the configuration then holds the name of the secret, not the key: a key resolved from an alias would be part of the effective configuration, and the Service Editor would write it into the file it stores. The chapter [secrets and credentials](doc:credentials) describes all forms a key can take and where it can come from.

The variables `tl_openai_api_key`, `tl_anthropic_api_key`, `tl_mistral_api_key` and `tl_xai_api_key` hold the plain key. `tl-ai-core` defines no alias for them; a configuration names the secret in the `<secret>` of an `<api-key>` entry, see below. An application that referenced one of the former aliases `%OPENAI_API_KEY%`, `%ANTHROPIC_API_KEY%`, `%MISTRAL_API_KEY%` or `%XAI_API_KEY%` replaces it by that element ([migration](doc:credentials/migration#aliases-referencing-a-key)).

The key itself is never part of the configuration: a `secret` attribute is a configuration error, see [no secret in the configuration](doc:credentials#no-secret-in-the-configuration).

A provider takes its whole authentication as one list `<authentication>` ([the authentication list](doc:credentials/credential-providers#the-authentication-list)). An `<api-key>` entry names only the secret; the provider sends the key in the header its API expects (`x-api-key` for Anthropic, `api-key` for Azure OpenAI with `auth-scheme="API_KEY"`, otherwise `Authorization: Bearer`). Its `<secret>` selects a secret source (`SecretSource`), read at each request, like the named secret above or a mounted secret file:

```xml
<provider class="com.top_logic.ai.core.provider.openai.ResponsesProviderConfig" name="openai">
	<authentication>
		<api-key>
			<secret class="com.top_logic.basic.credential.FileSecretSource" path="/run/secrets/openai-api-key"/>
		</api-key>
	</authentication>
</provider>
```

Instead of a key, or next to it, the list takes the other kinds of authentication: a secret in a header of its own choice (`<header-credentials>`), basic authentication (`<basic-credentials>`), an access token of a token provider, so that the application owns no long-lived secret (see [credential providers](doc:credentials/credential-providers)), and a client certificate for the connection (`<client-tls>` of the module `tl-credential-tls`). All entries apply together, e.g. a client certificate and an API key, or an API key and the token of a gateway in another header; at most one entry is a client certificate. A provider with an empty or no list sends its requests without credentials, e.g. to a gateway that adds them.

The entries an application gives a shipped provider are added to its API key, since the entries of a list merge by appending. To authenticate a shipped provider differently, the application replaces the list:

```xml
<provider class="com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig" name="anthropic">
	<authentication config:override="true">
		<header-credentials scheme="Bearer">
			<secret name="tl_anthropic_gateway_token"/>
		</header-credentials>
	</authentication>
</provider>
```

In development, the requests go through the central [credential gateway](doc:credentials/gateway), which checks the token of the developer's device login and adds the provider key of the route (here `/anthropic/`). The OAuth credential providers come from the module `tl-credential-oauth`:

```xml
<provider class="com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig"
	name="anthropic"
	base-url="https://llm-gateway.example.com/anthropic"
	models="claude-sonnet-4-6"
>
	<authentication>
		<device-login
			issuer="https://login.example.com/realms/my-realm"
			client-id="dev-gateway"
			scope="openid offline_access"
		>
			<refresh-token-store class="com.top_logic.credential.oauth.FileRefreshTokenStore"/>
		</device-login>
	</authentication>
</provider>
```

In production, the application authenticates itself at the same gateway with the client credentials grant, proving its identity with its Kubernetes service account token:

```xml
<provider class="com.top_logic.ai.core.provider.openai.ResponsesProviderConfig"
	name="openai"
	base-url="https://llm-gateway.example.com/openai/v1"
>
	<authentication>
		<client-credentials
			issuer="https://login.example.com/realms/my-realm"
			client-id="my-app"
		>
			<client-authentication class="com.top_logic.credential.oauth.ClientAssertionAuthentication">
				<assertion class="com.top_logic.basic.credential.FileSecretSource" path="/var/run/secrets/tokens/keycloak"/>
			</client-authentication>
		</client-credentials>
	</authentication>
</provider>
```

On Azure, Azure OpenAI accepts the token of the managed identity of the application (module `tl-credential-azure`):

```xml
<provider class="com.top_logic.ai.core.provider.openai.AzureOpenAIProviderConfig"
	name="azure-openai"
	base-url="https://my-resource.openai.azure.com"
	models="gpt-5.1"
>
	<authentication>
		<azure-managed-identity resource="https://cognitiveservices.azure.com"/>
	</authentication>
</provider>
```

A request rejected with HTTP 401 is repeated once with fresh credentials, so that an access token revoked before its announced end does not fail the run.

Which model an agent runs on (`default-model`, `<agent-overrides>`), the turn limit and the chat entry point are set on `AgentRuntimeService`; where a run goes when its model cannot answer is the `<failover>` section of `LLMProviderService`. [Providers and failover](doc:ai/providers) describes the four configuration services and the provider system.

The other HTTP services of the agents authenticate the same way. The search engines of `webSearch` (`BraveSearchEngine`, `TavilySearchEngine` on `WebToolsService`) take an `api-key` - best `<api-key name="tl_brave_api_key"/>`, the named secret holding the plain key - or `<credentials>`. A remote MCP server (`HttpMcpTransport`) and a remote A2A agent (`<remote-agent>` of `A2AService`, module `tl-ai-a2a`) take `<credentials>`, e.g. `HeaderCredentials` with `scheme="Bearer"` and a named secret `<secret name="..."/>`. The LLM providers are the consumers taking an [authentication list](doc:credentials/credential-providers#the-authentication-list). The HTTP embedder of `tl-search` (`OpenAiCompatibleEmbedder`) takes an `api-key`, sent as bearer token, or `<credentials>`. All of them repeat a request rejected with HTTP 401 once with fresh credentials.

Before an agent can read any business data, the application needs a `<security-config>` (model access rights) - the engine denies every operation to role-based accounts without one. [The security chapter](doc:ai/security) explains the two grant tables an application writes, and the [worked example](doc:ai/security/role-model-worked-example) builds both from scratch.

## The chapter

- [Adding Albert to an application](doc:ai/adding-albert): the steps, in order, that give an existing application the chat assistant.
- Concepts: [forms of use](doc:ai/forms-of-use) (built-in assistant, external agent, internal agent), [capabilities](doc:ai/capabilities), [semantic memory](doc:ai/semantic-memory), [AI on a no-code platform](doc:ai/no-code-platform), [extensibility](doc:ai/extensibility), [agent representation of a type](doc:ai/agent-representation).
- Internals, for developers of the AI modules: [the agent loop](doc:ai/agent-loop), [the environment of a run](doc:ai/environment), [tools and skills](doc:ai/tools-and-skills), [providers and failover](doc:ai/providers), [run limits and prompt caching](doc:ai/limits-and-caching), [delegation and subagents](doc:ai/delegation), [MCP and A2A](doc:ai/protocols), [memory, compaction and citations](doc:ai/memory-and-citations), [the chat UI and served content](doc:ai/chat-ui), [what a conversation records](doc:ai/recorded-conversations) (turns and their ratings, session settings, the task list), [logging](doc:ai/logging).
- Running agents without a person: [agents from TL-Script and the scheduler](doc:ai/script-and-scheduled-runs), [web research](doc:ai/deep-research).
- [The AI administration](doc:ai/administration-views): the views of the section *AI* in the React administration and how an application extends them.
- [Security](doc:ai/security): the threat model, the enforcement layers, and the administrator's configuration.
- [Testing an application's agents without a model](doc:ai/testing-agents), on recorded answers of a scripted provider.
- [Testing](doc:ai/testing), [the security test bed](doc:ai/security/test-bed) and [development rules](doc:ai/development) for the AI modules.
