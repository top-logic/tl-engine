/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.util.ResKey;

/**
 * The form with which an MCP server asks a person during a call.
 *
 * @param fields
 *        What the person enters, in the order of the server. Empty when the server only asks for
 *        consent.
 *
 * @see ElicitationRequest#getForm()
 */
public record ElicitationForm(List<ElicitationField> fields) {

	/** The most fields of a form. */
	private static final int MAX_FIELDS = 100;

	/**
	 * Reads the schema with which the server describes the answer it expects.
	 *
	 * <p>
	 * The protocol allows only a flat object with fields of simple types. The schema is read here
	 * and not given to a general validator: it comes from the server, and could name addresses to
	 * load and patterns without an end.
	 * </p>
	 *
	 * @throws IllegalArgumentException
	 *         If the schema is none of the protocol.
	 */
	public static ElicitationForm parse(Map<String, ?> schema) {
		Object type = schema.get("type");
		if (type != null && !"object".equals(type)) {
			throw new IllegalArgumentException("The answer is no object.");
		}
		Object properties = schema.get("properties");
		if (properties == null) {
			return new ElicitationForm(List.of());
		}
		if (!(properties instanceof Map<?, ?> byName) || byName.size() > MAX_FIELDS) {
			throw new IllegalArgumentException("The fields are no list that can be shown.");
		}
		List<?> required = schema.get("required") instanceof List<?> names ? names : List.of();
		List<ElicitationField> fields = new ArrayList<>();
		for (Map.Entry<?, ?> property : byName.entrySet()) {
			String name = String.valueOf(property.getKey());
			if (!(property.getValue() instanceof Map<?, ?> field)) {
				throw new IllegalArgumentException("A field without a type.");
			}
			fields.add(ElicitationField.parse(name, field, required.contains(name)));
		}
		return new ElicitationForm(List.copyOf(fields));
	}

	/**
	 * Checks the values a person entered.
	 *
	 * @param values
	 *        The values by the names of the fields. Values of unknown names are left out.
	 * @param answer
	 *        Gets the values in the types the server expects.
	 * @return What is wrong, by the names of the fields; empty if the answer can be sent.
	 */
	public Map<String, ResKey> read(Map<String, ?> values, Map<String, Object> answer) {
		Map<String, ResKey> problems = new LinkedHashMap<>();
		for (ElicitationField field : fields()) {
			ResKey problem = field.read(values.get(field.name()), answer);
			if (problem != null) {
				problems.put(field.name(), problem);
			}
		}
		return problems;
	}

}
