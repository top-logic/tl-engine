/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.providers;

import java.util.List;

import com.top_logic.basic.col.filter.EqualsFilter;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.layout.LayoutContext;
import com.top_logic.layout.basic.ConstantDisplayValue;
import com.top_logic.layout.form.model.TableField;
import com.top_logic.layout.internal.SubsessionHandler;
import com.top_logic.layout.internal.WindowId;
import com.top_logic.layout.structure.DefaultLayoutData;
import com.top_logic.layout.structure.DefaultPopupDialogModel;
import com.top_logic.layout.table.SortConfigFactory;
import com.top_logic.layout.table.TableFilter;
import com.top_logic.layout.table.TableViewModel;
import com.top_logic.layout.table.filter.PopupFilterDialogBuilder;
import com.top_logic.layout.table.filter.StaticFilterWrapper;
import com.top_logic.layout.table.filter.StaticFilterWrapperConfiguration;
import com.top_logic.layout.table.filter.TableFilterEvent;
import com.top_logic.layout.table.filter.TableFilterEvent.FilterEventTypes;
import com.top_logic.layout.table.model.TableConfigurationFactory;
import com.top_logic.layout.table.provider.generic.TableConfigModelService;
import com.top_logic.tool.boundsec.CommandHandlerFactory;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;
import com.top_logic.util.TLContextManager;
import com.top_logic.base.services.simpleajax.RequestLockFactory;

/**
 * Test utility sorting and filtering the table of a {@link TableField}.
 */
public class TableFieldRows {

	/**
	 * The services creating a {@link TableField} needs.
	 */
	public static final BasicRuntimeModule<?>[] MODULES = {
		TableConfigModelService.Module.INSTANCE,
		TableConfigurationFactory.Module.INSTANCE,
		CommandGroupRegistry.Module.INSTANCE,
		CommandHandlerFactory.Module.INSTANCE,
		RequestLockFactory.Module.INSTANCE,
	};

	/**
	 * Gives the current session the {@link LayoutContext} a {@link TableField} registers with.
	 */
	public static void installLayoutContext() {
		TLContextManager.initLayoutContext(TLContextManager.getSubSession(),
			new SubsessionHandler(new ContentHandlersRegistry(), new WindowId("test"), null, null));
	}

	/**
	 * The displayed rows of the table sorted by the given column.
	 */
	public static List<?> sorted(TableField table, String column) {
		TableViewModel viewModel = table.getViewModel();
		viewModel.setSortOrder(List.of(SortConfigFactory.ascending(column)));
		return rows(viewModel);
	}

	/**
	 * The displayed rows of the table with the given value in the given column.
	 */
	public static List<?> filtered(TableField table, String column, Object value) {
		TableViewModel viewModel = table.getViewModel();
		StaticFilterWrapper equals =
			new StaticFilterWrapper(new EqualsFilter(value), new ConstantDisplayValue(String.valueOf(value)));
		((StaticFilterWrapperConfiguration) equals.getFilterConfiguration()).setActive(true);
		TableFilter filter = new TableFilter(dialogBuilder(), List.of(equals), true);
		viewModel.setFilter(column, filter);
		viewModel.handleTableFilterEvent(new TableFilterEvent(filter, FilterEventTypes.CONFIGURATION_UPDATE));
		return rows(viewModel);
	}

	private static PopupFilterDialogBuilder dialogBuilder() {
		return new PopupFilterDialogBuilder(new DefaultPopupDialogModel(DefaultLayoutData.DEFAULT_CONSTRAINT));
	}

	private static List<?> rows(TableViewModel viewModel) {
		return List.copyOf(viewModel.getDisplayedRows());
	}

}
