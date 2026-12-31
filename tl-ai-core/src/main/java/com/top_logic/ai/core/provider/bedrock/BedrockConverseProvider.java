/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.bedrock;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.provider.AbstractStreamingProvider;
import com.top_logic.ai.core.provider.ContentBlockAccumulator;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.StreamEvent;
import com.top_logic.ai.core.provider.StreamHandler;

import de.haumacher.msgbuf.json.JsonReader;

/**
 * {@link AbstractStreamingProvider} for the AWS Bedrock Converse streaming API
 * ({@code /model/{modelId}/converse-stream}).
 *
 * <p>Uses the binary {@code application/vnd.amazon.eventstream} framing decoded by
 * {@link EventStreamReader}. Request serialization is delegated to
 * {@link BedrockConverseRequestBuilder}.</p>
 *
 * <p>The base URL is mandatory — no default is provided because the caller supplies the
 * gateway or regional AWS endpoint.</p>
 *
 * <p>Thread-safe: a single instance handles concurrent streams.</p>
 */
public class BedrockConverseProvider extends AbstractStreamingProvider {

	/** Block type of the {@link ContentBlockAccumulator} for a text block. */
	private static final String TEXT_BLOCK = "text";

	/** Block type of the {@link ContentBlockAccumulator} for a thinking block. */
	private static final String THINKING_BLOCK = "thinking";

	/** Block type of the {@link ContentBlockAccumulator} for a tool call. */
	private static final String TOOL_USE_BLOCK = "tool_use";

	/**
	 * The {@code stopReason} of a reply that the context window of the model cut off: input and
	 * reply filled it before the output limit of the request was reached.
	 */
	static final String STOP_CONTEXT_WINDOW_EXCEEDED = "model_context_window_exceeded";

	/** Field of a {@code contentBlockDelta} payload with the delta. */
	private static final String DELTA = "delta";

	/** Field of a {@link #DELTA} with the text of a text block. */
	private static final String DELTA_TEXT = "text";

	/** Field of a {@link #DELTA} with the part of a tool call. */
	private static final String DELTA_TOOL_USE = "toolUse";

	/** Field of a {@link #DELTA_TOOL_USE} with the partial JSON arguments. */
	private static final String TOOL_USE_INPUT = "input";

	/**
	 * Field of a {@link BedrockConverseRequestBuilder#REASONING_CONTENT} delta with the reasoning
	 * text.
	 */
	private static final String REASONING_DELTA_TEXT = "text";

	/**
	 * Field of a {@link BedrockConverseRequestBuilder#REASONING_CONTENT} delta with the signature of
	 * the reasoning.
	 */
	private static final String REASONING_DELTA_SIGNATURE = "signature";

	/**
	 * Catalog ID stamped onto the thinking blocks this provider produces.
	 *
	 * <p>
	 * Their continuity tokens only mean something here, so the origin has to travel with them:
	 * it is what lets a later request to another provider drop them instead of being rejected.
	 * </p>
	 */
	private final String _catalogProviderId;

	/**
	 * Creates a {@link BedrockConverseProvider} with a shared default {@link HttpClient}.
	 *
	 * @param credentials
	 *        Authentication of the requests to the Bedrock endpoint.
	 * @param baseUrl
	 *        The provider base URL (e.g. {@code https://bedrock-runtime.us-east-1.amazonaws.com}).
	 *        Mandatory — no default.
	 */
	public BedrockConverseProvider(CredentialProvider credentials, String baseUrl) {
		this(credentials, baseUrl, defaultHttpClient());
	}

	/**
	 * Creates a {@link BedrockConverseProvider} with a caller-supplied {@link HttpClient}.
	 *
	 * @param credentials
	 *        Authentication of the requests to the Bedrock endpoint.
	 * @param baseUrl
	 *        The provider base URL. Mandatory.
	 * @param httpClient
	 *        The HTTP client to use.
	 */
	public BedrockConverseProvider(CredentialProvider credentials, String baseUrl, HttpClient httpClient) {
		super(credentials, baseUrl, httpClient);
		_catalogProviderId = BedrockConverseProviderConfig.DEFAULT_CATALOG_PROVIDER_ID;
	}

