/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.anthropic;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import test.com.top_logic.basic.credential.FixedSecretSource;

import com.top_logic.ai.core.agent.environment.TurnContext;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.ai.core.junit.TestResources;

import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonUtil;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * A local HTTP server that signs thinking and checks the signatures it gets back as the Anthropic
 * Messages API does.
 *
 * <p>
 * The signature of a thinking block binds it to everything that precedes it: the system prompt, the
 * tools, all earlier messages and the earlier blocks of the same answer. A request that contains a
 * thinking block whose signature does not fit what precedes it <em>in that request</em> is answered
 * with status 400. The opaque data of a redacted thinking block contains a signature of the same kind. Both sides are computed from the JSON the server receives. Ignored are
 * {@value #CACHE_CONTROL} marks and every other field of the request, such as the tool choice or the
 * effort. A tool with {@value #DEFER_LOADING} precedes nothing by itself; a {@value #TOOL_REFERENCE}
 * block stands for the definition of its tool.
 * </p>
 *
 * <p>
 * Refused as well is what the API documents as errors of deferred tools: a request whose tools are all
 * deferred, a deferred tool with {@value #CACHE_CONTROL}, a reference to a tool the request does not
 * define, and a tool result that mixes references with other content. A tool result must come before all
 * other content of its message.
 * </p>
 *
 * <p>
 * A test queues the {@link #answer(Block...) answers}; each accepted request takes the next one.
 * </p>
 */
public final class SignatureCheckingServer implements AutoCloseable {

	private static final String CACHE_CONTROL = "cache_control";

	private static final String DEFER_LOADING = "defer_loading";

	private static final String TOOL_REFERENCE = "tool_reference";

	private static final String TOOL_NAME = "tool_name";

	private static final String TOOL_RESULT = "tool_result";

	private static final String NAME = "name";

	private static final String TYPE = "type";

	private static final String THINKING = "thinking";

	private static final String REDACTED_THINKING = "redacted_thinking";

	private static final String DATA = "data";

	private static final String SIGNATURE = "signature";

	private static final String TEXT = "text";

	private static final String TOOL_USE = "tool_use";

	private static final String SYSTEM = "system";

	private static final String TOOLS = "tools";

	private static final String MESSAGES = "messages";

	private static final String CONTENT = "content";

	private final HttpServer _server;

	private final Deque<List<Block>> _answers = new ArrayDeque<>();

	private final List<Received> _requests = new ArrayList<>();

	private int _answerCount;

	/**
	 * A content block of an answer, without its signature.
	 */
	public static final class Block {

		private final Map<String, Object> _json;

		private Block(Map<String, Object> json) {
			_json = json;
		}

		/** A thinking block, which the server signs. */
		public static Block thinking(String text) {
			return new Block(Map.of(TYPE, THINKING, THINKING, text));
		}

		/**
		 * A redacted thinking block.
		 *
		 * @param name
		 *        What the block is listed as in {@link Received#thinking()}. The server sends it with
		 *        the signature as the opaque data of the block.
		 */
		public static Block redactedThinking(String name) {
			return new Block(Map.of(TYPE, REDACTED_THINKING, DATA, name));
		}

		/** A text block. */
		public static Block text(String text) {
			return new Block(Map.of(TYPE, TEXT, TEXT, text));
		}

		/** A tool call. */
		public static Block toolUse(String id, String name, Map<String, Object> input) {
			return new Block(Map.of(TYPE, TOOL_USE, "id", id, "name", name, "input", input));
		}
	}

	/**
	 * A request the server received.
	 *
	 * @param body
	 *        The parsed JSON.
	 * @param thinking
	 *        The texts of the thinking blocks in its messages and the names of the redacted ones, in
	 *        their order.
	 * @param error
	 *        The message the request was refused with, <code>null</code> if it was answered.
	 */
	public record Received(Map<String, Object> body, List<String> thinking, String error) {

		/** The text of the system prompt. */
		public String systemPrompt() {
			Object system = body.get("system");
			if (system instanceof String text) {
				return text;
			}
			StringBuilder result = new StringBuilder();
			for (Object block : list(system)) {
				result.append(map(block).get("text"));
			}
			return result.toString();
		}

		/**
		 * The {@link TurnContext} block of the last user message that has a text; empty if that message
		 * has none.
		 */
		public String turnContext() {
			String result = "";
			for (Object message : list(body.get(MESSAGES))) {
				if (!"user".equals(map(message).get("role"))) {
					continue;
				}
				List<String> texts = textsOf(map(message).get(CONTENT));
				if (!texts.isEmpty()) {
					result = texts.stream().filter(text -> text.startsWith(TurnContext.OPEN_TAG)).findFirst().orElse("");
				}
			}
			return result;
		}

		private static List<String> textsOf(Object content) {
			return content instanceof String text ? List.of(text)
				: list(content).stream().map(block -> map(block).get("text"))
					.filter(Objects::nonNull).map(Object::toString).toList();
		}
	}

	private SignatureCheckingServer() throws IOException {
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.createContext("/", this::handle);
		_server.start();
	}

	/**
	 * Starts a server that runs until {@link TestResources#closeAll()}.
	 */
	public static SignatureCheckingServer start() throws IOException {
		return TestResources.closeAfterTest(new SignatureCheckingServer());
	}

	/** The base URL for an {@link AnthropicMessagesProvider}. */
	public String baseUrl() {
		return "http://127.0.0.1:" + _server.getAddress().getPort();
	}

	/**
	 * The configuration of a provider that talks to this server.
	 *
	 * @param models
	 *        The models it serves, separated by commas.
	 * @param attributes
	 *        Further attributes of the configuration; may be empty.
	 */
	public LLMProviderConfig.Config providerConfig(String models, String attributes) throws ConfigurationException {
		String xml = "<provider xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + AnthropicProviderConfig.Config.class.getName() + "'"
			+ " class='" + AnthropicProviderConfig.class.getName() + "' name='claude'"
			+ " base-url='" + baseUrl() + "' models='" + models + "' " + attributes + ">"
			+ FixedSecretSource.element(AnthropicProviderConfig.Config.API_KEY, "key") + "</provider>";
		return (LLMProviderConfig.Config) TypedConfiguration.parse(CharacterContents.newContent(xml));
	}

	/**
	 * Queues the answer to a further request.
	 */
	public synchronized void answer(Block... blocks) {
		_answers.add(List.of(blocks));
	}

	/** The requests received so far, the refused ones included. */
	public synchronized List<Received> requests() {
		return List.copyOf(_requests);
	}

	/** The last request. */
	public synchronized Received lastRequest() {
		return _requests.get(_requests.size() - 1);
	}

	@Override
	public void close() {
		_server.stop(0);
	}

	private void handle(HttpExchange exchange) throws IOException {
		String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		int status;
		String response;
		try {
			Map<String, Object> body = map(JsonUtil.parseJsonValue(request));
			synchronized (this) {
				String error = check(body);
				if (error == null && _answers.isEmpty()) {
					error = "The test queued no further answer.";
				}
				_requests.add(new Received(body, thinkingOf(body), error));
				status = error == null ? 200 : 400;
				response = error == null ? stream(body, _answers.remove()) : json(Map.of(TYPE, "error",
					"error", Map.of(TYPE, "invalid_request_error", "message", error)));
			}
		} catch (RuntimeException ex) {
			status = 500;
			response = ex.toString();
		}
		byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", status == 200 ? "text/event-stream" : "application/json");
		exchange.sendResponseHeaders(status, bytes.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(bytes);
		}
	}

	/** Why the API refuses the request, <code>null</code> if it accepts it. */
	private static String check(Map<String, Object> request) {
		String toolError = checkTools(request);
		if (toolError != null) {
			return toolError;
		}
		List<Object> messages = list(request.get(MESSAGES));
		for (int m = 0; m < messages.size(); m++) {
			if (!(map(messages.get(m)).get(CONTENT) instanceof List<?>)) {
				continue;
			}
			List<Object> content = list(map(messages.get(m)).get(CONTENT));
			for (int c = 0; c < content.size(); c++) {
				Map<String, Object> block = map(content.get(c));
				String position = "messages." + m + ".content." + c;
				if (REDACTED_THINKING.equals(block.get(TYPE))) {
					if (block.get(DATA) == null) {
						return position + ".redacted_thinking.data: Field required";
					}
					String expected =
						redactedData(request, messages.subList(0, m), content.subList(0, c), redactedName(block));
					if (!expected.equals(block.get(DATA)) || block.size() != 2) {
						return position + ": Invalid `data` in `redacted_thinking` block";
					}
					continue;
				}
				if (!THINKING.equals(block.get(TYPE))) {
					continue;
				}
				if (block.get(SIGNATURE) == null) {
					return position + ".thinking.signature: Field required";
				}
				String expected =
					signature(request, messages.subList(0, m), content.subList(0, c), (String) block.get(THINKING));
				if (!expected.equals(block.get(SIGNATURE))) {
					return position + ": Invalid `signature` in `thinking` block";
				}
			}
		}
		return null;
	}

	/** Why the API refuses the tools of the request or the tool results in it. */
	private static String checkTools(Map<String, Object> request) {
		List<Object> tools = tools(request);
		if (!tools.isEmpty() && tools.stream().allMatch(SignatureCheckingServer::isDeferred)) {
			return "At least one tool must have defer_loading=false. All tools cannot be deferred.";
		}
		for (Object tool : tools) {
			if (isDeferred(tool) && map(tool).containsKey(CACHE_CONTROL)) {
				return "Tool '" + map(tool).get(NAME) + "' cannot have both defer_loading=true and cache_control set.";
			}
		}
		for (Object message : list(request.get(MESSAGES))) {
			if (!(map(message).get(CONTENT) instanceof List<?> content)) {
				continue;
			}
			boolean otherContent = false;
			for (Object block : content) {
				if (!TOOL_RESULT.equals(map(block).get(TYPE))) {
					otherContent = true;
					continue;
				}
				if (otherContent) {
					return "tool_result blocks must come first in the content of a message.";
				}
				if (!(map(block).get(CONTENT) instanceof List<?> result)) {
					continue;
				}
				long references = result.stream().filter(SignatureCheckingServer::isReference).count();
				if (references > 0 && references < result.size()) {
					return "tool_reference blocks cannot be mixed with other content.";
				}
				for (Object reference : result) {
					if (isReference(reference) && definition(request, reference) == null) {
						return "Tool reference '" + map(reference).get(TOOL_NAME) + "' not found in available tools";
					}
				}
			}
		}
		return null;
	}

	private static List<Object> tools(Map<String, Object> request) {
		return request.get(TOOLS) == null ? List.of() : list(request.get(TOOLS));
	}

	private static boolean isDeferred(Object tool) {
		return Boolean.TRUE.equals(map(tool).get(DEFER_LOADING));
	}

	private static boolean isReference(Object value) {
		return value instanceof Map<?, ?> && TOOL_REFERENCE.equals(map(value).get(TYPE));
	}

	/** The definition of the referenced tool, <code>null</code> if the request has none. */
	private static Object definition(Map<String, Object> request, Object reference) {
		return tools(request).stream()
			.filter(tool -> map(tool).get(NAME).equals(map(reference).get(TOOL_NAME)))
			.findFirst()
			.orElse(null);
	}

	/** The value with each reference in it replaced by the definition of the tool. */
	private static Object expanded(Map<String, Object> request, Object value) {
		if (isReference(value)) {
			return Map.of(TOOL_REFERENCE, definition(request, value));
		}
		if (value instanceof List<?> elements) {
			return elements.stream().map(element -> expanded(request, element)).toList();
		}
		if (value instanceof Map<?, ?>) {
			Map<String, Object> result = new LinkedHashMap<>(map(value));
			result.replaceAll((name, content) -> expanded(request, content));
			return result;
		}
		return value;
	}

	/**
	 * The signature of a thinking block.
	 *
	 * @param request
	 *        The request the system prompt and the tools are taken from.
	 * @param messages
	 *        The messages before the answer with the block.
	 * @param answer
	 *        The blocks before it in the same answer.
	 * @param text
	 *        The text of the block.
	 */
	private static String signature(Map<String, Object> request, List<Object> messages, List<Object> answer,
			String text) {
		List<Object> tools = tools(request).stream().filter(tool -> !isDeferred(tool)).toList();
		StringBuilder covered = new StringBuilder();
		appendCanonical(covered, request.get(SYSTEM));
		appendCanonical(covered, tools);
		appendCanonical(covered, expanded(request, messages));
		appendCanonical(covered, answer);
		appendCanonical(covered, text);
		try {
			return "sig-" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
				.digest(covered.toString().getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/** The opaque data of a redacted thinking block with the given name. */
	private static String redactedData(Map<String, Object> request, List<Object> messages, List<Object> answer,
			String name) {
		return name + ":" + signature(request, messages, answer, name);
	}

	private static String redactedName(Map<String, Object> block) {
		String data = (String) block.get(DATA);
		return data.substring(0, Math.max(0, data.indexOf(':')));
	}

	/** Writes the value independent of the order of its fields, without cache marks. */
	private static void appendCanonical(StringBuilder out, Object value) {
		if (value instanceof Map<?, ?>) {
			out.append('{');
			new TreeMap<>(map(value)).forEach((name, content) -> {
				if (!CACHE_CONTROL.equals(name)) {
					out.append(json(name)).append(':');
					appendCanonical(out, content);
					out.append(',');
				}
			});
			out.append('}');
		} else if (value instanceof List<?> elements) {
			out.append('[');
			for (Object element : elements) {
				appendCanonical(out, element);
				out.append(',');
			}
			out.append(']');
		} else if (value instanceof String string) {
			out.append(json(string));
		} else if (value instanceof Number number) {
			out.append(number.doubleValue());
		} else {
			out.append(value);
		}
	}

	private static List<String> thinkingOf(Map<String, Object> request) {
		List<String> result = new ArrayList<>();
		for (Object message : list(request.get(MESSAGES))) {
			if (map(message).get(CONTENT) instanceof List<?> content) {
				for (Object block : content) {
					if (THINKING.equals(map(block).get(TYPE))) {
						result.add((String) map(block).get(THINKING));
					} else if (REDACTED_THINKING.equals(map(block).get(TYPE))) {
						result.add(redactedName(map(block)));
					}
				}
			}
		}
		return result;
	}

	/** The answer to the given request as event stream, its thinking signed. */
	private String stream(Map<String, Object> request, List<Block> blocks) {
		StringBuilder out = new StringBuilder();
		event(out, "message_start", Map.of("message", Map.of("id", "msg_" + ++_answerCount, TYPE, "message",
			"role", "assistant", "model", "claude", "usage", Map.of("input_tokens", 10, "output_tokens", 0))));
		List<Object> answer = new ArrayList<>();
		boolean callsTool = false;
		for (int index = 0; index < blocks.size(); index++) {
			Map<String, Object> block = new LinkedHashMap<>(blocks.get(index)._json);
			String type = (String) block.get(TYPE);
			Map<String, Object> start = new LinkedHashMap<>(Map.of(TYPE, type));
			List<Map<String, Object>> deltas = new ArrayList<>();
			switch (type) {
				case THINKING -> {
					String text = (String) block.get(THINKING);
					block.put(SIGNATURE, signature(request, list(request.get(MESSAGES)), answer, text));
					deltas.add(Map.of(TYPE, "thinking_delta", THINKING, text));
					deltas.add(Map.of(TYPE, "signature_delta", SIGNATURE, block.get(SIGNATURE)));
				}
				case REDACTED_THINKING -> {
					String data =
						redactedData(request, list(request.get(MESSAGES)), answer, (String) block.get(DATA));
					block.put(DATA, data);
					start.put(DATA, data);
				}
				case TEXT -> deltas.add(Map.of(TYPE, "text_delta", TEXT, block.get(TEXT)));
				default -> {
					callsTool = true;
					start.put("id", block.get("id"));
					start.put("name", block.get("name"));
					deltas.add(Map.of(TYPE, "input_json_delta", "partial_json", json(block.get("input"))));
				}
			}
			event(out, "content_block_start", Map.of("index", index, "content_block", start));
			for (Map<String, Object> delta : deltas) {
				event(out, "content_block_delta", Map.of("index", index, "delta", delta));
			}
			event(out, "content_block_stop", Map.of("index", index));
			answer.add(block);
		}
		event(out, "message_delta", Map.of("delta", Map.of("stop_reason", callsTool ? TOOL_USE : "end_turn"),
			"usage", Map.of("output_tokens", 20)));
		event(out, "message_stop", Map.of());
		return out.toString();
	}

	private static void event(StringBuilder out, String type, Map<String, Object> fields) {
		Map<String, Object> data = new LinkedHashMap<>();
		data.put(TYPE, type);
		data.putAll(fields);
		out.append("event: ").append(type).append("\ndata: ").append(json(data)).append("\n\n");
	}

	private static String json(Object value) {
		StringW out = new StringW();
		try (JsonWriter json = new JsonWriter(out)) {
			JsonUtil.writeJsonValue(json, value);
		} catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
		return out.toString();
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> map(Object value) {
		return (Map<String, Object>) value;
	}

	@SuppressWarnings("unchecked")
	private static List<Object> list(Object value) {
		return (List<Object>) value;
	}
}
