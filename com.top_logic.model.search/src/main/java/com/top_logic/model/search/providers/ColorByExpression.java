/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;


import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.model.annotate.ui.ToValueColor;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.annotate.ui.ValueColorProvider;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * {@link ValueColorProvider} that can be implemented with a <i>TL-Script</i> expression.
 *
 * @deprecated Configure the color provider with a TL-Script directly, e.g.
 *             <code>&lt;dynamic-color color-provider="object -&gt; ..."/&gt;</code>, see
 *             {@link com.top_logic.model.search.script.ScriptImplementation}. The result of the
 *             script is converted by {@link ToValueColor}.
 */
@Deprecated
@Label("Color via TL-Script")
public class ColorByExpression extends AbstractConfiguredInstance<ColorByExpression.Config>
		implements ValueColorProvider {

	/**
	 * Configuration options for {@link ColorByExpression}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<ColorByExpression> {

		/** Name of the tag defining a {@link ColorByExpression}. */
		String TAG_NAME = "color-by-expression";

		/** Configuration name of {@link #getColor()}. */
		String COLOR = "color";

		/**
		 * Function computing the color of a given object.
		 * 
		 * <p>
		 * The function expects the object the color is requested for as single argument. The
		 * result is either an enumeration literal carrying a color annotation, or the name of a
		 * color role of the design system: <code>neutral</code>, <code>brand</code>,
		 * <code>error</code>, <code>warning</code>, <code>success</code>, <code>info</code>, or
		 * <code>category-1</code> to <code>category-8</code>. For any other result, and for
		 * <code>null</code>, the object is displayed without a color.
		 * </p>
		 * 
		 * <p>
		 * Like the label of an object, its color is computed without the access rights of the
		 * current user, so that a user sees the color of an object the user may only discover.
		 * </p>
		 */
		@Name(COLOR)
		@Mandatory
		Expr getColor();

	}

	private final QueryExecutor _colorExpr;

	/**
	 * Creates a {@link ColorByExpression} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ColorByExpression(InstantiationContext context, Config config) {
		super(context, config);

		_colorExpr = QueryExecutor.compile(config.getColor());
		// The color belongs to the representation of the object like its label (Discover, R1/R12
		// of the Discover specification) and is computed unsecured.
		_colorExpr.disableSecurity();
	}

	/**
	 * Evaluates the configured {@link Config#getColor() color expression} with the given object and
	 * converts its result with {@link ToValueColor}.
	 */
	@Override
	public ValueColor colorOf(Object value) {
		return ToValueColor.INSTANCE.fromScript(_colorExpr.execute(value));
	}

}