	/**
	 * Creates a {@link BedrockConverseProvider} with configurable timeouts and custom headers.
	 *
	 * @param credentials
	 *        Authentication of the requests to the Bedrock endpoint.
	 * @param tls
	 *        The client TLS of the connections, <code>null</code> for the default TLS settings of
	 *        the JVM.
	 * @param baseUrl
	 *        The provider base URL. Mandatory.
	 * @param connectTimeoutSeconds
	 *        TCP connect timeout in seconds.
	 * @param requestTimeoutSeconds
	 *        Per-request timeout in seconds.
	 * @param customHeaders
	 *        Additional HTTP headers applied after all provider-specific headers.
	 * @param catalogProviderId
	 *        The {@link com.top_logic.ai.core.provider.LLMProviderConfig#getCatalogProviderId()
	 *        catalog provider ID} of the configured provider, stamped onto the thinking blocks it
	 *        produces; <code>null</code> if none is configured.
	 */
	public BedrockConverseProvider(CredentialProvider credentials, ClientTLS tls, String baseUrl,
			int connectTimeoutSeconds, int requestTimeoutSeconds,
			Map<String, String> customHeaders, String catalogProviderId) {
		super(credentials, tls, baseUrl, connectTimeoutSeconds,
			Duration.ofSeconds(requestTimeoutSeconds), customHeaders);
		_catalogProviderId = catalogProviderId;
	}

	/**
	 * A Claude model is asked as the Anthropic API asks it, see {@link BedrockConverseRequestBuilder}:
	 * with an output limit, from which also the budget of its thinking is derived.
	 */
	@Override
	public boolean requiresOutputLimit(String model) {
		return BedrockConverseProviderConfig.isClaude(model);
	}

	@Override
	protected String endpointPath(ProviderRequest request) {
		// URLEncoder is form-encoding (space -> '+'), which is technically not RFC 3986 path
		// encoding. Bedrock model IDs contain no spaces or reserved characters, so the output
		// is identical to strict percent-encoding for these inputs.
		return "/model/" + URLEncoder.encode(request.model(), StandardCharsets.UTF_8) + "/converse-stream";
	}

	@Override
	protected String acceptHeader() {
		return "application/vnd.amazon.eventstream";
	}

	@Override
	protected String buildRequestJson(ProviderRequest request) throws ProviderException {
		return BedrockConverseRequestBuilder.buildRequestJson(request);
	}

