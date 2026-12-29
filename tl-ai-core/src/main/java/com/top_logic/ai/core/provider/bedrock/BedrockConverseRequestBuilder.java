/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.bedrock;

import static com.top_logic.ai.core.provider.chatcompletions.ChatCompletionsRequestBuilder.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ThinkingContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.DataUris;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ReasoningEffort;
import com.top_logic.ai.core.provider.ReasoningLog;
import com.top_logic.ai.core.provider.ReasoningSetting;
import com.top_logic.ai.core.provider.ResponseFormat;
import com.top_logic.ai.core.provider.ToolChoice;
import com.top_logic.ai.core.provider.anthropic.AnthropicRequestBuilder;
import com.top_logic.ai.core.provider.anthropic.AnthropicRequestBuilder.ThinkingParams;
import com.top_logic.ai.core.provider.anthropic.messages.AnthropicRequest;
import com.top_logic.ai.core.provider.chatcompletions.messages.ChatCompletionsRequest;
import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ReasoningOptions;

import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonUtil;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * Maps a {@link ProviderRequest} to an AWS Bedrock Converse API request JSON.
 *
 * <p>The Converse API uses a content-block model closely analogous to the Anthropic Messages API:
 * user/assistant roles with typed content blocks, plus a top-level {@code toolConfig}. Unlike the
 * Anthropic API, the model identifier belongs in the URL path, not the request body, so no
 * {@code model} field is emitted here.</p>
 */
public final class BedrockConverseRequestBuilder {

	/**
	 * Start of the {@code name} of a {@code document} block, followed by the number of the document,
	 * see {@link DocumentNames}.
	 *
	 * <p>The API requires a name, allows only alphanumerics, whitespace, hyphens, parentheses and
	 * square brackets in it, and rejects a request with duplicate names. A file name guarantees
	 * neither the characters nor the uniqueness, a neutral numbered name does both.</p>
	 */
	private static final String DOCUMENT_NAME_PREFIX = "attachment ";

	/**
	 * Request field carrying the model-specific fields the Converse API passes on to the model
	 * unchanged.
	 */
	static final String ADDITIONAL_MODEL_REQUEST_FIELDS = "additionalModelRequestFields";

	/** Content block marking a prompt-cache breakpoint. */
	static final String CACHE_POINT = "cachePoint";

	/** Field of a {@link #CACHE_POINT} with its type. */
	static final String CACHE_POINT_TYPE = "type";

	/** The only {@link #CACHE_POINT_TYPE}. */
	static final String CACHE_POINT_TYPE_DEFAULT = "default";

	/** Field of a {@link #CACHE_POINT} with the lifetime of the cache entry. */
	static final String CACHE_POINT_TTL = "ttl";

	/** Content block of the model's reasoning. */
	static final String REASONING_CONTENT = "reasoningContent";

	/** Field of a {@link #REASONING_CONTENT} with the reasoning text and its signature. */
	static final String REASONING_TEXT = "reasoningText";

	/** Field of a {@link #REASONING_TEXT} with the text. */
	static final String REASONING_TEXT_TEXT = "text";

	/** Field of a {@link #REASONING_TEXT} with the signature. */
	static final String REASONING_TEXT_SIGNATURE = "signature";

	/** Field of a {@link #REASONING_CONTENT} with the opaque, base64 encoded content of redacted reasoning. */
	static final String REDACTED_CONTENT = "redactedContent";

	/** Part of the IDs of the Nova 2 models. */
	private static final String NOVA_2 = "amazon.nova-2-";

	/** Parts of the IDs of the GLM models that take an effort. */
	private static final List<String> GLM_WITH_EFFORT = List.of("zai.glm-5.3", "zai.glm-5.4");

	/** Additional field of Nova with its reasoning configuration. */
	private static final String NOVA_REASONING = "reasoningConfig";

	/** Field of {@link #NOVA_REASONING} that switches the reasoning. */
	private static final String NOVA_REASONING_TYPE = "type";

	/** {@link #NOVA_REASONING_TYPE} of a model that reasons. */
	private static final String NOVA_ENABLED = "enabled";

