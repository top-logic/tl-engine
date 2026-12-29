/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.util;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;

/**
 * Decides which of the messages describing one failure tell the user something the messages before
 * them do not.
 *
 * <p>
 * A message is redundant if its text was already given, or if it is filled as argument into a message
 * given before: The message "Import failed: File not found." of a failure caused by "File not found."
 * needs no second line repeating the cause. Arguments of arguments count, too.
 * </p>
 *
 * <p>
 * The arguments of a message are compared, not parts of its text: A message whose text happens to
 * occur in another one is not redundant.
 * </p>
 */
public final class DistinctMessages {

	private final Function<ResKey, String> _translation;

	private final Set<String> _given = new HashSet<>();

	/**
	 * Creates a {@link DistinctMessages}.
	 *
	 * @param translation
	 *        Resolves a message to the text the user reads.
	 */
	public DistinctMessages(Function<ResKey, String> translation) {
		_translation = translation;
	}

	/**
	 * Gives the next message, the outermost message of a failure first.
	 *
	 * @param message
	 *        The message to give.
	 * @return Whether the message has to be displayed, <code>false</code> if the messages given
	 *         before contain it.
	 */
	public boolean add(ResKey message) {
		String text = _translation.apply(message);
		if (!_given.add(text)) {
			return false;
		}
		addArguments(message, text);
		return true;
	}

	private void addArguments(ResKey message, String text) {
		if (text != null) {
			addAll(Arrays.asList(message.arguments()), text);
		}
	}

	private void addAll(Collection<?> arguments, String text) {
		for (Object argument : arguments) {
			if (argument instanceof ResKey key) {
				String keyText = _translation.apply(key);
				if (addPart(keyText, text)) {
					addArguments(key, keyText);
				}
			} else if (argument instanceof CharSequence part) {
				addPart(part.toString(), text);
			} else if (argument instanceof Collection<?> parts) {
				addAll(parts, text);
			} else if (argument instanceof Object[] parts) {
				addAll(Arrays.asList(parts), text);
			}
		}
	}

	/**
	 * Marks the text of an argument as given, unless the translation of the message leaves the
	 * argument out.
	 */
	private boolean addPart(String part, String text) {
		if (part == null || !text.contains(part)) {
			return false;
		}
		_given.add(part);
		return true;
	}

}
