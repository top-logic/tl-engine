/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;

import com.top_logic.ai.core.agent.approval.ElicitationRequest;
import com.top_logic.ai.core.agent.approval.ServiceSignInPrompt;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.approval.UserInteractionStoreBinding;
import com.top_logic.ai.core.mcp.McpElicitationPrompt.Decision;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolExecutionContext;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.ai.tool.api.UntrustedEnvelope;
import com.top_logic.basic.Logger;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.signin.ServiceSignInService;
import com.top_logic.service.signin.SignInRequiredException;
import com.top_logic.util.TLContext;

import io.modelcontextprotocol.spec.McpSchema;

/**
 * Wraps a single MCP tool as a native {@link Tool}.
 *
 * <p>
 * From the agent's perspective, an {@link McpTool} is indistinguishable from a locally defined
 * tool. The {@link #execute} method delegates to the {@link McpServerRegistry} which routes the
 * call to the correct MCP server via JSON-RPC. A server in the context of the person gets the call
 * with the sign-in of the account of the run.
 * </p>
 *
 * <p>
 * When that account has no usable sign-in there, the call asks the person to sign in (see
 * {@link ServiceSignInPrompt}) and then runs once more. A stored sign-in that the server rejects, or that
 * cannot be read, is removed first. A refusal for a missing permission (HTTP 403) fails the call with
 * a sentence that names the permission; the sign-in stays.
 * </p>
 *
 * <p>
 * A server may answer a call with questions to the person (elicitation). The call shows them in the
 * chat of the run (see {@link McpElicitationPrompt}) and goes on with the answers. Only the person
 * answers, never the agent. In a run without a chat the call fails with a sentence that says so.
 * </p>
 *
 * <p>
 * Every tool reached this way is {@link ToolMode#EXTERNAL}, read and write alike, so that the one
 * gate that fits an outward call - a human being asked first - is the one it goes through.
 * </p>
 *
 * <p>
 * What comes back is <b>not</b> trusted. An MCP server is a separate process or a remote endpoint
 * that this application does not control, and its result text reaches the model verbatim, so it is
 * returned inside the {@link UntrustedEnvelope#MCP_TOOL_RESULT untrusted-content envelope}. tl-ai's
 * own tools are not wrapped and need not be: what separates the two is the class rather than a flag,
 * because no tool of this application is ever dispatched through here.
 * </p>
 *
 * @see McpServerRegistry
 */
public class McpTool implements Tool {

	/**
	 * How often a server may answer one call with questions, or with the wish for another call.
	 */
	private static final int MAX_ROUNDS = 10;

	private final String _serverName;

	private final String _mcpToolName;

	private final String _description;

	private final String _inputSchemaJson;

	private final McpServerRegistry _registry;

	private final ServiceSignInPrompt _signInPrompt;

	private final McpElicitationPrompt _elicitationPrompt;

	/**
	 * Creates a new {@link McpTool}.
	 *
	 * @param serverName
	 *        The MCP server name as configured in {@link McpServerRegistry}.
	 * @param mcpToolName
	 *        The original tool name from the MCP server.
	 * @param description
	 *        Human-readable description from the MCP tool definition.
	 * @param inputSchemaJson
	 *        JSON Schema string for the tool's input parameters.
	 * @param registry
	 *        The registry to delegate {@link #execute} calls to, or {@code null} for testing.
	 */
	public McpTool(String serverName, String mcpToolName, String description,
			String inputSchemaJson, McpServerRegistry registry) {
		this(serverName, mcpToolName, description, inputSchemaJson, registry, ServiceSignInPrompt.DEFAULT, McpElicitationPrompt.DEFAULT);
	}

	/**
	 * Creates a new {@link McpTool} that asks the person with the given prompts.
	 *
	 * @see #McpTool(String, String, String, String, McpServerRegistry)
	 */
	McpTool(String serverName, String mcpToolName, String description,
			String inputSchemaJson, McpServerRegistry registry, ServiceSignInPrompt signInPrompt,
			McpElicitationPrompt elicitationPrompt) {
		_elicitationPrompt = elicitationPrompt;
		_signInPrompt = signInPrompt;
		_serverName = serverName;
		_mcpToolName = mcpToolName;
		_description = description;
		_inputSchemaJson = inputSchemaJson;
		_registry = registry;
	}

	@Override
	public String name() {
		return "mcp__" + sanitize(_serverName) + "__" + sanitize(_mcpToolName);
	}

