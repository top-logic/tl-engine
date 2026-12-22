/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.openai;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.provider.AbstractStreamingProvider;
import com.top_logic.ai.core.provider.ContentBlockAccumulator;
import com.top_logic.ai.core.provider.ErrorClassifier;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.SSEReader;
import com.top_logic.ai.core.provider.StreamEvent;
import com.top_logic.ai.core.provider.StreamHandler;
import com.top_logic.ai.core.provider.openai.messages.FunctionCallArgsDeltaEvent;
import com.top_logic.ai.core.provider.openai.messages.OpenAIEventEnvelope;
import com.top_logic.ai.core.provider.openai.messages.OutputItemEvent;
import com.top_logic.ai.core.provider.openai.messages.OutputItemInfo;
import com.top_logic.ai.core.provider.openai.messages.ResponseInfo;
import com.top_logic.ai.core.provider.openai.messages.ResponseLifecycleEvent;
import com.top_logic.ai.core.provider.openai.messages.TextDeltaEvent;

import de.haumacher.msgbuf.json.JsonReader;

/**
 * {@link AbstractStreamingProvider} for the {@code OpenAI} Responses API.
 *
 * <p>Uses {@link HttpClient} for HTTP and msgbuf {@link JsonReader} for JSON stream parsing.
 * Request serialization is delegated to {@link OpenAIResponsesRequestBuilder}.
 * Thread-safe: a single instance handles concurrent streams.</p>
 */
@Label("OpenAI Responses provider")
public class OpenAIResponsesProvider extends AbstractStreamingProvider {
	/**
	 * Catalog ID stamped onto the thinking blocks this provider produces.
	 *
	 * <p>
	 * Their continuity tokens only mean something here, so the origin has to travel with them:
	 * it is what lets a later request to another provider drop them instead of being rejected.
	 * </p>
	 */
	private static final String PROVIDER_ID = "openai";

	/** Field of {@link ResponseInfo#getIncompleteDetails()} that names why a response is incomplete. */
	static final String INCOMPLETE_REASON = "reason";

	/** {@link #INCOMPLETE_REASON} of a response that reached its output limit. */
	static final String INCOMPLETE_MAX_OUTPUT_TOKENS = "max_output_tokens";


	/** The root of the API of <code>OpenAI</code>, including its version. */
	private static final String DEFAULT_BASE_URL = "https://api.openai.com/v1";

	/** The path of the operation below the root of the API. */
	private static final String RESPONSES_PATH = "/responses";

	/** Creates an {@link OpenAIResponsesProvider}. */
	public OpenAIResponsesProvider(CredentialProvider credentials) {
		this(credentials, DEFAULT_BASE_URL);
	}

	/** Creates an {@link OpenAIResponsesProvider}. */
	public OpenAIResponsesProvider(CredentialProvider credentials, String baseUrl) {
		this(credentials, baseUrl, defaultHttpClient());
	}

	/** Creates an {@link OpenAIResponsesProvider}. */
	public OpenAIResponsesProvider(CredentialProvider credentials, String baseUrl, HttpClient httpClient) {
		super(credentials, baseUrl, httpClient);
	}

	/** Creates an {@link OpenAIResponsesProvider} with configurable timeouts and headers. */
	public OpenAIResponsesProvider(CredentialProvider credentials, ClientTLS tls, String baseUrl,
			int connectTimeoutSeconds, int requestTimeoutSeconds, Map<String, String> customHeaders) {
		super(credentials, tls, baseUrl, connectTimeoutSeconds,
			Duration.ofSeconds(requestTimeoutSeconds), customHeaders);
	}

	@Override
	protected String endpointPath(ProviderRequest request) {
		return RESPONSES_PATH;
	}

	@Override
	protected String buildRequestJson(ProviderRequest request) throws ProviderException {
		return OpenAIResponsesRequestBuilder.buildRequestJson(request);
	}

