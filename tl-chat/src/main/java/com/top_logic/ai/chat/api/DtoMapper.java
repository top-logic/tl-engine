/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.api;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.top_logic.ai.chat.api.messages.InteractionOptionDto;
import com.top_logic.ai.chat.api.messages.UserInteractionEvent;
import com.top_logic.ai.chat.layout.ChatMessage;
import com.top_logic.ai.core.agent.approval.InteractionAsker;
import com.top_logic.ai.core.agent.approval.InteractionTimeoutService;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.scripting.Converters;

import de.haumacher.msgbuf.data.DataObject;
import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonToken;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * Maps chat domain objects to msgbuf DTOs for the chat API.
 */
public final class DtoMapper {

	private DtoMapper() {
	}

	/**
	 * Converts a {@link UserInteractionRequest} to a {@link UserInteractionEvent}.
	 *
	 * <p>
	 * The remaining time is computed from the request's creation time rather than passed on as the
	 * full timeout: a question is re-emitted when the chat is reopened, and the clock the user then
	 * sees has to be the one the waiting agent thread is actually running.
	 * </p>
	 *
	 * @param req
	 *        The pending interaction request.
	 * @return The event DTO ready for SSE serialization.
	 */
	public static UserInteractionEvent toUserInteractionEvent(UserInteractionRequest req) {
		UserInteractionEvent event = UserInteractionEvent.create()
			.setRequestId(req.getId())
			.setQuestion(req.getQuestion())
			.setQuestionHtml(Converters.markdownToHtmlString(req.getQuestion()))
			.setHeader(req.getHeader())
			.setType(req.getType())
			.setMultiSelect(req.isMultiSelect())
			.setRemainingMs(remainingMs(req.getCreatedAt(),
				InteractionTimeoutService.questionTimeout()));
		for (InteractionOptionDto option : parseInteractionOptions(req.getOptions())) {
			event.addOption(option);
		}
		InteractionAsker asker = req.getAskedBy();
		if (asker != null) {
			event.setAskedBySubagentId(asker.subagentId()).setAskedByAgent(asker.agentName());
		}
		return event;
	}

	/**
	 * Milliseconds left of a deadline that started at {@code startedAt}, never negative.
	 *
	 * @param startedAt
	 *        When the request was raised, in milliseconds since the epoch.
	 * @param timeout
	 *        How long the request waits in total.
	 */
	public static long remainingMs(long startedAt, Duration timeout) {
		long elapsed = System.currentTimeMillis() - startedAt;
		return Math.max(0L, timeout.toMillis() - elapsed);
	}

	/**
	 * Parses a JSON array of choice options.
	 *
	 * <p>
	 * Both element shapes the model may emit are accepted: bare strings
	 * ({@code ["Approve", "Revise"]}, the form the agent prompts instruct) and objects
	 * ({@code [{"label":"Approve","description":"..."}]}, the form documented on the tool). A bare
	 * string becomes the option label. Mixing the two shapes in one array is tolerated.
	 * </p>
	 *
	 * <p>
	 * Shared by the live {@code user_interaction} frame and by the {@code run_state} frame
	 * ({@link RunStateFrame}), which hands a reloaded page the same options: a card the user answers
	 * must offer the same choices however it was drawn.
	 * </p>
	 *
	 * @param optionsJson
	 *        The options as the model wrote them; may be <code>null</code> or empty.
	 * @return The parsed options, empty when there are none or the JSON is malformed.
	 */
	public static List<InteractionOptionDto> parseInteractionOptions(String optionsJson) {
		if (optionsJson == null || optionsJson.isEmpty()) {
			return Collections.emptyList();
		}
		List<InteractionOptionDto> result = new ArrayList<>();
		try {
			try (JsonReader reader = new JsonReader(new StringR(optionsJson))) {
			reader.beginArray();
			while (reader.hasNext()) {
				InteractionOptionDto option = InteractionOptionDto.create();
				if (reader.peek() == JsonToken.STRING) {
					option.setLabel(reader.nextString());
				} else {
					reader.beginObject();
					while (reader.hasNext()) {
						String name = reader.nextName();
						switch (name) {
							case "label":
								option.setLabel(reader.nextString());
								break;
							case "description":
								option.setDescription(reader.nextString());
								break;
							default:
								reader.skipValue();
								break;
						}
					}
					reader.endObject();
				}
				result.add(option);
			}
			reader.endArray();
			}
		} catch (Exception ex) {
			// Silently ignore malformed options JSON from LLM output.
		}
		return result;
	}

	/**
	 * Serializes a msgbuf {@link DataObject} to a JSON string.
	 *
	 * @param dataObject
	 *        The data object to serialize.
	 * @return JSON string representation.
	 */
	public static String toJson(DataObject dataObject) {
		StringW buffer = new StringW();
		try (JsonWriter json = new JsonWriter(buffer)) {
			dataObject.writeTo(json);
		} catch (IOException ex) {
			throw new RuntimeException("Failed to serialize data object to JSON", ex);
		}
		return buffer.toString();
	}

	/**
	 * Parses the legacy message-only JSON format: [{role, text, timestamp}, ...].
	 */
	private static List<ChatMessage> deserializeLegacyMessages(String json) {
		List<ChatMessage> result = new ArrayList<>();
		try {
			try (JsonReader reader = new JsonReader(new StringR(json))) {
			reader.beginArray();
			while (reader.hasNext()) {
				reader.beginObject();
				String role = null, text = null;
				while (reader.hasNext()) {
					String name = reader.nextName();
					switch (name) {
						case "role":
							role = reader.nextString();
							break;
						case "text":
							text = reader.nextString();
							break;
						default:
							reader.skipValue();
							break;
					}
				}
				reader.endObject();
				if (role != null && text != null) {
					result.add(new ChatMessage(role, text));
				}
			}
			reader.endArray();
			}
		} catch (Exception ignored) {
			// Return partial result on parse failure.
		}
		return result;
	}
}
