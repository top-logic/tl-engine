/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.function.Function;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.constraint.check.ConstraintChecker;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.limits.BudgetConfig.RoleBudget;

/**
 * Reads the run limits: the {@code <capacity>} of {@link AgentRuntimeService} and the
 * {@code <budget>} of {@link AgentPolicyService}.
 *
 * <p>
 * Every accessor answers without the service, the way
 * {@link com.top_logic.ai.core.agent.environment.UserMemorySettings} does: a unit test, a
 * migration or a boot step that runs before the service is up gets the shipped default rather than
 * an exception.
 * </p>
 *
 * @see CapacityConfig
 * @see BudgetConfig
 */
public class RunLimitSettings {

	/**
	 * What {@link #chatQueue()} answers for an installation that wants no waiting room at all.
	 *
	 * @see CapacityConfig#getChatQueue()
	 */
	public static final int NO_QUEUE = -1;

	/**
	 * The shipped defaults, as an instance of the configuration interface.
	 *
	 * <p>
	 * Built once from the interface's own {@code @...Default} annotations, so the answer without a
	 * running service is exactly the answer with an unconfigured one - there is no second copy of
	 * the defaults in this class to drift away from the first.
	 * </p>
	 *
	 * <p>
	 * Built on first use, not when this class is loaded: building a configuration item needs the
	 * {@code TypeIndex}, and a class whose initialisation fails stays unusable for the rest of the
	 * JVM - every later caller gets a {@link NoClassDefFoundError} (#713).
	 * </p>
	 */
	private static final class Defaults {
		static final RunLimitsConfig INSTANCE = TypedConfiguration.newConfigItem(RunLimitsConfig.class);
	}

	private RunLimitSettings() {
		// Static utility.
	}

	/**
	 * The section a test put in place of the configured one, or {@code null}.
	 *
	 * @see #override(RunLimitsConfig)
	 */
	private static volatile RunLimitsConfig _override;

	/** The limits of {@link #_override}. */
	private static volatile List<UsageLimit> _overrideLimits = List.of();

	/** The configured capacity, or the shipped defaults when the service is not running. */
	private static CapacityConfig capacity() {
		RunLimitsConfig overridden = _override;
		if (overridden != null) {
			return overridden;
		}
		if (!AgentRuntimeService.Module.INSTANCE.isActive()) {
			return Defaults.INSTANCE;
		}
		CapacityConfig configured = AgentRuntimeService.getInstance().getCapacity();
		return configured == null ? Defaults.INSTANCE : configured;
	}

	/** The configured budget, or the shipped defaults when the service is not running. */
	private static BudgetConfig budget() {
		RunLimitsConfig overridden = _override;
		if (overridden != null) {
			return overridden;
		}
		if (!AgentPolicyService.Module.INSTANCE.isActive()) {
			return Defaults.INSTANCE;
		}
		BudgetConfig configured = AgentPolicyService.getInstance().getBudget();
		return configured == null ? Defaults.INSTANCE : configured;
	}

	/**
	 * Whether the capacity in effect is one somebody set: the configuration of a running
	 * {@link AgentRuntimeService}, or a test's {@link #override(RunLimitsConfig) override}.
	 *
	 * <p>
	 * Otherwise every capacity question is answered by the shipped defaults, which are reached only
	 * through the {@code TypeIndex}.
	 * </p>
	 */
	public static boolean capacityConfigured() {
		return _override != null || AgentRuntimeService.Module.INSTANCE.isActive();
	}

	/**
	 * Answers every question below from the given section until the handle is closed.
	 *
	 * <p>
	 * <b>A test seam.</b> What an installation allows is a property of the configuration of
	 * {@link AgentRuntimeService} and {@link AgentPolicyService}, and a unit test that wants to
	 * exercise a limit would otherwise have to boot them. Nothing in production calls this - the
	 * administrator's switches are the {@code <capacity>} and {@code <budget>} sections, and there is
	 * no second way to set them.
	 * </p>
	 *
	 * @param config
	 *        What to answer from; {@code null} restores the configured section.
	 */
	public static Overridden override(RunLimitsConfig config) {
		RunLimitsConfig before = _override;
		List<UsageLimit> limitsBefore = _overrideLimits;
		_overrideLimits = config == null ? List.of() : createLimits(config);
		_override = config;
		return () -> {
			_override = before;
			_overrideLimits = limitsBefore;
		};
	}

