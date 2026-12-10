/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.web;

import java.util.List;
import java.util.Map;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.func.Function1;
import com.top_logic.layout.form.declarative.DeclarativeFormBuilder;
import com.top_logic.layout.form.values.DeclarativeFormOptions;

/**
 * The names of the {@link BrowsingPolicyConfig#getPolicies() rule sets} of the configuration that a
 * form edits, offered for a property that names one of them.
 *
 * <p>
 * The argument is the value of {@link BrowsingPolicyConfig#getPolicies()}, so that a form offers a
 * rule set as soon as the user has added it, without storing the form first.
 * </p>
 *
 * <p>
 * A new entry of {@link BrowsingPolicyConfig#getRoles()} is no part of the configuration while its
 * role is not confirmed, so it has no way to the rule sets. For such an entry the rule sets are
 * those of the configuration the form edits as a whole.
 * </p>
 */
public class RuleSetNames extends Function1<List<String>, Map<String, BrowsingPolicyConfig.Policy>> {

	private final ConfigurationItem _formModel;

	/**
	 * Creates a {@link RuleSetNames}.
	 *
	 * @param options
	 *        The options of the form that displays the property.
	 */
	public RuleSetNames(DeclarativeFormOptions options) {
		_formModel = options.get(DeclarativeFormBuilder.FORM_MODEL);
	}

	@Override
	public List<String> apply(Map<String, BrowsingPolicyConfig.Policy> ruleSets) {
		Map<String, BrowsingPolicyConfig.Policy> offered = ruleSets == null ? ruleSetsOfForm() : ruleSets;
		return List.copyOf(offered.keySet());
	}

	private Map<String, BrowsingPolicyConfig.Policy> ruleSetsOfForm() {
		BrowsingPolicyConfig browsing = _formModel instanceof WebToolsService.Config<?> service
			? service.getBrowsing()
			: _formModel instanceof BrowsingPolicyConfig section ? section : null;
		return browsing == null ? Map.of() : browsing.getPolicies();
	}

}