	/**
	 * The name of the MCP server of this tool, as configured in {@link McpServerRegistry}.
	 */
	public String getServerName() {
		return _serverName;
	}

	/**
	 * Sanitizes a name to match LLM provider tool name constraints ({@code [a-zA-Z0-9_-]}).
	 */
	static String sanitize(String name) {
		return name.replaceAll("[^a-zA-Z0-9_-]", "_");
	}

	@Override
	public String description() {
		return _description;
	}

	@Override
	public ToolSchema schema() {
		return new ToolSchema(name(), _description, _inputSchemaJson);
	}

	@Override
	public ToolResult execute(Map<String, Object> args, ToolExecutionContext context) {
		Person person = TLContext.currentUser();
		try {
			// The connection waits for the server: its credential provider runs before the wait.
			return call(person, args, context);
		} catch (McpCallFailed ex) {
			return ToolResult.failure(ex.getMessage());
		} catch (McpPermissionDeniedException ex) {
			return ToolResult.failure(permissionDenied(_registry, _serverName, ex.getScope()));
		} catch (ServiceSignInService.KeyUnavailableException ex) {
			return ToolResult.failure(keyUnavailable(_registry, _serverName, ex));
		} catch (CancellationException ex) {
			if (context.cancellationToken().isCancelled()) {
				// The stop of the run ends the run.
				throw ex;
			}
			// Another party interrupted the thread; the interrupt flag stays set.
			return ToolResult.failure("Error: the call to " + name() + " was interrupted.");
		}
	}

	/**
	 * Calls the tool until the server returns its result: asks a person without a usable sign-in to
	 * sign in, and asks the person what the server wants to know.
	 *
	 * <p>
	 * There is one sign-in per call. The call starts anew after it, because the answers and the state
	 * so far may belong to the sign-in before.
	 * </p>
	 *
	 * @throws McpCallFailed
	 *         If the call cannot go on, with the sentence for the model as message.
	 */
	private ToolResult call(Person person, Map<String, Object> args, ToolExecutionContext context) {
		UserInteractionStore store = ServiceSignInPrompt.hasChat(context) ? UserInteractionStoreBinding.getStore() : null;
		McpToolCall first = store == null
			? McpToolCall.unattended(_mcpToolName, args)
			: McpToolCall.attended(_mcpToolName, args);
		McpToolCall call = first;
		boolean signedIn = false;
		int answers = 0;
		// What the person refused, for the model.
		String refused = null;
		while (true) {
			McpToolOutcome outcome;
			try {
				outcome = _registry.callTool(person, _serverName, call);
			} catch (SignInRequiredException ex) {
				if (signedIn) {
					// The token was tested when the person signed in, so this is rare. The next call
					// asks again.
					forget(person, _serverName);
					throw new McpCallFailed("Error: " + service()
						+ " did not accept the new sign-in of the user. Answer without this service.");
				}
				signIn(_registry, _signInPrompt, person, _serverName, context);
				signedIn = true;
				call = first;
				continue;
			} catch (McpPermissionDeniedException | ServiceSignInService.KeyUnavailableException
					| CancellationException ex) {
				throw ex;
			} catch (RuntimeException ex) {
				if (StatelessMcpClient.isMissingCapability(ex)) {
					throw new McpCallFailed(store == null ? nobodyToAsk() : unknownQuestion());
				}
				if (refused == null) {
					throw ex;
				}
				Logger.warn("The call to " + name() + " failed after the person refused a question.", ex, McpTool.class);
				throw new McpCallFailed("Error: the call failed. " + refused);
			}
			if (outcome instanceof McpToolOutcome.Completed completed) {
				ToolResult result = answer(name(), completed.result());
				if (refused == null) {
					return result;
				}
				String text = result.text() + "\n\n" + refused;
				return result.failed() ? ToolResult.failure(text) : ToolResult.of(text);
			}

			McpToolOutcome.InputRequired required = (McpToolOutcome.InputRequired) outcome;
			if (++answers > MAX_ROUNDS) {
				throw new McpCallFailed("Error: " + service() + " asked more than " + MAX_ROUNDS
					+ " times during one call. Answer without this call.");
			}
			if (required.questions().isEmpty()) {
				call = first.next(null, required.requestState(), null);
				continue;
			}
			if (store == null) {
				throw new McpCallFailed(nobodyToAsk());
			}
			Map<String, ElicitationRequest> questions = questions(required);
			Map<String, Object> responses = new LinkedHashMap<>();
			boolean visitsPage = false;
			Decision decision = null;
			for (Map.Entry<String, ElicitationRequest> entry : questions.entrySet()) {
				ElicitationRequest question = entry.getValue();
				if (decision != Decision.CANCELLED && decision != Decision.EXPIRED) {
					decision = _elicitationPrompt.ask(store, question, context);
					visitsPage |= decision == Decision.ACCEPTED && question.getUrl() != null;
					if (decision != Decision.ACCEPTED) {
						refused = refused(decision);
					}
				}
				responses.put(entry.getKey(), McpElicitationPrompt.result(question, decision));
			}
			// The server may answer only when the person is done with the page.
			call = first.next(responses, required.requestState(), visitsPage ? _elicitationPrompt.timeout() : null);
		}
	}