	/** {@link #NOVA_REASONING_TYPE} of a model that does not reason. */
	private static final String NOVA_DISABLED = "disabled";

	/** Field of {@link #NOVA_REASONING} with the effort level. */
	private static final String NOVA_REASONING_EFFORT = "maxReasoningEffort";

	private BedrockConverseRequestBuilder() {
		// Static utility class.
	}

	/**
	 * Builds the Bedrock Converse API request JSON from a {@link ProviderRequest}.
	 *
	 * <p>The returned JSON is ready to use as the HTTP request body for the
	 * {@code /model/{modelId}/converse} or {@code /model/{modelId}/converse-stream} endpoint.
	 * The {@code model} field is intentionally absent — it belongs in the URL, not the body.</p>
	 */
	public static String buildRequestJson(ProviderRequest request) throws ProviderException {
		refuseResponseFormat(request.responseFormat());

		boolean claude = BedrockConverseProviderConfig.isClaude(request.model());
		String cacheTtl = claude ? AnthropicRequestBuilder.cacheTtl(request.modelOptions()) : null;

		Map<String, Object> body = new LinkedHashMap<>();

		// system: array of text blocks (omitted when empty/null)
		if (request.systemPrompt() != null && !request.systemPrompt().isEmpty()) {
			List<Object> system = new ArrayList<>();
			Map<String, Object> sysBlock = new LinkedHashMap<>();
			sysBlock.put("text", request.systemPrompt());
			system.add(sysBlock);
			// Cache breakpoint after the system prompt. A cachePoint in the system field caches the
			// preceding tools and system prefix — the large static portion of an agent request that
			// is resent unchanged every turn. Mirrors the Anthropic builder's system cache_control.
			system.add(cachePoint(cacheTtl));
			body.put("system", system);
		}

		// messages (with cache breakpoints on the most recent turns)
		List<Object> messages = buildMessages(request.messages());
		addConversationCachePoints(messages, cacheTtl);
		body.put("messages", messages);

		// inferenceConfig: maxTokens, temperature and topP, each only if present
		Reasoning reasoning = claude ? claudeReasoning(request) : reasoning(request);
		Map<String, Object> inferenceConfig = buildInferenceConfig(request, reasoning);
		if (!inferenceConfig.isEmpty()) {
			body.put("inferenceConfig", inferenceConfig);
		}

		// toolConfig: only when tools are defined
		if (!request.tools().isEmpty()) {
			body.put("toolConfig", buildToolConfig(request, cacheTtl));
		}

		if (!reasoning.fields().isEmpty()) {
			body.put(ADDITIONAL_MODEL_REQUEST_FIELDS, reasoning.fields());
		}

		StringW buffer = new StringW();
		try (JsonWriter json = new JsonWriter(buffer)) {
			JsonUtil.writeJsonValue(json, body);
		} catch (IOException e) {
			throw new RuntimeException("Failed to serialize Bedrock Converse request JSON", e);
		}
		return buffer.toString();
	}

	// ---- Private helpers ----

	/**
	 * Refuses a request the Converse API cannot express.
	 *
	 * <p>
	 * The Converse API has no {@code response_format}: a model is steered to JSON through a tool
	 * whose input schema is the wanted shape, which is a different request, not a field. Saying so
	 * is the point - an ignored response format reaches the caller as prose that looked like it was
	 * going to be JSON.
	 * </p>
	 */
	private static void refuseResponseFormat(ResponseFormat responseFormat) throws ProviderException {
		if (responseFormat == null || responseFormat.kind() == ResponseFormat.Kind.TEXT) {
			return;
		}
		throw new ProviderException(ProviderException.Kind.INVALID_REQUEST, 0,
			"The Bedrock Converse API cannot be asked for a JSON response format."
				+ " Use a provider that supports structured output, or give the model a tool whose"
				+ " input schema is the wanted shape.");
	}