	/**
	 * A fresh, unconfigured section, to be filled by a test before it is handed to
	 * {@link #override(RunLimitsConfig)}.
	 */
	public static RunLimitsConfig newConfig() {
		return TypedConfiguration.newConfigItem(RunLimitsConfig.class);
	}

	/**
	 * Handle returned by {@link RunLimitSettings#override(RunLimitsConfig)}; closing it restores
	 * what was in place before.
	 */
	@FunctionalInterface
	public interface Overridden extends AutoCloseable {

		@java.lang.Override
		void close();
	}

	/**
	 * How many chat runs this installation carries at the same time; {@code 0}, the default, for as
	 * many as arrive.
	 *
	 * @see CapacityConfig#getChatWorkers()
	 */
	public static int chatWorkers() {
		return Math.max(0, capacity().getChatWorkers());
	}

	/**
	 * How many chat runs may wait for a free worker: {@code 0}, the default, for a queue of no fixed
	 * length, a positive number for a queue of that length, {@link #NO_QUEUE} for no queue at all.
	 *
	 * <p>
	 * Only of consequence when {@link #chatWorkers()} names a ceiling; without one nothing ever
	 * waits.
	 * </p>
	 *
	 * @see CapacityConfig#getChatQueue()
	 */
	public static int chatQueue() {
		int configured = capacity().getChatQueue();
		return configured < 0 ? NO_QUEUE : configured;
	}

	/**
	 * How many runs one account may have going at the same time; {@code 0} for no cap.
	 *
	 * @see CapacityConfig#getConcurrentRunsPerAccount()
	 */
	public static int concurrentRunsPerAccount() {
		return Math.max(0, capacity().getConcurrentRunsPerAccount());
	}

	/**
	 * How many background subagents this installation runs at the same time; {@code 0}, the default,
	 * for no installation ceiling.
	 *
	 * @see CapacityConfig#getSubagentWorkers()
	 */
	public static int subagentWorkers() {
		return Math.max(0, capacity().getSubagentWorkers());
	}

	/**
	 * How many tool calls of parallel batches run at the same time over the installation;
	 * {@code 0}, the default, for as many as a batch has.
	 *
	 * @see CapacityConfig#getToolWorkers()
	 */
	public static int toolWorkers() {
		return Math.max(0, capacity().getToolWorkers());
	}

	/**
	 * How far back the token and the money budget count, in hours.
	 *
	 * @see BudgetConfig#getBudgetWindowHours()
	 */
	public static int budgetWindowHours() {
		int configured = budget().getBudgetWindowHours();
		return configured > 0 ? configured : 24;
	}

	/**
	 * Whether any budget is configured at all: a token or money budget of the section, a role budget,
	 * or a limit.
	 *
	 * <p>
	 * Answers without reading a role or a recorded run, for a caller that wants to skip the whole
	 * budget question while nothing is configured - which is the shipped state.
	 * </p>
	 */
	public static boolean anyBudget() {
		BudgetConfig config = budget();
		return config.getTokenBudget() > 0 || config.getMoneyBudget() > 0 || !config.getRoleBudgets().isEmpty()
			|| !limits().isEmpty();
	}

	/** Whether the configured budget or a limit limits money for anybody. */
	public static boolean anyMoneyBudget() {
		return namesMoney(budget()) || limitsMoney(limits());
	}

	/** Whether one of the given limits has a ceiling on money. */
	public static boolean limitsMoney(List<UsageLimit> limits) {
		return limits.stream().anyMatch(limit -> limit.money() > 0);
	}

	/**
	 * The configured limits; empty when there are none, or the service that holds them is not running.
	 *
	 * @see BudgetConfig#getLimits()
	 */
	public static List<UsageLimit> limits() {
		if (_override != null) {
			return _overrideLimits;
		}
		AgentPolicyService policy = AgentPolicyService.getInstance();
		return policy == null ? List.of() : policy.getLimits();
	}

	/**
	 * Creates the limits of the given budget section.
	 *
	 * <p>
	 * What the section may contain is declared by the constraints of its properties, which the editor of
	 * the configuration checks, too. Only the ceilings a class computes itself are checked here.
	 * </p>
	 *
	 * @throws RuntimeException
	 *         If the section violates a constraint, a limit cannot be created, or a limit has no ceiling.
	 *         The log and the cause name the problem and its location.
	 */
	public static List<UsageLimit> createLimits(BudgetConfig config) {
		InstantiationContext context = new DefaultInstantiationContext(RunLimitSettings.class);
		new ConstraintChecker().check(context, config);
		checkErrors(context);

		List<UsageLimit> limits = TypedConfiguration.getInstanceList(context, config.getLimits());
		for (UsageLimit limit : limits) {
			if (limit != null && limit.tokens() <= 0 && limit.money() <= 0) {
				context.error("The limit " + limit + " of the AI usage has no ceiling, so it limits nothing."
					+ " Give it tokens or money, or delete the entry.");
			}
		}
		checkErrors(context);
		return List.copyOf(limits);
	}

