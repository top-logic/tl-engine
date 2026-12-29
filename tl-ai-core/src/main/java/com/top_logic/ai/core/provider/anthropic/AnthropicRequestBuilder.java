/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.anthropic;

import static com.top_logic.ai.core.provider.chatcompletions.ChatCompletionsRequestBuilder.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.CompactionMarker;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.message.SystemMessage;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ThinkingContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolReferenceContent;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.DataUris;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ReasoningLog;
import com.top_logic.ai.core.provider.ReasoningSetting;
import com.top_logic.ai.core.provider.ResponseFormat;
import com.top_logic.ai.core.provider.ToolChoice;
import com.top_logic.ai.core.provider.anthropic.messages.AnthropicRequest;

import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * Maps a {@link ProviderRequest} to an {@link AnthropicRequest} proto DTO and serializes it.
 */
public final class AnthropicRequestBuilder {

	/** Type of a content block with {@link ThinkingContent#redacted() redacted} thinking. */
	static final String REDACTED_THINKING = "redacted_thinking";

	/** Field of a {@link #REDACTED_THINKING} block with its opaque content. */
	private static final String REDACTED_DATA = "data";

	/** Type of a block in a tool result that stands for the definition of a deferred tool. */
	static final String TOOL_REFERENCE = "tool_reference";

	/** Field of a {@link #TOOL_REFERENCE} block with the name of the tool. */
	static final String TOOL_NAME = "tool_name";

	/** Field of a tool definition that is held back until a {@link #TOOL_REFERENCE} names it. */
	static final String DEFER_LOADING = "defer_loading";

	/** Field of the request's {@code thinking} with the kind of thinking. */
	private static final String THINKING_TYPE = "type";

	/** {@link #THINKING_TYPE} of a model that decides itself how much it thinks. */
	private static final String THINKING_ADAPTIVE = "adaptive";

	/** {@link #THINKING_TYPE} of thinking with {@link #THINKING_BUDGET_TOKENS}. */
	private static final String THINKING_ENABLED = "enabled";

	/** {@link #THINKING_TYPE} that switches thinking off. */
	private static final String THINKING_DISABLED = "disabled";

	/** Field of the request's {@code thinking} with the token budget. */
	private static final String THINKING_BUDGET_TOKENS = "budget_tokens";

	/** Model option with the temperature. */
	private static final String TEMPERATURE = "temperature";

	/** Model option with the nucleus sampling share. */
	private static final String TOP_P = "topP";

	/** The model options that steer the sampling. */
	private static final List<String> SAMPLING_OPTIONS = List.of(TEMPERATURE, TOP_P, ProviderRequest.TOP_K);

	private AnthropicRequestBuilder() {
		// Static utility class.
	}

	/**
	 * Builds the Anthropic Messages API request JSON from a {@link ProviderRequest}.
	 */
	public static String buildRequestJson(ProviderRequest request) throws ProviderException {
		return buildRequestJson(request, null);
	}

	/**
	 * Builds the request JSON of the Messages API from a {@link ProviderRequest}, for the Anthropic
	 * API or for an endpoint that names the model in its path.
	 *
	 * @param request
	 *        The request to send.
	 * @param anthropicVersion
	 *        <code>null</code> for the Anthropic API, which takes the model in the body and the API
	 *        version as a header. Otherwise the API version written into the body instead of the
	 *        model, for an endpoint that names the model in its path (Google Vertex AI, e.g.
	 *        {@code vertex-2023-10-16}).
	 */
	public static String buildRequestJson(ProviderRequest request, String anthropicVersion)
			throws ProviderException {
		String cacheTtl = cacheTtl(request.modelOptions());

		List<Message> messages = request.messages();
		int userRoleCount = countUserRolePositions(messages);
		int cacheFrom = userRoleCount - Math.min(2, userRoleCount);

		// The Messages API requires the limit; AnthropicMessagesProvider says so, and the agent loop
		// gives a request to a model without known limit the room its context window leaves.
		int maxTokens = request.requiredOutputLimit();
		AnthropicRequest req = AnthropicRequest.create()
			.setMaxTokens(maxTokens)
			.setStream(true);
		if (anthropicVersion == null) {
			req.setModel(request.model());
		} else {
			req.setAnthropicVersion(anthropicVersion);
		}

		ThinkingParams thinking = thinkingParams(request);
		writeThinkingParams(req, thinking);
		writeSamplingParams(req, acceptedOptions(request, thinking));

		if (request.systemPrompt() != null && !request.systemPrompt().isEmpty()) {
			req.setSystem(List.of(buildSystemBlock(request.systemPrompt(), cacheTtl)));
		}

		req.setMessages(buildMessages(messages, cacheFrom, cacheTtl));

		if (!request.tools().isEmpty()) {
			req.setTools(buildTools(request, cacheTtl));
		}

		writeResponseFormat(req, request.responseFormat());

		if (request.toolChoice() != null && request.toolChoice() != ToolChoice.AUTO) {
			String choiceType = request.toolChoice() == ToolChoice.REQUIRED ? "any" : "none";
			req.setToolChoice(Map.of("type", choiceType));
		}

		StringW buffer = new StringW();
		try (JsonWriter json = new JsonWriter(buffer)) {
			req.writeTo(json);
		} catch (IOException e) {
			throw new ProviderException(ProviderException.Kind.UNKNOWN, 0,
				"Failed to serialize Anthropic request JSON", e);
		}
		return buffer.toString();
	}