	/**
	 * The fields of a Claude request that the Converse API has no field of its own for, sent in
	 * {@link #ADDITIONAL_MODEL_REQUEST_FIELDS} in the Anthropic Messages API's spelling.
	 *
	 * <p>
	 * The thinking configuration, the thinking effort and {@code top_k} are decided by the
	 * {@link AnthropicRequestBuilder}, so that Claude gets the same request on Bedrock as on the
	 * Anthropic API.
	 * </p>
	 */
	private static Reasoning claudeReasoning(ProviderRequest request) {
		Map<String, Object> fields = new LinkedHashMap<>();
		ThinkingParams thinking = AnthropicRequestBuilder.thinkingParams(request);
		if (thinking != null) {
			if (thinking.thinking() != null) {
				fields.put(AnthropicRequest.THINKING__PROP, thinking.thinking());
			}
			if (thinking.effort() != null) {
				fields.put(AnthropicRequest.OUTPUT_CONFIG__PROP,
					Map.of(AnthropicRequestBuilder.OUTPUT_CONFIG_EFFORT, thinking.effort()));
			}
		}
		Map<String, Object> options = AnthropicRequestBuilder.acceptedOptions(request, thinking);
		Long topK = AnthropicRequestBuilder.topK(options);
		if (topK != null) {
			fields.put(AnthropicRequest.TOP_K__PROP, topK);
		}
		return new Reasoning(fields, options, true);
	}

	/**
	 * What the reasoning of a request means for its other parts.
	 *
	 * @param fields
	 *        The {@link #ADDITIONAL_MODEL_REQUEST_FIELDS}, empty for none.
	 * @param options
	 *        The model options the model accepts together with the reasoning.
	 * @param outputLimit
	 *        Whether the model accepts an output limit together with the reasoning.
	 */
	private record Reasoning(Map<String, Object> fields, Map<String, Object> options, boolean outputLimit) {
		// Only values.
	}

	/**
	 * The reasoning options a request to the given model, which is not Claude, can express: the levels
	 * and the switch of Nova 2, the levels of GLM, and nothing for any other model.
	 */
	static ReasoningOptions expressibleReasoning(String model, ReasoningOptions options) {
		if (takesNovaReasoning(model)) {
			return options.withoutBudget();
		}
		return takesGlmEffort(model) ? options.withoutBudget().withoutToggle() : ReasoningOptions.NONE;
	}

	private static boolean takesNovaReasoning(String model) {
		return model.contains(NOVA_2);
	}

	private static boolean takesGlmEffort(String model) {
		return GLM_WITH_EFFORT.stream().anyMatch(model::contains);
	}

	/**
	 * Translates the {@link ReasoningSetting} of a request to a model other than Claude.
	 *
	 * <p>
	 * The Converse API has no field for the reasoning, each vendor has its own among the
	 * {@link #ADDITIONAL_MODEL_REQUEST_FIELDS}. Known are those of the models whose documentation at
	 * Amazon names one: Nova 2 and GLM 5.3 and 5.4.
	 * </p>
	 *
	 * @see "https://docs.aws.amazon.com/nova/latest/nova2-userguide/extended-thinking.html"
	 * @see "https://docs.aws.amazon.com/bedrock/latest/userguide/model-card-zai-glm-5-4.html"
	 */
	private static Reasoning reasoning(ProviderRequest request) {
		Map<String, Object> options = request.modelOptions();
		ReasoningSetting setting = ReasoningSetting.of(options);
		if (setting == null || setting instanceof ReasoningSetting.Unset) {
			return new Reasoning(Map.of(), options, true);
		}
		String model = request.model();
		if (takesNovaReasoning(model)) {
			if (setting.isOff()) {
				return new Reasoning(Map.of(NOVA_REASONING, Map.of(NOVA_REASONING_TYPE, NOVA_DISABLED)), options,
					true);
			}
			if (setting instanceof ReasoningSetting.Level level) {
				Map<String, Object> fields = Map.of(NOVA_REASONING,
					Map.of(NOVA_REASONING_TYPE, NOVA_ENABLED, NOVA_REASONING_EFFORT, level.name()));
				if (level.effort().compareTo(ReasoningEffort.HIGH) < 0) {
					return new Reasoning(fields, options, true);
				}
				// Nova refuses a request with high effort that limits the output or steers the sampling.
				ReasoningLog.log("The output limit, the temperature and top_p are not sent to the model '" + model
					+ "': it does not take them with the reasoning effort '" + level.name() + "'.");
				return new Reasoning(fields, Map.of(), false);
			}
		} else if (takesGlmEffort(model)) {
			setting = setting.withoutSwitch(model, "Amazon Bedrock documents no switch for it.");
			if (setting instanceof ReasoningSetting.Level level) {
				return new Reasoning(Map.of(ChatCompletionsRequest.REASONING_EFFORT__PROP, level.name()), options,
					true);
			}
		}
		ReasoningLog.ignored(model, setting,
			"Amazon Bedrock documents no field of the Converse API for it.");
		return new Reasoning(Map.of(), options, true);
	}

