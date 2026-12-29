/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.chatcompletions;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.DataUris;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ReasoningLog;
import com.top_logic.ai.core.provider.ReasoningSetting;
import com.top_logic.ai.core.provider.ResponseFormat;
import com.top_logic.ai.core.provider.chatcompletions.messages.ChatCompletionsRequest;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonUtil;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * Maps a {@link ProviderRequest} to a {@link ChatCompletionsRequest} proto DTO and serializes it.
 *
 * <p>Used by all Chat Completions API-compatible providers (<code>OpenAI</code>-compatible, Mistral, <code>xAI</code>,
 * etc.).</p>
 */
public class ChatCompletionsRequestBuilder {

	/** The {@link #PROPERTY_TYPE} of a content part with text. */
	public static final String TYPE_TEXT = "text";

	/** The {@link #PROPERTY_TYPE} of a content part with an image. */
	public static final String TYPE_IMAGE_URL = "image_url";

	/** The {@link #PROPERTY_TYPE} of a content part with a file, e.g. a PDF. */
	public static final String TYPE_FILE = "file";

	/** The property of a content part holding its type. */
	public static final String PROPERTY_TYPE = "type";

	/** The property of a {@link #TYPE_TEXT} part holding the text. */
	public static final String PROPERTY_TEXT = "text";

	/** The property of an {@link #TYPE_IMAGE_URL} part holding the image object. */
	public static final String PROPERTY_IMAGE_URL = "image_url";

	/** The property of the image object of an {@link #TYPE_IMAGE_URL} part holding its URL. */
	public static final String PROPERTY_URL = "url";

	/** The property of a {@link #TYPE_FILE} part holding the file object. */
	public static final String PROPERTY_FILE = "file";

	/** The property of the file object of a {@link #TYPE_FILE} part holding its name. */
	public static final String PROPERTY_FILENAME = "filename";

	/**
	 * The property of the file object of a {@link #TYPE_FILE} part holding its content as a
	 * {@code data:} URI.
	 */
	public static final String PROPERTY_FILE_DATA = "file_data";

	/** The {@link #PROPERTY_FILENAME} a PDF is sent with. */
	public static final String PDF_FILENAME = "document.pdf";

	/**
	 * Builds the JSON request body for a Chat Completions API request.
	 */
	public static String buildRequestJson(ProviderRequest request) {
		return buildRequestJson(request, null);
	}

	/**
	 * Builds the JSON request body, allowing a provider-specific {@code tool_choice} override.
	 */
	public static String buildRequestJson(ProviderRequest request, String toolChoiceOverride) {
		return buildRequestJson(request, toolChoiceOverride, TokenLimitParam.MAX_TOKENS);
	}

	/**
	 * Builds the JSON request body, allowing a provider-specific {@code tool_choice} override and
	 * selecting which JSON field carries the output-token limit.
	 *
	 * @param tokenLimitParam
	 *        Which field name the output-token limit is written under. Use
	 *        {@link TokenLimitParam#MAX_COMPLETION_TOKENS} for GPT-5/o-series reasoning models on
	 *        Azure <code>OpenAI</code>; {@link TokenLimitParam#MAX_TOKENS} for all other backends.
	 */
	public static String buildRequestJson(ProviderRequest request, String toolChoiceOverride,
			TokenLimitParam tokenLimitParam) {
		return buildRequestJson(request, toolChoiceOverride, tokenLimitParam, false);
	}

	/**
	 * Builds the JSON request body, additionally requesting a streaming usage report.
	 *
	 * @param includeUsage
	 *        When {@code true}, sets {@code stream_options.include_usage} so the server emits a final
	 *        chunk carrying token usage. <code>OpenAI</code>, Azure <code>OpenAI</code> and <code>xAI</code> omit usage from streamed
	 *        responses unless this flag is set; Mistral reports usage unconditionally and does not
	 *        need it. Other parameters are as documented on the three-argument overload.
	 */
	public static String buildRequestJson(ProviderRequest request, String toolChoiceOverride,
			TokenLimitParam tokenLimitParam, boolean includeUsage) {
		return buildRequestJson(request, toolChoiceOverride, tokenLimitParam, includeUsage, null);
	}