	@Override
	protected void processStream(InputStream input, StreamHandler handler)
			throws IOException, ProviderException {

		String responseId = null;
		String model = null;
		ContentBlockAccumulator accumulator = new ContentBlockAccumulator();

		handler.onEvent(new StreamEvent.StreamStart());

		SSEReader.Event event;
		try (SSEReader sse = new SSEReader(input)) {
		while ((event = sse.next()) != null) {
			String data = event.data();
			if (data == null || data.isEmpty()) {
				continue;
			}

			OpenAIEventEnvelope envelope = OpenAIEventEnvelope.readOpenAIEventEnvelope(jsonReader(data));
			String eventType = envelope.getType();
			if (eventType == null || eventType.isEmpty()) {
				continue;
			}

			switch (eventType) {
				case "response.created" -> {
					ResponseLifecycleEvent e =
						ResponseLifecycleEvent.readResponseLifecycleEvent(jsonReader(data));
					ResponseInfo r = e.getResponse();
					if (r != null) {
						responseId = r.getId();
						model = r.getModel();
					}
				}

				case "response.output_item.added" -> {
					OutputItemEvent e = OutputItemEvent.readOutputItemEvent(jsonReader(data));
					int outputIndex = e.getOutputIndex();
					OutputItemInfo item = e.getItem();
					if (item != null) {
						String itemType = item.getType();
						String callId = item.getCallId();
						String name = item.getName();
						accumulator.addBlock(outputIndex, itemType, callId, name);

						switch (itemType) {
							case "message" -> handler.onEvent(new StreamEvent.TextStart(outputIndex));
							case "reasoning" -> handler.onEvent(new StreamEvent.ThinkingStart(outputIndex));
							case "function_call" -> handler.onEvent(
								new StreamEvent.ToolCallStart(outputIndex, callId, name));
							default -> { /* Unknown item type — ignore. */ }
						}
					}
				}

				case "response.output_text.delta" -> {
					TextDeltaEvent e = TextDeltaEvent.readTextDeltaEvent(jsonReader(data));
					int outputIndex = e.getOutputIndex();
					String delta = e.getDelta();
					if (delta != null && !delta.isEmpty()) {
						accumulator.appendText(outputIndex, delta);
						handler.onEvent(new StreamEvent.TextDelta(outputIndex, delta));
					}
				}

				case "response.reasoning_text.delta",
						"response.reasoning_summary_text.delta" -> {
					TextDeltaEvent e = TextDeltaEvent.readTextDeltaEvent(jsonReader(data));
					int outputIndex = e.getOutputIndex();
					String delta = e.getDelta();
					if (delta != null && !delta.isEmpty()) {
						accumulator.appendText(outputIndex, delta);
						handler.onEvent(new StreamEvent.ThinkingDelta(outputIndex, delta));
					}
				}

				case "response.function_call_arguments.delta" -> {
					FunctionCallArgsDeltaEvent e =
						FunctionCallArgsDeltaEvent.readFunctionCallArgsDeltaEvent(jsonReader(data));
					int outputIndex = e.getOutputIndex();
					String delta = e.getDelta();
					if (delta != null && !delta.isEmpty()) {
						accumulator.appendArguments(outputIndex, delta);
						handler.onEvent(new StreamEvent.ToolCallDelta(outputIndex, delta));
					}
				}

				case "response.output_item.done" -> {
					OutputItemEvent e = OutputItemEvent.readOutputItemEvent(jsonReader(data));
					int outputIndex = e.getOutputIndex();
					OutputItemInfo item = e.getItem();
					if (item != null) {
						String itemType = item.getType();
						// output_item.done carries authoritative final arguments for function calls.
						if ("function_call".equals(itemType)) {
							String arguments = item.getArguments();
							if (arguments != null && !arguments.isEmpty()) {
								accumulator.setArguments(outputIndex, arguments);
							}
							handler.onEvent(new StreamEvent.ToolCallEnd(outputIndex));
						} else if ("message".equals(itemType)) {
							handler.onEvent(new StreamEvent.TextEnd(outputIndex));
						} else if ("reasoning".equals(itemType)) {
							String encryptedContent = item.getEncryptedContent();
							if (encryptedContent != null && !encryptedContent.isEmpty()) {
								accumulator.setContinuityToken(outputIndex, encryptedContent);
							}
							handler.onEvent(new StreamEvent.ThinkingEnd(outputIndex));
						}
					}
				}

				case "response.completed", "response.incomplete" -> {
					ResponseLifecycleEvent e =
						ResponseLifecycleEvent.readResponseLifecycleEvent(jsonReader(data));
					ResponseInfo r = e.getResponse();
					if (r != null) {
						if (r.getId() != null && !r.getId().isEmpty()) {
							responseId = r.getId();
						}
						if (r.getModel() != null && !r.getModel().isEmpty()) {
							model = r.getModel();
						}
					}
					String finishReason = "response.incomplete".equals(eventType)
						? incompleteReason(r)
						: mapFinishReason(r != null ? r.getStatus() : "completed");
					TokenUsage usage = extractUsage(r != null ? r.getUsage() : null);
					List<ContentPart> content = accumulator.buildContentParts(PROVIDER_ID);
					handler.onEvent(new StreamEvent.MessageComplete(
						responseId, model, finishReason, usage, content));
				}

				case "response.failed" -> {
					ResponseLifecycleEvent e =
						ResponseLifecycleEvent.readResponseLifecycleEvent(jsonReader(data));
					ResponseInfo r = e.getResponse();
					String code = "";
					String message = "Stream failed";
					if (r != null && r.hasError() && r.getError() instanceof Map<?, ?> errorMap) {
						Object c = errorMap.get("code");
						if (c != null) {
							code = c.toString();
						}
						Object m = errorMap.get("message");
						if (m != null) {
							message = m.toString();
						}
					}
					ProviderException.Kind kind = switch (code) {
						case "context_length_exceeded" -> ProviderException.Kind.CONTEXT_WINDOW_EXCEEDED;
						case "rate_limit_exceeded" -> ProviderException.Kind.RATE_LIMITED;
						case "server_error" -> ProviderException.Kind.OVERLOADED;
						case "authentication_error" -> ProviderException.Kind.AUTHENTICATION;
						default -> ProviderException.Kind.UNKNOWN;
					};
					handler.onEvent(new StreamEvent.Error(message, kind));
				}

				default -> { /* Ignore unknown event types. */ }
			}
		}
		}
	}

