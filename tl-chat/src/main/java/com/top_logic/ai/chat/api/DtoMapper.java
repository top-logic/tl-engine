/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.api;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.top_logic.ai.chat.api.messages.ApprovalFieldDto;
import com.top_logic.ai.chat.api.messages.ApprovalFileDto;
import com.top_logic.ai.chat.api.messages.ApprovalPreviewDto;
import com.top_logic.ai.chat.api.messages.ElicitationDto;
import com.top_logic.ai.chat.api.messages.ElicitationFieldDto;
import com.top_logic.ai.chat.api.messages.ElicitationOptionDto;
import com.top_logic.ai.chat.api.messages.InteractionOptionDto;
import com.top_logic.ai.chat.api.messages.MessageFileDto;
import com.top_logic.ai.chat.api.messages.SignInDto;
import com.top_logic.ai.chat.api.messages.TokenUsageDto;
import com.top_logic.ai.chat.api.messages.UserInteractionEvent;
import com.top_logic.ai.chat.layout.ChatMessage;
import com.top_logic.ai.core.agent.approval.ElicitationField;
import com.top_logic.ai.core.agent.approval.ElicitationRequest;
import com.top_logic.ai.core.agent.approval.InteractionAsker;
import com.top_logic.ai.core.agent.approval.InteractionOption;
import com.top_logic.ai.core.agent.approval.InteractionTimeoutService;
import com.top_logic.ai.core.agent.approval.SignInRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.scripting.Converters;
import com.top_logic.ai.tool.api.ApprovalPreview;
import com.top_logic.basic.StringServices;
import com.top_logic.util.Resources;