	/**
	 * A Bedrock Converse {@code cachePoint} block: {@code {"cachePoint": {"type": "default"}}},
	 * with a {@code ttl} if one is given.
	 *
	 * <p>Marks a prompt-cache breakpoint; everything from the start of the cacheable prefix up to
	 * this point is cached for reuse on subsequent requests. Segments below the model's minimum
	 * cacheable token count are silently ignored by Bedrock, so adding the marker unconditionally
	 * is safe for short prompts.</p>
	 *
	 * @param ttl
	 *        The lifetime of the cache entry ({@code 5m} or {@code 1h}), <code>null</code> for the
	 *        default.
	 */
	private static Map<String, Object> cachePoint(String ttl) {
		Map<String, Object> cachePoint = new LinkedHashMap<>();
		cachePoint.put(CACHE_POINT_TYPE, CACHE_POINT_TYPE_DEFAULT);
		if (ttl != null) {
			cachePoint.put(CACHE_POINT_TTL, ttl);
		}
		Map<String, Object> block = new LinkedHashMap<>();
		block.put(CACHE_POINT, cachePoint);
		return block;
	}

	/**
	 * Appends a {@link #cachePoint(String)} to the content of the last up to two user-role messages.
	 *
	 * <p>Mirrors the Anthropic builder, which caches the two most recent user turns so that a
	 * growing agent loop gets cache hits on the conversation prefix turn after turn. Combined with
	 * the system cache point this stays within Bedrock's four-breakpoint limit.</p>
	 */
	private static void addConversationCachePoints(List<Object> messages, String cacheTtl) {
		List<Map<String, Object>> userTurns = new ArrayList<>();
		for (Object entry : messages) {
			@SuppressWarnings("unchecked")
			Map<String, Object> map = (Map<String, Object>) entry;
			if ("user".equals(map.get("role"))) {
				userTurns.add(map);
			}
		}
		int from = Math.max(0, userTurns.size() - 2);
		for (int i = from; i < userTurns.size(); i++) {
			@SuppressWarnings("unchecked")
			List<Object> content = (List<Object>) userTurns.get(i).get("content");
			if (content != null && !content.isEmpty()) {
				content.add(cachePoint(cacheTtl));
			}
		}
	}

	private static List<Object> buildMessages(List<Message> messages) {
		List<Object> result = new ArrayList<>();
		DocumentNames documentNames = new DocumentNames();
		int i = 0;
		while (i < messages.size()) {
			Message msg = messages.get(i);

			if (msg instanceof UserMessage user) {
				result.add(buildUserMessage(user, documentNames));
				i++;
			} else if (msg instanceof AssistantMessage assistant) {
				result.add(buildAssistantMessage(assistant));
				i++;
			} else if (msg instanceof ToolResultMessage) {
				// Consecutive ToolResultMessages are batched into a single "user" message with
				// multiple toolResult content blocks — matching the Anthropic builder's behaviour.
				// Bedrock Converse accepts any number of toolResult blocks in one user message,
				// so batching is both correct and keeps the conversation structure compact.
				List<Object> content = new ArrayList<>();
				while (i < messages.size() && messages.get(i) instanceof ToolResultMessage tr) {
					content.add(buildToolResultBlock(tr, documentNames));
					i++;
				}
				Map<String, Object> entry = new LinkedHashMap<>();
				entry.put("role", "user");
				entry.put("content", content);
				result.add(entry);
			} else {
				// Skip CompactionMarker, SystemMessage, and any other non-conversation message.
				i++;
			}
		}
		return result;
	}

