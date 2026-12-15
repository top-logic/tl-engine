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
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.layout.ToTooltipHtml;
import com.top_logic.layout.TooltipProvider;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * {@link TooltipProvider} that can be implemented with a <i>TL-Script</i> expression.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 *
 * @deprecated Configure the tooltip provider with a TL-Script directly, e.g.
 *             <code>&lt;tooltip tooltip-provider="object -&gt; ..."/&gt;</code>, see
 *             {@link com.top_logic.model.search.script.ScriptImplementation}. The result of the
 *             script is converted by {@link ToTooltipHtml}. The script is also called for
 *             <code>null</code>.
 */
@Deprecated
@Label("Tooltip via TL-Script")
public class TooltipProviderByExpression<C extends TooltipProviderByExpression.Config<?>>
		extends AbstractConfiguredInstance<C> implements TooltipProvider {

	/**
	 * Configuration options for {@link TooltipProviderByExpression}.
	 */
	public interface Config<I extends TooltipProviderByExpression<?>> extends PolymorphicConfiguration<I> {

		/**
		 * Function computing the tooltip of a given object.
		 * 
		 * <p>
		 * The function expects the object for which a tooltip should be computed as single
		 * argument. The result of the function is displayed as tooltip.
		 * </p>
		 * 
		 * <p>
		 * The result may either be a plain string, an internationalized string, or a HTML fragment.
		 * </p>
		 */
		@Mandatory
		Expr getTooltip();

	}

	private QueryExecutor _tooltipExpr;

	/**
	 * Creates a new {@link TooltipProviderByExpression}.
	 */
	public TooltipProviderByExpression(InstantiationContext context, C config) {
		super(context, config);
		_tooltipExpr = QueryExecutor.compile(config.getTooltip());
	}

	/**
	 * Evaluates the configured {@link Config#getTooltip() tooltip expression} with the given object
	 * and converts its result with {@link ToTooltipHtml}. For <code>null</code>, there is no
	 * tooltip.
	 *
	 * <p>
	 * If the expression reads a value the user must not read ({@link ReadDenied}), the tooltip is
	 * the {@link MaskedValues#placeholder()}.
	 * </p>
	 */
	@Override
	public String getTooltip(Object object) {
		if (object == null) {
			return null;
		}
		return ReadDenied.orElseGet(() -> ToTooltipHtml.INSTANCE.fromScript(_tooltipExpr.execute(object)),
			() -> TagUtil.encodeXML(MaskedValues.placeholder()));
	}

}
