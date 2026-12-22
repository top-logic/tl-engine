/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;

/**
 * Base class of a configured {@link UsageLimit}, which reads its ceilings from the configuration.
 *
 * <p>
 * A limit that names neither ceiling, or one that is not positive, stops the start of the service it
 * is configured at.
 * </p>
 */
public abstract class AbstractUsageLimit<C extends AbstractUsageLimit.Config<?>>
		extends AbstractConfiguredInstance<C> implements UsageLimit {

	/**
	 * Configuration options for {@link AbstractUsageLimit}.
	 */
	@Abstract
	public interface Config<I extends AbstractUsageLimit<?>> extends PolymorphicConfiguration<I> {

		/** Configuration property name for {@link #getTokens()}. */
		String TOKENS = "tokens";

		/** Configuration property name for {@link #getMoney()}. */
		String MONEY = "money";

		/**
		 * How many tokens may be spent, counted like {@link BudgetConfig#getTokenBudget()}.
		 *
		 * <p>
		 * Empty for no ceiling on tokens. At least one of the two ceilings must be given.
		 * </p>
		 *
		 * @see #TOKENS
		 */
		@Name(TOKENS)
		@Label("Tokens")
		@Nullable
		Long getTokens();

		/**
		 * How much money may be spent, in the system currency, counted like
		 * {@link BudgetConfig#getMoneyBudget()}.
		 *
		 * <p>
		 * Empty for no ceiling on money. At least one of the two ceilings must be given.
		 * </p>
		 *
		 * @see #MONEY
		 */
		@Name(MONEY)
		@Label("Money")
		@Nullable
		Double getMoney();
	}

	/**
	 * Creates an {@link AbstractUsageLimit} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public AbstractUsageLimit(InstantiationContext context, C config) {
		super(context, config);
		refuseNotPositive(context, Config.TOKENS, config.getTokens());
		refuseNotPositive(context, Config.MONEY, config.getMoney());
	}

	private void refuseNotPositive(InstantiationContext context, String property, Number ceiling) {
		if (ceiling != null && !(ceiling.doubleValue() > 0)) {
			context.error("The limit " + this + " of the AI usage has " + property + "=\"" + ceiling
				+ "\". Give a positive number, or leave it out for no ceiling.");
		}
	}

	@Override
	public long tokens() {
		Long tokens = getConfig().getTokens();
		return tokens == null ? 0 : tokens.longValue();
	}

	@Override
	public double money() {
		Double money = getConfig().getMoney();
		return money == null ? 0 : money.doubleValue();
	}

	@Override
	public String toString() {
		return getClass().getSimpleName();
	}

}
