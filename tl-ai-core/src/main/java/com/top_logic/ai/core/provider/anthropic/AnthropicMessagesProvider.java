/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.anthropic;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.provider.AbstractStreamingProvider;
import com.top_logic.ai.core.provider.ContentBlockAccumulator;
import com.top_logic.ai.core.provider.ErrorClassifier;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.SSEReader;
import com.top_logic.ai.core.provider.StreamEvent;
import com.top_logic.ai.core.provider.StreamHandler;
import com.top_logic.ai.core.provider.anthropic.messages.ContentBlockDeltaEvent;
import com.top_logic.ai.core.provider.anthropic.messages.ContentBlockInfo;
import com.top_logic.ai.core.provider.anthropic.messages.ContentBlockStartEvent;
import com.top_logic.ai.core.provider.anthropic.messages.ContentBlockStopEvent;
import com.top_logic.ai.core.provider.anthropic.messages.DeltaInfo;
import com.top_logic.ai.core.provider.anthropic.messages.MessageDeltaEvent;
import com.top_logic.ai.core.provider.anthropic.messages.MessageDeltaInfo;
import com.top_logic.ai.core.provider.anthropic.messages.MessageInfo;
import com.top_logic.ai.core.provider.anthropic.messages.MessageStartEvent;
import com.top_logic.ai.core.provider.anthropic.messages.UsageInfo;

import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonToken;

/**
 * {@link AbstractStreamingProvider} for the Anthropic Messages API.
 *
 * <p>Uses {@link HttpClient} for HTTP and msgbuf {@link JsonReader} for JSON. Serialization is
 * delegated to {@link AnthropicRequestBuilder}.
 * Thread-safe: a single instance handles concurrent streams.</p>
 */
public class AnthropicMessagesProvider extends AbstractStreamingProvider {

	/**
	 * Request header carrying the API key of the Anthropic Messages API.
	 */
	public static final String API_KEY_HEADER = "x-api-key";

	/**
	 * Request header carrying the version of the Anthropic Messages API.
	 */
	public static final String VERSION_HEADER = "anthropic-version";

	private static final String DEFAULT_BASE_URL = "https://api.anthropic.com";

	/** The count in {@link UsageInfo#getOutputTokensDetails()} of the tokens spent on thinking. */
	private static final String THINKING_TOKENS = "thinking_tokens";

	private static final String DEFAULT_API_VERSION = "2023-06-01";

	/**
	 * The {@code stop_reason} of a reply that the context window of the model cut off: input and
	 * reply filled it before the output limit of the request was reached.
	 */
	static final String STOP_CONTEXT_WINDOW_EXCEEDED = "model_context_window_exceeded";

	private final String _apiVersion;

	/**
	 * Catalog ID stamped onto the thinking blocks this provider produces.
	 *
	 * <p>
	 * Their continuity tokens only mean something here, so the origin has to travel with them:
	 * it is what lets a later request to another provider drop them instead of being rejected.
	 * </p>
	 */
	private final String _catalogProviderId;

	/** Creates an {@link AnthropicMessagesProvider}. */
	public AnthropicMessagesProvider(CredentialProvider credentials) {
		this(credentials, DEFAULT_BASE_URL, DEFAULT_API_VERSION);
	}

	/** Creates an {@link AnthropicMessagesProvider}. */
	public AnthropicMessagesProvider(CredentialProvider credentials, String baseUrl, String apiVersion) {
		this(credentials, baseUrl, apiVersion, defaultHttpClient());
	}

	/** Creates an {@link AnthropicMessagesProvider}. */
	public AnthropicMessagesProvider(CredentialProvider credentials, String baseUrl, String apiVersion, HttpClient httpClient) {
		super(credentials, baseUrl, httpClient);
		_apiVersion = Objects.requireNonNull(apiVersion, "API version must not be null.");
		_catalogProviderId = AnthropicProviderConfig.DEFAULT_CATALOG_PROVIDER_ID;
	}

	/**
	 * Creates an {@link AnthropicMessagesProvider} with configurable timeouts and headers.
	 *
	 * @param tls
	 *        The client TLS of the connections, <code>null</code> for the default TLS settings of
	 *        the JVM.
	 * @param catalogProviderId
	 *        The {@link com.top_logic.ai.core.provider.LLMProviderConfig#getCatalogProviderId()
	 *        catalog provider ID} of the configured provider, stamped onto the thinking blocks it
	 *        produces; <code>null</code> if none is configured.
	 */
	public AnthropicMessagesProvider(CredentialProvider credentials, ClientTLS tls, String baseUrl, String apiVersion,
			int connectTimeoutSeconds, int requestTimeoutSeconds, Map<String, String> customHeaders,
			String catalogProviderId) {
		super(credentials, tls, baseUrl, connectTimeoutSeconds,
			Duration.ofSeconds(requestTimeoutSeconds), customHeaders);
		_apiVersion = Objects.requireNonNull(apiVersion, "API version must not be null.");
		_catalogProviderId = catalogProviderId;
	}

