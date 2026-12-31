/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.net.HttpURLConnection;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.modern.McpException;
import io.modelcontextprotocol.modern.McpSchema.CallToolResult;
import io.modelcontextprotocol.modern.McpSchema.DiscoverResult;
import io.modelcontextprotocol.modern.McpSchema.ElicitResult;
import io.modelcontextprotocol.modern.McpSchema.ErrorCodes;
import io.modelcontextprotocol.modern.McpSchema.Implementation;
import io.modelcontextprotocol.modern.McpSchema.InputRequiredResult;
import io.modelcontextprotocol.modern.McpSchema.ServerCapabilities;
import io.modelcontextprotocol.modern.client.McpAsyncClient;
import io.modelcontextprotocol.modern.client.McpAsyncClient.ToolSpec;
import io.modelcontextprotocol.modern.client.McpClient;
import io.modelcontextprotocol.modern.client.McpInvalidResultException;
import io.modelcontextprotocol.modern.client.McpResponseLostException;
import io.modelcontextprotocol.modern.client.SubscriptionEvent;
import io.modelcontextprotocol.modern.client.transport.McpClientTransport;
import io.modelcontextprotocol.modern.client.transport.McpHttpStatusException;
import io.modelcontextprotocol.spec.McpSchema;

import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

/**
 * {@link McpProtocolClient} for the revision 2026-07-28, which has no sessions.
 *
 * <p>
 * A server of this revision may answer a call with questions to the person. The client says with
 * each call whether the run can show them, see {@link McpToolCall#mayAsk()}, and hands them out as
 * {@link McpToolOutcome.InputRequired}.
 * </p>
 */
final class StatelessMcpClient implements McpProtocolClient {

	/** The time after which a lost subscription is opened again, growing up to {@link #MAX_BACKOFF}. */
	private static final Duration MIN_BACKOFF = Duration.ofSeconds(1);

	/** The longest time between two attempts to open a lost subscription. */
	private static final Duration MAX_BACKOFF = Duration.ofMinutes(1);

	/**
	 * The errors with which only a server of this revision answers.
	 */
	private static final Set<Integer> OWN_ERRORS =
		Set.of(ErrorCodes.HEADER_MISMATCH, ErrorCodes.MISSING_REQUIRED_CLIENT_CAPABILITY);

	/**
	 * The errors of a call that say nothing about the revision of the server.
	 */
	private static final Set<Integer> CALL_ERRORS = Set.of(ErrorCodes.HEADER_MISMATCH,
		ErrorCodes.MISSING_REQUIRED_CLIENT_CAPABILITY, ErrorCodes.INVALID_PARAMS, ErrorCodes.INTERNAL_ERROR);

	/** The HTTP states with which a server refuses a request of a revision it does not know. */
	private static final Set<Integer> UNKNOWN_REVISION = Set.of(HttpURLConnection.HTTP_BAD_REQUEST,
		HttpURLConnection.HTTP_NOT_FOUND, HttpURLConnection.HTTP_BAD_METHOD);

	private final String _serverName;

	private final McpClientTransport _transport;

	private final McpAsyncClient _client;

	private final Consumer<List<McpSchema.Tool>> _toolsChanged;

	private volatile boolean _open;

	private volatile boolean _announcesTools;

	/** The subscription of {@link #watchTools()}, <code>null</code> for none. */
	private Disposable _subscription;

	/**
	 * Creates a {@link StatelessMcpClient}.
	 *
	 * @param timeout
	 *        How long a request waits for its answer.
	 * @param toolsChanged
	 *        Called with the new tools when the server says that they changed.
	 */
	StatelessMcpClient(String serverName, McpClientTransport transport, Duration timeout,
			Consumer<List<McpSchema.Tool>> toolsChanged) {
		_serverName = serverName;
		_transport = transport;
		_toolsChanged = toolsChanged;
		_client = McpClient.async(transport)
			.roundTimeout(timeout)
			.clientInfo(Implementation.builder(McpClientConnection.CLIENT_NAME, McpClientConnection.CLIENT_VERSION)
				.build())
			.build();
	}

	@Override
	public McpServerProtocol.Kind kind() {
		return McpServerProtocol.Kind.STATELESS;
	}

	@Override
	public Mono<DiscoverResult> open() {
		return _client.discover().doOnNext(server -> {
			if (!server.supportedVersions().contains(
				io.modelcontextprotocol.modern.McpSchema.LATEST_PROTOCOL_VERSION)) {
				// E.g. a server that answers every request it does not know with some result.
				throw new McpInvalidResultException(io.modelcontextprotocol.modern.McpSchema.METHOD_SERVER_DISCOVER,
					server.resultType(), "The server does not name the protocol revision.");
			}
			ServerCapabilities.Tools tools = server.capabilities().tools();
			_announcesTools = tools != null && Boolean.TRUE.equals(tools.listChanged());
			_open = true;
		});
	}

