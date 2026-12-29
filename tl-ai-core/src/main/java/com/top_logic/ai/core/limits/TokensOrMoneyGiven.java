/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import com.top_logic.basic.config.constraint.algorithm.GenericValueDependency;
import com.top_logic.basic.config.constraint.algorithm.PropertyModel;
import com.top_logic.basic.util.ResKey;

/**
 * Refuses an entry of the {@link BudgetConfig budget} that names neither tokens nor money.
 *
 * <p>
 * Annotated at the tokens, with a reference to the money.
 * </p>
 */
public class TokensOrMoneyGiven extends GenericValueDependency<Long, Double> {

	private final ResKey _problem;

	/** Creates a {@link TokensOrMoneyGiven} for a {@link UsageLimit}. */
	public TokensOrMoneyGiven() {
		this(I18NConstants.ERROR_LIMIT_WITHOUT_CEILING);
	}

	/**
	 * Creates a {@link TokensOrMoneyGiven}.
	 *
	 * @param problem
	 *        What the user is told when both are missing.
	 */
	protected TokensOrMoneyGiven(ResKey problem) {
		super(Long.class, Double.class);
		_problem = problem;
	}

	@Override
	protected void checkValue(PropertyModel<Long> tokens, PropertyModel<Double> money) {
		if (tokens.getValue() == null && money.getValue() == null) {
			tokens.setProblemDescription(_problem);
		}
	}

}