	@Override
	protected void processStream(InputStream input, StreamHandler handler)
			throws IOException, ProviderException {

		String finishReason = "end_turn";
		int inputTokens = 0;
		int outputTokens = 0;
		int cacheReadTokens = 0;
		int cacheWriteTokens = 0;
		boolean metadataReceived = false;
		ContentBlockAccumulator accumulator = new ContentBlockAccumulator();
		// The redacted reasoning of the current block; its deltas are encoded one by one.
		ByteArrayOutputStream redacted = new ByteArrayOutputStream();

		handler.onEvent(new StreamEvent.StreamStart());

		try (EventStreamReader reader = new EventStreamReader(input)) {
			EventStreamReader.Message message;
			while ((message = reader.next()) != null) {
				Map<String, String> headers = message.headers();

				// Exception frames: emit an Error event and stop.
				String messageType = headers.get(":message-type");
				if ("exception".equals(messageType) || headers.containsKey(":exception-type")) {
					String payload = message.payloadString();
					String parsed = parseBedrockErrorMessage(payload);
					String errorMsg = parsed == null ? payload : parsed;
					handler.onEvent(new StreamEvent.Error(errorMsg,
						exceptionKind(headers.get(":exception-type"), errorMsg)));
					return;
				}

				String eventType = headers.get(":event-type");
				if (eventType == null) {
					continue;
				}

				switch (eventType) {
					case "messageStart" -> {
						// No StreamEvent emitted; role is always "assistant".
					}

					case "contentBlockStart" -> {
						String payload = message.payloadString();
						int wireIndex = parseContentBlockIndex(payload);
						String[] toolUseIdAndName = parseToolUseStartBlock(payload);
						if (toolUseIdAndName != null) {
							int index = accumulator.openBlock(wireIndex, TOOL_USE_BLOCK,
								toolUseIdAndName[0], toolUseIdAndName[1]);
							handler.onEvent(new StreamEvent.ToolCallStart(
								index, toolUseIdAndName[0], toolUseIdAndName[1]));
						}
						// Text and reasoning blocks have no contentBlockStart — they open lazily in
						// contentBlockDelta.
					}

					case "contentBlockDelta" -> {
						String payload = message.payloadString();
						int wireIndex = parseContentBlockIndex(payload);
						Integer open = accumulator.contentIndex(wireIndex);
						Delta delta = parseDelta(payload);
						if (delta.redacted() != null) {
							// Opens no block, so it takes no content index.
							redacted.writeBytes(delta.redacted());
						}
						if (delta.text() != null && !delta.text().isEmpty()) {
							int index;
							if (open == null) {
								index = accumulator.openBlock(wireIndex, TEXT_BLOCK, null, null);
								handler.onEvent(new StreamEvent.TextStart(index));
							} else {
								index = open.intValue();
							}
							accumulator.appendText(index, delta.text());
							handler.onEvent(new StreamEvent.TextDelta(index, delta.text()));
						} else if (delta.toolInput() != null) {
							if (open != null) {
								accumulator.appendArguments(open.intValue(), delta.toolInput());
								handler.onEvent(new StreamEvent.ToolCallDelta(open.intValue(), delta.toolInput()));
							}
						} else if (delta.reasoningText() != null || delta.signature() != null) {
							int index;
							if (open == null) {
								index = accumulator.openBlock(wireIndex, THINKING_BLOCK, null, null);
								handler.onEvent(new StreamEvent.ThinkingStart(index));
							} else {
								index = open.intValue();
							}
							String reasoning = delta.reasoningText();
							if (reasoning != null && !reasoning.isEmpty()) {
								accumulator.appendText(index, reasoning);
								handler.onEvent(new StreamEvent.ThinkingDelta(index, reasoning));
							}
							if (delta.signature() != null && !delta.signature().isEmpty()) {
								accumulator.setContinuityToken(index, delta.signature());
							}
						}
					}

					case "contentBlockStop" -> {
						if (redacted.size() > 0) {
							accumulator.addRedacted(Base64.getEncoder().encodeToString(redacted.toByteArray()));
							redacted.reset();
						}
						String payload = message.payloadString();
						Integer open = accumulator.contentIndex(parseContentBlockIndex(payload));
						String blockType = open == null ? null : accumulator.getBlockType(open.intValue());
						if (blockType != null) {
							int index = open.intValue();
							switch (blockType) {
								case TEXT_BLOCK -> handler.onEvent(new StreamEvent.TextEnd(index));
								case THINKING_BLOCK -> handler.onEvent(new StreamEvent.ThinkingEnd(index));
								case TOOL_USE_BLOCK -> handler.onEvent(new StreamEvent.ToolCallEnd(index));
								default -> { /* Unknown block type — ignore. */ }
							}
						}
					}

					case "messageStop" -> {
						finishReason = parseStopReason(message.payloadString());
					}

					case "metadata" -> {
						if (!metadataReceived) {
							metadataReceived = true;
							String payload = message.payloadString();
							int[] usage = parseUsage(payload);
							inputTokens = usage[0];
							outputTokens = usage[1];
							cacheReadTokens = usage[2];
							cacheWriteTokens = usage[3];
							handler.onEvent(new StreamEvent.MessageComplete(
								"", "",
								finishReason,
								new TokenUsage(inputTokens, outputTokens, 0, cacheReadTokens,
									cacheWriteTokens),
								accumulator.buildContentParts(_catalogProviderId)));
						}
					}

					default -> { /* Ignore unknown event types. */ }
				}
			}
		}

		// If the stream ended without a metadata event, emit a best-effort MessageComplete.
		if (!metadataReceived) {
			handler.onEvent(new StreamEvent.MessageComplete(
				"", "",
				finishReason,
				new TokenUsage(inputTokens, outputTokens, 0, cacheReadTokens, cacheWriteTokens),
				accumulator.buildContentParts(_catalogProviderId)));
		}
	}

	@Override
	protected void handleErrorResponse(HttpResponse<InputStream> response)
			throws ProviderException {
		int status = response.statusCode();
		String body = drainResponseBody(response);
		Duration retryAfter = parseRetryAfter(response.headers());

		String message = parseBedrockErrorMessage(body);
		if (message == null || message.isBlank()) {
			message = body;
		}

		ProviderException.Kind kind = switch (status) {
			case 401, 403 -> ProviderException.Kind.AUTHENTICATION;
			case 429 -> throttlingKind(message);
			default -> {
				if (status >= 500) {
					yield ProviderException.Kind.OVERLOADED;
				}
				yield ProviderException.Kind.INVALID_REQUEST;
			}
		};

		throw new ProviderException(kind, status, message, retryAfter, requestId(response.headers()), null);
	}

