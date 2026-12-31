/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import com.top_logic.base.locking.handler.LockHandler;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.CollectionLabelProvider;
import com.top_logic.layout.component.WithCommitMessage;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactValueListControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.table.CellContentReactAdapter;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.controlprovider.ReactControlProvider;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelCondition;
import com.top_logic.layout.view.form.AttributeOptions;
import com.top_logic.layout.view.form.AttributeFieldModel;
import com.top_logic.layout.view.form.BoundFieldModel;
import com.top_logic.layout.view.form.FallbackPlaceholder;
import com.top_logic.layout.view.form.FunctionFieldModel;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.table.Aggregator;
import com.top_logic.table.CellContent;
import com.top_logic.table.CellExistence;
import com.top_logic.table.CellRenderer;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnAlignment;
import com.top_logic.table.Group;
import com.top_logic.table.Sort;
import com.top_logic.table.impl.DelegatingColumn;
import com.top_logic.tool.export.ExcelCellRenderer;
import com.top_logic.util.Resources;

/**
 * The resolved descriptor of one table column, passed to its {@link ColumnBinding} to build the
 * runtime column and contribute any per-session UI.
 *
 * <p>
 * What the column shows is described twice over: {@link #type()} says what kind of value a cell
 * holds, {@link #value()} reads that value from a row. Neither assumes a model attribute, so a
 * column over a computed value is described the same way as one over an attribute.
 * </p>
 *
 * @param name
 *        The column name, which for a column over a model attribute is the attribute name.
 * @param label
 *        The resolved column header label.
 * @param type
 *        What the column's values are, deciding its display, sort, filter and search.
 * @param value
 *        Reads the cell value from a row. For a cell the user may not read, this is the
 *        {@link ColumnProviderService#UNREADABLE} marker, see
 *        {@link ColumnProviderService#attributeValue(Object, String)}.
 * @param viewContext
 *        The per-session context, e.g. for resolving channel references.
 * @param binding
 *        The strategy turning this descriptor into a column (and optional UI).
 * @param width
 *        The configured default display width in pixels, or {@code 0} to keep the width the column
 *        brings itself.
 * @param editing
 *        How a cell of this column is edited, or {@code null} for a column that is displayed but
 *        not edited.
 * @param aggregate
 *        What the column shows for a group of rows, computed from the group's member rows, or
 *        {@code null} for a column that leaves its group cell empty.
 * @param comparator
 *        The ascending order of the column's values, by which it sorts the rows and orders the
 *        groups it forms, or {@code null} for the order its binding derives. It is never passed
 *        {@code null}, a value {@link ColumnProviderService#isNoValue(Object) showing nothing}
 *        or the {@link ColumnProviderService#UNREADABLE} marker: in both sort directions, a cell
 *        the user may not read comes after every value, and a cell showing nothing after that,
 *        see {@link ColumnProviderService#cellSort(java.util.function.Supplier)}.
 * @param hiddenByDefault
 *        Whether the column is displayed only once the user selects it in the column selection.
 * @param export
 *        How the column takes part in an export of the table.
 * @param tooltip
 *        The tooltip of a cell, computed from its row and its value, or {@code null} for a column
 *        whose cells have none. In the header row of a group, the row is {@code null} and the value
 *        is the value the group is formed by.
 * @param cellClass
 *        The CSS class of a data cell, computed from its row and its value, or {@code null} for a
 *        column whose cells have none. It is never passed the
 *        {@link ColumnProviderService#UNREADABLE} marker: a cell the user may not read has no class.
 *        An empty class counts as none.
 * @param cellRole
 *        The color role of a data cell, computed from its row and its value, or {@code null} for a
 *        column whose cells have none. It is never passed the
 *        {@link ColumnProviderService#UNREADABLE} marker: a cell the user may not read has no role.
 * @param display
 *        How a cell displays its value, in place of the display its {@link #type()} derives, or
 *        {@code null} for the type-derived display. It displays a value only: an empty cell, a cell
 *        the user may not read and a cell being edited keep the display of the column its
 *        {@link #binding()} built. A collection of values is displayed value by value. A display
 *        that is a {@link LabelProvider} gives the cells the text the free-text search finds them
 *        by, the labels of a collection's values joined as for any cell holding several values.
 *        In a {@link ColumnProviderService#isLabelColumn(ColumnType) label column}, that label is
 *        also the {@link #text() text} the column sorts and text-filters its values by and, unless
 *        the {@link #export()} configures a renderer, what an export writes for a value.
 * @param sortable
 *        Whether the column sorts at all. A column that does not sort offers no sorting and
 *        ignores its {@link #comparator()}; a table grouped by it keeps its groups in the order of
 *        the rows it is given, whatever it is sorted by, and a sort orders the rows within each
 *        group.
 * @param align
 *        The side of its cells the column puts its content on, or {@code null} for the one its
 *        values call for: the end for numbers, the start for everything else.
 * @param exists
 *        Whether the column currently exists for the table, {@link ChannelCondition#ALWAYS} for a
 *        column that always does. While the condition does not hold, the table neither displays
 *        the column nor offers it in its column selection, see
 *        {@link ColumnExistence}. Never {@code null}.
 * @param cellExists
 *        Whether the column has a cell for a row, {@code null} for a column that has one for every
 *        row: a column over an attribute has none for a row whose type does not hold the
 *        attribute. A row without a cell shows nothing in the column - neither a value, nor an
 *        input, nor a tooltip, a class or a color role -, and the built column announces the test as its
 *        {@link Column#existence()}.
 * @param header
 *        The color role and the CSS class of the heading of the column, {@link ColumnHeader#NONE}
 *        for a heading without either. They are put on the heading only, not on the data cells, see
 *        {@link Column#headerRole()} and {@link Column#headerClass()}. Never {@code null}.
 * @param released
 *        Whether the access rights of the current user release the column,
 *        {@link ChannelCondition#ALWAYS} for a column no right withholds. While the condition does
 *        not hold, the column is withheld from the user: it does not exist, as if its
 *        {@link #exists()} condition did not hold, and nothing the table offers may refer to it -
 *        a declared filter with a criterion on it is not offered, see {@link ColumnExistence}.
 *        Never {@code null}.
 * @param emptyGroupLabel
 *        What the header row of a group formed by the column shows when the rows of the group have
 *        no value in it, or {@code null} for the {@link Column#emptyGroupLabel() label the column
 *        brings itself}.
 * @param mismatches
 *        Reports a value that does not fit the {@link #type()}, once for the declaration the column
 *        comes from. Such a value counts as no value where the column sorts, filters, searches,
 *        groups and exports typed values, and its cell is empty, unless the column has a
 *        {@link #display()}, which is given the value. Passing {@code null} uses
 *        {@link ValueMismatches#of(ColumnType) the one of the type}.
 * @param onActivate
 *        The command a press on the value of a data cell runs, {@code null} for a column whose cells
 *        only show their values, see {@link CellCommands}.
 */