	// ---- Private helpers ----

	/**
	 * The tool definitions, with a cache breakpoint where the array stops being the same bytes.
	 *
	 * <p>
	 * Anthropic renders a request as tools, then system, then messages, and a breakpoint caches
	 * everything in front of it. The breakpoint on the system block therefore covers the whole tool
	 * array, which is right until a run loads a skill: one appended tool moves the system block and
	 * the entire prefix is written again (Gitea #346).
	 * </p>
	 *
	 * <p>
	 * A second breakpoint on the last tool that <em>cannot</em> move keeps that part readable across
	 * the load. It is only worth a breakpoint when there is something behind it - with no loaded
	 * skill the system breakpoint already covers the array, and the four we may place are better
	 * spent on the conversation.
	 * </p>
	 *
	 * <p>
	 * A {@link ProviderRequest#deferredTools() deferred} tool is marked with {@link #DEFER_LOADING}. It
	 * must not carry a breakpoint, which holds because deferred tools are not among the stable ones.
	 * </p>
	 */
	private static List<Object> buildTools(ProviderRequest request, String cacheTtl) {
		List<ToolSchema> schemas = request.tools();
		int stable = request.stableToolCount();
		boolean breakAfterStable = stable > 0 && stable < schemas.size();

		List<Object> tools = new ArrayList<>();
		for (int i = 0; i < schemas.size(); i++) {
			ToolSchema tool = schemas.get(i);
			Map<String, Object> entry = new LinkedHashMap<>();
			entry.put("name", tool.name());
			entry.put("description", tool.description());
			entry.put("input_schema", parseJson(tool.inputSchemaJson()));
			if (request.deferredTools().contains(tool.name())) {
				entry.put(DEFER_LOADING, Boolean.TRUE);
			}
			if (breakAfterStable && i == stable - 1) {
				entry.put("cache_control", buildCacheControl(cacheTtl));
			}
			tools.add(entry);
		}
		return tools;
	}

	private static int countUserRolePositions(List<Message> messages) {
		int count = 0;
		for (int i = 0; i < messages.size(); i++) {
			Message msg = messages.get(i);
			if (msg instanceof UserMessage) {
				count++;
			} else if (msg instanceof ToolResultMessage) {
				if (i == 0 || !(messages.get(i - 1) instanceof ToolResultMessage)) {
					count++;
				}
			}
		}
		return count;
	}

