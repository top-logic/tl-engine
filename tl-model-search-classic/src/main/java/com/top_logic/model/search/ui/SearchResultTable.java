/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.ui;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.element.layout.meta.search.AttributedSearchResultSet;
import com.top_logic.layout.table.component.TableComponent;
import com.top_logic.layout.table.control.TableControl;
import com.top_logic.layout.table.model.ColumnConfiguration;
import com.top_logic.layout.table.model.ObjectTableModel;
import com.top_logic.layout.table.model.TableConfiguration;
import com.top_logic.layout.table.model.TableConfigurationFactory;
import com.top_logic.layout.table.provider.GenericTableConfigurationProvider;
import com.top_logic.mig.html.ListModelBuilder;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLType;

/**
 * Component displaying a {@link AttributedSearchResultSet search result}.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class SearchResultTable extends TableComponent {

	/**
	 * Better name for the empty {@link String} array when working with
	 * {@link ObjectTableModel#ObjectTableModel(String[], TableConfiguration, List)} and related
	 * methods.
	 */
	public static final String[] NO_COLUMNS = {};

	/**
	 * Better name for the empty {@link List} when working with
	 * {@link ObjectTableModel#ObjectTableModel(String[], TableConfiguration, List)} and related
	 * methods.
	 */
	public static final List<?> NO_ROWS = Collections.emptyList();

	/**
	 * Width of the column that identifies a result.
	 * 
	 * @see #adaptTableConfiguration(TableConfiguration)
	 */
	private static final String MAIN_COLUMN_WIDTH = "250px";

	private static final Set<TLClass> NO_TYPES = Collections.emptySet();

	/**
	 * Creates a {@link SearchResultTable} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public SearchResultTable(InstantiationContext context, Config config) throws ConfigurationException {
		super(context, config);
	}

	@Override
	protected void afterModelSet(Object oldModel, Object newModel) {
		super.afterModelSet(oldModel, newModel);

		// Build new table configuration, since types may have changed.
		invalidate();
	}

	@Override
	protected Set<? extends TLType> getTypes() {
		AttributedSearchResultSet resultSet = getResultSet(getModel());
		if (resultSet == null) {
			return NO_TYPES;
		} else {
			return resultSet.getTypes();
		}
	}

	/**
	 * Gives the column that identifies a result more space than the other ones, since it displays names
	 * or arbitrary values.
	 * 
	 * <p>
	 * Results of several types, e.g. objects and plain values, may be identified by different columns.
	 * </p>
	 * 
	 * <p>
	 * A width configured for the column, e.g. by an annotation in the model, is kept.
	 * </p>
	 */
	@Override
	protected void adaptTableConfiguration(TableConfiguration table) {
		super.adaptTableConfiguration(table);
		widenMainColumns(table, getClasses());
	}

	static void widenMainColumns(TableConfiguration table, Set<TLClass> types) {
		String mainColumn = mainColumn(table);
		if (mainColumn != null) {
			widen(table, mainColumn);
			return;
		}
		for (TLClass type : types) {
			String typeColumn = mainColumn(TableConfigurationFactory.build(
				GenericTableConfigurationProvider.getTableConfigurationProvider(type),
				GenericTableConfigurationProvider.showDefaultColumns()));
			if (typeColumn != null) {
				widen(table, typeColumn);
			}
		}
	}

	private static void widen(TableConfiguration table, String mainColumn) {
		ColumnConfiguration column = table.getDeclaredColumn(mainColumn);
		if (column != null && StringServices.isEmpty(column.getDefaultColumnWidth())) {
			column.setDefaultColumnWidth(MAIN_COLUMN_WIDTH);
		}
	}

	/**
	 * The {@link TableConfiguration#getIDColumn() ID column}, or the only visible column of a table
	 * without one.
	 */
	private static String mainColumn(TableConfiguration table) {
		String idColumn = table.getIDColumn();
		if (idColumn != null) {
			return idColumn;
		}
		List<String> columns = table.getElementaryColumns().stream()
			.filter(ColumnConfiguration::isVisible)
			.map(ColumnConfiguration::getName)
			.filter(column -> !TableControl.SELECT_COLUMN_NAME.equals(column))
			.toList();
		return columns.size() == 1 ? columns.get(0) : null;
	}

	private static AttributedSearchResultSet getResultSet(Object businessModel) {
		return (AttributedSearchResultSet) businessModel;
	}

	/**
	 * Table builder for {@link SearchResultTable}.
	 */
	public static class Builder implements ListModelBuilder {
		/**
		 * Singleton {@link SearchResultTable.Builder} instance.
		 */
		public static final SearchResultTable.Builder INSTANCE = new SearchResultTable.Builder();

		private Builder() {
			// Singleton constructor.
		}

		@Override
		public boolean supportsModel(Object aModel, LayoutComponent aComponent) {
			return aModel instanceof AttributedSearchResultSet;
		}

		@Override
		public Collection<?> getModel(Object businessModel, LayoutComponent aComponent) {
			AttributedSearchResultSet resultSet = getResultSet(businessModel);
			if (resultSet == null) {
				return NO_ROWS;
			} else {
				return resultSet.getResultObjects();
			}
		}

		@Override
		public Object retrieveModelFromListElement(LayoutComponent component, Object candidate) {
			return component.getModel();
		}
	}

}
