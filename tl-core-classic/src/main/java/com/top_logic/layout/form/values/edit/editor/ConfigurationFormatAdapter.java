/*
 * SPDX-FileCopyrightText: 2017 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.values.edit.editor;

import java.text.FieldPosition;
import java.text.Format;
import java.text.ParsePosition;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.config.ConfigurationValueProvider;
import com.top_logic.layout.form.model.ComplexField;
import com.top_logic.layout.form.model.DescriptiveParsePosition;
import com.top_logic.util.Resources;

/**
 * {@link Format} adapter to a {@link ConfigurationValueProvider} usable in a {@link ComplexField}
 * for editing configuration values.
 * 
 * <p>
 * This {@link Format} is able to report internationalized error messages, if the context provides a
 * {@link DescriptiveParsePosition}, see {@link #parseObject(String, ParsePosition)}.
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class ConfigurationFormatAdapter extends Format {

	private final ConfigurationValueProvider<Object> _provider;

	/**
	 * Creates a {@link ConfigurationFormatAdapter}.
	 * @param provider
	 *        See {@link #getProvider()}.
	 */
	public ConfigurationFormatAdapter(ConfigurationValueProvider<Object> provider) {
		_provider = provider;
	}

	/**
	 * The {@link ConfigurationValueProvider} being adapted.
	 */
	public ConfigurationValueProvider<Object> getProvider() {
		return _provider;
	}

	@Override
	public StringBuffer format(Object obj, StringBuffer buffer, FieldPosition pos) {
		buffer.append(_provider.getSpecification(obj));
		return buffer;
	}

	@Override
	public Object parseObject(String source, ParsePosition pos) {
		try {
			Object result = _provider.getValue(null,
				source.subSequence(pos.getIndex(), source.length()));
			// Mark everything read.
			pos.setIndex(source.length());
			return result;
		} catch (Exception ex) {
			// Unfortunately, the concrete error cannot be communicated.
			pos.setErrorIndex(pos.getIndex());
			if (pos instanceof DescriptiveParsePosition) {
				Resources resources = Resources.getInstance();
				String errorMessage = resources.getString(ExceptionUtil.reasonsKey(ex));
				((DescriptiveParsePosition) pos).setErrorDescription(errorMessage);
			}
			return null;
		}
	}
}