	/**
	 * What the message of a throttled request contains if the quota of a day is used up. Amazon Bedrock
	 * reports it with the same exception and status as the quotas per minute, so that only the message
	 * tells it apart.
	 */
	private static final String DAILY_QUOTA = "tokens per day";

	private static ProviderException.Kind throttlingKind(String message) {
		return message.contains(DAILY_QUOTA) ? ProviderException.Kind.USAGE_LIMIT
			: ProviderException.Kind.RATE_LIMITED;
	}

	/**
	 * Classifies an exception reported within the stream.
	 *
	 * @param type
	 *        The {@code :exception-type} of the frame, or <code>null</code>.
	 */
	private static ProviderException.Kind exceptionKind(String type, String message) {
		return switch (type == null ? "" : type) {
			case "throttlingException" -> throttlingKind(message);
			case "internalServerException", "modelStreamErrorException", "serviceUnavailableException" ->
				ProviderException.Kind.OVERLOADED;
			default -> ProviderException.Kind.INVALID_REQUEST;
		};
	}

	// ---- JSON parsing helpers (inline, no msgbuf-generated DTOs for trivial fields) ----

	/**
	 * Extracts {@code contentBlockIndex} from a Bedrock content-block event payload.
	 */
	private static int parseContentBlockIndex(String payload) {
		try (JsonReader json = jsonReader(payload)) {
			json.beginObject();
			while (json.hasNext()) {
				String name = json.nextName();
				if ("contentBlockIndex".equals(name)) {
					return json.nextInt();
				}
				json.skipValue();
			}
		} catch (Exception e) {
			// Ignore parse errors — return 0 as safe default.
		}
		return 0;
	}

	/**
	 * Extracts {@code toolUseId} and {@code name} from a {@code contentBlockStart} payload.
	 *
	 * @return two-element array {@code [toolUseId, name]}, or {@code null} if no toolUse block.
	 */
	private static String[] parseToolUseStartBlock(String payload) {
		// payload: {"contentBlockIndex":N,"start":{"toolUse":{"toolUseId":"...","name":"..."}}}
		String toolUseId = null;
		String name = null;
		try (JsonReader json = jsonReader(payload)) {
			json.beginObject();
			while (json.hasNext()) {
				String key = json.nextName();
				if ("start".equals(key)) {
					json.beginObject();
					while (json.hasNext()) {
						if ("toolUse".equals(json.nextName())) {
							json.beginObject();
							while (json.hasNext()) {
								switch (json.nextName()) {
									case "toolUseId" -> toolUseId = json.nextString();
									case "name" -> name = json.nextString();
									default -> json.skipValue();
								}
							}
							json.endObject();
						} else {
							json.skipValue();
						}
					}
					json.endObject();
				} else {
					json.skipValue();
				}
			}
		} catch (Exception e) {
			// Fall through — return null if toolUse not found.
		}
		if (toolUseId != null && name != null) {
			return new String[] { toolUseId, name };
		}
		return null;
	}

	/**
	 * The content of a {@code contentBlockDelta}.
	 *
	 * @param text
	 *        The {@code delta.text} of a text block, <code>null</code> if absent.
	 * @param toolInput
	 *        The partial JSON arguments {@code delta.toolUse.input} of a tool call,
	 *        <code>null</code> if absent.
	 * @param reasoningText
	 *        The {@code delta.reasoningContent.text} of a reasoning block, <code>null</code> if
	 *        absent.
	 * @param signature
	 *        The {@code delta.reasoningContent.signature} of a reasoning block, <code>null</code>
	 *        if absent.
	 * @param redacted
	 *        The decoded {@code delta.reasoningContent.redactedContent} of a reasoning block,
	 *        <code>null</code> if absent.
	 */
	private record Delta(String text, String toolInput, String reasoningText, String signature, byte[] redacted) {
		// Values only.
	}