import de.haumacher.msgbuf.data.DataObject;
import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonReader;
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
	 * @param locale
	 *        The language of the reader, in which the texts of a sign-in card are written.
	 * @return The event DTO ready for SSE serialization.
	 */
	public static UserInteractionEvent toUserInteractionEvent(UserInteractionRequest req, Locale locale) {
		boolean untrusted = req.getElicitation() != null;
		UserInteractionEvent event = UserInteractionEvent.create()
			.setRequestId(req.getId())
			.setQuestion(req.getQuestion())
			.setQuestionHtml(untrusted ? "" : Converters.markdownToHtmlString(req.getQuestion()))
			.setHeader(req.getHeader())
			.setType(req.getType())
			.setMultiSelect(req.isMultiSelect())
			.setRemainingMs(remainingMs(req.getCreatedAt(), req.needsCard()
				// These wait as long as an approval.
				? InteractionTimeoutService.approvalTimeout()
				: InteractionTimeoutService.questionTimeout()));
		for (InteractionOption option : req.getOptions()) {
			event.addOption(toOptionDto(option));
		}
		if (req.getSignIn() != null) {
			event.setSignIn(toSignInDto(req.getSignIn(), locale));
		}
		if (req.getElicitation() != null) {
			event.setElicitation(toElicitationDto(req.getElicitation(), locale));
		}
		InteractionAsker asker = req.getAskedBy();
		if (asker != null) {
			event.setAskedBySubagentId(asker.subagentId()).setAskedByAgent(asker.agentName());
		}
		return event;
	}

	/**
	 * The card of a sign-in at a service, with its texts in the given language of the reader.
	 */
	public static SignInDto toSignInDto(SignInRequest signIn, Locale locale) {
		Resources resources = Resources.getInstance(locale);
		return SignInDto.create()
			.setService(signIn.service())
			.setLabel(resources.getString(signIn.label()))
			.setMethod(signIn.method())
			.setHint(signIn.hint() == null ? "" : resources.getString(signIn.hint()))
			.setAgent(resources.getString(signIn.agent()))
			.setMultipleAccounts(signIn.multipleAccounts())
			.setSharedAccounts(signIn.sharedAccounts())
			.setAccount(StringServices.nonNull(signIn.account()));
	}

	/**
	 * The card of a question of an MCP server, with the name of the service in the given language of
	 * the reader. Without the question itself, which is that of the request.
	 */
	public static ElicitationDto toElicitationDto(ElicitationRequest elicitation, Locale locale) {
		ElicitationDto result = ElicitationDto.create()
			.setServer(elicitation.getServer())
			.setLabel(Resources.getInstance(locale).getString(elicitation.getLabel()))
			.setUrl(StringServices.nonNull(elicitation.getUrl()));
		if (elicitation.getForm() != null) {
			for (ElicitationField field : elicitation.getForm().fields()) {
				result.addField(toElicitationFieldDto(field));
			}
		}
		return result;
	}

	private static ElicitationFieldDto toElicitationFieldDto(ElicitationField field) {
		ElicitationFieldDto result = ElicitationFieldDto.create()
			.setName(field.name())
			.setTitle(field.title())
			.setDescription(StringServices.nonNull(field.description()))
			.setKind(field.kind().name().toLowerCase(Locale.ROOT))
			.setRequired(field.required())
			.setFormat(StringServices.nonNull(field.format()))
			.setMin(plain(field.min()))
			.setMax(plain(field.max()));
		for (ElicitationField.Option option : field.options()) {
			result.addOption(ElicitationOptionDto.create().setValue(option.value()).setLabel(option.label()));
		}
		Object defaultValue = field.defaultValue();
		if (defaultValue instanceof List<?> values) {
			values.forEach(value -> result.addDefault(value.toString()));
		} else if (defaultValue instanceof BigDecimal number) {
			result.addDefault(plain(number));
		} else if (defaultValue != null) {
			result.addDefault(defaultValue.toString());
		}
		return result;
	}

	private static String plain(BigDecimal number) {
		return number == null ? "" : number.toPlainString();
	}

	/**
	 * What a call will send, with its title and labels in the given language of the reader.
	 *
	 * @param preview
	 *        The preview, <code>null</code> for a call whose arguments say it all.
	 * @return The preview for the card, <code>null</code> without one.
	 */
	public static ApprovalPreviewDto toApprovalPreviewDto(ApprovalPreview preview, Locale locale) {
		if (preview == null) {
			return null;
		}
		Resources resources = Resources.getInstance(locale);
		ApprovalPreviewDto result = ApprovalPreviewDto.create()
			.setTitle(preview.title() == null ? "" : resources.getString(preview.title()))
			.setStaysInside(preview.staysInside());
		for (ApprovalPreview.Field field : preview.fields()) {
			result.addField(ApprovalFieldDto.create()
				.setLabel(resources.getString(field.label()))
				.setText(field.text()));
		}
		for (ApprovalPreview.File file : preview.files()) {
			result.addFile(ApprovalFileDto.create()
				.setFile(MessageFileDto.create()
					.setFileId(file.fileId() == null ? "" : file.fileId())
					.setName(file.name())
					.setMediaType(file.contentType())
					.setSize(file.size()))
				.setNote(file.note() == null ? "" : resources.getString(file.note())));
		}
		return result;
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
	 * Converts an option of a choice question to its DTO.
	 *
	 * <p>
	 * Shared by the live {@code user_interaction} frame and by the {@code run_state} frame
	 * ({@link RunStateFrame}), which hands a reloaded page the same options: a card the user answers
	 * must offer the same choices however it was drawn.
	 * </p>
	 */
	public static InteractionOptionDto toOptionDto(InteractionOption option) {
		InteractionOptionDto result = InteractionOptionDto.create();
		if (option.label() != null) {
			result.setLabel(option.label());
		}
		if (option.description() != null) {
			result.setDescription(option.description());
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

	/**
	 * The given token usage as it is sent to the browser.
	 *
	 * @param usage
	 *        The usage to map; may be <code>null</code>.
	 * @return The usage DTO, <code>null</code> for a <code>null</code> usage.
	 */
	public static TokenUsageDto mapTokenUsage(TokenUsage usage) {
		if (usage == null) {
			return null;
		}
		return TokenUsageDto.create()
			.setInputTokens(usage.inputTokens())
			.setOutputTokens(usage.outputTokens())
			.setThinkingTokens(usage.thinkingTokens())
			.setCacheReadTokens(usage.cacheReadTokens())
			.setCacheWriteTokens(usage.cacheWriteTokens());
	}
}
