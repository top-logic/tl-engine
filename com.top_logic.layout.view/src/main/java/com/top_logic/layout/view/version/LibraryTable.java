/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.version;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.version.Version;
import com.top_logic.basic.version.model.VersionInfo;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.version.ExternalLibrariesBuilder;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.admin.monitor.MonitorTables;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;
import com.top_logic.table.filter.TextColumnFilter;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;

/**
 * Read-only table of the libraries the application uses, with name, version, licenses and
 * manufacturer of each.
 *
 * <p>
 * The libraries are the dependencies of the {@link Version#getApplicationVersion() version of the
 * application}, the ones the version table of the administration lists
 * ({@link ExternalLibrariesBuilder}) besides the application itself, which {@link ApplicationInfo}
 * shows under its title.
 * The name links to the home page of the library, each license to its text and the manufacturer to
 * its home page, see {@link VersionDisplay}; several licenses stand on one line, which ends with an
 * ellipsis where it does not fit, and the cell names them all in its tooltip. Every column is
 * sorted, filtered and found by the search field of the {@link Config#getFilterBar() filter bar}
 * by the text it shows. An application built without version data has no libraries to list.
 * </p>
 *
 * <pre>
 * &lt;child class="com.top_logic.layout.view.version.LibraryTable"/&gt;
 * </pre>
 */
public class LibraryTable implements UIElement {

	/** Column id of the name of a library. */
	public static final String NAME_COLUMN = "name";

	/** Column id of the version of a library. */
	public static final String VERSION_COLUMN = "version";

	/** Column id of the licenses of a library. */
	public static final String LICENSE_COLUMN = "license";

	/** Column id of the manufacturer of a library. */
	public static final String ORGANIZATION_COLUMN = "organization";

	/**
	 * Configuration for {@link LibraryTable}.
	 */
	public interface Config extends UIElement.Config {

		/** Configuration name for {@link #getFilterBar()}. */
		String FILTER_BAR = "filter-bar";

		@Override
		@ClassDefault(LibraryTable.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * Whether the table shows its filter bar, with the search field that finds a library by the
		 * texts of its columns.
		 */
		@Name(FILTER_BAR)
		@BooleanDefault(true)
		boolean getFilterBar();
	}

	private final String _cssClass;

	private final boolean _filterBar;

	/**
	 * Creates a new {@link LibraryTable} from configuration.
	 */
	@CalledByReflection
	public LibraryTable(InstantiationContext context, Config config) {
		_cssClass = config.getCssClass();
		_filterBar = config.getFilterBar();
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		List<Column<VersionInfo, ?>> columns = columns();
		// The rows are the objects read from the version data, so their identity is a stable key.
		ListRowSource<VersionInfo> source = new ListRowSource<>(rows(Version.getApplicationVersion()), columns);
		DefaultTableView<VersionInfo> view = DefaultTableView.create(columns, source);
		TableViewControl<VersionInfo> control = new TableViewControl<>(context, view, false);
		control.setCssClass(_cssClass);
		control.setFilterBar(_filterBar);
		return control;
	}

	/**
	 * The libraries the given version depends on, one row each; none for a version without
	 * {@link Version#hasVersionData() version data}.
	 */
	public static List<VersionInfo> rows(Version version) {
		if (!version.hasVersionData()) {
			return List.of();
		}
		return version.getInfo().getDependencies();
	}

	/**
	 * The columns of the table: name, version, licenses and manufacturer.
	 */
	public static List<Column<VersionInfo, ?>> columns() {
		List<Column<VersionInfo, ?>> columns = new ArrayList<>();
		columns.add(linkColumn(NAME_COLUMN, I18NConstants.COLUMN_NAME, VersionDisplay::name, null,
			VersionDisplay::nameLink, 280));
		columns.add(MonitorTables.textColumn(VERSION_COLUMN, I18NConstants.COLUMN_VERSION, VersionInfo::getVersion,
			160));
		columns.add(linkColumn(LICENSE_COLUMN, I18NConstants.LICENSE, VersionDisplay::licenses,
			VersionDisplay::licenses, VersionDisplay::licenseLinks, 240));
		columns.add(linkColumn(ORGANIZATION_COLUMN, I18NConstants.ORGANIZATION, VersionDisplay::organization, null,
			VersionDisplay::organizationLink, 260));
		return columns;
	}

	/**
	 * A column showing links of a library, sorted, filtered and searched by the given text of the
	 * library.
	 *
	 * @param text
	 *        The text the column shows.
	 * @param tooltip
	 *        The tooltip of a cell, {@code null} for none; e.g. the whole text of a cell whose
	 *        links may not fit.
	 * @param links
	 *        The control showing the text with its links.
	 */
	private static Column<VersionInfo, VersionInfo> linkColumn(String id, ResKey label,
			Function<VersionInfo, String> text, Function<VersionInfo, String> tooltip,
			BiFunction<ReactContext, VersionInfo, ReactControl> links, int width) {
		return DefaultColumn.<VersionInfo, VersionInfo> builder(id, Function.identity())
			.label(label)
			.renderer(info -> CellContent.withTooltip(
				new CellContent.Raw((CellControlFactory) context -> links.apply(context, info)),
				tooltip == null ? null : tooltip.apply(info)))
			.searchText(text)
			.sort(() -> Comparator.comparing(text, String.CASE_INSENSITIVE_ORDER))
			.filter(new TextColumnFilter<>(text))
			.width(width)
			.build();
	}
}