	private static void checkErrors(InstantiationContext context) {
		try {
			context.checkErrors();
		} catch (ConfigurationException ex) {
			throw new ConfigurationError(ex);
		}
	}

	/**
	 * The start of the time whose usage the budgets and limits count at the given time.
	 *
	 * @param now
	 *        The current time.
	 * @return The start, or <code>null</code> when a limit counts all recorded usage.
	 */
	public static Date countedSince(Date now) {
		Date earliest = UsageWindow.ROLLING.since(now, budgetWindowHours());
		for (UsageLimit limit : limits()) {
			Date since = limit.since(now);
			if (since == null) {
				return null;
			}
			if (since.before(earliest)) {
				earliest = since;
			}
		}
		return earliest;
	}

	/**
	 * Whether the given budget section limits money for anybody: its own money budget, or the money
	 * figure of a role.
	 */
	public static boolean namesMoney(BudgetConfig config) {
		if (config.getMoneyBudget() > 0) {
			return true;
		}
		for (RoleBudget role : config.getRoleBudgets().values()) {
			Double money = role.getMoney();
			if (money != null && money.doubleValue() > 0) {
				return true;
			}
		}
		return false;
	}

	/**
	 * How many tokens an account holding the given roles may spend in the window; {@code 0} for
	 * unlimited.
	 *
	 * <p>
	 * The largest of the {@link BudgetConfig#getRoleBudgets() role budgets} the account's roles
	 * name a token figure for, and the section's own {@link BudgetConfig#getTokenBudget() budget}
	 * when they name none. A role grants headroom and never takes it away, so a {@code 0} on a role -
	 * which reads as "unlimited" there too - lifts the limit for its holders.
	 * </p>
	 *
	 * @param heldRoleNames
	 *        The roles the account holds on the security root; may be {@code null} or empty.
	 */
	public static long tokenBudget(Collection<String> heldRoleNames) {
		BudgetConfig config = budget();
		Double granted = roleBudget(config, heldRoleNames, budget -> {
			Long tokens = budget.getTokens();
			return tokens == null ? null : Double.valueOf(tokens.longValue());
		});
		return granted != null ? granted.longValue() : Math.max(0, config.getTokenBudget());
	}

	/**
	 * How much money an account holding the given roles may spend in the window, in the engine's
	 * system currency ({@link com.top_logic.ai.core.cost.CostConversion}); {@code 0} for
	 * unlimited.
	 *
	 * <p>
	 * Decided exactly like {@link #tokenBudget(Collection)}, over the money figures of the role
	 * budgets and the section's own {@link BudgetConfig#getMoneyBudget() money budget}.
	 * </p>
	 *
	 * @param heldRoleNames
	 *        The roles the account holds on the security root; may be {@code null} or empty.
	 */
	public static double moneyBudget(Collection<String> heldRoleNames) {
		BudgetConfig config = budget();
		Double granted = roleBudget(config, heldRoleNames, RoleBudget::getMoney);
		double budget = granted != null ? granted.doubleValue() : config.getMoneyBudget();
		return budget > 0 ? budget : 0;
	}

	/**
	 * The largest figure the role budgets of the given roles name, or {@code null} when none of them
	 * names one.
	 *
	 * <p>
	 * {@code 0} - unlimited - beats every finite figure and is answered at once.
	 * </p>
	 */
	private static Double roleBudget(BudgetConfig config, Collection<String> heldRoleNames,
			Function<RoleBudget, ? extends Number> figure) {
		if (heldRoleNames == null || heldRoleNames.isEmpty() || config.getRoleBudgets().isEmpty()) {
			return null;
		}
		Double granted = null;
		for (String role : heldRoleNames) {
			RoleBudget budget = config.getRoleBudgets().get(role);
			Number value = budget == null ? null : figure.apply(budget);
			if (value == null) {
				continue;
			}
			double amount = Math.max(0, value.doubleValue());
			if (amount == 0) {
				// Unlimited beats every finite grant, and beats the section's own budget.
				return Double.valueOf(0);
			}
			granted = Double.valueOf(granted == null ? amount : Math.max(granted.doubleValue(), amount));
		}
		return granted;
	}
}
