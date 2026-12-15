/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonToken;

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
	 * Both element shapes the model may emit are accepted: bare strings
	 * ({@code ["Approve", "Revise"]}, the form the agent prompts instruct) and objects
	 * ({@code [{"label":"Approve","description":"..."}]}, the form documented on the tool). A bare
	 * string becomes the option label. Mixing the two shapes in one array is tolerated. Malformed
	 * JSON from the model ends the parse: the options read before the defect are kept.
	 * </p>
	 *
	 * @param optionsJson
	 *        The options as the model wrote them; may be <code>null</code> or empty.
	 * @return The parsed options, empty when there are none.
	 */
	public static List<InteractionOption> parseAll(String optionsJson) {
		if (optionsJson == null || optionsJson.isEmpty()) {
			return Collections.emptyList();
		}
		List<InteractionOption> result = new ArrayList<>();
		try (JsonReader reader = new JsonReader(new StringR(optionsJson))) {
			reader.beginArray();
			while (reader.hasNext()) {
				if (reader.peek() == JsonToken.STRING) {
					result.add(new InteractionOption(reader.nextString(), null));
				} else {
					result.add(readObject(reader));
				}
			}
			reader.endArray();
		} catch (Exception ex) {
			// Malformed options JSON from the model: keep what was read.
		}
		return List.copyOf(result);
	}

	private static InteractionOption readObject(JsonReader reader) throws Exception {
		String label = null;
		String description = null;
		reader.beginObject();
		while (reader.hasNext()) {
			switch (reader.nextName()) {
				case LABEL_PROPERTY:
					label = reader.nextString();
					break;
				case DESCRIPTION_PROPERTY:
					description = reader.nextString();
					break;
				default:
					reader.skipValue();
					break;
			}
		}
		reader.endObject();
		return new InteractionOption(label, description);
	}
}