	/**
	 * Builds the JSON request body, additionally switching the reasoning of the model off where the
	 * {@link ReasoningSetting} of the request asks for it.
	 *
	 * @param reasoningOff
	 *        The fields that switch the reasoning of the model off, <code>null</code> if not known. The
	 *        request then contains what applies {@link ReasoningSetting.Off#otherwise() otherwise}. Other parameters are as documented on the
	 *        four-argument overload.
	 */
	public static String buildRequestJson(ProviderRequest request, String toolChoiceOverride,
			TokenLimitParam tokenLimitParam, boolean includeUsage, ReasoningOffParameters reasoningOff) {
		ChatCompletionsRequest req = ChatCompletionsRequest.create()
			.setModel(request.model())
			.setStream(true)
			.setMessages(buildMessages(request));

		if (includeUsage) {
			req.setStreamOptions(Map.of("include_usage", Boolean.TRUE));
		}

		// A request without limit leaves the field out: the server then answers as long as the
		// model allows.
		if (request.hasOutputLimit()) {
			if (tokenLimitParam == TokenLimitParam.MAX_COMPLETION_TOKENS) {
				req.setMaxCompletionTokens(request.maxOutputTokens());
			} else {
				req.setMaxTokens(request.maxOutputTokens());
			}
		}

		writeSamplingParams(req, request.modelOptions());
		Map<String, Object> additionalFields = writeReasoning(req, request, reasoningOff);

		if (!request.tools().isEmpty()) {
			List<Object> tools = new ArrayList<>();
			for (ToolSchema tool : request.tools()) {
				Map<String, Object> function = new LinkedHashMap<>();
				function.put("name", tool.name());
				function.put("description", tool.description());
				function.put("parameters", parseJson(tool.inputSchemaJson()));

				Map<String, Object> entry = new LinkedHashMap<>();
				entry.put("type", "function");
				entry.put("function", function);
				tools.add(entry);
			}
			req.setTools(tools);
		}

		writeResponseFormat(req, request.responseFormat());

		if (toolChoiceOverride != null) {
			req.setToolChoice(toolChoiceOverride);
		} else if (request.toolChoice() != null) {
			req.setToolChoice(switch (request.toolChoice()) {
				case REQUIRED -> "required";
				case NONE -> "none";
				case AUTO -> "auto";
			});
		}

		StringW buffer = new StringW();
		try (JsonWriter json = new JsonWriter(buffer)) {
			req.writeTo(json);
		} catch (IOException e) {
			throw new RuntimeException("Failed to serialize ProviderRequest to JSON", e);
		}
		return withFields(buffer.toString(), additionalFields);
	}

	/**
	 * Writes the {@link ReasoningSetting} of the request.
	 *
	 * @return The fields to add to the request body, empty for none.
	 */
	private static Map<String, Object> writeReasoning(ChatCompletionsRequest req, ProviderRequest request,
			ReasoningOffParameters reasoningOff) {
		ReasoningSetting setting = ReasoningSetting.of(request.modelOptions());
		if (setting instanceof ReasoningSetting.Off) {
			if (reasoningOff != null) {
				return reasoningOff.fields();
			}
			setting = setting.withoutSwitch(request.model(), "the fields for it are not known, see '"
				+ ReasoningOffConfig.REASONING_OFF_PARAMETERS + "' of the provider or the model override.");
		}
		if (setting instanceof ReasoningSetting.Level level) {
			req.setReasoningEffort(level.name());
		} else if (setting instanceof ReasoningSetting.Budget) {
			ReasoningLog.ignored(request.model(), setting,
				"the Chat Completions API takes no token budget for the reasoning.");
		}
		return Map.of();
	}