	private static List<Object> buildMessages(List<Message> messages, int cacheFrom,
			String cacheTtl) {
		List<Object> result = new ArrayList<>();
		int userRoleOrdinal = 0;
		int i = 0;
		while (i < messages.size()) {
			Message msg = messages.get(i);

			if (msg instanceof SystemMessage || msg instanceof CompactionMarker) {
				i++;
			} else if (msg instanceof UserMessage user) {
				boolean cache = userRoleOrdinal >= cacheFrom;
				userRoleOrdinal++;
				Map<String, Object> entry = new LinkedHashMap<>();
				entry.put("role", "user");
				entry.put("content", buildUserContent(user.content(), cache, cacheTtl));
				result.add(entry);
				i++;
			} else if (msg instanceof AssistantMessage assistant) {
				Map<String, Object> entry = new LinkedHashMap<>();
				entry.put("role", "assistant");
				entry.put("content", buildAssistantContent(assistant.content()));
				result.add(entry);
				i++;
			} else if (msg instanceof ToolResultMessage) {
				boolean cache = userRoleOrdinal >= cacheFrom;
				userRoleOrdinal++;
				List<Map<String, Object>> content = new ArrayList<>();
				// All results come before anything else the message contains.
				List<Map<String, Object>> afterResults = new ArrayList<>();
				while (i < messages.size() && messages.get(i) instanceof ToolResultMessage tr) {
					content.add(buildToolResult(tr, afterResults, cacheTtl));
					i++;
				}
				content.addAll(afterResults);
				if (cache) {
					content.get(content.size() - 1).put("cache_control", buildCacheControl(cacheTtl));
				}
				Map<String, Object> entry = new LinkedHashMap<>();
				entry.put("role", "user");
				entry.put("content", content);
				result.add(entry);
			}
		}
		return result;
	}

	private static List<Object> buildUserContent(List<ContentPart> parts, boolean cache,
			String cacheTtl) {
		List<Object> content = new ArrayList<>();
		for (int i = 0; i < parts.size(); i++) {
			boolean cacheOnThis = cache && (i == parts.size() - 1);
			content.add(buildContentBlock(parts.get(i), cacheOnThis, cacheTtl));
		}
		return content;
	}

	private static List<Object> buildAssistantContent(List<ContentPart> parts) {
		List<Object> content = new ArrayList<>();
		for (ContentPart part : parts) {
			if (part instanceof TextContent text) {
				content.add(Map.of("type", "text", "text", text.text()));
			} else if (part instanceof ToolCall toolCall) {
				String args = toolCall.arguments();
				Map<String, Object> block = new LinkedHashMap<>();
				block.put("type", "tool_use");
				block.put("id", toolCall.id());
				block.put("name", toolCall.name());
				block.put("input", parseJson(args.isEmpty() ? "{}" : args));
				content.add(block);
			} else if (part instanceof ThinkingContent thinking) {
				Map<String, Object> block = new LinkedHashMap<>();
				if (thinking.redacted()) {
					block.put("type", REDACTED_THINKING);
					block.put(REDACTED_DATA, thinking.continuityToken());
				} else {
					block.put("type", "thinking");
					block.put("thinking", thinking.text());
					if (thinking.continuityToken() != null) {
						block.put("signature", thinking.continuityToken());
					}
				}
				content.add(block);
			}
		}
		return content;
	}

	/**
	 * Builds a {@code tool_result} block.
	 *
	 * <p>Its {@code content} is a plain string for a text-only result, and a list of
	 * {@code text}/{@code image}/{@code document} blocks for a result the tool filled with content
	 * parts — the Messages API permits exactly those types inside a tool result, so an image needs no
	 * detour through a user message.</p>
	 *
	 * <p>The content of a result with {@link ToolReferenceContent references} to deferred tools is the
	 * references only, the API does not take them together with other blocks.</p>
	 *
	 * @param afterResults
	 *        Receives the blocks that follow the results in the same message: the other content of a
	 *        result with references.
	 */
	private static Map<String, Object> buildToolResult(ToolResultMessage result,
			List<Map<String, Object>> afterResults, String cacheTtl) {
		ToolState state = result.state();
		Object content;
		boolean isError = false;
		if (state instanceof ToolState.Completed c) {
			if (c.content().isEmpty()) {
				content = c.result();
			} else if (ToolReferenceContent.names(c.content()).isEmpty()) {
				content = buildToolResultContent(c.content(), cacheTtl);
			} else {
				Map<Boolean, List<ContentPart>> parts = c.content().stream()
					.collect(Collectors.partitioningBy(ToolReferenceContent.class::isInstance));
				content = buildToolResultContent(parts.get(Boolean.TRUE), cacheTtl);
				afterResults.addAll(buildToolResultContent(parts.get(Boolean.FALSE), cacheTtl));
			}
		} else if (state instanceof ToolState.Failed f) {
			content = f.error();
			isError = true;
		} else {
			content = "";
		}

		Map<String, Object> block = new LinkedHashMap<>();
		block.put("type", "tool_result");
		block.put("tool_use_id", result.toolCallId());
		block.put("content", content);
		if (isError) {
			block.put("is_error", true);
		}
		return block;
	}

