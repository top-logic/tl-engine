/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.stream;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.json.JsonUtilities;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.json.JSON.ParseException;
import com.top_logic.layout.servlet.EventStreamWriter;
import com.top_logic.service.openapi.common.document.MediaTypeObject;

/**
 * Description of an {@link EventStreamMethodBuilder event stream} in an <i>OpenAPI</i> document.
 *
 * <p>
 * The {@link MediaTypeObject#getItemSchema() item schema} describes the events for programs. The
 * example and the text of the operation describe them for readers, since common viewers do not display
 * the item schema.
 * </p>
 */
public class EventStreamDescription {

	private static final String PARAGRAPH = "\n\n";

	/** Stands for an identifier, which has no meaning for the client. */
	private static final String EXAMPLE_ID = "42";

	private static final String TYPE = "type";

	private static final String TYPE_STRING = "string";

	private static final String TYPE_OBJECT = "object";

	private static final String CONST = "const";

	private static final String DESCRIPTION = "description";

	private static final String PROPERTIES = "properties";

	private static final String REQUIRED = "required";

	private static final String ONE_OF = "oneOf";

	private static final String CONTENT_MEDIA_TYPE = "contentMediaType";

	private static final String CONTENT_SCHEMA = "contentSchema";

	private final EventStreamMethodBuilder.Config _config;

	private EventStreamDescription(EventStreamMethodBuilder.Config config) {
		_config = config;
	}

	/**
	 * The description of the given implementation of an operation.
	 *
	 * @return <code>null</code>, if the operation does not deliver an event stream.
	 */
	public static EventStreamDescription of(PolymorphicConfiguration<?> implementation) {
		return implementation instanceof EventStreamMethodBuilder.Config config ? new EventStreamDescription(config)
			: null;
	}

	/**
	 * Adds the list of the events to the text of the operation.
	 *
	 * @param description
	 *        The configured text, may be empty.
	 * @return The text for the document.
	 */
	public String addTo(String description) {
		String events = eventList();
		return StringServices.isEmpty(description) ? events : description + PARAGRAPH + events;
	}

	/**
	 * Inverse operation of {@link #addTo(String)}.
	 *
	 * @param description
	 *        The text from a document. It is not changed, if it does not end with the list of the events.
	 */
	public String removeFrom(String description) {
		String events = eventList();
		if (description == null || !description.endsWith(events)) {
			return description;
		}
		String result = description.substring(0, description.length() - events.length());
		return result.endsWith(PARAGRAPH) ? result.substring(0, result.length() - PARAGRAPH.length()) : result;
	}

	/** Markdown list of the names and descriptions. */
	private String eventList() {
		List<String> lines = new ArrayList<>();
		for (EventSource.Config<?> source : _config.getSources()) {
			lines.add(listItem(source.getName(), source.getDescription()));
		}
		lines.add(listItem(EventStreamMethod.RESET_EVENT, _config.getResetDescription()));
		return String.join("\n", lines);
	}

	private static String listItem(String name, String description) {
		String item = "* `" + name + "`";
		return StringServices.isEmpty(description) ? item
			: item + ": " + description.strip().replaceAll("\\s*\\R\\s*", " ");
	}

	/**
	 * The content of the successful response.
	 */
	public MediaTypeObject createContent() {
		MediaTypeObject result = TypedConfiguration.newConfigItem(MediaTypeObject.class);
		result.setMediaType(EventStreamWriter.CONTENT_TYPE);
		result.setItemSchema(JSON.toString(itemSchema()));
		result.setExample(JSON.toString(example()));
		return result;
	}

	private Map<String, Object> itemSchema() {
		List<Object> variants = new ArrayList<>();
		for (EventSource.Config<?> source : _config.getSources()) {
			variants.add(variant(source.getName(), source.getDescription(), parse(source.getSchema())));
		}
		variants.add(variant(EventStreamMethod.RESET_EVENT, _config.getResetDescription(), Map.of(TYPE, TYPE_OBJECT)));

		Map<String, Object> result = new LinkedHashMap<>();
		result.put(TYPE, TYPE_OBJECT);
		result.put(REQUIRED,
			List.of(EventStreamWriter.EVENT_FIELD, EventStreamWriter.ID_FIELD, EventStreamWriter.DATA_FIELD));
		result.put(PROPERTIES, Map.of(EventStreamWriter.ID_FIELD, Map.of(TYPE, TYPE_STRING)));
		result.put(ONE_OF, variants);
		return result;
	}

	private static Map<String, Object> variant(String name, String description, Object schema) {
		Map<String, Object> data = new LinkedHashMap<>();
		data.put(TYPE, TYPE_STRING);
		data.put(CONTENT_MEDIA_TYPE, JsonUtilities.JSON_CONTENT_TYPE);
		if (schema != null) {
			data.put(CONTENT_SCHEMA, schema);
		}

		Map<String, Object> properties = new LinkedHashMap<>();
		properties.put(EventStreamWriter.EVENT_FIELD, Map.of(CONST, name));
		properties.put(EventStreamWriter.DATA_FIELD, data);

		Map<String, Object> result = new LinkedHashMap<>();
		if (!StringServices.isEmpty(description)) {
			result.put(DESCRIPTION, description);
		}
		result.put(PROPERTIES, properties);
		return result;
	}

	/** An event of each source, as it is transmitted. */
	private String example() {
		StringBuilder result = new StringBuilder();
		for (EventSource.Config<?> source : _config.getSources()) {
			Object content = parse(source.getExample());
			appendField(result, EventStreamWriter.EVENT_FIELD, source.getName());
			appendField(result, EventStreamWriter.ID_FIELD, EXAMPLE_ID);
			appendField(result, EventStreamWriter.DATA_FIELD, JSON.toString(content == null ? Map.of() : content));
			result.append('\n');
		}
		return result.toString();
	}

	private static void appendField(StringBuilder result, String field, String value) {
		result.append(field).append(": ").append(value).append('\n');
	}

	private static Object parse(String json) {
		if (StringServices.isEmpty(json)) {
			return null;
		}
		try {
			return JSON.fromString(json);
		} catch (ParseException ex) {
			throw new IllegalArgumentException("Not valid JSON: " + json, ex);
		}
	}

}