	/**
	 * Extracts {@link TokenUsage} from the {@code json usage} field of a {@link ResponseInfo}.
	 * Handles null and nested nullable detail objects gracefully.
	 */
	private static TokenUsage extractUsage(Object usageObj) {
		if (!(usageObj instanceof Map<?, ?> usage)) {
			return new TokenUsage(0, 0, 0, 0, 0);
		}
		int input = intValue(usage, "input_tokens");
		int output = intValue(usage, "output_tokens");
		int reasoning = 0;
		int cached = 0;
		if (usage.get("output_tokens_details") instanceof Map<?, ?> outputDetails) {
			reasoning = intValue(outputDetails, "reasoning_tokens");
		}
		if (usage.get("input_tokens_details") instanceof Map<?, ?> inputDetails) {
			cached = intValue(inputDetails, "cached_tokens");
		}
		// OpenAI's input_tokens includes the cached share.
		return TokenUsage.fromCacheInclusivePrompt(input, cached, output, reasoning);
	}

	private static int intValue(Map<?, ?> map, String key) {
		Object value = map.get(key);
		if (value instanceof Number n) {
			return n.intValue();
		}
		return 0;
	}

	private String mapFinishReason(String status) {
		return switch (status) {
			case "completed" -> "end_turn";
			case "incomplete" -> AssistantMessage.FINISH_MAX_TOKENS;
			case "cancelled" -> "end_turn";
			default -> status;
		};
	}

	/**
	 * The finish reason of an incomplete response: {@code max_tokens} for one that reached its
	 * output limit, the reason the provider named for one that stopped otherwise (e.g.
	 * {@code content_filter}).
	 */
	static String incompleteReason(ResponseInfo response) {
		if (response != null && response.getIncompleteDetails() instanceof Map<?, ?> details
				&& details.get(INCOMPLETE_REASON) instanceof String reason && !reason.isEmpty()
				&& !INCOMPLETE_MAX_OUTPUT_TOKENS.equals(reason)) {
			return reason;
		}
		return AssistantMessage.FINISH_MAX_TOKENS;
	}

	/**
	 * Maps OpenAI {@code error.code} strings to a
	 * {@link com.top_logic.ai.core.provider.ProviderException.Kind}.
	 */
	private static final Map<String, ProviderException.Kind> ERROR_CODE_MAP = Map.of(
		"context_length_exceeded", ProviderException.Kind.CONTEXT_WINDOW_EXCEEDED,
		"rate_limit_exceeded", ProviderException.Kind.RATE_LIMITED,
		"authentication_error", ProviderException.Kind.AUTHENTICATION);

	@Override
	protected void handleErrorResponse(HttpResponse<InputStream> response) throws ProviderException {
		int status = response.statusCode();
		String body = drainResponseBody(response);

		Duration retryAfter = parseRetryAfter(response.headers());
		String message = parseErrorMessage(body);
		String code = parseErrorCode(body);

		ProviderException.Kind kind = ErrorClassifier.classify(code, status, ERROR_CODE_MAP);

		throw new ProviderException(kind, status, message, retryAfter, null);
	}

	private String parseErrorCode(String jsonBody) {
		try (JsonReader json = jsonReader(jsonBody)) {
			json.beginObject();
			while (json.hasNext()) {
				if ("error".equals(json.nextName())) {
					json.beginObject();
					while (json.hasNext()) {
						if ("code".equals(json.nextName())) {
							switch (json.peek()) {
								case NULL -> { json.skipValue(); return ""; }
								default -> { return json.nextString(); }
							}
						}
						json.skipValue();
					}
					json.endObject();
				} else {
					json.skipValue();
				}
			}
			json.endObject();
		} catch (Exception e) {
			// Not valid JSON.
		}
		return "";
	}

	private String parseErrorMessage(String jsonBody) {
		try (JsonReader json = jsonReader(jsonBody)) {
			json.beginObject();
			while (json.hasNext()) {
				if ("error".equals(json.nextName())) {
					json.beginObject();
					while (json.hasNext()) {
						if ("message".equals(json.nextName())) {
							return json.nextString();
						}
						json.skipValue();
					}
					json.endObject();
				} else {
					json.skipValue();
				}
			}
			json.endObject();
		} catch (Exception e) {
			// Not valid JSON — return raw body.
		}
		return jsonBody;
	}

}
