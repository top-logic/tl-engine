/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.chatcompletions;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;

import com.top_logic.ai.core.provider.I18NConstants;
import com.top_logic.ai.core.provider.chatcompletions.messages.ChatCompletionsRequest;
import com.top_logic.basic.config.AbstractConfigurationValueProvider;
import com.top_logic.basic.config.ConfigurationException;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonToken;
import de.haumacher.msgbuf.json.JsonUtil;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * Configuration format of {@link ReasoningOffParameters}: a JSON object without the fields the
 * {@link ChatCompletionsRequestBuilder} writes itself.
 */
public class ReasoningOffParametersFormat extends AbstractConfigurationValueProvider<ReasoningOffParameters> {

	/** The {@link ReasoningOffParametersFormat} instance. */
	public static final ReasoningOffParametersFormat INSTANCE = new ReasoningOffParametersFormat();

	private ReasoningOffParametersFormat() {
		super(ReasoningOffParameters.class);
	}

	@Override
	protected ReasoningOffParameters getValueNonEmpty(String propertyName, CharSequence propertyValue)
			throws ConfigurationException {
		String text = propertyValue.toString();
		if (!(parse(propertyName, text) instanceof Map<?, ?> object)) {
			throw notAnObject(propertyName, text, null);
		}
		Map<String, Object> fields = new LinkedHashMap<>();
		object.forEach((name, value) -> fields.put(String.valueOf(name), value));

		TreeSet<String> reserved = new TreeSet<>(fields.keySet());
		reserved.retainAll(ChatCompletionsRequest.create().properties());
		if (!reserved.isEmpty()) {
			throw new ConfigurationException(I18NConstants.ERROR_REASONING_OFF_RESERVED_FIELDS__NAMES
				.fill(String.join(", ", reserved)), propertyName, text);
		}
		return new ReasoningOffParameters(fields);
	}

	private static Object parse(String propertyName, String text) throws ConfigurationException {
		try (JsonReader reader = new JsonReader(new StringR(text))) {
			Object result = JsonUtil.nextJsonValue(reader);
			if (reader.peek() != JsonToken.END_DOCUMENT) {
				throw notAnObject(propertyName, text, null);
			}
			return result;
		} catch (IOException | RuntimeException ex) {
			throw notAnObject(propertyName, text, ex);
		}
	}

	private static ConfigurationException notAnObject(String propertyName, String text, Exception cause) {
		return new ConfigurationException(I18NConstants.ERROR_NO_JSON_OBJECT__VALUE.fill(text), propertyName, text,
			cause);
	}

	@Override
	protected String getSpecificationNonNull(ReasoningOffParameters configValue) {
		StringW buffer = new StringW();
		try (JsonWriter json = new JsonWriter(buffer)) {
			JsonUtil.writeJsonValue(json, configValue.fields());
		} catch (IOException ex) {
			throw new IllegalStateException("Writing to a string failed.", ex);
		}
		return buffer.toString();
	}
}