	/**
	 * The content blocks for the given parts of a tool result, without a cache breakpoint: that is
	 * placed on the last block of the message.
	 */
	private static List<Map<String, Object>> buildToolResultContent(List<ContentPart> parts, String cacheTtl) {
		List<Map<String, Object>> content = new ArrayList<>(parts.size());
		for (ContentPart part : parts) {
			content.add(buildContentBlock(part, false, cacheTtl));
		}
		return content;
	}

	private static Map<String, Object> buildContentBlock(ContentPart part, boolean cacheOnThis,
			String cacheTtl) {
		Map<String, Object> block = new LinkedHashMap<>();
		if (part instanceof TextContent text) {
			block.put("type", "text");
			block.put("text", text.text());
		} else if (part instanceof ImageContent image) {
			block.put("type", "image");
			block.put("source", buildImageSource(image));
		} else if (part instanceof PdfContent pdf) {
			block.put("type", "document");
			Map<String, Object> source = new LinkedHashMap<>();
			source.put("type", "base64");
			source.put("media_type", pdf.mediaType());
			source.put("data", pdf.data());
			block.put("source", source);
		} else if (part instanceof ToolReferenceContent reference) {
			block.put("type", TOOL_REFERENCE);
			block.put(TOOL_NAME, reference.toolName());
		}
		if (cacheOnThis) {
			block.put("cache_control", buildCacheControl(cacheTtl));
		}
		return block;
	}

	private static Map<String, Object> buildImageSource(ImageContent image) {
		Map<String, Object> source = new LinkedHashMap<>();
		if (image.url().startsWith("data:")) {
			source.put("type", "base64");
			source.put("media_type", image.mediaType());
			source.put("data", DataUris.base64Payload(image.url()));
		} else {
			source.put("type", "url");
			source.put("url", image.url());
		}
		return source;
	}

	private static Map<String, Object> buildSystemBlock(String systemPrompt, String cacheTtl) {
		Map<String, Object> block = new LinkedHashMap<>();
		block.put("type", "text");
		block.put("text", systemPrompt);
		block.put("cache_control", buildCacheControl(cacheTtl));
		return block;
	}

	private static Map<String, Object> buildCacheControl(String cacheTtl) {
		Map<String, Object> cc = new LinkedHashMap<>();
		cc.put("type", "ephemeral");
		if (cacheTtl != null) {
			cc.put("ttl", cacheTtl);
		}
		return cc;
	}

	/**
	 * The lifetime of the prompt cache entries the given model options ask for.
	 *
	 * @return The value of {@link ProviderRequest#CACHE_TTL}, <code>null</code> if none is set and
	 *         the endpoint's default applies.
	 */
	public static String cacheTtl(Map<String, Object> modelOptions) {
		Object value = modelOptions.get(ProviderRequest.CACHE_TTL);
		if (value == null) {
			return null;
		}
		String ttl = value.toString();
		return ttl.isEmpty() ? null : ttl;
	}

	/**
	 * Writes the requested {@link ResponseFormat} as Anthropic's structured output.
	 *
	 * <p>
	 * Anthropic states the constraint as {@code output_config.format} with a {@code json_schema}.
	 * There is no untyped JSON mode - a schema is what the API takes - so a request that asks for
	 * JSON without saying which JSON is refused here rather than sent and rejected, or worse, sent
	 * and answered in prose.
	 * </p>
	 */
	private static void writeResponseFormat(AnthropicRequest req, ResponseFormat format)
			throws ProviderException {
		if (format == null || format.kind() == ResponseFormat.Kind.TEXT) {
			return;
		}
		if (format.kind() == ResponseFormat.Kind.JSON) {
			throw new ProviderException(ProviderException.Kind.INVALID_REQUEST, 0,
				"Anthropic has no untyped JSON mode. Pass a JSON schema as the response format"
					+ " (a map with a 'schema') to get a structured answer.");
		}
		Map<String, Object> jsonSchema = new LinkedHashMap<>();
		jsonSchema.put("type", "json_schema");
		jsonSchema.put("schema", format.schema());
		putOutputConfig(req, "format", jsonSchema);
	}

