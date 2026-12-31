/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.chartjs;

import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.layout.view.channel.WithParameters;
import com.top_logic.layout.view.command.ClickHandlerConfig;

/**
 * Configuration for a named tooltip provider.
 *
 * <p>
 * The {@link #getName() name} is referenced from TL-Script dataset output via the
 * {@code tooltip} key. When a tooltip is requested, the {@link #getExpr() expression}
 * is evaluated for the metadata object of the data point and returns the content of the tooltip.
 * </p>
 */
public interface TooltipProviderConfig extends ConfigPart, WithParameters {

	/** Configuration name for {@link #getName()}. */
	String NAME = "name";

	/** Configuration name for {@link #getExpr()}. */
	String EXPR = "expr";

	/** Configuration name for {@link #getAs()}. */
	String AS = "as";

	/** Name of the variable holding the data point's metadata object when no other name is given. */
	String DEFAULT_AS = ClickHandlerConfig.DEFAULT_AS;

	/**
	 * The tooltip name, referenced from TL-Script dataset {@code tooltip} key.
	 */
	@Mandatory
	@Name(NAME)
	String getName();

	/**
	 * TL-Script expression computing the tooltip of a data point.
	 *
	 * <p>
	 * The result is a text, an internationalized text, HTML, or any other value shown by its label;
	 * an empty text or nothing at all shows no tooltip. Markup in a text is shown as text. HTML is
	 * the result of an HTML literal <code>{{{ … }}}</code>, which the HTML safety check of the
	 * application must accept.
	 * </p>
	 *
	 * <p>
	 * The expression sees the values of the {@link ChartElement.Config#getInputs() inputs} of the
	 * chart as variables named after their channels, or by their {@code as} names, and the metadata
	 * object of the data point as the variable named by {@link #getAs() as}. The
	 * {@link #getParameters() parameters} are variables holding the further values the chart script
	 * attaches to the data point in the {@value ChartConfigExtractor#ARGUMENTS} of its dataset:
	 * </p>
	 *
	 * <pre>
	 * toString($element.size()) + ' transactions'
	 * </pre>
	 *
	 * <p>
	 * With HTML, where a value inserted into the literal is shown as text:
	 * </p>
	 *
	 * <pre>
	 * {{{&lt;b&gt;{$element.size()}&lt;/b&gt; transactions}}}
	 * </pre>
	 */
	@Mandatory
	@Name(EXPR)
	@Supplies(value = DEFAULT_AS, renamedBy = AS)
	PolymorphicConfiguration<? extends ItemFunction> getExpr();

	/**
	 * The name of the variable holding the metadata object of the data point in the
	 * {@link #getExpr() expression}.
	 *
	 * <p>
	 * An input of the chart of the same name is a configuration error and is renamed with
	 * <code>as</code>.
	 * </p>
	 */
	@Name(AS)
	@StringDefault(DEFAULT_AS)
	String getAs();
}