	private static Map<String, Object> buildUserMessage(UserMessage user, DocumentNames documentNames) {
		Map<String, Object> entry = new LinkedHashMap<>();
		entry.put("role", "user");
		entry.put("content", buildContentBlocks(user.content(), documentNames));
		return entry;
	}

	/**
	 * Maps content parts to Converse content blocks.
	 *
	 * <p>Text, images and PDFs all have a first-class block; {@code ThinkingContent} and
	 * {@code ToolCall} have no equivalent in a user turn and are skipped.</p>
	 */
	private static List<Object> buildContentBlocks(List<ContentPart> parts, DocumentNames documentNames) {
		List<Object> content = new ArrayList<>(parts.size());
		for (ContentPart part : parts) {
			if (part instanceof TextContent text) {
				Map<String, Object> block = new LinkedHashMap<>();
				block.put("text", text.text());
				content.add(block);
			} else if (part instanceof ImageContent image) {
				content.add(buildImageBlock(image));
			} else if (part instanceof PdfContent pdf) {
				content.add(buildDocumentBlock(pdf, documentNames.next()));
			}
		}
		return content;
	}

	/**
	 * Builds a Bedrock Converse {@code image} content block from an {@link ImageContent}.
	 *
	 * <p>Bedrock expects: {@code {"image": {"format": "png", "source": {"bytes": "<base64>"}}}}.</p>
	 */
	private static Map<String, Object> buildImageBlock(ImageContent image) {
		String base64Data;
		if (image.url().startsWith("data:")) {
			base64Data = DataUris.base64Payload(image.url());
		} else {
			// Bedrock Converse requires raw bytes — URLs are not supported.
			// Fall back to a text placeholder rather than silently dropping the image.
			Map<String, Object> block = new LinkedHashMap<>();
			block.put("text", "[Image URL not supported by Bedrock Converse: " + image.url() + "]");
			return block;
		}

		String format = extractImageFormat(image.mediaType());

		Map<String, Object> source = new LinkedHashMap<>();
		source.put("bytes", base64Data);

		Map<String, Object> imageBlock = new LinkedHashMap<>();
		imageBlock.put("format", format);
		imageBlock.put("source", source);

		Map<String, Object> block = new LinkedHashMap<>();
		block.put("image", imageBlock);
		return block;
	}

	/**
	 * Builds a Bedrock Converse {@code document} content block from a {@link PdfContent}.
	 *
	 * <p>Bedrock expects:
	 * {@code {"document": {"name": "attachment 1", "format": "pdf", "source": {"bytes": "<base64>"}}}}.</p>
	 *
	 * @param name
	 *        The name of the document, unique in the request, see {@link DocumentNames}.
	 */
	private static Map<String, Object> buildDocumentBlock(PdfContent pdf, String name) {
		Map<String, Object> source = new LinkedHashMap<>();
		source.put("bytes", pdf.data());

		Map<String, Object> document = new LinkedHashMap<>();
		document.put("name", name);
		document.put("format", "pdf");
		document.put("source", source);

		Map<String, Object> block = new LinkedHashMap<>();
		block.put("document", document);
		return block;
	}

	/**
	 * Extracts the Bedrock image format string from a MIME type.
	 *
	 * <p>
	 * The subtype of the {@link ImageContent#normalizeMediaType(String) canonical} media type: the
	 * {@code image/jpg} spelling Bedrock does not accept is resolved by that shared rule, not by a
	 * copy of it here, so this builder and the paths that decide what may be built agree on what a
	 * type is. Whatever an unexpected type would produce is still sent as the format string: a
	 * payload that got this far was built past the checks, and guessing on its behalf here would only
	 * move the provider error somewhere less obvious.
	 * </p>
	 *
	 * @return one of {@code png}, {@code jpeg}, {@code gif}, {@code webp}
	 */
	private static String extractImageFormat(String mediaType) {
		String normalized = ImageContent.normalizeMediaType(mediaType);
		int slashIdx = normalized.indexOf('/');
		return slashIdx >= 0 ? normalized.substring(slashIdx + 1) : normalized;
	}