	/**
	 * The version of the Messages API this provider speaks.
	 */
	protected final String apiVersion() {
		return _apiVersion;
	}

	/**
	 * The Messages API requires {@code max_tokens} in every request.
	 */
	@Override
	public boolean requiresOutputLimit(String model) {
		return true;
	}

	@Override
	protected String endpointPath(ProviderRequest request) {
		return "/v1/messages";
	}

	@Override
	protected void addExtraHeaders(HttpRequest.Builder builder) {
		builder.header(VERSION_HEADER, _apiVersion);
	}

	@Override
	protected String buildRequestJson(ProviderRequest request) throws ProviderException {
		return AnthropicRequestBuilder.buildRequestJson(request);
	}

	/** The share of the output tokens spent on thinking, 0 when the given usage does not report it. */
	private static int thinkingTokens(UsageInfo usage) {
		return usage.getOutputTokensDetails() instanceof Map<?, ?> details
			&& details.get(THINKING_TOKENS) instanceof Number count ? count.intValue() : 0;
	}

	@Override
	protected void processStream(InputStream input, StreamHandler handler)
			throws IOException, ProviderException {

		String messageId = null;
		String model = null;
		String finishReason = null;
		int inputTokens = 0, outputTokens = 0, thinkingTokens = 0, cacheReadTokens = 0, cacheWriteTokens = 0;
		ContentBlockAccumulator accumulator = new ContentBlockAccumulator();

		handler.onEvent(new StreamEvent.StreamStart());

		SSEReader.Event event;
		try (SSEReader sse = new SSEReader(input)) {
		while ((event = sse.next()) != null) {
			String data = event.data();
			if (data == null || data.isEmpty()) continue;

			switch (event.event()) {
				case "message_start" -> {
					MessageStartEvent e = MessageStartEvent.readMessageStartEvent(jsonReader(data));
					MessageInfo msg = e.getMessage();
					messageId = msg.getId();
					model = msg.getModel();
					UsageInfo u = msg.getUsage();
					if (u != null) {
						inputTokens = u.getInputTokens();
						outputTokens = u.getOutputTokens();
						cacheReadTokens = u.getCacheReadInputTokens();
						cacheWriteTokens = u.getCacheCreationInputTokens();
						handler.onEvent(new StreamEvent.UsageReported(
							new TokenUsage(inputTokens, outputTokens, 0, cacheReadTokens, cacheWriteTokens)));
					}
				}

				case "content_block_start" -> {
					ContentBlockStartEvent e = ContentBlockStartEvent.readContentBlockStartEvent(jsonReader(data));
					ContentBlockInfo block = e.getContentBlock();
					String type = block.getType();
					switch (type) {
						case "text" -> {
							int idx = accumulator.openBlock(e.getIndex(), type, null, null);
							handler.onEvent(new StreamEvent.TextStart(idx));
						}
						case "thinking" -> {
							int idx = accumulator.openBlock(e.getIndex(), type, null, null);
							handler.onEvent(new StreamEvent.ThinkingStart(idx));
						}
						case "tool_use" -> {
							int idx = accumulator.openBlock(e.getIndex(), type, block.getId(), block.getName());
							if (block.getId() != null && block.getName() != null) {
								handler.onEvent(new StreamEvent.ToolCallStart(idx, block.getId(), block.getName()));
							}
						}
						// Takes no content index, so the indices of the following blocks stay consecutive.
						case AnthropicRequestBuilder.REDACTED_THINKING -> accumulator.addRedacted(block.getData());
						default -> {
							// A block of unknown type is not kept and takes no content index either.
						}
					}
				}

				case "content_block_delta" -> {
					ContentBlockDeltaEvent e = ContentBlockDeltaEvent.readContentBlockDeltaEvent(jsonReader(data));
					DeltaInfo delta = e.getDelta();
					Integer open = accumulator.contentIndex(e.getIndex());
					if (open == null) {
						continue;
					}
					int idx = open.intValue();

					switch (delta.getType()) {
						case "text_delta" -> {
							if (delta.getText() != null) {
								accumulator.appendText(idx, delta.getText());
								handler.onEvent(new StreamEvent.TextDelta(idx, delta.getText()));
							}
						}
						case "thinking_delta" -> {
							String text = delta.getThinking();
							if (text != null && !text.isEmpty()) {
								accumulator.appendText(idx, text);
								handler.onEvent(new StreamEvent.ThinkingDelta(idx, text));
							}
						}
						case "input_json_delta" -> {
							if (delta.getPartialJson() != null) {
								accumulator.appendArguments(idx, delta.getPartialJson());
								handler.onEvent(new StreamEvent.ToolCallDelta(idx, delta.getPartialJson()));
							}
						}
						case "signature_delta" -> {
							String sig = delta.getSignature();
							if (sig != null && !sig.isEmpty()) {
								accumulator.setContinuityToken(idx, sig);
							}
						}
					}
				}

				case "content_block_stop" -> {
					ContentBlockStopEvent e = ContentBlockStopEvent.readContentBlockStopEvent(jsonReader(data));
					Integer open = accumulator.contentIndex(e.getIndex());
					String blockType = open == null ? null : accumulator.getBlockType(open.intValue());
					if (blockType != null) {
						int idx = open.intValue();
						switch (blockType) {
							case "text" -> handler.onEvent(new StreamEvent.TextEnd(idx));
							case "thinking" -> handler.onEvent(new StreamEvent.ThinkingEnd(idx));
							case "tool_use" -> handler.onEvent(new StreamEvent.ToolCallEnd(idx));
						}
					}
				}

				case "message_delta" -> {
					MessageDeltaEvent e = MessageDeltaEvent.readMessageDeltaEvent(jsonReader(data));
					MessageDeltaInfo d = e.getDelta();
					if (d != null && d.getStopReason() != null && !d.getStopReason().isEmpty()) {
						finishReason = finishReason(d.getStopReason());
					}
					UsageInfo u = e.getUsage();
					if (u != null) {
						// The counts of the event are cumulative: they include what message_start stated.
						outputTokens = Math.max(outputTokens, u.getOutputTokens());
						thinkingTokens = thinkingTokens(u);
					}
				}

				case "message_stop" -> {
					handler.onEvent(new StreamEvent.MessageComplete(
						messageId, model,
						finishReason != null ? finishReason : "end_turn",
						new TokenUsage(inputTokens, outputTokens, thinkingTokens, cacheReadTokens, cacheWriteTokens),
						accumulator.buildContentParts(_catalogProviderId)));
				}

				case "error" -> {
					ErrorBody error = parseError(data);
					ProviderException.Kind kind = classifyError(error, 0);
					handler.onEvent(new StreamEvent.Error(error.message(), kind, limitEnd(kind, error)));
				}

				default -> { /* Ignore unknown event types. */ }
			}
		}
		}
	}

