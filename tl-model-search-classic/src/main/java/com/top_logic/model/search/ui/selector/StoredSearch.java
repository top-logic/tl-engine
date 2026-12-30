/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.ui.selector;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.xml.DOMUtil;
import com.top_logic.model.search.persistency.expressions.SearchExpression;

/**
 * The content of a stored {@link SearchExpression}.
 * 
 * <p>
 * A script that cannot be parsed is kept as text, so that the user can correct it.
 * </p>
 */
final class StoredSearch {

	private final SearchAndReportConfig _config;

	private final String _unreadableScript;

	private StoredSearch(SearchAndReportConfig config, String unreadableScript) {
		_config = config;
		_unreadableScript = unreadableScript;
	}

	/**
	 * Reads a stored search.
	 * 
	 * @param xml
	 *        See {@link SearchExpression#getExpression()}.
	 * @throws ConfigurationException
	 *         If more than the script of the search cannot be read.
	 */
	static StoredSearch parse(String xml) throws ConfigurationException {
		try {
			return new StoredSearch(read(xml), null);
		} catch (ConfigurationException ex) {
			StoredSearch withoutScript = parseWithoutScript(xml);
			if (withoutScript == null) {
				throw ex;
			}
			return withoutScript;
		}
	}

	/**
	 * Reads a stored search except for its script.
	 * 
	 * @return <code>null</code> if there is no script, or if the rest cannot be read, either.
	 */
	private static StoredSearch parseWithoutScript(String xml) {
		try {
			Document document = DOMUtil.parse(xml);
			String script = removeScript(document.getDocumentElement());
			return script == null ? null : new StoredSearch(read(DOMUtil.toString(document)), script);
		} catch (IllegalArgumentException | ConfigurationException ex) {
			// The caller reports the original problem.
			return null;
		}
	}

	/** Removes the script, which is an attribute, or an element if it contains special characters. */
	private static String removeScript(Element config) {
		if (config.hasAttribute(SearchAndReportConfig.EXPERT_SEARCH)) {
			String script = config.getAttribute(SearchAndReportConfig.EXPERT_SEARCH);
			config.removeAttribute(SearchAndReportConfig.EXPERT_SEARCH);
			return script;
		}
		for (Element content : DOMUtil.elementsNS(config, null, SearchAndReportConfig.EXPERT_SEARCH)) {
			String script = content.getTextContent();
			config.removeChild(content);
			return script;
		}
		return null;
	}

	private static SearchAndReportConfig read(String xml) throws ConfigurationException {
		return (SearchAndReportConfig) TypedConfiguration.fromString(xml);
	}

	/** The search without its {@link #getUnreadableScript()}. */
	SearchAndReportConfig getConfig() {
		return _config;
	}

	/**
	 * The text of {@link SearchAndReportConfig#getExpertSearch()}, if it cannot be parsed,
	 * <code>null</code> otherwise.
	 */
	String getUnreadableScript() {
		return _unreadableScript;
	}

}