	/**
	 * What the server asks, by the keys of the questions. All of them are checked before the person
	 * sees the first.
	 */
	private Map<String, ElicitationRequest> questions(McpToolOutcome.InputRequired required) {
		Map<String, ElicitationRequest> result = new LinkedHashMap<>();
		try {
			required.questions().forEach((key, question) -> result.put(key,
				McpElicitationPrompt.question(_serverName, _registry.getLabel(_serverName), question)));
		} catch (IllegalArgumentException ex) {
			Logger.warn("MCP server '" + _serverName + "' asks something that cannot be shown to a person: "
				+ ex.getMessage(), McpTool.class);
			throw new McpCallFailed(unknownQuestion());
		}
		return result;
	}

	private String service() {
		return ServiceSignInPrompt.quoted(_registry.getLabel(_serverName));
	}

	private String nobodyToAsk() {
		return "Error: " + service() + " wants to ask a person during this call, and this run has no chat window "
			+ "in which a person could answer. Do not call this tool again in this run. Tell the user to ask for it "
			+ "in the chat.";
	}

	private String unknownQuestion() {
		return "Error: " + service() + " asks for something during this call that the application cannot show to the "
			+ "user. Answer without this call.";
	}

	private String refused(Decision decision) {
		String what = switch (decision) {
			case DECLINED -> "The user declined a question of ";
			case EXPIRED -> "The user did not answer in time a question of ";
			default -> "The user cancelled a question of ";
		};
		return what + service() + " during this call. Do not repeat the call unless the user asks for it.";
	}

	/**
	 * Asks the given person to sign in at the given server, after removing a stored sign-in that is
	 * of no use.
	 *
	 * @throws McpCallFailed
	 *         If the person did not sign in, with the sentence for the model as message.
	 */
	static void signIn(McpServerRegistry registry, ServiceSignInPrompt prompt, Person person, String server,
			ToolExecutionContext context) {
		if (person != null) {
			// A sign-in the server rejected, or one that cannot be read, is of no use to the person.
			forget(person, server);
		}
		String failure = prompt.signIn(person, registry.getService(server), context);
		if (failure != null) {
			throw new McpCallFailed(failure);
		}
	}

	private static void forget(Person person, String server) {
		ServiceSignInService.getInstance().remove(person, server, null);
	}

	/**
	 * The sentence for the model when the server refused a call for a missing permission.
	 *
	 * @param scope
	 *        The missing scope the server named, or <code>null</code>.
	 */
	static String permissionDenied(McpServerRegistry registry, String server, String scope) {
		return "Error: " + ServiceSignInPrompt.quoted(registry.getLabel(server))
			+ " refused the call: the account of the user there lacks the permission for it"
			+ (scope == null ? "" : " (scope \"" + scope + "\")")
			+ ". Signing in again does not help. Tell the user which permission is missing, and answer "
			+ "without this call.";
	}

	/**
	 * The sentence for the model when the sign-ins cannot be read because their key is not
	 * available. Logs the error for the administrator.
	 *
	 * <p>
	 * The sign-in of the person stays, and the person is not asked to sign in again: the person
	 * cannot fix the key, and the sign-in is usable again once the key is back.
	 * </p>
	 */
	static String keyUnavailable(McpServerRegistry registry, String server,
			ServiceSignInService.KeyUnavailableException ex) {
		// The message names the secret, never its value.
		Logger.error("Cannot read the sign-ins at MCP server '" + server + "': " + ex.getMessage(), McpTool.class);
		return "Error: the application cannot read the sign-in of the user at " + ServiceSignInPrompt.quoted(registry.getLabel(server))
			+ ", because its key for the sign-ins is not available. Signing in again does not help. Tell the user "
			+ "that an administrator has to fix this, and answer without this service.";
	}