	@Override
	protected void handleErrorResponse(HttpResponse<InputStream> response) throws ProviderException {
		int status = response.statusCode();
		String body = drainResponseBody(response);

		Duration retryAfter = parseRetryAfter(response.headers());
		ErrorBody error = parseError(body);
		ProviderException.Kind kind = classifyError(error, status);

		throw new ProviderException(kind, status, error.message(), retryAfter, requestId(response.headers()),
			limitEnd(kind, error), null);
	}

	/**
	 * The kind of an error response.
	 *
	 * @param error
	 *        The parsed body of the response.
	 * @param statusCode
	 *        The HTTP status of the response.
	 */
	protected ProviderException.Kind classifyError(ErrorBody error, int statusCode) {
		if (SPEND_LIMIT_CODE.equals(error.code()) || SPEND_LIMIT_MESSAGE.matcher(error.message()).lookingAt()) {
			return ProviderException.Kind.USAGE_LIMIT;
		}
		return classifyError(error.type(), statusCode);
	}

	/**
	 * The {@code error.details.error_code} of a request refused because the organization reached the
	 * monthly spend cap of its usage tier. Its type is the one of a rate limit.
	 */
	private static final String SPEND_LIMIT_CODE = "enforced_spend_limit_reached";

	/**
	 * The start of the message of a request refused because of a spend limit the organization set
	 * itself. The response has the type of an invalid request and no code, so that only the message
	 * tells it apart.
	 */
	private static final Pattern SPEND_LIMIT_MESSAGE =
		Pattern.compile("You have reached your specified (?:workspace )?API usage limits");

	/** Where the message about a spend limit names the end of the limit. */
	private static final Pattern SPEND_LIMIT_END =
		Pattern.compile("regain access on (\\d{4}-\\d{2}-\\d{2}) at (\\d{2}:\\d{2}) UTC");

	/**
	 * When the exhausted limit is renewed, <code>null</code> if the error is about something else or
	 * does not tell. The API names the time in the message only.
	 */
	private static Instant limitEnd(ProviderException.Kind kind, ErrorBody error) {
		if (kind != ProviderException.Kind.USAGE_LIMIT) {
			return null;
		}
		Matcher end = SPEND_LIMIT_END.matcher(error.message());
		if (!end.find()) {
			return null;
		}
		try {
			return Instant.parse(end.group(1) + "T" + end.group(2) + ":00Z");
		} catch (DateTimeException ex) {
			return null;
		}
	}

