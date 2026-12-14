/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.message;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Replaces the content parts of one kind in a conversation, each by a list of other parts.
 *
 * <p>
 * Replaced are the parts of a {@link UserMessage} and of the {@link ToolState.Completed#content()
 * content} of a completed {@link ToolResultMessage} - the messages that carry what the user and the
 * tools give the model. A replaced message is a copy; the given messages are not changed.
 * </p>
 */
public final class ContentPartReplacer {

	private ContentPartReplacer() {
		// Static utility.
	}

	/**
	 * The conversation with every part of the given kind replaced.
	 *
	 * <p>
	 * Returns the given list itself when it holds no such part, so the common case allocates
	 * nothing.
	 * </p>
	 *
	 * @param messages
	 *        The conversation.
	 * @param type
	 *        The kind of part to replace.
	 * @param replacement
	 *        The parts that take the place of a part of the given kind, in order.
	 * @return The conversation with the replaced parts.
	 */
	public static <T extends ContentPart> List<Message> replace(List<Message> messages, Class<T> type,
			Function<? super T, ? extends List<? extends ContentPart>> replacement) {
		List<Message> result = null;
		for (int index = 0, size = messages.size(); index < size; index++) {
			Message message = messages.get(index);
			Message replaced = replace(message, type, replacement);
			if (replaced != message && result == null) {
				result = new ArrayList<>(messages.subList(0, index));
			}
			if (result != null) {
				result.add(replaced);
			}
		}
		return result == null ? messages : result;
	}

	private static <T extends ContentPart> Message replace(Message message, Class<T> type,
			Function<? super T, ? extends List<? extends ContentPart>> replacement) {
		if (message instanceof UserMessage user) {
			List<ContentPart> content = replaceParts(user.content(), type, replacement);
			return content == user.content() ? message
				: new UserMessage(user.id(), user.timestamp(), content, user.origin());
		}
		if (message instanceof ToolResultMessage result && result.state() instanceof ToolState.Completed completed) {
			List<ContentPart> content = replaceParts(completed.content(), type, replacement);
			return content == completed.content() ? message
				: new ToolResultMessage(result.id(), result.timestamp(), result.toolCallId(), result.toolName(),
					new ToolState.Completed(completed.result(), completed.startTime(), completed.endTime(),
						completed.compacted(), completed.summary(), completed.truncationHint(), content));
		}
		return message;
	}

	private static <T extends ContentPart> List<ContentPart> replaceParts(List<ContentPart> parts, Class<T> type,
			Function<? super T, ? extends List<? extends ContentPart>> replacement) {
		List<ContentPart> result = null;
		for (int index = 0, size = parts.size(); index < size; index++) {
			ContentPart part = parts.get(index);
			if (type.isInstance(part)) {
				if (result == null) {
					result = new ArrayList<>(parts.subList(0, index));
				}
				result.addAll(replacement.apply(type.cast(part)));
			} else if (result != null) {
				result.add(part);
			}
		}
		return result == null ? parts : result;
	}
}
