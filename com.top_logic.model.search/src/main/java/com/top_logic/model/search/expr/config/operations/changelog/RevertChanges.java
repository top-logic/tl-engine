/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.changelog;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.changelog.ChangeSetReverter;
import com.top_logic.element.changelog.model.ChangeSet;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.GenericMethodWithSecurity;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.operations.AbstractSimpleMethodBuilder;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.util.TLContext;

/**
 * TL-Script function {@code revertChanges(changes)}.
 *
 * <p>
 * Reverts every given {@code tl.changelog:ChangeSet} in descending revision order within the
 * <strong>caller's</strong> active transaction. The function does not open or commit a
 * transaction; commit handling must be done by the surrounding TL-Script code.
 * </p>
 *
 * <p>
 * Returns the aggregated list of problems ({@code ResKey}s) reported by the individual revert
 * operations. An empty list means the revert was clean.
 * </p>
 *
 * <p>
 * When the function is evaluated {@link #usesSecurity() with security checks}, the current user
 * must be allowed to perform every change of the reverts, see
 * {@link ChangeSetReverter#checkWritable(ChangeSet, com.top_logic.knowledge.wrap.person.Person)}.
 * All given change sets are checked before the first one is reverted, so that either all of them
 * are reverted or none.
 * </p>
 */
public class RevertChanges extends GenericMethodWithSecurity {

	/**
	 * Creates a {@link RevertChanges}.
	 */
	protected RevertChanges(String name, SearchExpression[] arguments, boolean usesSecurity) {
		super(name, arguments, usesSecurity);
	}

	@Override
	public GenericMethod copy(SearchExpression[] arguments) {
		return new RevertChanges(getName(), arguments, usesSecurity());
	}

	@Override
	public TLType getType(List<TLType> argumentTypes) {
		// ResKey has no TLType representation; leave the result type open.
		return null;
	}

	/**
	 * Reverting changes modifies the model.
	 */
	@Override
	public boolean isSideEffectFree() {
		return false;
	}

	@Override
	public SideEffect getSideEffect() {
		return SideEffect.DATABASE;
	}

	/**
	 * Reverting changes modifies the model, which must not happen when the expression is compiled.
	 */
	@Override
	public boolean canEvaluateAtCompileTime(Object[] arguments) {
		return false;
	}

	@Override
	protected Object eval(Object[] arguments, EvalContext definitions) {
		Object input = arguments[0];
		if (input == null) {
			return Collections.emptyList();
		}

		List<ChangeSet> changes = new ArrayList<>();
		if (input instanceof Collection<?> coll) {
			for (Object element : coll) {
				if (element instanceof ChangeSet cs) {
					changes.add(cs);
				}
			}
		} else if (input instanceof ChangeSet cs) {
			changes.add(cs);
		}

		if (changes.isEmpty()) {
			return Collections.emptyList();
		}

		if (usesSecurity()) {
			for (ChangeSet change : changes) {
				ChangeSetReverter.checkWritable(change, TLContext.currentUser());
			}
		}

		List<ResKey> problems = ChangeSetReverter.revertAll(changes);
		return problems;
	}

	/**
	 * {@link AbstractSimpleMethodBuilder} creating {@link RevertChanges}.
	 */
	public static final class Builder extends AbstractSimpleMethodBuilder<RevertChanges> {

		private static final ArgumentDescriptor DESCRIPTOR = ArgumentDescriptor.builder()
			.mandatory("changes")
			.build();

		/**
		 * Creates a {@link Builder}.
		 */
		public Builder(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public ArgumentDescriptor descriptor() {
			return DESCRIPTOR;
		}

		@Override
		public RevertChanges build(Expr expr, SearchExpression[] args) throws ConfigurationException {
			return new RevertChanges(getConfig().getName(), args, true);
		}
	}

}