	private static Map<String, Object> buildAssistantMessage(AssistantMessage assistant) {
		List<Object> content = new ArrayList<>();
		for (ContentPart part : assistant.content()) {
			if (part instanceof TextContent text) {
				Map<String, Object> block = new LinkedHashMap<>();
				block.put("text", text.text());
				content.add(block);
			} else if (part instanceof ToolCall toolCall) {
				String args = toolCall.arguments();
				Map<String, Object> toolUse = new LinkedHashMap<>();
				toolUse.put("toolUseId", toolCall.id());
				toolUse.put("name", toolCall.name());
				toolUse.put("input", parseJson(args.isEmpty() ? "{}" : args));

				Map<String, Object> block = new LinkedHashMap<>();
				block.put("toolUse", toolUse);
				content.add(block);
			} else if (part instanceof ThinkingContent thinking) {
				content.add(buildReasoningBlock(thinking));
			}
		}
		Map<String, Object> entry = new LinkedHashMap<>();
		entry.put("role", "assistant");
		entry.put("content", content);
		return entry;
	}

	/**
	 * Builds a {@code reasoningContent} block from a thinking block of an earlier response.
	 *
	 * <p>
	 * {@code {"reasoningContent": {"reasoningText": {"text": "...", "signature": "..."}}}}, and
	 * {@code {"reasoningContent": {"redactedContent": "..."}}} for
	 * {@link ThinkingContent#redacted() redacted} thinking. Only thinking this provider produced
	 * reaches here, see {@link com.top_logic.ai.core.provider.MessageHistorySanitizer}; its
	 * signature lets the model continue its reasoning across a tool call.
	 * </p>
	 */
	private static Map<String, Object> buildReasoningBlock(ThinkingContent thinking) {
		if (thinking.redacted()) {
			return Map.of(REASONING_CONTENT, Map.of(REDACTED_CONTENT, thinking.continuityToken()));
		}
		Map<String, Object> reasoningText = new LinkedHashMap<>();
		reasoningText.put(REASONING_TEXT_TEXT, thinking.text());
		if (thinking.continuityToken() != null) {
			reasoningText.put(REASONING_TEXT_SIGNATURE, thinking.continuityToken());
		}
		Map<String, Object> block = new LinkedHashMap<>();
		block.put(REASONING_CONTENT, Map.of(REASONING_TEXT, reasoningText));
		return block;
	}

	/**
	 * Builds a {@code toolResult} block.
	 *
	 * <p>Its {@code content} is already a block list in this API, so a tool result carrying an image
	 * or a PDF simply contributes {@code image}/{@code document} blocks next to the text — no extra
	 * user message, which Converse would reject anyway because it enforces strict user/assistant
	 * alternation and tool results already travel in a user turn.</p>
	 */
	private static Map<String, Object> buildToolResultBlock(ToolResultMessage result, DocumentNames documentNames) {
		ToolState state = result.state();
		String text;
		String status;
		List<ContentPart> content = List.of();
		if (state instanceof ToolState.Completed c) {
			text = c.result();
			status = "success";
			content = c.content();
		} else if (state instanceof ToolState.Failed f) {
			text = f.error();
			status = "error";
		} else {
			text = "";
			status = "success";
		}

		List<Object> resultContent;
		if (content.isEmpty()) {
			resultContent = new ArrayList<>();
			Map<String, Object> textBlock = new LinkedHashMap<>();
			textBlock.put("text", text);
			resultContent.add(textBlock);
		} else {
			resultContent = buildContentBlocks(content, documentNames);
		}

		Map<String, Object> toolResult = new LinkedHashMap<>();
		toolResult.put("toolUseId", result.toolCallId());
		toolResult.put("content", resultContent);
		toolResult.put("status", status);

		Map<String, Object> block = new LinkedHashMap<>();
		block.put("toolResult", toolResult);
		return block;
	}