	/**
	 * Adds one entry to the request's {@code output_config}, keeping what is already there.
	 *
	 * <p>
	 * Both the thinking effort and the structured output live in that one object, and they are
	 * written by different code paths.
	 * </p>
	 */
	private static void putOutputConfig(AnthropicRequest req, String key, Object value) {
		Map<String, Object> outputConfig = new LinkedHashMap<>();
		if (req.getOutputConfig() instanceof Map<?, ?> existing) {
			existing.forEach((k, v) -> outputConfig.put(String.valueOf(k), v));
		}
		outputConfig.put(key, value);
		req.setOutputConfig(outputConfig);
	}

	/**
	 * Writes the {@link #thinkingParams(ProviderRequest) thinking configuration}.
	 *
	 * <p>
	 * Adaptive thinking asks for the {@code summarized} display. On the models since Opus 4.7 the
	 * API default is {@code omitted}: the thinking blocks stream with empty text, so a model that
	 * thinks for minutes shows nothing at all until its first tool call (Gitea #602 measured 234 s
	 * of silence on Opus 5.5). The summary costs nothing extra - thinking is billed the same under
	 * either display - and it is what the chat shows while the model works.
	 * </p>
	 *
	 * <p>
	 * A model that {@link #thinksUnasked(String) thinks unasked} gets the adaptive configuration also
	 * if nothing is wished: for it, adaptive is what omitting the parameter means anyway, so the
	 * request only changes what is shown.
	 * </p>
	 */
	private static void writeThinkingParams(AnthropicRequest req, ThinkingParams params) {
		if (params == null) {
			return;
		}
		if (params.thinking() != null) {
			req.setThinking(params.thinking());
		}
		if (params.effort() != null) {
			putOutputConfig(req, OUTPUT_CONFIG_EFFORT, params.effort());
		}
	}

	/**
	 * The thinking configuration of a request to a Claude model, translated from its
	 * {@link ReasoningSetting}.
	 *
	 * <ul>
	 * <li>A level becomes adaptive thinking with the summarized display and the effort in the output
	 * configuration. A model that {@link #requiresBudgetTokens(String) requires a token budget} gets
	 * thinking enabled with the budget that belongs to the level.</li>
	 * <li>Switched off is the type {@code disabled}, which the API takes without any other field.</li>
	 * <li>A budget becomes thinking enabled with a number of tokens below the output limit.</li>
	 * <li>Without a setting, or with one the model does not express, only a model that
	 * {@link #thinksUnasked(String) thinks unasked} gets the adaptive configuration.</li>
	 * </ul>
	 *
	 * <p>
	 * Thinking with a budget is left out where the API would refuse the request: with an output limit
	 * that leaves no room for the least budget, and with a forced tool call.
	 * </p>
	 *
	 * <p>
	 * Shared by every endpoint that serves Claude in the Messages API's dialect, so that Claude
	 * thinks the same whichever provider serves it. The rules look for the Claude family and generation
	 * in the model ID, so a provider-specific spelling such as {@code eu.anthropic.claude-opus-5-5}
	 * works as well.
	 * </p>
	 *
	 * @param request
	 *        The request, which must have an output limit.
	 * @return The configuration, <code>null</code> if the request leaves thinking to the model.
	 */
	public static ThinkingParams thinkingParams(ProviderRequest request) {
		String model = request.model();
		ReasoningSetting setting = ReasoningSetting.of(request.modelOptions());
		if (setting == null || setting instanceof ReasoningSetting.Unset) {
			return thinksUnasked(model) ? new ThinkingParams(adaptiveThinking(), null) : null;
		}
		if (setting.isOff()) {
			return new ThinkingParams(Map.of(THINKING_TYPE, THINKING_DISABLED), null);
		}
		if (setting instanceof ReasoningSetting.Level level) {
			if (!requiresBudgetTokens(model)) {
				return new ThinkingParams(adaptiveThinking(), level.name());
			}
			return budgetThinking(request, setting, new ReasoningSetting.Budget(level.effort(), 0, null),
				takesEffortWithBudget(model) ? level.name() : null);
		}
		return budgetThinking(request, setting, (ReasoningSetting.Budget) setting, null);
	}

