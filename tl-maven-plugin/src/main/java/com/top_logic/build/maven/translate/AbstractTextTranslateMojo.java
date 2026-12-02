/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.translate;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.maven.plugins.annotations.Parameter;

import com.top_logic.tools.resources.translate.deepl.DeepLTranslator;

/**
 * Base class for goals translating texts with the DeepL API, using glossaries.
 */
public abstract class AbstractTextTranslateMojo extends AbstractTranslateMojo {

	/**
	 * Glossary names to use for translation directions.
	 * 
	 * <p>
	 * A semicolon-separated list of glossary specifications in the form
	 * <code>de:en:glossary-name</code>.
	 * </p>
	 */
	@Parameter(property = "glossaries")
	private String glossaries;

	@Override
	protected void initTranslator(DeepLTranslator.Builder builder) {
		super.initTranslator(builder);
		builder.setGlossaries(indexGlossaries());
	}

	private Map<String, Map<String, String>> indexGlossaries() {
		Map<String, Map<String, String>> glossaryIndex = new HashMap<>();
		if (glossaries != null) {
			for (String glossary : glossaries.trim().split("\\s*;\\s*")) {
				String glossarySpec = glossary.trim();
				if (glossarySpec.isEmpty()) {
					continue;
				}
				String[] parts = glossarySpec.split("\\s*:\\s*");
				if (parts.length == 3) {
					String source = parts[0];
					String target = parts[1];
					String name = parts[2];
					glossaryIndex.computeIfAbsent(source, x -> new HashMap<>()).put(target, name);
				} else {
					getLog().warn("Invalid glossary specification: " + glossary);
				}
			}
		}
		return glossaryIndex;
	}

	/**
	 * The entries of the given comma-separated list, without surrounding white space.
	 */
	static List<String> split(String str) {
		return Arrays.asList(str.split(",")).stream().map(String::trim).collect(Collectors.toList());
	}

}