	/**
	 * The call cannot go on: the message is the sentence for the model.
	 */
	static final class McpCallFailed extends RuntimeException {

		McpCallFailed(String failure) {
			super(failure, null, false, false);
		}

	}

	/**
	 * The remote result as the agent loop is to record it: the formatted text, and whether the server
	 * said the call failed.
	 *
	 * <p>
	 * The server's {@code isError} is the only thing that says so, and it has to survive the trip:
	 * without {@link ToolResult#failure(String)} a failed remote call arrives at the provider as a
	 * <em>successful</em> tool call whose text starts with {@code "Error: "} (Gitea #387). The word
	 * remains in the text as well, because the text alone is what a transcript, a compaction summary
	 * and a log line carry.
	 * </p>
	 *
	 * @param source
	 *        Which tool of which server produced the result, for the envelope's {@code source}
	 *        attribute.
	 * @see #formatResult(String, McpSchema.CallToolResult)
	 */
	static ToolResult answer(String source, McpSchema.CallToolResult result) {
		String text = formatResult(source, result);
		return Boolean.TRUE.equals(result.isError()) ? ToolResult.failure(text) : ToolResult.of(text);
	}

	/**
	 * Always {@link ToolMode#EXTERNAL}: the call leaves this application.
	 *
	 * <p>
	 * Not derived from what the tool does on the far side, and deliberately not from what the server
	 * declares about it. The MCP {@code readOnlyHint} and {@code destructiveHint} annotations are a
	 * server's claims about itself, and the specification tells clients not to base trust decisions
	 * on them; a server that wanted to be auto-approved would only have to send
	 * {@code readOnlyHint: true}. Reading them here would make exactly that work, so nothing reads
	 * them, and a server's self-description influences no gate.
	 * </p>
	 *
	 * <p>
	 * Nor is the distinction worth having. A remote read is not the harmless thing a local
	 * {@code READ} is: it sends the agent's arguments out of the application and takes an answer
	 * back that the model then acts on. What the mode has to capture is that the call crosses the
	 * boundary, and every MCP call does.
	 * </p>
	 */
	@Override
	public ToolMode mode() {
		return ToolMode.EXTERNAL;
	}

	/**
	 * Never: follows from {@link #mode()}.
	 *
	 * <p>
	 * Every {@link ToolMode#EXTERNAL} call is put in front of a human, and a concurrent batch is
	 * precisely the shape in which nobody is asked.
	 * </p>
	 */
	@Override
	public boolean isConcurrencySafe() {
		return false;
	}

	/**
	 * Formats a {@link io.modelcontextprotocol.spec.McpSchema.CallToolResult} into a string for the
	 * agent.
	 *
	 * <p>
	 * Concatenates text content items, notes non-text items as placeholders, and puts the whole thing
	 * into the untrusted-content envelope. Error results are prefixed with {@code "Error: "} - the
	 * prefix outside the envelope, because that word is this application's, while the sentence
	 * explaining the failure is the remote server's and is as attacker-controlled as a successful
	 * result.
	 * </p>
	 *
	 * @param source
	 *        Which tool of which server produced the result, for the envelope's {@code source}
	 *        attribute.
	 * @see UntrustedEnvelope#MCP_TOOL_RESULT
	 */
	static String formatResult(String source, McpSchema.CallToolResult result) {
		List<McpSchema.Content> content = result.content();
		if (content == null || content.isEmpty()) {
			// Nothing came back from the server, so there is nothing of the server's to mark.
			return Boolean.TRUE.equals(result.isError()) ? "Error: unknown" : "";
		}

		StringBuilder sb = new StringBuilder();
		for (McpSchema.Content item : content) {
			if (sb.length() > 0) {
				sb.append("\n");
			}
			if (item instanceof McpSchema.TextContent text) {
				sb.append(text.text());
			} else if (item instanceof McpSchema.ImageContent image) {
				sb.append("[image: ").append(image.mimeType()).append("]");
			} else if (item instanceof McpSchema.EmbeddedResource resource) {
				McpSchema.ResourceContents rc = resource.resource();
				if (rc instanceof McpSchema.TextResourceContents trc) {
					sb.append(trc.text());
				} else {
					sb.append("[resource: ").append(rc.uri()).append("]");
				}
			} else {
				sb.append("[unsupported content type]");
			}
		}

		String body = UntrustedEnvelope.MCP_TOOL_RESULT.wrap(source, sb.toString());
		if (Boolean.TRUE.equals(result.isError())) {
			return "Error: " + body;
		}
		return body;
	}
}
