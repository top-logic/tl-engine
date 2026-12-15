/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import com.top_logic.basic.config.CommaSeparatedListValueProvider;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationValueProvider;
import com.top_logic.basic.io.binary.BinaryData;

/**
 * Format of a configuration property holding a list of files whose values an agent supplies.
 *
 * <p>
 * Each element is an identifier in the form of {@link AgentFileFormat}, resolved by it with the same
 * rights. An agent passes the identifiers as JSON array; one that is refused refuses the whole list.
 * </p>
 */
public class AgentFileListFormat extends CommaSeparatedListValueProvider<BinaryData> {

	/**
	 * The {@link AgentFileListFormat} instance.
	 */
	public static final AgentFileListFormat INSTANCE = new AgentFileListFormat();

	private AgentFileListFormat() {
		super();
	}

	@Override
	protected BinaryData parseSingleValue(String propertyName, CharSequence propertyValue, String singlePropertyValue)
			throws ConfigurationException {
		return AgentFileFormat.INSTANCE.getValue(propertyName, singlePropertyValue.trim());
	}

	@Override
	protected String formatSingleValue(BinaryData singleConfigValue) {
		return AgentFileFormat.INSTANCE.getSpecification(singleConfigValue);
	}

	@Override
	public ConfigurationValueProvider<BinaryData> getElementFormat() {
		return AgentFileFormat.INSTANCE;
	}

}
