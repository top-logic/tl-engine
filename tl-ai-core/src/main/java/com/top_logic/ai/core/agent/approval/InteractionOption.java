/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonToken;

import com.top_logic.ai.tool.api.json.JsonTree;

/**
 * One option of a choice question.
 *
 * @param label
 *        What the user picks; the response names the picked labels.
 * @param description
 *        What the option means; may be <code>null</code>.
 *
 * @see UserInteractionRequest#getOptions()
 */
public record InteractionOption(String label, String description) {

	private static final String LABEL_PROPERTY = "label";

	private static final String DESCRIPTION_PROPERTY = "description";

	/**
	 * Parses the options of a choice question as the model wrote them: a JSON array.
	 *
	 * <p>
	 * Both element shapes the model may emit are accepted, also side by side in one array: bare strings
	 * ({@code ["Approve", "Revise"]}), where the string is the label, and objects
	 * ({@code [{"label":"Approve","description":"..."}]}).
	 * </p>
	 *
	 * @param optionsJson
	 *        The options as the model wrote them; may be <code>null</code> or blank.
	 * @return The parsed options, empty when there are none.
	 * @throws IllegalArgumentException
	 *         If the text is anything else, with an English message naming the fault: an option that
	 *         cannot be read must not be missing on the card without a word.
	 */
	public static List<InteractionOption> parseAll(String optionsJson) {
		if (optionsJson == null || optionsJson.isBlank()) {
			return List.of();
		}
		Object options;
		try (JsonReader reader = new JsonReader(new StringR(optionsJson))) {
			options = JsonTree.readValue(reader);
			if (reader.peek() != JsonToken.END_DOCUMENT) {
				throw new IllegalArgumentException("There is text after the JSON value.");
			}
		} catch (IOException | IllegalStateException ex) {
			throw new IllegalArgumentException("The text is no valid JSON (" + ex.getMessage() + ").", ex);
		}
		if (options == null) {
			return List.of();
		}
		if (!(options instanceof List<?> elements)) {
			throw new IllegalArgumentException("The value is no array.");
		}
		List<InteractionOption> result = new ArrayList<>();
		for (Object element : elements) {
			result.add(option(element, result.size() + 1));
		}
		return List.copyOf(result);
	}

	/**
	 * The option the given element of the array stands for.
	 *
	 * @param position
	 *        The place of the element in the array, starting with 1.
	 */
	private static InteractionOption option(Object element, int position) {
		Object label = element instanceof Map<?, ?> object ? object.get(LABEL_PROPERTY) : element;
		if (!(label instanceof String text) || text.isBlank()) {
			throw new IllegalArgumentException("Option " + position + " has no label.");
		}
		Object description = element instanceof Map<?, ?> object ? object.get(DESCRIPTION_PROPERTY) : null;
		return new InteractionOption(text, description == null ? null : description.toString());
	}
}
