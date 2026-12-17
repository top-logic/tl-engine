/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.top_logic.build.maven.sbom.Library;

/**
 * Decision which modules of a project are part of a delivery.
 *
 * <p>
 * All modules are, except those matching a pattern. A pattern has the form
 * <code>groupId:artifactId</code> or <code>artifactId</code>, with <code>*</code> standing for any
 * characters.
 * </p>
 */
public class ModuleClassifier {

	private final Map<String, Pattern> _undelivered = new LinkedHashMap<>();

	private final List<String> _unmatched;

	/**
	 * Creates a {@link ModuleClassifier}.
	 *
	 * @param undelivered
	 *        The patterns of the modules that are not part of any delivery.
	 */
	public ModuleClassifier(List<String> undelivered) {
		for (String text : undelivered) {
			String pattern = text.trim();
			_undelivered.put(pattern, Pattern.compile(Arrays.stream(pattern.split("\\*", -1))
				.map(Pattern::quote)
				.collect(Collectors.joining(".*"))));
		}
		_unmatched = new ArrayList<>(_undelivered.keySet());
	}

	/**
	 * Classifies the given module.
	 */
	public ProjectModule classify(Library module) {
		String group = module.getComponent().getGroup();
		String name = module.getComponent().getName();
		for (Map.Entry<String, Pattern> entry : _undelivered.entrySet()) {
			String subject = entry.getKey().contains(":") ? group + ":" + name : name;
			if (entry.getValue().matcher(subject).matches()) {
				_unmatched.remove(entry.getKey());
				return new ProjectModule(module, false, "Pattern '" + entry.getKey() + "'");
			}
		}
		return new ProjectModule(module, true, "Default");
	}

	/**
	 * The patterns that have not matched any module so far.
	 */
	public List<String> getUnmatched() {
		return _unmatched;
	}

}