	/**
	 * Reads the {@code delta} of a {@code contentBlockDelta} payload.
	 */
	private static Delta parseDelta(String payload) {
		// payload: {"contentBlockIndex":N,"delta":{"text":"..."}}
		//      or  {"contentBlockIndex":N,"delta":{"toolUse":{"input":"..."}}}
		//      or  {"contentBlockIndex":N,"delta":{"reasoningContent":{"text":"..."|"signature":"..."|"redactedContent":"..."}}}
		String text = null;
		String toolInput = null;
		String reasoningText = null;
		String signature = null;
		byte[] redacted = null;
		try (JsonReader json = jsonReader(payload)) {
			json.beginObject();
			while (json.hasNext()) {
				if (!DELTA.equals(json.nextName())) {
					json.skipValue();
					continue;
				}
				json.beginObject();
				while (json.hasNext()) {
					switch (json.nextName()) {
						case DELTA_TEXT -> text = json.nextString();
						case DELTA_TOOL_USE -> {
							json.beginObject();
							while (json.hasNext()) {
								if (TOOL_USE_INPUT.equals(json.nextName())) {
									toolInput = json.nextString();
								} else {
									json.skipValue();
								}
							}
							json.endObject();
						}
						case BedrockConverseRequestBuilder.REASONING_CONTENT -> {
							json.beginObject();
							while (json.hasNext()) {
								switch (json.nextName()) {
									case REASONING_DELTA_TEXT -> reasoningText = json.nextString();
									case REASONING_DELTA_SIGNATURE -> signature = json.nextString();
									case BedrockConverseRequestBuilder.REDACTED_CONTENT ->
										redacted = Base64.getDecoder().decode(json.nextString());
									default -> json.skipValue();
								}
							}
							json.endObject();
						}
						default -> json.skipValue();
					}
				}
				json.endObject();
			}
		} catch (Exception e) {
			// Return whatever was parsed so far.
		}
		return new Delta(text, toolInput, reasoningText, signature, redacted);
	}

	/**
	 * Extracts and normalises {@code stopReason} from a {@code messageStop} payload.
	 *
	 * <p>Maps {@code stop_sequence} to {@code "end_turn"} for consistency with the rest of the
	 * agent loop, {@link #STOP_CONTEXT_WINDOW_EXCEEDED} to
	 * {@link AssistantMessage#FINISH_CONTEXT_WINDOW}; all other values are returned as-is.</p>
	 */
	static String parseStopReason(String payload) {
		// payload: {"stopReason":"end_turn"|"tool_use"|"max_tokens"|"stop_sequence"|...}
		try (JsonReader json = jsonReader(payload)) {
			json.beginObject();
			while (json.hasNext()) {
				if ("stopReason".equals(json.nextName())) {
					String raw = json.nextString();
					if (STOP_CONTEXT_WINDOW_EXCEEDED.equals(raw)) {
						return AssistantMessage.FINISH_CONTEXT_WINDOW;
					}
					return "stop_sequence".equals(raw) ? "end_turn" : raw;
				}
				json.skipValue();
			}
		} catch (Exception e) {
			// Fall through.
		}
		return "end_turn";
	}

	/**
	 * Extracts token counts from a {@code metadata} payload.
	 *
	 * @return four-element int array
	 *         {@code [inputTokens, outputTokens, cacheReadTokens, cacheWriteTokens]}.
	 */
	private static int[] parseUsage(String payload) {
		// payload: {"usage":{"inputTokens":I,"outputTokens":O,
		//                    "cacheReadInputTokens":R?,"cacheWriteInputTokens":W?,...},...}
		int inputTokens = 0;
		int outputTokens = 0;
		int cacheReadTokens = 0;
		int cacheWriteTokens = 0;
		try (JsonReader json = jsonReader(payload)) {
			json.beginObject();
			while (json.hasNext()) {
				if ("usage".equals(json.nextName())) {
					json.beginObject();
					while (json.hasNext()) {
						switch (json.nextName()) {
							case "inputTokens" -> inputTokens = json.nextInt();
							case "outputTokens" -> outputTokens = json.nextInt();
							case "cacheReadInputTokens" -> cacheReadTokens = json.nextInt();
							case "cacheWriteInputTokens" -> cacheWriteTokens = json.nextInt();
							default -> json.skipValue();
						}
					}
					json.endObject();
				} else {
					json.skipValue();
				}
			}
		} catch (Exception e) {
			// Return whatever was parsed so far.
		}
		return new int[] { inputTokens, outputTokens, cacheReadTokens, cacheWriteTokens };
	}

	/**
	 * Extracts the {@code message} field from a Bedrock error response JSON body.
	 *
	 * @return the message string, or {@code null} if the field is absent or parsing fails.
	 */
	private static String parseBedrockErrorMessage(String body) {
		try (JsonReader json = jsonReader(body)) {
			json.beginObject();
			while (json.hasNext()) {
				if ("message".equals(json.nextName())) {
					return json.nextString();
				}
				json.skipValue();
			}
		} catch (Exception e) {
			// Fall through.
		}
		return null;
	}
}