	private static Map<String, Object> buildInferenceConfig(ProviderRequest request, Reasoning reasoning) {
		Map<String, Object> cfg = new LinkedHashMap<>();
		if (BedrockConverseProviderConfig.isClaude(request.model())) {
			// Claude is asked with a limit, as on the Anthropic API: its thinking budget is derived
			// from it, see BedrockConverseProvider.requiresOutputLimit().
			cfg.put("maxTokens", request.requiredOutputLimit());
		} else if (request.hasOutputLimit() && reasoning.outputLimit()) {
			// Another model without limit answers as long as it allows.
			cfg.put("maxTokens", request.maxOutputTokens());
		}

		Map<String, Object> opts = reasoning.options();
		Object temperature = opts.get("temperature");
		if (temperature != null) {
			cfg.put("temperature", Double.parseDouble(temperature.toString()));
		}
		Object topP = opts.get("topP");
		if (topP != null) {
			cfg.put("topP", Double.parseDouble(topP.toString()));
		}
		return cfg;
	}

	/**
	 * The {@code toolConfig}, with a cache breakpoint where the tool array stops being the same
	 * bytes.
	 *
	 * <p>
	 * Same reasoning as the Anthropic builder's, in Bedrock's spelling: the tools are rendered in
	 * front of the system prompt, so the {@code cachePoint} in {@code system} covers them all, and a
	 * skill loaded mid-conversation moves everything behind the tool it appended. A
	 * {@code cachePoint} between the agent's own tools and a run's loaded skills keeps the first
	 * part readable across that load. Only placed when there is something behind it - see #346.
	 * </p>
	 */
	private static Map<String, Object> buildToolConfig(ProviderRequest request, String cacheTtl) {
		List<ToolSchema> schemas = request.tools();
		int stable = request.stableToolCount();
		boolean breakAfterStable = stable > 0 && stable < schemas.size();

		List<Object> tools = new ArrayList<>();
		for (int i = 0; i < schemas.size(); i++) {
			ToolSchema schema = schemas.get(i);
			Map<String, Object> inputSchema = new LinkedHashMap<>();
			inputSchema.put("json", parseJson(schema.inputSchemaJson()));

			Map<String, Object> toolSpec = new LinkedHashMap<>();
			toolSpec.put("name", schema.name());
			toolSpec.put("description", schema.description());
			toolSpec.put("inputSchema", inputSchema);

			Map<String, Object> toolEntry = new LinkedHashMap<>();
			toolEntry.put("toolSpec", toolSpec);
			tools.add(toolEntry);
			if (breakAfterStable && i == stable - 1) {
				tools.add(cachePoint(cacheTtl));
			}
		}

		Map<String, Object> toolConfig = new LinkedHashMap<>();
		toolConfig.put("tools", tools);

		// toolChoice mapping:
		//   AUTO     → {"auto":{}}
		//   REQUIRED → {"any":{}}
		//   NONE     → omit (Bedrock Converse has no "none" choice)
		//   null     → omit
		ToolChoice choice = request.toolChoice();
		if (choice == ToolChoice.AUTO) {
			toolConfig.put("toolChoice", Map.of("auto", Map.of()));
		} else if (choice == ToolChoice.REQUIRED) {
			toolConfig.put("toolChoice", Map.of("any", Map.of()));
		}
		// NONE and null: toolChoice omitted

		return toolConfig;
	}

	/**
	 * Names the documents of one request in the order of the conversation.
	 *
	 * <p>The number of a document depends only on the documents before it, those of user messages and
	 * of tool results alike. A document therefore keeps its name when messages are appended to the
	 * conversation, and the cached prefix of the prompt stays valid.</p>
	 */
	private static final class DocumentNames {

		private int _count;

		/** The name of the next document of the conversation. */
		String next() {
			_count++;
			return DOCUMENT_NAME_PREFIX + _count;
		}
	}
}
