/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.ToLabel;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * {@link LabelProvider} that can be implemented with a <i>TL-Script</i> expression.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 *
 * @deprecated Configure the label provider with a TL-Script directly, evaluated without access
 *             checks, e.g.
 *             <code>&lt;label-provider without-security="true" get-label="object -&gt; ..."/&gt;</code>,
 *             see {@link com.top_logic.model.search.script.ScriptImplementation} and
 *             {@link com.top_logic.model.search.script.WithScriptSecurity#isWithoutSecurity()}.
 *             The result of the script is converted by {@link ToLabel}. The script is also called
 *             for <code>null</code>.
 */
@Deprecated
@Label("Labels via TL-Script")
public class LabelProviderByExpression<C extends LabelProviderByExpression.Config<?>>
		extends AbstractConfiguredInstance<C> implements LabelProvider {

	/**
	 * Configuration options for {@link LabelProviderByExpression}.
	 */
	public interface Config<I extends LabelProviderByExpression<?>> extends PolymorphicConfiguration<I> {

		/** Configuration name for {@link #getLabel()}. */
		String LABEL = "label";

		/**
		 * Function computing the label of a given object.
		 * 
		 * <p>
		 * The function expects the object for which a label is required as single argument. The
		 * result of the function is displayed as label.
		 * </p>
		 */
		@Name(LABEL)
		@Mandatory
		Expr getLabel();

	}

	private QueryExecutor _labelExpr;

	/**
	 * Creates a new {@link LabelProviderByExpression}.
	 */
	public LabelProviderByExpression(InstantiationContext context, C config) {
		super(context, config);
		_labelExpr = QueryExecutor.compile(config.getLabel());
		// Labels belong to Discover (R1/R12 of the Discover specification) and are computed unsecured.
		_labelExpr.disableSecurity();
	}

	/**
	 * Evaluates the configured {@link Config#getLabel() label expression} with the given object and
	 * converts its result with {@link ToLabel}. For <code>null</code>, there is no label.
	 */
	@Override
	public String getLabel(Object object) {
		if (object == null) {
			return null;
		}
		return ToLabel.INSTANCE.fromScript(_labelExpr.execute(object));
	}

}