	/**
	 * The {@code error} object of an error response body.
	 *
	 * <p>
	 * The Anthropic API answers {@code {"type": "error", "error": {"type": ..., "message": ...}}}.
	 * A Google Cloud endpoint in front of it answers its own errors as
	 * {@code {"error": {"code": ..., "message": ..., "status": ...}}}; both are read here.
	 * </p>
	 *
	 * @param type
	 *        The Anthropic {@code error.type}; empty if absent.
	 * @param message
	 *        The {@code error.message}; the whole body if it cannot be parsed.
	 * @param status
	 *        The Google {@code error.status}, e.g. {@code RESOURCE_EXHAUSTED}; empty if absent.
	 * @param code
	 *        The Anthropic {@code error.details.error_code}; empty if absent.
	 */
	protected record ErrorBody(String type, String message, String status, String code) {
		// Values only.
	}

	/**
	 * Parses the {@code error} object of an error response body, see {@link ErrorBody}.
	 */
	protected static ErrorBody parseError(String jsonBody) {
		String type = "";
		String message = "";
		String status = "";
		String code = "";
		try (JsonReader json = jsonReader(jsonBody)) {
			json.beginObject();
			while (json.hasNext()) {
				if ("error".equals(json.nextName())) {
					json.beginObject();
					while (json.hasNext()) {
						switch (json.nextName()) {
							case "type" -> type = json.nextString();
							case "message" -> message = json.nextString();
							case "status" -> status = json.nextString();
							case "details" -> code = readErrorCode(json);
							default -> json.skipValue();
						}
					}
					json.endObject();
				} else {
					json.skipValue();
				}
			}
			json.endObject();
		} catch (Exception e) {
			if (message.isEmpty()) {
				message = jsonBody;
			}
		}
		return new ErrorBody(type, message, status, code);
	}

	/**
	 * Reads the {@code error_code} of the {@code error.details}, which Google sends as a list and
	 * without such a code.
	 */
	private static String readErrorCode(JsonReader json) throws IOException {
		if (json.peek() != JsonToken.BEGIN_OBJECT) {
			json.skipValue();
			return "";
		}
		String code = "";
		json.beginObject();
		while (json.hasNext()) {
			if ("error_code".equals(json.nextName()) && json.peek() == JsonToken.STRING) {
				code = json.nextString();
			} else {
				json.skipValue();
			}
		}
		json.endObject();
		return code;
	}

	/**
	 * Maps Anthropic {@code error.type} strings to a
	 * {@link com.top_logic.ai.core.provider.ProviderException.Kind}. The type field is
	 * authoritative; unmapped types fall through to the HTTP status code.
	 */
	private static final Map<String, ProviderException.Kind> ERROR_TYPE_MAP = Map.ofEntries(
		Map.entry("authentication_error", ProviderException.Kind.AUTHENTICATION),
		Map.entry("permission_error", ProviderException.Kind.AUTHENTICATION),
		Map.entry("billing_error", ProviderException.Kind.BILLING),
		Map.entry("rate_limit_error", ProviderException.Kind.RATE_LIMITED),
		Map.entry("overloaded_error", ProviderException.Kind.OVERLOADED),
		Map.entry("api_error", ProviderException.Kind.OVERLOADED),
		Map.entry("timeout_error", ProviderException.Kind.OVERLOADED),
		Map.entry("request_too_large", ProviderException.Kind.CONTEXT_WINDOW_EXCEEDED),
		Map.entry("not_found_error", ProviderException.Kind.INVALID_REQUEST),
		Map.entry("invalid_request_error", ProviderException.Kind.INVALID_REQUEST));

	/**
	 * Classifies an Anthropic API error using the {@code error.type} string and HTTP status code.
	 * The type field is authoritative; the status code is the fallback. Beyond the shared
	 * {@link ErrorClassifier#classifyByStatus(int) status fallback}, Anthropic additionally maps
	 * {@code 413} to a context-window overflow.
	 */
	protected static ProviderException.Kind classifyError(String errorType, int statusCode) {
		ProviderException.Kind byType = ERROR_TYPE_MAP.get(errorType);
		if (byType != null) {
			return byType;
		}
		return switch (statusCode) {
			case 413 -> ProviderException.Kind.CONTEXT_WINDOW_EXCEEDED;
			default -> ErrorClassifier.classifyByStatus(statusCode);
		};
	}


	/**
	 * The {@link AssistantMessage#finishReason()} of a reply Anthropic ended with the given
	 * {@code stop_reason}: {@link #STOP_CONTEXT_WINDOW_EXCEEDED} becomes
	 * {@link AssistantMessage#FINISH_CONTEXT_WINDOW}; the other reasons are named as the rest of the
	 * engine names them.
	 */
	static String finishReason(String stopReason) {
		return STOP_CONTEXT_WINDOW_EXCEEDED.equals(stopReason) ? AssistantMessage.FINISH_CONTEXT_WINDOW : stopReason;
	}
}