	/**
	 * Adds the given fields to a JSON object.
	 */
	private static String withFields(String object, Map<String, Object> fields) {
		if (fields.isEmpty()) {
			return object;
		}
		Map<String, Object> result = new LinkedHashMap<>();
		((Map<?, ?>) parseJson(object)).forEach((name, value) -> result.put((String) name, value));
		result.putAll(fields);

		StringW buffer = new StringW();
		try (JsonWriter json = new JsonWriter(buffer)) {
			JsonUtil.writeJsonValue(json, result);
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		return buffer.toString();
	}

	/**
	 * Writes the requested {@link ResponseFormat} as the Chat Completions {@code response_format}.
	 *
	 * <p>
	 * The API knows both shapes: {@code json_object} asks for some JSON, {@code json_schema} asks
	 * for exactly this JSON. The schema is nested under a name, because the provider caches the
	 * compiled schema under it.
	 * </p>
	 */
	private static void writeResponseFormat(ChatCompletionsRequest req, ResponseFormat format) {
		if (format == null || format.kind() == ResponseFormat.Kind.TEXT) {
			return;
		}
		if (format.kind() == ResponseFormat.Kind.JSON) {
			req.setResponseFormat(Map.of("type", "json_object"));
			return;
		}
		Map<String, Object> jsonSchema = new LinkedHashMap<>();
		jsonSchema.put("name", format.schemaName());
		jsonSchema.put("strict", Boolean.valueOf(format.strict()));
		jsonSchema.put("schema", format.schema());

		Map<String, Object> responseFormat = new LinkedHashMap<>();
		responseFormat.put("type", "json_schema");
		responseFormat.put("json_schema", jsonSchema);
		req.setResponseFormat(responseFormat);
	}

	// --- Message building ---

	private static List<Object> buildMessages(ProviderRequest request) {
		List<Object> messages = new ArrayList<>();
		if (request.systemPrompt() != null && !request.systemPrompt().isEmpty()) {
			Map<String, Object> system = new LinkedHashMap<>();
			system.put("role", "system");
			system.put("content", request.systemPrompt());
			messages.add(system);
		}
		List<Message> history = request.messages();
		int i = 0;
		while (i < history.size()) {
			Message msg = history.get(i);
			if (msg instanceof UserMessage user) {
				messages.add(buildUserMessage(user));
				i++;
			} else if (msg instanceof AssistantMessage assistant) {
				messages.add(buildAssistantMessage(assistant));
				i++;
			} else if (msg instanceof ToolResultMessage) {
				// The tool message carries the result text, and the tool role takes nothing else in
				// this API, so the further content parts a tool returned - images, files, text -
				// travel in one follow-up user message. It is emitted after the whole batch of tool
				// results, because a tool message must answer the immediately preceding assistant
				// tool_calls. Unlike Bedrock Converse, Chat Completions has no role-alternation rule,
				// so a trailing user message is fine.
				List<Object> attachments = new ArrayList<>();
				while (i < history.size() && history.get(i) instanceof ToolResultMessage result) {
					messages.add(buildToolResultMessage(result));
					collectContentParts(result, attachments);
					i++;
				}
				if (!attachments.isEmpty()) {
					Map<String, Object> fallback = new LinkedHashMap<>();
					fallback.put("role", "user");
					fallback.put("content", attachments);
					messages.add(fallback);
				}
			} else {
				i++;
			}
		}
		return messages;
	}

	/**
	 * Appends the content parts of a tool result that its tool message does not carry to the content
	 * of the follow-up user message, introduced by a line naming the tool they came from.
	 *
	 * <p>
	 * The tool message carries the result text, so a text part that repeats it is left out.
	 * </p>
	 */
	private static void collectContentParts(ToolResultMessage result, List<Object> attachments) {
		if (!(result.state() instanceof ToolState.Completed completed)) {
			return;
		}
		boolean introduced = false;
		for (ContentPart part : completed.content()) {
			if (part instanceof TextContent text && text.text().equals(completed.result())) {
				continue;
			}
			Map<String, Object> contentPart = contentPart(part);
			if (contentPart == null) {
				continue;
			}
			if (!introduced) {
				attachments.add(textPart("Content returned by tool '" + result.toolName() + "':"));
				introduced = true;
			}
			attachments.add(contentPart);
		}
	}

	/**
	 * The content part of a user message for the given part, <code>null</code> for a part a user
	 * message does not carry.
	 */
	private static Map<String, Object> contentPart(ContentPart part) {
		if (part instanceof TextContent text) {
			return textPart(text.text());
		} else if (part instanceof ImageContent image) {
			Map<String, Object> imageUrlObj = new LinkedHashMap<>();
			imageUrlObj.put(PROPERTY_URL, image.url());
			Map<String, Object> result = new LinkedHashMap<>();
			result.put(PROPERTY_TYPE, TYPE_IMAGE_URL);
			result.put(PROPERTY_IMAGE_URL, imageUrlObj);
			return result;
		} else if (part instanceof PdfContent pdf) {
			Map<String, Object> file = new LinkedHashMap<>();
			file.put(PROPERTY_FILENAME, PDF_FILENAME);
			file.put(PROPERTY_FILE_DATA,
				DataUris.base64DataUri(pdf.mediaType(), DataUris.base64Payload(pdf.data())));
			Map<String, Object> result = new LinkedHashMap<>();
			result.put(PROPERTY_TYPE, TYPE_FILE);
			result.put(PROPERTY_FILE, file);
			return result;
		}
		return null;
	}

	private static Map<String, Object> textPart(String text) {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(PROPERTY_TYPE, TYPE_TEXT);
		result.put(PROPERTY_TEXT, text);
		return result;
	}

	private static Map<String, Object> buildUserMessage(UserMessage user) {
		boolean hasAttachments = user.content().stream()
			.anyMatch(p -> p instanceof ImageContent || p instanceof PdfContent);

		Map<String, Object> msg = new LinkedHashMap<>();
		msg.put("role", "user");

		if (hasAttachments) {
			List<Object> parts = new ArrayList<>();
			for (ContentPart part : user.content()) {
				Map<String, Object> contentPart = contentPart(part);
				if (contentPart != null) {
					parts.add(contentPart);
				}
			}
			msg.put("content", parts);
		} else {
			// This API takes one string for a text-only user message, so the blocks of that message
			// are joined - with a line break, because they are separate blocks and not fragments of
			// one sentence. A turn that states its context beside the user's question would otherwise
			// arrive with the two run together.
			StringBuilder text = new StringBuilder();
			for (ContentPart part : user.content()) {
				if (part instanceof TextContent tc) {
					if (text.length() > 0) {
						text.append('\n');
					}
					text.append(tc.text());
				}
			}
			msg.put("content", text.toString());
		}

		return msg;
	}

	private static Map<String, Object> buildAssistantMessage(AssistantMessage assistant) {
		Map<String, Object> msg = new LinkedHashMap<>();
		msg.put("role", "assistant");

		StringBuilder text = new StringBuilder();
		for (ContentPart part : assistant.content()) {
			if (part instanceof TextContent tc) {
				text.append(tc.text());
			}
		}
		msg.put("content", text.toString());

		List<Object> toolCalls = new ArrayList<>();
		for (ContentPart part : assistant.content()) {
			if (part instanceof ToolCall toolCall) {
				String args = toolCall.arguments();
				Map<String, Object> function = new LinkedHashMap<>();
				function.put("name", toolCall.name());
				function.put("arguments", args.isEmpty() ? "{}" : args);

				Map<String, Object> tc = new LinkedHashMap<>();
				tc.put("id", toolCall.id());
				tc.put("type", "function");
				tc.put("function", function);
				toolCalls.add(tc);
			}
		}
		if (!toolCalls.isEmpty()) {
			msg.put("tool_calls", toolCalls);
		}

		return msg;
	}

	/**
	 * Builds the {@code {"role": "tool"}} message, whose content is the plain result text here; the
	 * further content parts of the result follow in a user message.
	 */
	private static Map<String, Object> buildToolResultMessage(ToolResultMessage result) {
		String content;
		ToolState state = result.state();
		if (state instanceof ToolState.Completed c) {
			content = c.result();
		} else if (state instanceof ToolState.Failed f) {
			content = f.error();
		} else {
			content = "";
		}

		Map<String, Object> msg = new LinkedHashMap<>();
		msg.put("role", "tool");
		msg.put("tool_call_id", result.toolCallId());
		msg.put("name", result.toolName());
		msg.put("content", content);
		return msg;
	}

	// --- Utilities ---

	/** Parses a JSON string to a Map/List/primitive for use as a {@code json} field value. */
	public static Object parseJson(String json) {
		try (JsonReader reader = new JsonReader(new StringR(json))) {
			return JsonUtil.nextJsonValue(reader);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void writeSamplingParams(ChatCompletionsRequest req,
			Map<String, Object> modelOptions) {
		Object temperature = modelOptions.get("temperature");
		if (temperature != null) {
			req.setTemperature(Double.parseDouble(temperature.toString()));
		}
		Object topP = modelOptions.get("topP");
		if (topP != null) {
			req.setTopP(Double.parseDouble(topP.toString()));
		}
	}

	private ChatCompletionsRequestBuilder() {
		// Utility class — no instances.
	}
}
