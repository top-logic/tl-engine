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
import java.util.concurrent.atomic.AtomicReference;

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

	private static final AtomicReference<Runnable> ON_NEXT_REQUEST = new AtomicReference<>();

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

	/**
	 * Sets an action that the next call to {@link #getRoleRules()} runs in its thread before it
	 * delivers the rules. Further calls do not run it. The call delivers the rules set before it
	 * started, even if the action or another thread sets other rules meanwhile.
	 *
	 * @param action
	 *        The action to run, <code>null</code> to remove an action that was not run.
	 */
	public static void onNextRequest(Runnable action) {
		ON_NEXT_REQUEST.set(action);
	}

	@Override
	public Collection<? extends RoleRuleConfig> getRoleRules() {
		REQUESTS.incrementAndGet();
		List<RoleRuleConfig> rules = _rules;
		Runnable action = ON_NEXT_REQUEST.getAndSet(null);
		if (action != null) {
			action.run();
		}
		return rules;
	}

}