	private static ThinkingParams budgetThinking(ProviderRequest request, ReasoningSetting setting,
			ReasoningSetting.Budget budget, String effort) {
		if (request.toolChoice() == ToolChoice.REQUIRED) {
			ReasoningLog.ignored(request.model(), setting,
				"the API takes no thinking budget together with a forced tool call.");
			return effort == null ? null : new ThinkingParams(null, effort);
		}
		int maxOutputTokens = request.requiredOutputLimit();
		int min = Math.max(MIN_BUDGET_TOKENS, budget.min());
		if (maxOutputTokens <= min) {
			ReasoningLog.ignored(request.model(), setting, "the output limit of " + maxOutputTokens
				+ " tokens leaves no room for the least thinking budget of " + min + " tokens.");
			return effort == null ? null : new ThinkingParams(null, effort);
		}
		int tokens = new ReasoningSetting.Budget(budget.wish(), min, budget.max()).tokens(maxOutputTokens);
		return new ThinkingParams(
			Map.of(THINKING_TYPE, THINKING_ENABLED, THINKING_BUDGET_TOKENS, Integer.valueOf(tokens)), effort);
	}

	/**
	 * The model options without the ones the API refuses together with the given thinking.
	 *
	 * <p>
	 * A model that thinks takes no {@code top_k} and hardly any value of the temperature and
	 * {@code top_p}. They are left out where thinking is switched on by the {@link ReasoningSetting}, so
	 * that a wish never makes a request fail. The options of a model that
	 * {@link #thinksUnasked(String) thinks unasked} do not depend on the wish and stay as they are.
	 * </p>
	 *
	 * @param thinking
	 *        The {@link #thinkingParams(ProviderRequest) thinking configuration} of the request.
	 */
	public static Map<String, Object> acceptedOptions(ProviderRequest request, ThinkingParams thinking) {
		Map<String, Object> options = request.modelOptions();
		if (thinking == null || thinking.thinking() == null || thinksUnasked(request.model())
			|| THINKING_DISABLED.equals(thinking.thinking().get(THINKING_TYPE))) {
			return options;
		}
		Map<String, Object> result = new LinkedHashMap<>(options);
		if (result.keySet().removeAll(SAMPLING_OPTIONS)) {
			ReasoningLog.log("The sampling options " + SAMPLING_OPTIONS.stream().filter(options::containsKey).toList()
				+ " are not sent to the model '" + request.model() + "': the API does not take them while it thinks.");
		}
		return result;
	}

	/**
	 * The thinking configuration of a request.
	 *
	 * @param thinking
	 *        The value of the request's {@code thinking} field, <code>null</code> for none.
	 * @param effort
	 *        The value of {@link #OUTPUT_CONFIG_EFFORT} in the request's {@code output_config},
	 *        <code>null</code> for none.
	 */
	public record ThinkingParams(Map<String, Object> thinking, String effort) {
		// Pair of values.
	}

	/** Field of the request's {@code output_config} that carries the thinking effort. */
	public static final String OUTPUT_CONFIG_EFFORT = "effort";

	/**
	 * The {@code top_k} sampling parameter of the given model options.
	 *
	 * @return The value of {@link ProviderRequest#TOP_K}, <code>null</code> if none is set.
	 */
	public static Long topK(Map<String, Object> modelOptions) {
		Object topK = modelOptions.get(ProviderRequest.TOP_K);
		return topK == null ? null : Long.valueOf(topK.toString());
	}

	private static Map<String, Object> adaptiveThinking() {
		Map<String, Object> thinking = new LinkedHashMap<>();
		thinking.put(THINKING_TYPE, THINKING_ADAPTIVE);
		thinking.put("display", "summarized");
		return thinking;
	}

	/**
	 * Whether the model thinks adaptively when the request says nothing about thinking.
	 *
	 * <p>
	 * True for the Opus, Sonnet and Haiku models of {@link #modelGeneration(String) generation} 5 and
	 * later and for Fable and Mythos; on Opus 5.5 and Fable thinking cannot even be switched off.
	 * Earlier models do not think unless asked.
	 * </p>
	 */
	static boolean thinksUnasked(String model) {
		if (model.contains("fable") || model.contains("mythos")) {
			return true;
		}
		return modelGeneration(model) >= 5;
	}

