/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.table.provider;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.layout.table.CellClassProvider;
import com.top_logic.layout.table.TableRenderer.Cell;
import com.top_logic.layout.tree.model.TLTreeModelUtil;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.model.annotate.ui.ColumnCssClassProvider;
import com.top_logic.model.annotate.ui.ContextCssClassProvider;

/**
 * {@link CellClassProvider} that computes the CSS class of a cell with a
 * {@link ContextCssClassProvider}.
 *
 * <p>
 * The context model is the model of the {@link LayoutComponent} displaying the table. The row passed
 * is the business object of the row, see {@link TLTreeModelUtil#getInnerBusinessObject(Object)}.
 * </p>
 */
public class ContextCellClassProvider extends AbstractConfiguredInstance<ContextCellClassProvider.Config<?>>
		implements CellClassProvider {

	/**
	 * Configuration options for {@link ContextCellClassProvider}.
	 */
	public interface Config<I extends ContextCellClassProvider> extends PolymorphicConfiguration<I> {

		/**
		 * The algorithm computing the CSS class.
		 */
		@Mandatory
		PolymorphicConfiguration<? extends ContextCssClassProvider> getProvider();

		/**
		 * @see #getProvider()
		 */
		void setProvider(PolymorphicConfiguration<? extends ContextCssClassProvider> value);
	}

	private final ContextCssClassProvider _provider;

	private LayoutComponent _component;

	/**
	 * Creates a {@link ContextCellClassProvider} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ContextCellClassProvider(InstantiationContext context, Config<?> config) {
		super(context, config);
		_provider = context.getInstance(config.getProvider());
		if (!(context instanceof SimpleInstantiationContext)) {
			context.resolveReference(InstantiationContext.OUTER, LayoutComponent.class, c -> _component = c);
		}
	}

	@Override
	public String getCellClass(Cell cell) {
		return getCellClass(_provider, cell, _component == null ? null : _component.getModel());
	}

	/**
	 * Computes the CSS class of the given cell with the given {@link ContextCssClassProvider}.
	 */
	static String getCellClass(ContextCssClassProvider provider, Cell cell, Object contextModel) {
		// The row object of a tree grid is the business object of the node.
		Object row = TLTreeModelUtil.getInnerBusinessObject(cell.getRowObject());
		return provider.getCssClass(cell.getValue(), row, contextModel);
	}

	/**
	 * The configuration of a {@link CellClassProvider} for the given {@link ColumnCssClassProvider}.
	 *
	 * @param provider
	 *        The configured algorithm, may be <code>null</code>.
	 * @return A configuration of a {@link ContextCellClassProvider}, if the given algorithm is a
	 *         {@link ContextCssClassProvider}, the given configuration otherwise.
	 */
	public static PolymorphicConfiguration<? extends ColumnCssClassProvider> adapt(
			PolymorphicConfiguration<? extends ColumnCssClassProvider> provider) {
		if (provider == null || !ContextCssClassProvider.class.isAssignableFrom(provider.getImplementationClass())
			|| CellClassProvider.class.isAssignableFrom(provider.getImplementationClass())) {
			return provider;
		}
		@SuppressWarnings("unchecked")
		PolymorphicConfiguration<? extends ContextCssClassProvider> contextProvider =
			(PolymorphicConfiguration<? extends ContextCssClassProvider>) provider;
		Config<?> result = TypedConfiguration.newConfigItem(Config.class);
		result.setProvider(contextProvider);
		return result;
	}

}