	@Override
	public Mono<List<McpSchema.Tool>> listTools() {
		return _client.listTools().skipCache().list()
			.map(result -> result.tools().stream().map(tool -> convert(tool, McpSchema.Tool.class)).toList());
	}

	@Override
	public Mono<McpToolOutcome> callTool(McpToolCall call) {
		ToolSpec request = _client.tool(call.tool()).arguments(call.arguments());
		if (call.mayAsk()) {
			// The handlers declare the capability to the server. A single exchange never calls them.
			request = request.formElicitation(question -> Mono.just(ElicitResult.cancel()))
				.urlElicitation(question -> Mono.just(ElicitResult.cancel()));
		}
		if (call.inputResponses() != null) {
			request = request.inputResponses(call.inputResponses());
		}
		if (call.requestState() != null) {
			request = request.requestState(call.requestState());
		}
		if (call.timeout() != null) {
			request = request.roundTimeout(call.timeout());
		}
		return request.callOnce().map(answer -> {
			if (answer instanceof InputRequiredResult required) {
				return new McpToolOutcome.InputRequired(
					required.inputRequests() == null ? Map.of() : required.inputRequests(), required.requestState());
			}
			return new McpToolOutcome.Completed(convert((CallToolResult) answer, McpSchema.CallToolResult.class));
		});
	}

	/**
	 * The tools and results of all revisions have the same JSON.
	 */
	private static <T> T convert(Object value, Class<T> type) {
		return McpJsonDefaults.getMapper().convertValue(value, type);
	}

	@Override
	public synchronized void watchTools() {
		if (!_announcesTools || !_open || _subscription != null) {
			return;
		}
		_subscription = Flux.defer(() -> _client.listen().toolsChanged().events())
			// The server may end the stream at any time, e.g. when it restarts.
			.concatWith(Flux.error(() -> new IllegalStateException("The server ended the subscription.")))
			// The start of a subscription also asks for the tools: they may have changed before.
			.filter(event -> event instanceof SubscriptionEvent.Subscribed
				|| event instanceof SubscriptionEvent.ToolsListChanged)
			.concatMap(event -> listTools().doOnNext(_toolsChanged))
			.retryWhen(Retry.backoff(Long.MAX_VALUE, MIN_BACKOFF).maxBackoff(MAX_BACKOFF).transientErrors(true)
				.filter(failure -> !(failure instanceof McpException)))
			.subscribe(tools -> {
				// Handled above.
			}, failure -> Logger.warn("MCP server '" + _serverName + "' does not tell changes of its tools: "
				+ failure.getMessage(), StatelessMcpClient.class));
	}

	@Override
	public boolean isOpen() {
		return _open;
	}

	/**
	 * Whether the given failure of {@link #open()} means that the server does not speak this
	 * revision.
	 *
	 * <p>
	 * Every answer that is no answer of this revision means so. No answer at all, and a refusal for
	 * missing credentials or rights, say nothing about the revision.
	 * </p>
	 */
	static boolean isOtherRevision(RuntimeException failure) {
		for (Throwable cause : ExceptionUtil.getCauseChain(failure)) {
			if (cause instanceof McpException answer) {
				return !OWN_ERRORS.contains(answer.error().code());
			}
			if (cause instanceof McpHttpStatusException answer) {
				return !isRefusal(answer);
			}
			if (cause instanceof McpInvalidResultException
				|| cause instanceof McpResponseLostException) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether the server refused a call because it needs something from the client that the call did
	 * not offer, e.g. questions to the person.
	 */
	static boolean isMissingCapability(Throwable failure) {
		return ExceptionUtil.getCauseChain(failure).stream().anyMatch(cause -> cause instanceof McpException answer
			&& answer.error().code() == ErrorCodes.MISSING_REQUIRED_CLIENT_CAPABILITY);
	}

	/**
	 * Whether the server refused the credentials or the rights of a request.
	 */
	static boolean isRefusal(McpHttpStatusException answer) {
		return answer.statusCode() == HttpURLConnection.HTTP_UNAUTHORIZED
			|| answer.statusCode() == HttpURLConnection.HTTP_FORBIDDEN;
	}

	@Override
	public boolean mayHaveChanged(RuntimeException failure) {
		for (Throwable cause : ExceptionUtil.getCauseChain(failure)) {
			if (cause instanceof McpException answer) {
				return !CALL_ERRORS.contains(answer.error().code());
			}
			if (cause instanceof McpHttpStatusException answer) {
				return UNKNOWN_REVISION.contains(answer.statusCode());
			}
		}
		return false;
	}

	@Override
	public void close() {
		Disposable subscription;
		synchronized (this) {
			_open = false;
			subscription = _subscription;
			_subscription = null;
		}
		if (subscription != null) {
			subscription.dispose();
		}
		if (_transport instanceof AutoCloseable closeable) {
			// Ends the process of a server that runs as one.
			try {
				closeable.close();
			} catch (RuntimeException ex) {
				throw ex;
			} catch (Exception ex) {
				throw new IllegalStateException(ex);
			}
		}
	}

}
