# tl-ai-a2a

The A2A v1.0 endpoint and the client tools - see `README.md` for what an application configures.

## Layout

- `protocol/` - the wire format as JSON trees (`Json`, `A2AJson`), task states, error codes, artifact
  references and sections. No KnowledgeBase access.
- `server/` - the JSON-RPC binding and the task lifecycle (`A2ARequestHandler`, `A2ATask`), testable
  against a scripted `TaskBackend`; `AgentRunBackend` is the tl-ai side (runs, sessions, `askUser` as
  `INPUT_REQUIRED`, persistence of contexts and tasks as `tl.ai.a2a:ServedContext` and `ServedTask`).
- `model/` - the generated wrappers of the model `tl.ai.a2a` (`WEB-INF/model/tl.ai.a2a.model.xml`,
  regenerate with `mvn tl:generate-java@generate-binding -pl tl-ai-a2a`). A change of the model needs a
  migration in `WEB-INF/kbase/migration/tl-ai-a2a/`.
- `client/` - `A2AClient` (HTTP + SSE), `RemoteExchange` (one ask/reply/follow), `A2AClientTools` (the
  tools).

## Rules

- Keep `protocol/`, `A2ARequestHandler`, `A2AClient` and `RemoteExchange` free of KnowledgeBase access, so
  their tests need no booted application. Everything that touches the KnowledgeBase runs on an agent
  run's thread in the caller's `TLContext`.
- Authentication is tl-ai-core's `EndpointAuthentication`, the same as `/mcp/*`; this module never
  depends on `tl-ai-mcp-server`.
- Nothing application-specific here: an application adds its behaviour through the hooks
  (`A2ASubjectResolver`, `A2AArtifactSource`, `A2AArtifactContributor`, `A2ADataHandler`, `A2AObserver`).