	/**
	 * Whether thinking of the model is switched on with an explicit token budget instead of an
	 * adaptive configuration with an effort.
	 *
	 * <p>
	 * True for the Haiku models before {@link #modelGeneration(String) generation} 5, for the Opus and
	 * Sonnet models before version 4.6, and for the models of version 3, whose name does not state the
	 * version in the {@code <family>-<n>} form (e.g. {@code claude-3-5-haiku-20241022}). All other
	 * models think adaptively.
	 * </p>
	 */
	static boolean requiresBudgetTokens(String model) {
		int generation = modelGeneration(model);
		if (model.contains(HAIKU)) {
			return generation < 5;
		}
		return model.contains(CLAUDE_3) || (generation == 4 && modelMinorVersion(model) < 6);
	}

	/**
	 * Whether a model that {@link #requiresBudgetTokens(String) requires a token budget} takes an effort
	 * beside it, which only Opus 4.5 does.
	 */
	private static boolean takesEffortWithBudget(String model) {
		return model.contains(OPUS) && modelGeneration(model) == 4 && modelMinorVersion(model) == 5;
	}

	/**
	 * The major generation of an Opus, Sonnet or Haiku model name, e.g. {@code 5} for
	 * {@code claude-haiku-5-5} and {@code 4} for {@code claude-opus-4-5-20251101}.
	 *
	 * <p>
	 * The generation follows the family name directly. In the names of the 3.x models a release date
	 * follows the family name instead ({@code claude-3-5-haiku-20241022}); such a date does not count
	 * as a generation.
	 * </p>
	 *
	 * @return The generation, or {@code 0} if the name does not state it in the
	 *         {@code <family>-<n>} form.
	 */
	static int modelGeneration(String model) {
		Matcher generation = MODEL_GENERATION.matcher(model);
		return generation.find() ? Integer.parseInt(generation.group(1)) : 0;
	}

	/**
	 * Whether the model supports tools whose definitions are held back until they are referenced.
	 *
	 * <p>
	 * True for Fable and Mythos and for the Opus, Sonnet and Haiku models since version 4.5. False for
	 * a name that does not state a Claude version.
	 * </p>
	 */
	static boolean supportsDeferredTools(String model) {
		if (model.contains("fable") || model.contains("mythos")) {
			return true;
		}
		int generation = modelGeneration(model);
		return generation > 4 || (generation == 4 && modelMinorVersion(model) >= 5);
	}

	/**
	 * The number after the {@link #modelGeneration(String) generation}, e.g. {@code 5} for
	 * {@code claude-opus-4-5-20251101}; {@code 0} if there is none, as in
	 * {@code claude-opus-4-20250514}.
	 */
	private static int modelMinorVersion(String model) {
		Matcher version = MODEL_GENERATION.matcher(model);
		return version.find() && version.group(2) != null ? Integer.parseInt(version.group(2)) : 0;
	}

	private static final String HAIKU = "haiku";

	private static final String OPUS = "opus";

	/** Start of the names of the models of version 3. */
	private static final String CLAUDE_3 = "claude-3";

	/**
	 * The major and, if present, the minor version of an Opus, Sonnet or Haiku model name, see
	 * {@link #modelGeneration(String)} and {@link #modelMinorVersion(String)}.
	 */
	private static final Pattern MODEL_GENERATION =
		Pattern.compile("(?:opus|sonnet|haiku)-(\\d{1,2})(?!\\d)(?:[-.](\\d{1,2})(?!\\d))?");

	/** The least thinking budget the Messages API accepts. */
	static final int MIN_BUDGET_TOKENS = 1024;

	private static void writeSamplingParams(AnthropicRequest req, Map<String, Object> modelOptions) {
		Object temperature = modelOptions.get(TEMPERATURE);
		if (temperature != null) {
			req.setTemperature(Double.parseDouble(temperature.toString()));
		}
		Object topP = modelOptions.get(TOP_P);
		if (topP != null) {
			req.setTopP(Double.parseDouble(topP.toString()));
		}
		Long topK = topK(modelOptions);
		if (topK != null) {
			req.setTopK(topK.longValue());
		}
	}
}