public record ColumnSetup(
		String name,
		ResKey label,
		ColumnType type,
		Function<Object, Object> value,
		ViewContext viewContext,
		ColumnBinding binding,
		int width,
		CellEditing editing,
		Function<List<Object>, Object> aggregate,
		Comparator<Object> comparator,
		boolean hiddenByDefault,
		ColumnExport export,
		BiFunction<Object, Object, String> tooltip,
		BiFunction<Object, Object, String> cellClass,
		BiFunction<Object, Object, ValueColor> cellRole,
		ReactControlProvider display,
		boolean sortable,
		ColumnAlignment align,
		ChannelCondition exists,
		CellExistence<Object> cellExists,
		ColumnHeader header,
		ChannelCondition released,
		ResKey emptyGroupLabel,
		ValueMismatches mismatches,
		CellCommand onActivate) {

	/**
	 * Creates a {@link ColumnSetup}.
	 */
	public ColumnSetup {
		if (mismatches == null) {
			mismatches = ValueMismatches.of(type);
		}
	}

	/**
	 * Creates a {@link ColumnSetup} of a column whose cells only show their values.
	 *
	 * @see ColumnSetup The full descriptor.
	 */
	public ColumnSetup(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			ViewContext viewContext, ColumnBinding binding, int width, CellEditing editing,
			Function<List<Object>, Object> aggregate, Comparator<Object> comparator, boolean hiddenByDefault,
			ColumnExport export, BiFunction<Object, Object, String> tooltip,
			BiFunction<Object, Object, String> cellClass, BiFunction<Object, Object, ValueColor> cellRole,
			ReactControlProvider display, boolean sortable, ColumnAlignment align, ChannelCondition exists,
			CellExistence<Object> cellExists, ColumnHeader header, ChannelCondition released, ResKey emptyGroupLabel,
			ValueMismatches mismatches) {
		this(name, label, type, value, viewContext, binding, width, editing, aggregate, comparator, hiddenByDefault,
			export, tooltip, cellClass, cellRole, display, sortable, align, exists, cellExists, header, released,
			emptyGroupLabel, mismatches, null);
	}

	/**
	 * Creates a {@link ColumnSetup} of a column no configuration declares.
	 *
	 * @see ColumnSetup The full descriptor.
	 */
	public ColumnSetup(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			ViewContext viewContext, ColumnBinding binding, int width, CellEditing editing,
			Function<List<Object>, Object> aggregate, Comparator<Object> comparator, boolean hiddenByDefault,
			ColumnExport export, BiFunction<Object, Object, String> tooltip,
			BiFunction<Object, Object, String> cellClass, BiFunction<Object, Object, ValueColor> cellRole,
			ReactControlProvider display, boolean sortable, ColumnAlignment align, ChannelCondition exists,
			CellExistence<Object> cellExists, ColumnHeader header, ChannelCondition released, ResKey emptyGroupLabel) {
		this(name, label, type, value, viewContext, binding, width, editing, aggregate, comparator, hiddenByDefault,
			export, tooltip, cellClass, cellRole, display, sortable, align, exists, cellExists, header, released,
			emptyGroupLabel, null);
	}

	/**
	 * Creates a {@link ColumnSetup} of a column whose empty group is labeled as the column labels
	 * it itself.
	 *
	 * @see ColumnSetup The full descriptor.
	 */
	public ColumnSetup(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			ViewContext viewContext, ColumnBinding binding, int width, CellEditing editing,
			Function<List<Object>, Object> aggregate, Comparator<Object> comparator, boolean hiddenByDefault,
			ColumnExport export, BiFunction<Object, Object, String> tooltip,
			BiFunction<Object, Object, String> cellClass, BiFunction<Object, Object, ValueColor> cellRole,
			ReactControlProvider display, boolean sortable, ColumnAlignment align, ChannelCondition exists,
			CellExistence<Object> cellExists, ColumnHeader header, ChannelCondition released) {
		this(name, label, type, value, viewContext, binding, width, editing, aggregate, comparator, hiddenByDefault,
			export, tooltip, cellClass, cellRole, display, sortable, align, exists, cellExists, header, released,
			null);
	}

	/**
	 * Creates a {@link ColumnSetup} of a column no access right withholds.
	 *
	 * @see ColumnSetup The full descriptor.
	 */
	public ColumnSetup(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			ViewContext viewContext, ColumnBinding binding, int width, CellEditing editing,
			Function<List<Object>, Object> aggregate, Comparator<Object> comparator, boolean hiddenByDefault,
			ColumnExport export, BiFunction<Object, Object, String> tooltip,
			BiFunction<Object, Object, String> cellClass, BiFunction<Object, Object, ValueColor> cellRole,
			ReactControlProvider display, boolean sortable, ColumnAlignment align, ChannelCondition exists,
			CellExistence<Object> cellExists, ColumnHeader header) {
		this(name, label, type, value, viewContext, binding, width, editing, aggregate, comparator, hiddenByDefault,
			export, tooltip, cellClass, cellRole, display, sortable, align, exists, cellExists, header,
			ChannelCondition.ALWAYS);
	}

	/**
	 * Creates a {@link ColumnSetup} of a column whose heading has neither a color role nor a CSS
	 * class of its own.
	 *
	 * @see ColumnSetup The full descriptor.
	 */
	public ColumnSetup(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			ViewContext viewContext, ColumnBinding binding, int width, CellEditing editing,
			Function<List<Object>, Object> aggregate, Comparator<Object> comparator, boolean hiddenByDefault,
			ColumnExport export, BiFunction<Object, Object, String> tooltip,
			BiFunction<Object, Object, String> cellClass, BiFunction<Object, Object, ValueColor> cellRole,
			ReactControlProvider display, boolean sortable, ColumnAlignment align, ChannelCondition exists,
			CellExistence<Object> cellExists) {
		this(name, label, type, value, viewContext, binding, width, editing, aggregate, comparator, hiddenByDefault,
			export, tooltip, cellClass, cellRole, display, sortable, align, exists, cellExists, ColumnHeader.NONE,
			ChannelCondition.ALWAYS);
	}

	/**
	 * Creates a {@link ColumnSetup} of a column that always exists, has a cell for every row, whose
	 * cells have no color role of their own and whose content is aligned as its values call for.
	 *
	 * @see ColumnSetup The full descriptor.
	 */
	public ColumnSetup(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			ViewContext viewContext, ColumnBinding binding, int width, CellEditing editing,
			Function<List<Object>, Object> aggregate, Comparator<Object> comparator, boolean hiddenByDefault,
			ColumnExport export, BiFunction<Object, Object, String> tooltip,
			BiFunction<Object, Object, String> cellClass, ReactControlProvider display, boolean sortable) {
		this(name, label, type, value, viewContext, binding, width, editing, aggregate, comparator, hiddenByDefault,
			export, tooltip, cellClass, null, display, sortable, null, ChannelCondition.ALWAYS, null);
	}

	/**
	 * Creates a {@link ColumnSetup} of a column that sorts.
	 *
	 * @see ColumnSetup The full descriptor.
	 */
	public ColumnSetup(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			ViewContext viewContext, ColumnBinding binding, int width, CellEditing editing,
			Function<List<Object>, Object> aggregate, Comparator<Object> comparator, boolean hiddenByDefault,
			ColumnExport export, BiFunction<Object, Object, String> tooltip,
			BiFunction<Object, Object, String> cellClass, ReactControlProvider display) {
		this(name, label, type, value, viewContext, binding, width, editing, aggregate, comparator, hiddenByDefault,
			export, tooltip, cellClass, display, true);
	}

	/**
	 * Creates a {@link ColumnSetup} of a column that sorts and whose cells display their values as
	 * the type of the values derives.
	 *
	 * @see ColumnSetup The full descriptor.
	 */
	public ColumnSetup(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			ViewContext viewContext, ColumnBinding binding, int width, CellEditing editing,
			Function<List<Object>, Object> aggregate, Comparator<Object> comparator, boolean hiddenByDefault,
			ColumnExport export, BiFunction<Object, Object, String> tooltip,
			BiFunction<Object, Object, String> cellClass) {
		this(name, label, type, value, viewContext, binding, width, editing, aggregate, comparator, hiddenByDefault,
			export, tooltip, cellClass, null);
	}

	/**
	 * Creates a {@link ColumnSetup} of a column whose cells have neither a CSS class of their own nor
	 * a display of their own.
	 *
	 * @see ColumnSetup The full descriptor.
	 */
	public ColumnSetup(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			ViewContext viewContext, ColumnBinding binding, int width, CellEditing editing,
			Function<List<Object>, Object> aggregate, Comparator<Object> comparator, boolean hiddenByDefault,
			ColumnExport export, BiFunction<Object, Object, String> tooltip, boolean sortable) {
		this(name, label, type, value, viewContext, binding, width, editing, aggregate, comparator, hiddenByDefault,
			export, tooltip, null, null, sortable);
	}

	/**
	 * Creates a {@link ColumnSetup} of a column that sorts and whose cells have no CSS class of
	 * their own.
	 *
	 * @see ColumnSetup The full descriptor.
	 */
	public ColumnSetup(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			ViewContext viewContext, ColumnBinding binding, int width, CellEditing editing,
			Function<List<Object>, Object> aggregate, Comparator<Object> comparator, boolean hiddenByDefault,
			ColumnExport export, BiFunction<Object, Object, String> tooltip) {
		this(name, label, type, value, viewContext, binding, width, editing, aggregate, comparator, hiddenByDefault,
			export, tooltip, null);
	}

	/**
	 * Creates a {@link ColumnSetup} of a column that sorts and whose cells have neither a tooltip
	 * nor a CSS class of their own.
	 *
	 * @see ColumnSetup The full descriptor.
	 */
	public ColumnSetup(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			ViewContext viewContext, ColumnBinding binding, int width, CellEditing editing,
			Function<List<Object>, Object> aggregate, Comparator<Object> comparator, boolean hiddenByDefault,
			ColumnExport export) {
		this(name, label, type, value, viewContext, binding, width, editing, aggregate, comparator, hiddenByDefault,
			export, null, null);
	}

	/**
	 * Creates a {@link ColumnSetup} of a column that is exported by the renderer of its type.
	 *
	 * @see ColumnSetup The full descriptor.
	 */
	public ColumnSetup(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			ViewContext viewContext, ColumnBinding binding, int width, CellEditing editing,
			Function<List<Object>, Object> aggregate, Comparator<Object> comparator, boolean hiddenByDefault) {
		this(name, label, type, value, viewContext, binding, width, editing, aggregate, comparator, hiddenByDefault,
			ColumnExport.DEFAULT);
	}

	/**
	 * Creates a {@link ColumnSetup} of a column that is displayed from the start, is not edited,
	 * aggregates nothing and sorts in the order its binding derives.
	 *
	 * @see ColumnSetup The full descriptor.
	 */
	public ColumnSetup(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			ViewContext viewContext, ColumnBinding binding, int width) {
		this(name, label, type, value, viewContext, binding, width, null, null, null, false);
	}

	/**
	 * This descriptor for a column that exists only where the given condition holds in addition
	 * to its own {@link #exists()} condition.
	 */
	public ColumnSetup existingIf(ChannelCondition condition) {
		if (condition == ChannelCondition.ALWAYS) {
			return this;
		}
		return new ColumnSetup(name, label, type, value, viewContext, binding, width, editing, aggregate, comparator,
			hiddenByDefault, export, tooltip, cellClass, cellRole, display, sortable, align,
			exists.and(condition), cellExists, header, released, emptyGroupLabel, mismatches, onActivate);
	}

	/**
	 * This descriptor for a column whose cells are edited only on the rows the given condition
	 * accepts in addition, see {@link CellEditing#restrictedTo(Predicate)}.
	 *
	 * @param rows
	 *        Whether a row can be edited.
	 */
	public ColumnSetup restrictedTo(Predicate<Object> rows) {
		if (editing == null) {
			return this;
		}
		return new ColumnSetup(name, label, type, value, viewContext, binding, width, editing.restrictedTo(rows),
			aggregate, comparator, hiddenByDefault, export, tooltip, cellClass, cellRole, display, sortable, align,
			exists, cellExists, header, released, emptyGroupLabel, mismatches, onActivate);
	}

	/**
	 * This descriptor for a column the access rights of the user release only where the given
	 * condition holds in addition to its own {@link #released()} condition.
	 */
	public ColumnSetup releasedIf(ChannelCondition condition) {
		if (condition == ChannelCondition.ALWAYS) {
			return this;
		}
		return new ColumnSetup(name, label, type, value, viewContext, binding, width, editing, aggregate, comparator,
			hiddenByDefault, export, tooltip, cellClass, cellRole, display, sortable, align, exists, cellExists,
			header, released.and(condition), emptyGroupLabel, mismatches, onActivate);
	}

	/**
	 * The runtime column for this descriptor: the column its {@link #binding()} builds, displayed
	 * in the {@link #width() configured width} when there is one, showing the
	 * {@link #aggregate()} in the header row of a group when it computes one, sorting by the
	 * {@link #comparator()} when it declares one and not at all when it is not {@link #sortable()},
	 * displaying its values through the {@link #display()} when it declares one, with the
	 * {@link #tooltip()} on its cells and on the header rows of the groups it forms when it
	 * computes one, with the {@link #cellClass()} and the {@link #cellRole()} on its cells when it
	 * computes them, with the {@link #header()} on its heading, with the {@link #emptyGroupLabel()}
	 * on the header row of a group of rows without a value when it declares one, and left out of
	 * exports when its
	 * {@link #export()} says so. It puts its content on the side its {@link #alignment() alignment}
	 * names. The value of a data cell is a button running the {@link #onActivate()} command when it
	 * declares one.
	 *
	 * <p>
	 * The buttons keep the state they are built with. A table keeping them up to date builds its
	 * columns with {@link #buildColumn(CellCommands)}.
	 * </p>
	 */
	public Column<Object, ?> buildColumn() {
		return buildColumn(new CellCommands(viewContext));
	}

	/**
	 * The runtime column for this descriptor in a table with the given commands, see
	 * {@link #buildColumn()}.
	 *
	 * @param commands
	 *        Creates the buttons running the {@link #onActivate()} command.
	 */
	public Column<Object, ?> buildColumn(CellCommands commands) {
		return withCommand(decorate(binding().createColumn(this)), commands, row -> false);
	}

	/**
	 * The given column with the {@link #onActivate()} command on its data cells.
	 *
	 * @param edited
	 *        Whether the cell of a row shows an input, which takes the place of the button.
	 */
	private <V> Column<Object, V> withCommand(Column<Object, V> column, CellCommands commands,
			Predicate<Object> edited) {
		return onActivate == null ? column
			: commands.decorate(column, onActivate, label, binding()::cellValue, edited);
	}

	/**
	 * The side of its cells the column puts its content on: the one {@link #align() declared}, and
	 * where there is none, the end for a column of numbers and the start for every other.
	 */
	public ColumnAlignment alignment() {
		if (align != null) {
			return align;
		}
		return ColumnProviderService.isNumeric(type) ? ColumnAlignment.END : ColumnAlignment.START;
	}

	/**
	 * The runtime column for this descriptor in a table whose cells are edited in place: as
	 * {@link #buildColumn()}, but a cell of a row the {@link #editing()} offers the edit on shows
	 * the control the value is entered with, and writes an entered value at once.
	 *
	 * <p>
	 * Only a column writing a computed value back through an update function is edited in place
	 * ({@link ValueCellEditing}): an attribute column edits the object itself, which is done in a
	 * form, where the edit is buffered until it is saved. A cell of a row the edit is not offered
	 * on shows a value it has with the same control, read-only, and an empty cell, or a value running
	 * the {@link #onActivate()} command, as the column displays it. The cell keeps the tooltip, the
	 * cell class and the cell role the column computes.
	 * </p>
	 *
	 * <p>
	 * While the row offers the edit, the input stays in its cell when the table is updated and takes
	 * the value stored then, so that neither the focus nor what is being typed is lost, see
	 * {@link Column#updateCell(Object, Object)}.
	 * </p>
	 *
	 * @param written
	 *        Called with the row after a value of its cell was written, e.g. to update the cells
	 *        whose values may follow the written one.
	 * @param lockHandler
	 *        Locks the object of a row while a value of its cell is written, see
	 *        {@link ValueCellEditing#createInPlaceModel(ReactContext, Object, LockHandler, WithCommitMessage, Runnable)}.
	 * @param commitMessage
	 *        The configuration of the message annotated to the change of a written value,
	 *        {@code null} for the default message naming the row.
	 * @param rejections
	 *        Remembers the inputs rejected in the cells of the table, so that a cell built again
	 *        still shows them.
	 * @param commands
	 *        Creates the buttons running the {@link #onActivate()} command, in the cells showing no
	 *        input.
	 */
	public Column<Object, ?> buildInPlaceColumn(Consumer<Object> written, LockHandler lockHandler,
			WithCommitMessage commitMessage, CellRejections rejections, CellCommands commands) {
		if (!(editing instanceof ValueCellEditing valueEditing)) {
			return buildColumn(commands);
		}
		Column<Object, ?> column = decorate(binding().createColumn(this));
		return withCommand(inPlace(column, valueEditing, written, lockHandler, commitMessage, rejections), commands,
			valueEditing::canEdit);
	}

	private <V> Column<Object, V> inPlace(Column<Object, V> column, ValueCellEditing editing,
			Consumer<Object> written, LockHandler lockHandler, WithCommitMessage commitMessage,
			CellRejections rejections) {
		return new DelegatingColumn<>(column) {
			@Override
			public CellContent renderCell(Object row) {
				CellContent content = super.renderCell(row);
				CellControlFactory factory;
				if (editing.canEdit(row)) {
					factory = context -> {
						FunctionFieldModel model =
							editing.createInPlaceModel(context, row, lockHandler, commitMessage, null);
						// The cell may outlive the object its row is represented by.
						model.setAfterSetValue(() -> written.accept(model.getObject()));
						rejections.follow(name, row, model);
						ReactFormFieldChromeControl cell = createEditControl(context, row, model);
						cell.setInputDiscardable(true);
						holdTypedValue(cell);
						return cell;
					};
				} else {
					rejections.forget(name, row);
					if (editing.value(row) == null || onActivate != null) {
						// The value running a command is displayed as in a table without edit.
						return content;
					}
					// A value the row does not offer to edit is shown by the same control, disabled.
					factory = context -> editing.createControl(context, row, editing.createReadOnlyModel(row));
				}
				return CellContent.withTooltip(new CellContent.Raw(factory), content.tooltip());
			}

			@Override
			public boolean updateCell(Object row, Object display) {
				// Keeps the focus and what is being typed. A cell that is not edited is built again.
				return display instanceof ReactFormFieldChromeControl cell
					&& cell.getFieldModel() instanceof FunctionFieldModel model
					&& model.isEditable()
					&& editing.updateInPlaceModel(model, row);
			}
		};
	}

	/**
	 * Makes the input displayed in the given control send what is typed only when the edit is
	 * finished, also where another control wraps it.
	 *
	 * <p>
	 * Each value a cell edited in place sends is stored at once, so a typing pause must not send a
	 * half-typed one.
	 * </p>
	 */
	private static void holdTypedValue(ReactControl control) {
		if (control instanceof ReactFormFieldControl field) {
			field.setSendValueOnBlur(true);
		}
		for (ReactControl child : control.displayedChildren()) {
			holdTypedValue(child);
		}
	}

	/**
	 * Creates the control an edited cell of this column is entered with: the control the
	 * {@link #editing()} creates for the given row and model, in a
	 * {@link ReactFormFieldChromeControl#setCompact(boolean) compact} field chrome.
	 *
	 * <p>
	 * The chrome keeps the size of the control, so that the row and the column keep theirs, and
	 * shows the error or the warnings of the given model as a marker at the corner of the cell. It
	 * is named by the {@link #label()} of the column, addressed by its {@link #name()}, follows the
	 * model itself, whatever control enters the value, and is shown only while the field is
	 * {@link BoundFieldModel#isVisible() visible}. An input of an attribute with a fallback shows the
	 * inherited value while it is empty, as in a form, see {@link FallbackPlaceholder}.
	 * </p>
	 *
	 * @param context
	 *        The React context the control is created in.
	 * @param row
	 *        The row whose cell is edited.
	 * @param model
	 *        The field model of that cell.
	 */
	public ReactFormFieldChromeControl createEditControl(ReactContext context, Object row, BoundFieldModel model) {
		if (editing instanceof ValueCellEditing) {
			// The control of an attribute follows the attribute of the row, not the type of the column.
			ColumnProviderService.displayCheck(name, type, mismatches).accept(model.getValue());
		}
		ReactControl input = editing.createControl(context, row, model);
		ReactFormFieldChromeControl chrome = new ReactFormFieldChromeControl(context,
			label == null ? null : Resources.getInstance().getString(label), input);
		chrome.setAgentName(name);
		chrome.setCompact(true);
		chrome.setFieldModel(model);
		if (model instanceof AttributeFieldModel attributeModel) {
			FallbackPlaceholder.display(attributeModel, input, chrome);
		}
		Runnable followVisibility = () -> chrome.setVisible(model.isVisible());
		followVisibility.run();
		model.addVisibilityListener(followVisibility);
		chrome.addCleanupAction(() -> model.removeVisibilityListener(followVisibility));
		return chrome;
	}

	/**
	 * The given column with what this descriptor decides over the column its binding built.
	 */
	private <V> Column<Object, V> decorate(Column<Object, V> column) {
		Column<Object, V> result = column;
		CellValueOrder order = valueOrder();
		ColumnAlignment alignment = alignment();
		if (alignment != result.alignment() && (align != null || alignment == ColumnAlignment.END)) {
			// A binding building a column of its own may align it itself; only a declaration or a
			// column of numbers overrules it.
			result = DelegatingColumn.withAlignment(result, alignment);
		}
		if (width > 0) {
			result = DelegatingColumn.withDefaultWidth(result, width);
		}
		if (aggregate != null) {
			Function<List<Object>, Object> function = aggregate;
			Aggregator<Object, V> aggregator = new Aggregator<>() {
				@Override
				public CellContent over(Group<Object> group) {
					return content(function.apply(group.members()));
				}

				@Override
				public Object exportValue(Group<Object> group) {
					return exportedAggregate(function.apply(group.members()));
				}
			};
			result = new DelegatingColumn<>(result) {
				@Override
				public Optional<Aggregator<Object, V>> aggregate() {
					return Optional.of(aggregator);
				}
			};
		}
		if (!sortable) {
			result = DelegatingColumn.notSortable(result);
		} else if (comparator != null) {
			Comparator<Object> declared = comparator;
			// Equal values are equal in whichever order they are stored.
			Comparator<Object> displayed =
				(left, right) -> declared.compare(order.arranged(left), order.arranged(right));
			Sort<V> sort = sort(binding().sort(type.multiple() ? displayed : declared));
			result = new DelegatingColumn<>(result) {
				@Override
				public Optional<Sort<V>> sort() {
					return Optional.of(sort);
				}
			};
		}
		Function<Object, Object> cellValue = binding()::cellValue;
		if (exportsOptionLabel()) {
			result = withLabelExport(result, value -> order.arranged(cellValue.apply(value)),
				ColumnProviderService.displayText(type));
		}
		if (display != null) {
			result = withDisplay(result, value -> order.arranged(cellValue.apply(value)),
				exportsLabel() ? displayLabels() : null);
		}
		if (tooltip != null) {
			result = withTooltip(result, cellValue, tooltip);
		}
		if (cellClass != null) {
			result = withCellClass(result, cellValue, cellClass);
		}
		if (cellRole != null) {
			result = withCellRole(result, cellValue, cellRole);
		}
		if (export.exported()) {
			result = withMaskedExport(result);
		} else {
			result = DelegatingColumn.notExportable(result);
		}
		if (cellExists != null) {
			result = withCellExistence(result, cellExists);
		}
		if (emptyGroupLabel != null) {
			result = DelegatingColumn.withEmptyGroupLabel(result, emptyGroupLabel);
		}
		return header.decorate(result);
	}

	/**
	 * The given column exporting its cell values by the given labels, see
	 * {@link #exportedLabels(Function, Object)}.
	 *
	 * @param cellValue
	 *        The cell value a value of the given column stands for, see
	 *        {@link ColumnBinding#cellValue(Object)}, several values in the order to write them in.
	 * @param labels
	 *        The label of a single value.
	 */
	private static <V> Column<Object, V> withLabelExport(Column<Object, V> column, Function<Object, Object> cellValue,
			Function<Object, String> labels) {
		return new DelegatingColumn<>(column) {
			@Override
			public Object exportValue(Object row) {
				Object value = cellValue.apply(super.value(row));
				return ColumnProviderService.isNoValue(value) ? null : exportedLabels(labels, value);
			}
		};
	}

	/**
	 * What an export is given for a cell holding the given value when it writes the labels of the
	 * values: the label, and for a collection the list of the labels of its values. The renderer of
	 * the export joins them as it joins the values of every other cell holding several.
	 */
	private static Object exportedLabels(Function<Object, String> labels, Object cellValue) {
		if (cellValue instanceof Collection<?> values) {
			return values.stream().map(labels).toList();
		}
		return labels.apply(cellValue);
	}

	/**
	 * The given column exporting the values its cells show a placeholder for as that placeholder, see
	 * {@link ColumnProviderService#maskedValue(Object)}: the renderer of an export writes an object by
	 * its label.
	 */
	private static <V> Column<Object, V> withMaskedExport(Column<Object, V> column) {
		return new DelegatingColumn<>(column) {
			@Override
			public Object exportValue(Object row) {
				return ColumnProviderService.maskedValue(super.exportValue(row));
			}
		};
	}

	/**
	 * The given column showing nothing for a row it has no cell for: no content, no search text, no
	 * class, no color role and no exported value.
	 */
	private static <V> Column<Object, V> withCellExistence(Column<Object, V> column, CellExistence<Object> exists) {
		return new DelegatingColumn<>(column) {
			@Override
			public CellContent renderCell(Object row) {
				return exists.cellExists(row) ? super.renderCell(row) : CellContent.empty();
			}

			@Override
			public String searchText(Object row) {
				return exists.cellExists(row) ? super.searchText(row) : "";
			}

			@Override
			public String cssClass(Object row) {
				return exists.cellExists(row) ? super.cssClass(row) : null;
			}

			@Override
			public ValueColor color(Object row) {
				return exists.cellExists(row) ? super.color(row) : null;
			}

			@Override
			public Object exportValue(Object row) {
				return exists.cellExists(row) ? super.exportValue(row) : null;
			}

			@Override
			public Optional<CellExistence<Object>> existence() {
				return Optional.of(exists);
			}
		};
	}

	/**
	 * The content of a cell showing the given value, as the {@link #display()} shows it where it
	 * displays the value, as the {@link #type()} derives otherwise.
	 */
	private CellContent content(Object cellValue) {
		if (display != null && displays(cellValue)) {
			return displayed(valueOrder().arranged(cellValue));
		}
		ColumnProviderService.displayCheck(name, type, mismatches).accept(cellValue);
		return ColumnProviderService.displayContent(type, cellValue);
	}

	/**
	 * What an export writes for the given aggregate: as for a cell of the column holding that value,
	 * the label where the cells are exported by their labels, the value itself otherwise, and the
	 * placeholder in place of a value the user may not see.
	 */
	private Object exportedAggregate(Object value) {
		if (ColumnProviderService.isNoValue(value)) {
			return null;
		}
		Object arranged = valueOrder().arranged(value);
		if (displays(arranged)) {
			if (exportsLabel()) {
				return exportedLabels(MaskedValues.labels(displayLabels())::getLabel, arranged);
			}
			if (exportsOptionLabel()) {
				return exportedLabels(ColumnProviderService.displayText(type), arranged);
			}
		}
		return ColumnProviderService.maskedValue(arranged);
	}

	/**
	 * The order the cells of this column display several values in: by the labels of a
	 * {@link #display()} that is a {@link LabelProvider}, where the order compares labels.
	 */
	private CellValueOrder valueOrder() {
		return new CellValueOrder(type, display instanceof LabelProvider labels ? labels : null);
	}

	/**
	 * Whether a declared {@link #display()} displays the given cell value: any value but nothing, an
	 * empty collection and a value the user may not read.
	 */
	private static boolean displays(Object cellValue) {
		if (cellValue == null || ColumnProviderService.hasUnreadable(cellValue)) {
			return false;
		}
		return !(cellValue instanceof Collection<?> collection && collection.isEmpty());
	}

	/**
	 * The content of a cell the {@link #display()} shows the given value in.
	 *
	 * <p>
	 * A display need not cope with a value that does not fit the {@link #type()}: where it fails for
	 * such a value, the cell is empty and the failure is {@link #mismatches() reported}, so that one
	 * stray cell does not break the whole table.
	 * </p>
	 */
	private CellContent displayed(Object cellValue) {
		if (!ColumnProviderService.getInstance().isMismatch(type, cellValue)) {
			return new CellContent.Raw((CellControlFactory) context -> displayControl(context, display, cellValue));
		}
		return new CellContent.Raw((CellControlFactory) context -> {
			try {
				return displayControl(context, display, cellValue);
			} catch (ReadDenied ex) {
				return new ReactTextControl(context, MaskedValues.placeholder());
			} catch (RuntimeException ex) {
				mismatches.reportFailure(name, type, cellValue, ex);
				return CellContentReactAdapter.toControl(context, CellContent.empty());
			}
		});
	}

	/**
	 * The control the given display shows the given value with.
	 *
	 * <p>
	 * A collection of values is shown value by value, each by the control the display creates for
	 * it, arranged as the read-only {@link ReactValueListControl} arranges the values of any field
	 * holding several of them. In a table cell, the values stand on one line, separated, and the line
	 * ends with an ellipsis where it does not fit.
	 * </p>
	 *
	 * <p>
	 * An object the current user may not discover (see {@link DiscoverRight#isMasked(Object)}) is not
	 * given to the display, the {@link MaskedValues#placeholder()} is shown in its place.
	 * </p>
	 *
	 * @param context
	 *        The context to create the controls in.
	 * @param display
	 *        The display creating the control of a single value.
	 * @param cellValue
	 *        The value to show, or a collection of values in the order to show them in.
	 */
	public static ReactControl displayControl(ReactContext context, ReactControlProvider display,
			Object cellValue) {
		if (!(cellValue instanceof Collection<?> values)) {
			return valueControl(context, display, cellValue);
		}
		AbstractFieldModel model = new AbstractFieldModel(new ArrayList<>(values));
		model.setEditable(false);
		FieldSpec field = FieldSpec.of(Object.class, null).setMultiple(true);
		return new ReactValueListControl(context, model, field,
			(elementContext, elementField, element) -> valueControl(elementContext, display, element.getValue()));
	}

	/** The control showing a single value, see {@link #displayControl(ReactContext, ReactControlProvider, Object)}. */
	private static ReactControl valueControl(ReactContext context, ReactControlProvider display, Object value) {
		return DiscoverRight.isMasked(value) ? new ReactTextControl(context, MaskedValues.placeholder())
			: display.createControl(context, value);
	}

	/**
	 * The text the free-text search finds a cell holding the given value by, as the given labels
	 * write it: a collection of values as the labels of its values, joined with
	 * {@link ColumnProviderService#VALUE_SEPARATOR} as for any cell holding several values. An
	 * object the current user may not discover is written as the {@link MaskedValues#placeholder()},
	 * as {@link #displayControl(ReactContext, ReactControlProvider, Object)} shows it.
	 */
	private static String labelText(LabelProvider labels, Object cellValue) {
		LabelProvider masked = MaskedValues.labels(labels);
		if (cellValue instanceof Collection<?>) {
			return new CollectionLabelProvider(masked, ColumnProviderService.VALUE_SEPARATOR).getLabel(cellValue);
		}
		return masked.getLabel(cellValue);
	}

	/**
	 * The text a value of this column is written as where the column compares its values as text:
	 * what a {@link ColumnProviderService#isLabelColumn(ColumnType) label column} sorts its values
	 * by when it declares no {@link #comparator()}, and what its text filter matches against.
	 *
	 * <p>
	 * In a label column with a {@link #display()} that is a {@link LabelProvider}, a value the
	 * display {@link #displays(Object) displays} is written as the display labels it, so that the
	 * column sorts and filters by what it shows; a collection of values by the labels of its values,
	 * joined as for any cell holding several values. Every other value is written as the
	 * {@link #type()} of the values derives, see {@link ColumnProviderService#displayText(ColumnType)}.
	 * </p>
	 *
	 * <p>
	 * It is given the cell values themselves, also {@code null} and the
	 * {@link ColumnProviderService#UNREADABLE} marker.
	 * </p>
	 */
	public Function<Object, String> text() {
		Function<Object, String> typeText = ColumnProviderService.displayText(type);
		LabelProvider labels = displayLabels();
		if (labels == null) {
			return typeText;
		}
		CellValueOrder order = valueOrder();
		return cellValue -> displays(cellValue) ? labelText(labels, order.arranged(cellValue))
			: typeText.apply(cellValue);
	}

	/**
	 * The {@link #display()} as the labels of the values of a
	 * {@link ColumnProviderService#isLabelColumn(ColumnType) label column}, {@code null} for a
	 * column that is no label column or whose display computes no labels.
	 */
	private LabelProvider displayLabels() {
		if (display instanceof LabelProvider labels && ColumnProviderService.getInstance().isLabelColumn(type)) {
			return labels;
		}
		return null;
	}

	/**
	 * Whether an export writes the labels the {@link #display()} shows the values with, rather than
	 * the values: in a {@link ColumnProviderService#isLabelColumn(ColumnType) label column} whose
	 * display computes labels, and whose {@link #export()} configures no renderer of its own.
	 */
	private boolean exportsLabel() {
		return export.renderer() == null && displayLabels() != null;
	}

	/**
	 * Whether an export writes the labels the options of the attribute state for its values (see
	 * {@link AttributeOptions#labelsFor(TLStructuredTypePart)}), as the cells show them, rather than
	 * the values: where the {@link #export()} configures no renderer of its own.
	 */
	private boolean exportsOptionLabel() {
		return export.renderer() == null && AttributeOptions.labelsFor(type.part()) != null;
	}

	/**
	 * The given column displaying its values through the {@link #display()}.
	 *
	 * <p>
	 * A data cell and the header row of a group show their cell value as the display does, where it
	 * {@link #displays(Object) displays} the value, and as the given column does otherwise; a
	 * collection of values value by value. A display that is a {@link LabelProvider} is what the
	 * free-text search reads a cell by, so that the search finds what the cell shows.
	 * </p>
	 *
	 * <p>
	 * A value that does not fit the {@link #type()} is no value of the given column. A data cell
	 * reads it from the row and gives it to the display, everything else sees an empty cell.
	 * </p>
	 *
	 * @param cellValue
	 *        The cell value a value of the given column stands for, see
	 *        {@link ColumnBinding#cellValue(Object)}, several values in the order to show them in.
	 * @param exportLabels
	 *        The labels an export writes a displayed value as, several values one by one (see
	 *        {@link #exportedLabels(Function, Object)}), {@code null} for an export writing the value
	 *        of the given column.
	 */
	private <V> Column<Object, V> withDisplay(Column<Object, V> column, Function<Object, Object> cellValue,
			LabelProvider exportLabels) {
		boolean typed = ColumnProviderService.getInstance().isTyped(type);
		return new DelegatingColumn<>(column) {
			@Override
			public CellContent renderCell(Object row) {
				Object value = cellValue.apply(super.value(row));
				if (value == null && typed) {
					value = mismatchingValue(row);
				}
				if (displays(value)) {
					return displayed(value);
				}
				return super.renderCell(row);
			}

			@Override
			public CellRenderer<V> renderer() {
				CellRenderer<V> inner = super.renderer();
				return groupValue -> {
					Object value = cellValue.apply(groupValue);
					return displays(value) ? displayed(value) : inner.render(groupValue);
				};
			}

			@Override
			public String searchText(Object row) {
				if (display instanceof LabelProvider labels) {
					Object value = cellValue.apply(super.value(row));
					if (displays(value)) {
						return labelText(labels, value);
					}
				}
				return super.searchText(row);
			}

			@Override
			public Object exportValue(Object row) {
				if (exportLabels != null) {
					Object value = cellValue.apply(super.value(row));
					if (displays(value)) {
						return exportedLabels(MaskedValues.labels(exportLabels)::getLabel, value);
					}
				}
				return super.exportValue(row);
			}
		};
	}

	/**
	 * The value computed for the given row, if it does not fit the {@link #type()}, {@code null}
	 * otherwise.
	 */
	private Object mismatchingValue(Object row) {
		Object computed = value.apply(row);
		return ColumnProviderService.getInstance().isMismatch(type, computed) ? computed : null;
	}

	/**
	 * The given column with the given tooltip on its cells.
	 *
	 * <p>
	 * A data cell gets the tooltip computed from its row and its value; a value rendered without a
	 * row - the value of a group in the header row of the group - the one computed from no row and
	 * that value. A cell the user may not read has no tooltip.
	 * </p>
	 *
	 * @param cellValue
	 *        The cell value a value of the given column stands for, see
	 *        {@link ColumnBinding#cellValue(Object)}.
	 */
	private static <V> Column<Object, V> withTooltip(Column<Object, V> column, Function<Object, Object> cellValue,
			BiFunction<Object, Object, String> tooltip) {
		return new DelegatingColumn<>(column) {
			@Override
			public CellContent renderCell(Object row) {
				Object value = cellValue.apply(super.value(row));
				CellContent content = super.renderCell(row);
				if (value == ColumnProviderService.UNREADABLE) {
					return content;
				}
				return CellContent.withTooltip(content, tooltip.apply(row, value));
			}

			@Override
			public CellRenderer<V> renderer() {
				CellRenderer<V> inner = super.renderer();
				return groupValue -> CellContent.withTooltip(inner.render(groupValue),
					tooltip.apply(null, cellValue.apply(groupValue)));
			}
		};
	}

	/**
	 * The given column with the given CSS class on its data cells.
	 *
	 * <p>
	 * A data cell gets the class computed from its row and its value, in addition to the class the
	 * given column puts on it. A cell the user may not read gets no class of its own.
	 * </p>
	 *
	 * @param cellValue
	 *        The cell value a value of the given column stands for, see
	 *        {@link ColumnBinding#cellValue(Object)}.
	 */
	private static <V> Column<Object, V> withCellClass(Column<Object, V> column, Function<Object, Object> cellValue,
			BiFunction<Object, Object, String> cellClass) {
		return new DelegatingColumn<>(column) {
			@Override
			public String cssClass(Object row) {
				String inner = super.cssClass(row);
				Object value = cellValue.apply(super.value(row));
				if (value == ColumnProviderService.UNREADABLE) {
					return inner;
				}
				String own = cellClass.apply(row, value);
				if (StringServices.isEmpty(own)) {
					return inner;
				}
				return StringServices.isEmpty(inner) ? own : inner + " " + own;
			}
		};
	}

	/**
	 * The given column with the given color role on its data cells.
	 *
	 * <p>
	 * A data cell gets the role computed from its row and its value, the role the given column
	 * gives it where it computes none. A cell the user may not read gets no role of its own.
	 * </p>
	 *
	 * @param cellValue
	 *        The cell value a value of the given column stands for, see
	 *        {@link ColumnBinding#cellValue(Object)}.
	 */
	private static <V> Column<Object, V> withCellRole(Column<Object, V> column, Function<Object, Object> cellValue,
			BiFunction<Object, Object, ValueColor> cellRole) {
		return new DelegatingColumn<>(column) {
			@Override
			public ValueColor color(Object row) {
				Object value = cellValue.apply(super.value(row));
				if (value == ColumnProviderService.UNREADABLE) {
					return super.color(row);
				}
				ValueColor own = cellRole.apply(row, value);
				return own != null ? own : super.color(row);
			}
		};
	}

	/**
	 * The renderer writing a value of this column into a cell of an Excel export, {@code null} for
	 * the default.
	 *
	 * <p>
	 * A column exporting the labels its {@link #display()} or its type shows its values with writes
	 * them as texts, by the default renderer, which also joins the labels of a cell holding several
	 * values: see the {@link #display()} for when it does, and
	 * {@link AttributeOptions#labelsFor(TLStructuredTypePart)} for the labels of the type.
	 * </p>
	 *
	 * @see ColumnExport#rendererFor(ColumnType)
	 */
	public ExcelCellRenderer exportRenderer() {
		if (exportsLabel() || exportsOptionLabel()) {
			return null;
		}
		return export.rendererFor(type);
	}

	/**
	 * The order of collections of values by the given order of their elements: element by element,
	 * the first differing element deciding, an empty element after every other one, and a
	 * collection that starts with all elements of a longer one before it.
	 *
	 * <p>
	 * A value that is no collection is ordered as a collection holding only that value. An element
	 * holding the {@link ColumnProviderService#UNREADABLE} marker is ordered after every other
	 * element but an empty one, see {@link ColumnProviderService#cellOrder(Comparator)}. A
	 * collection without elements is no value the order is applied to: it shows nothing, and the
	 * column's sort places it after every value.
	 * </p>
	 *
	 * @param elementOrder
	 *        The ascending order of the elements, never passed {@code null} or the
	 *        {@link ColumnProviderService#UNREADABLE} marker.
	 */
	public static Comparator<Object> elementwise(Comparator<Object> elementOrder) {
		Comparator<Object> elements = ColumnProviderService.cellOrder(elementOrder);
		return (value1, value2) -> {
			Iterator<?> it1 = elements(value1).iterator();
			Iterator<?> it2 = elements(value2).iterator();
			while (it1.hasNext() && it2.hasNext()) {
				int result = elements.compare(it1.next(), it2.next());
				if (result != 0) {
					return result;
				}
			}
			return Boolean.compare(it1.hasNext(), it2.hasNext());
		};
	}

	/** The elements of a value ordered {@link #elementwise(Comparator) element by element}. */
	private static Collection<?> elements(Object value) {
		return value instanceof Collection<?> collection ? collection : List.of(value);
	}

	/**
	 * The given sort capability as one of a column of the given value type.
	 *
	 * @implNote The cast is safe since the sort is the one {@link ColumnBinding#sort(Comparator)}
	 *           derives for the values of the very column the binding built.
	 */
	@SuppressWarnings("unchecked")
	private static <V> Sort<V> sort(Sort<?> sort) {
		return (Sort<V>) sort;
	}

}
