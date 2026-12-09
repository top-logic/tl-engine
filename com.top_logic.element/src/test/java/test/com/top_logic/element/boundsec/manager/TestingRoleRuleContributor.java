/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.boundsec.manager;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.element.boundsec.manager.RoleRuleContributor;
import com.top_logic.element.boundsec.manager.rule.config.RoleRuleConfig;

/**
 * {@link RoleRuleContributor} of the test application delivering the rules a test sets with
 * {@link #setRules(List)}.
 */
public class TestingRoleRuleContributor implements RoleRuleContributor {

	/**
	 * Configuration of a {@link TestingRoleRuleContributor}.
	 */
	public interface Config extends PolymorphicConfiguration<TestingRoleRuleContributor> {
		// No properties.
	}

	private static volatile List<RoleRuleConfig> _rules = Collections.emptyList();

	private static final AtomicInteger REQUESTS = new AtomicInteger();

	/**
	 * Creates a {@link TestingRoleRuleContributor} from configuration.
	 */
	public TestingRoleRuleContributor(InstantiationContext context, Config config) {
		// No properties.
	}

	/**
	 * Sets the rules all {@link TestingRoleRuleContributor}s deliver.
	 */
	public static void setRules(List<RoleRuleConfig> rules) {
		_rules = List.copyOf(rules);
	}

	/**
	 * Number of calls to {@link #getRoleRules()} since the last {@link #resetRequests()}.
	 */
	public static int requests() {
		return REQUESTS.get();
	}

	/**
	 * Resets {@link #requests()}.
	 */
	public static void resetRequests() {
		REQUESTS.set(0);
	}

	@Override
	public Collection<? extends RoleRuleConfig> getRoleRules() {
		REQUESTS.incrementAndGet();
		return _rules;
	}

}
