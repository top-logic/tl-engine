/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.table.model;

import com.top_logic.basic.config.NamedConfiguration;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.layout.form.template.ControlProvider;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.table.CellClassProvider;
import com.top_logic.layout.table.CellRenderer;
import com.top_logic.layout.table.component.TableFilterProvider;

/**
 * Configuration of a table column.
 * 
 * @see TableConfig
 * 
 * @since 5.8.0
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public interface ColumnConfig extends ColumnBaseConfig, ColumnContainerConfig, NamedConfiguration {
	
	/**
	 * Name of the configured column.
	 * 
	 * @see ColumnConfiguration#getName()
	 */
	@Override
	String getName();

	@Override
	PolymorphicConfiguration<? extends ControlProvider> getHeadControlProvider();

	@Override
	PolymorphicConfiguration<? extends CellRenderer> getCellRenderer();

	@Override
	PolymorphicConfiguration<? extends FieldProvider> getFieldProvider();

	@Override
	PolymorphicConfiguration<? extends ControlProvider> getControlProvider();

	@Override
	PolymorphicConfiguration<? extends TableFilterProvider> getFilterProvider();

	@Override
	PolymorphicConfiguration<? extends ControlProvider> getEditControlProvider();

	@Override
	@Options(fun = AllInAppImplementations.class)
	PolymorphicConfiguration<? extends CellClassProvider> getCssClassProvider();

}
