/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.table.export.ComponentDownloadName;
import com.top_logic.layout.table.export.DownloadNameProvider;
import com.top_logic.layout.table.export.ModelDownloadName;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * {@link DownloadNameProvider} computing an export file name with TL-Script.
 * 
 * @author <a href="mailto:cca@top-logic.com">Christian Canterino</a>
 */
public class DownloadNameByExpression<C extends DownloadNameByExpression.Config<?>> extends ModelDownloadName<C> {

	/**
	 * Configuration options for {@link DownloadNameByExpression}.
	 */
	@TagName("download-name-by-expression")
	public interface Config<I extends DownloadNameByExpression<?>> extends ModelDownloadName.Config<I> {

		/**
		 * Function computing the download-name for a {@link #getModel()} object.
		 * 
		 * <p>
		 * The function is expected to take the {@link #getModel()} object as argument and return a
		 * file name for the given object. The computed name can either be a literal {@link String}
		 * value or a {@link ResKey} for internationalization.
		 * </p>
		 * 
		 * <p>
		 * The computed value is passed as single argument value to the configured
		 * {@link #getDownloadNameTemplate()}.
		 * </p>
		 */
		@Mandatory
		Expr getExpr();

	}

	final QueryExecutor _expr;

	/**
	 * Creates a new {@link DownloadNameByExpression}.
	 */
	public DownloadNameByExpression(InstantiationContext context, C config) {
		super(context, config);
		_expr = QueryExecutor.compile(config.getExpr());
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * If the expression reads a value the user must not read ({@link ReadDenied}), the name is the
	 * default download name of an export without configured provider, see
	 * {@link ComponentDownloadName}. A placeholder would not be a valid file name.
	 * </p>
	 */
	@Override
	public ResKey createDownloadName(LayoutComponent component, Object model) {
		return ReadDenied.orElseGet(() -> super.createDownloadName(component, model),
			() -> ComponentDownloadName.INSTANCE.createDownloadName(component, model));
	}

	/**
	 * Fills the configured template with the result of the expression.
	 */
	@Override
	protected ResKey createDownloadName(Object model) {
		return getConfig().getDownloadNameTemplate().fill(_expr.execute(model));
	}

}