/*
 * SPDX-FileCopyrightText: 2008 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.execution;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.tool.boundsec.CommandHandler;

/**
 * {@link ExecutabilityRule} combining multiple other {@link ExecutabilityRule}s to a single one.
 * 
 * <p>
 * The rules are evaluated in the given order. Checking aborts with the first non-executable state
 * returned.
 * </p>
 * 
 * @see #combine(ExecutabilityCheck...)
 * 
 * @author <a href=mailto:fsc@top-logic.com>fsc</a>
 */
public class CombinedExecutabilityRule
		implements ExecutabilityRule, ConfiguredInstance<CombinedExecutabilityRule.Config> {

	/**
	 * Configuration of {@link CombinedExecutabilityRule}.
	 */
	public interface Config extends PolymorphicConfiguration<CombinedExecutabilityRule>,
			CommandHandler.ExecutabilityConfig {
		// Pure sum interface.
	}

	private final ExecutabilityRule _first;

	private final ExecutabilityRule _next;

	private Config _config;

	/**
	 * Creates a {@link CombinedExecutabilityRule} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public CombinedExecutabilityRule(InstantiationContext context, Config config) {
		this(TypedConfiguration.getInstanceList(context, config.getExecutability()));
		_config = config;
	}

	@Override
	public Config getConfig() {
		return _config;
	}
	
	/**
	 * Creates a {@link CombinedExecutabilityRule}.
	 *
	 * @param first
	 *        The first rule to evaluate.
	 * @param next
	 *        The second rule to evaluate.
	 * 
	 * @see #combine(ExecutabilityCheck...)
	 */
	private CombinedExecutabilityRule(ExecutabilityRule first, ExecutabilityRule next) {
		_first = first;
		_next = next;
	}

	/**
	 * Creates a {@link CombinedExecutabilityRule}.
	 *
	 * @param rules
	 *        The {@link ExecutabilityRule}s to execute.
	 * 
	 * @deprecated Use {@link #combine(ExecutabilityCheck...)}
	 */
	@Deprecated
	protected CombinedExecutabilityRule(ExecutabilityRule... rules) {
		if (rules.length == 0) {
			_first = ExecutabilityRule.ALWAYS_EXECUTABLE;
			_next = ExecutabilityRule.ALWAYS_EXECUTABLE;
		} else {
			_first = rules[0];
			_next = combine(1, rules);
		}
	}

	/**
	 * Creates a {@link CombinedExecutabilityRule}.
	 *
	 * @param rules
	 *        The {@link ExecutabilityRule}s to execute.
	 * 
	 * @deprecated Use {@link #combine(List)}, or {@link #combine(ExecutabilityCheck...)}
	 */
	@Deprecated
	public CombinedExecutabilityRule(List<? extends ExecutabilityCheck> rules) {
		this(toRules(rules));
	}
	
	/**
	 * Access to the internal rules, this {@link CombinedExecutabilityRule} is composed of.
	 */
	public List<ExecutabilityRule> getCombinedRules() {
		return Collections.unmodifiableList(Arrays.asList(_first, _next));
	}

	@Override
	public ExecutableState isExecutable(LayoutComponent aComponent, Object model, Map<String, Object> someValues) {
		return CombinedExecutabilityCheck.evaluate(_first, _next, aComponent, model, someValues);
	}

	/**
	 * Combines the given {@link ExecutabilityCheck}s into a single rule.
	 * 
	 * @param rules
	 *        The rules to check in order.
	 */
	public static ExecutabilityRule combine(ExecutabilityCheck... rules) {
		return combine(Arrays.asList(rules));
	}

	private static ExecutabilityRule combine(int start, ExecutabilityRule... rules) {
		switch (rules.length - start) {
			case 0:
				return ExecutabilityRule.ALWAYS_EXECUTABLE;
			case 1:
				return rules[start];
			default:
				return combine(rules[start], combine(start + 1, rules));
		}
	}

	/**
	 * Combines the given {@link ExecutabilityCheck}s into a single rule.
	 */
	public static ExecutabilityRule combine(ExecutabilityCheck r1, ExecutabilityCheck r2) {
		return combineRules(ExecutabilityRule.of(r1), ExecutabilityRule.of(r2));
	}

	private static ExecutabilityRule combineRules(ExecutabilityRule r1, ExecutabilityRule r2) {
		if (r1 == ExecutabilityRule.ALWAYS_EXECUTABLE) {
			return r2;
		}
		if (r2 == ExecutabilityRule.ALWAYS_EXECUTABLE) {
			return r1;
		}
		return new CombinedExecutabilityRule(r1, r2);
	}

	/**
	 * Combines the given {@link ExecutabilityCheck}s into a single rule.
	 */
	public static ExecutabilityRule combine(ExecutabilityCheck r1, ExecutabilityCheck r2, ExecutabilityCheck r3) {
		return combine(r1, combine(r2, r3));
	}

	/**
	 * Combines the given {@link ExecutabilityCheck}s into a single rule.
	 */
	public static ExecutabilityRule combine(ExecutabilityCheck r1, ExecutabilityCheck r2, ExecutabilityCheck r3,
			ExecutabilityCheck r4) {
		return combine(r1, combine(r2, r3, r4));
	}

	/**
	 * Combines the given {@link ExecutabilityCheck}s into a single rule.
	 * 
	 * @param rules
	 *        The rules to check in order.
	 */
	public static ExecutabilityRule combine(List<? extends ExecutabilityCheck> rules) {
		return combine(0, toRules(rules));
	}

	private static ExecutabilityRule[] toRules(List<? extends ExecutabilityCheck> rules) {
		return rules.stream().map(ExecutabilityRule::of).toArray(ExecutabilityRule[]::new);
	}

}
