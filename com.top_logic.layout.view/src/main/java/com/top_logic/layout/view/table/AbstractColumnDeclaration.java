/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.NullDefault;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.impl.NonNegative;
import com.top_logic.basic.exception.I18NException;
import com.top_logic.basic.html.SafeHTML;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.controlprovider.ReactControlProvider;
import com.top_logic.layout.view.HtmlValues;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.channel.ChannelCondition;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.InputFunction;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.AnnotationCssClassProvider;
import com.top_logic.mig.html.HTMLUtil;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.AnnotatedConfig;
import com.top_logic.model.annotate.AnnotationContainer;
import com.top_logic.model.annotate.AnnotationLookup;
import com.top_logic.model.annotate.TLAttributeAnnotation;
import com.top_logic.model.annotate.ui.AnnotationValueColorProvider;
import com.top_logic.model.annotate.ui.TLColor;
import com.top_logic.model.annotate.ui.TLCssClass;
import com.top_logic.model.annotate.ui.ToCssClass;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.table.CellExistence;
import com.top_logic.table.ColumnAlignment;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.SortColumn;
import com.top_logic.table.SortDirection;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Base of the {@link ColumnDeclaration}s that describe a single column, with the properties every
 * such column has: its label, its filter, its width, whether it can be edited, whether it sorts at
 * all, the order it sorts the table in, the order of its values, what it aggregates over a group of
 * rows, how its cells display their values, and the display annotations it states over the ones of
 * its values' attribute or type.
 *
 * <p>
 * A subclass says what the column is named and what its cells hold; everything the table does with
 * those values is described here and reaches the column through the descriptor this class builds.
 * </p>
 */
public abstract class AbstractColumnDeclaration implements ColumnDeclaration {

	/**
	 * Configuration of an {@link AbstractColumnDeclaration}.
	 *
	 * @param <I>
	 *        The declaration this configuration describes.
	 */
	public interface Config<I extends AbstractColumnDeclaration>
			extends ColumnDeclaration.Config<I>, ColumnExportConfig, AnnotatedConfig<TLAttributeAnnotation>,
			CellCommandConfig, ExistsIfConfig {

		/**
		 * Name of the variable holding the member rows of a group in the {@link #getAggregate()
		 * aggregate}.
		 */
		String MEMBERS_VARIABLE = "members";

		/**
		 * Name of the variable holding the first of the values the {@link #getComparator()
		 * comparator} compares.
		 */
		String LEFT_VARIABLE = "left";

		/**
		 * Name of the variable holding the second of the values the {@link #getComparator()
		 * comparator} compares.
		 */
		String RIGHT_VARIABLE = "right";

		/** Configuration name for {@link #getLabel()}. */
		String LABEL = "label";

		/**
		 * The display annotations of the column, taking precedence over the ones of the attribute
		 * or type holding its values, e.g. a {@link com.top_logic.layout.view.form.TLAttributeView}
		 * naming the view a cell of the column opens.
		 *
		 * <p>
		 * The annotations are parts of the column in the view designer, so that a view an
		 * annotation names is reached from the column.
		 * </p>
		 */
		@Override
		@TreeProperty
		Collection<TLAttributeAnnotation> getAnnotations();

		/** Configuration name for {@link #getFilter()}. */
		String FILTER = "filter";

		/** Configuration name for {@link #getReadonly()}. */
		String READONLY = "readonly";

		/** Configuration name for {@link #getCanUpdate()}. */
		String CAN_UPDATE = "can-update";

		/** Configuration name for {@link #getSort()}. */
		String SORT = "sort";

		/** Configuration name for {@link #getWidth()}. */
		String WIDTH = "width";

		/** Configuration name for {@link #getAggregate()}. */
		String AGGREGATE = "aggregate";

		/** Configuration name for {@link #getVisible()}. */
		String VISIBLE = "visible";

		/** Configuration name for {@link #isHiddenWhenCompact()}. */
		String HIDE_WHEN_COMPACT = "hide-when-compact";

		/** Configuration name for {@link #getComparator()}. */
		String COMPARATOR = "comparator";

		/** Configuration name for {@link #getTooltip()}. */
		String TOOLTIP = "tooltip";

		/** Configuration name for {@link #getAlign()}. */
		String ALIGN = "align";

		/** Configuration name for {@link #getCellClass()}. */
		String CELL_CLASS = "cell-class";

		/** Configuration name for {@link #getCellRole()}. */
		String CELL_ROLE = "cell-role";

		/** Configuration name for {@link #getHeaderRole()}. */
		String HEADER_ROLE = "header-role";

		/** Configuration name for {@link #getHeaderClass()}. */
		String HEADER_CLASS = "header-class";

		/** Configuration name for {@link #getDisplay()}. */
		String DISPLAY = "display";

		/** Configuration name for {@link #getSortable()}. */
		String SORTABLE = "sortable";

		/** Configuration name for {@link #getEmptyGroupLabel()}. */
		String EMPTY_GROUP_LABEL = "empty-group-label";

		/**
		 * The column header label, or unset to keep the label the column derives - the label of the
		 * attribute it shows, and the column's name where no attribute says it.
		 */
		@Name(LABEL)
		ResKey getLabel();

		/**
		 * What the header row of a group shows when the table is grouped by this column and the
		 * rows of the group have no value in it.
		 *
		 * <p>
		 * Unset, the group is labeled with the neutral "(empty)". Set it where the missing value
		 * means something to the user, e.g. "Not assigned" for a column of persons responsible.
		 * </p>
		 */
		@Name(EMPTY_GROUP_LABEL)
		ResKey getEmptyGroupLabel();

		/**
		 * An application-defined filter for this column, overriding the type-derived default. The
		 * filter matches against the cell's display text.
		 */
		@Name(FILTER)
		PolymorphicConfiguration<? extends ColumnFilter<?>> getFilter();

		/**
		 * Whether this column stays read-only while the rows of the table are edited.
		 */
		@Name(READONLY)
		boolean getReadonly();

		/**
		 * Whether the cell of a row can be edited: an expression over the row yielding whether the
		 * cell offers the edit.
		 *
		 * <p>
		 * The expression sees the row as the variable {@value RowAsConfig#DEFAULT_ROW_AS}, or by the
		 * name the table gives it with {@value RowAsConfig#ROW_AS}, and the values of the inputs of
		 * the column, of the table for a column without inputs of its own. A row the expression
		 * refuses shows its cell read-only.
		 * </p>
		 *
		 * <p>
		 * The condition only restricts the edit: a cell the column does not edit on a row anyway is
		 * not edited, whatever the condition says - an attribute the model or the access rights of
		 * the user do not let be changed on the row, a computed column without an
		 * <code>update</code>, a column that is {@link #getReadonly() read-only}. Unset (the
		 * default), every cell the column can edit is edited.
		 * </p>
		 */
		@Name(CAN_UPDATE)
		@Nullable
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		PolymorphicConfiguration<? extends ItemFunction> getCanUpdate();

		/**
		 * The direction this column is sorted in when the table is first shown, or unset to leave
		 * it unsorted.
		 *
		 * <p>
		 * Sorting by several columns is expressed by setting this on more than one of them; the
		 * declaration order decides which one sorts first. The default only applies until the user
		 * sorts the table themselves, from then on their own order is remembered.
		 * </p>
		 *
		 * <p>
		 * The rows are sorted in the order of the {@link #getComparator() comparator}. A column that
		 * is not {@link #getSortable() sortable} has no direction.
		 * </p>
		 */
		@Name(SORT)
		@Nullable
		@NullDefault
		SortDirection getSort();

		/**
		 * The column's default display width in pixels.
		 *
		 * <p>
		 * This is the width the user sees until they resize the column themselves; from then on
		 * their own width is remembered. {@code 0} - the default - keeps the width the column's
		 * type derives.
		 * </p>
		 */
		@Name(WIDTH)
		@Constraint(NonNegative.class)
		int getWidth();

		/**
		 * What this column shows for a group of rows: an expression over the member rows of the
		 * group, whose result is displayed in the group's header row.
		 *
		 * <p>
		 * The expression sees the list of the rows in the group as the variable
		 * {@value #MEMBERS_VARIABLE} and yields one value of the kind the column holds - the sum of
		 * a number column, the earliest of a date column - which is then displayed exactly as a cell
		 * of that column is. It sees the values of the inputs of the column as well, of the table
		 * for a column without inputs of its own. Unset (the default) leaves the column's group cell
		 * empty.
		 * </p>
		 */
		@Name(AGGREGATE)
		@Supplies(MEMBERS_VARIABLE)
		PolymorphicConfiguration<? extends ItemFunction> getAggregate();

		/**
		 * Whether the column is shown from the start.
		 *
		 * <p>
		 * {@code false} offers the column in the column selection only: the table starts out
		 * without it, and the user shows it by selecting it there. A user's own arrangement of the
		 * table takes precedence over this setting.
		 * </p>
		 *
		 * <p>
		 * Whether the column exists for the table at all is a matter of the condition
		 * {@value ExistsIfConfig#EXISTS_IF}: a column that does not exist is not offered either.
		 * </p>
		 */
		@Name(VISIBLE)
		@BooleanDefault(true)
		boolean getVisible();

		/**
		 * Whether the table leaves the column out while the window is compact, on a phone.
		 *
		 * <p>
		 * A table whose columns do not fit a phone would scroll sideways, and a column the reader
		 * needs could end up out of sight. Marking the columns a phone can do without lets the
		 * table show the ones it cannot do without instead.
		 * </p>
		 *
		 * <p>
		 * The column comes back as soon as the window is wide enough again. The user's own
		 * arrangement of the table - the columns displayed, their order, the frozen columns - stays
		 * as it is; the column only takes no room while the window is compact.
		 * </p>
		 */
		@Name(HIDE_WHEN_COMPACT)
		boolean isHiddenWhenCompact();

		/**
		 * The order of this column's values: an expression comparing two cell values, by which the
		 * column sorts the rows and orders the groups it forms.
		 *
		 * <p>
		 * The expression sees the two values of the column as the variables
		 * {@value #LEFT_VARIABLE} and {@value #RIGHT_VARIABLE} and yields a negative number, zero,
		 * or a positive number, as the first value comes before, together with, or after the second
		 * one - the result of TL-Script's <code>compare</code> function. An order by a key of the
		 * values is written
		 * <code>compare($left.get(`m:Page#position`), $right.get(`m:Page#position`))</code>. It
		 * sees the values of the inputs of the column as well, of the table for a column without
		 * inputs of its own. The values are never empty; rows without a value are ordered apart
		 * from them, a group without a value comes last. Unset (the default) keeps the order derived
		 * from the type of the column's values.
		 * </p>
		 *
		 * <p>
		 * The comparator decides the order the {@link #getSort() sort direction} applies to. A
		 * column that is not {@link #getSortable() sortable} has no comparator.
		 * </p>
		 */
		@Name(COMPARATOR)
		@Supplies(LEFT_VARIABLE)
		@Supplies(RIGHT_VARIABLE)
		PolymorphicConfiguration<? extends ValueComparator> getComparator();

		/**
		 * The tooltip of a cell of the column: an expression computing what the user reads when
		 * pointing at the cell.
		 *
		 * <p>
		 * The expression sees the row as the variable {@value RowAsConfig#DEFAULT_ROW_AS}, or by the
		 * name the table gives it with {@value RowAsConfig#ROW_AS}, and the value of the cell as the
		 * variable {@value ValueAsConfig#DEFAULT_VALUE_AS}, or by the name given with
		 * {@value ValueAsConfig#VALUE_AS}. In the header row of a group formed by the column, it is
		 * evaluated for the value of the group, without a row. It sees the values of the inputs of
		 * the column as well, of the table for a column without inputs of its own. It yields a text
		 * or an internationalized text, written as <code>#('Text'@en, 'Text'@de)</code>; nothing at
		 * all leaves the cell without a tooltip. Unset (the default), a cell offers its own text
		 * where it does not fit.
		 * </p>
		 */
		@Name(TOOLTIP)
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		@Supplies(value = ValueAsConfig.DEFAULT_VALUE_AS, renamedBy = ValueAsConfig.VALUE_AS)
		PolymorphicConfiguration<? extends CellFunction> getTooltip();

		/**
		 * The CSS class of a cell of the column: an expression computing the class from the row and
		 * the value of the cell.
		 *
		 * <p>
		 * The expression sees the row as the variable {@value RowAsConfig#DEFAULT_ROW_AS}, or by the
		 * name the table gives it with {@value RowAsConfig#ROW_AS}, and the value of the cell as the
		 * variable {@value ValueAsConfig#DEFAULT_VALUE_AS}, or by the name given with
		 * {@value ValueAsConfig#VALUE_AS}. It sees the values of the inputs of the column as well,
		 * of the table for a column without inputs of its own.
		 * </p>
		 *
		 * <p>
		 * The result is put on the cell: nothing or an empty string gives the cell no class, a list
		 * gives it all of its members as classes, any other value its text. The class is a hook for
		 * the application's own stylesheet; a cell is tinted by the color role its
		 * {@link #getCellRole() cell role} computes.
		 * </p>
		 *
		 * <p>
		 * The class follows the cell: it is computed whenever the cell is built. A cell the user may
		 * not read and the header row of a group get no class. Unset (the default) leaves the cells
		 * without a class of their own.
		 * </p>
		 *
		 * <p>
		 * The class comes on top of the one the model annotates to the attribute of the column, see
		 * {@link TLCssClass}: a cell carries both.
		 * </p>
		 *
		 * <p>
		 * The script is evaluated with the rights of the user, like the value it styles: a class computed
		 * from data the user may not read would reveal that data. Where the script reads such a value,
		 * the cell gets no class.
		 * </p>
		 */
		@Name(CELL_CLASS)
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		@Supplies(value = ValueAsConfig.DEFAULT_VALUE_AS, renamedBy = ValueAsConfig.VALUE_AS)
		PolymorphicConfiguration<? extends CellFunction> getCellClass();

		/**
		 * The color role of a cell of the column: an expression computing the role the cell is
		 * tinted in from the row and the value of the cell.
		 *
		 * <p>
		 * The expression sees the same variables as the {@link #getCellClass() cell class}: the row
		 * as {@value RowAsConfig#DEFAULT_ROW_AS} (or by the name given with
		 * {@value RowAsConfig#ROW_AS}), the value of the cell as
		 * {@value ValueAsConfig#DEFAULT_VALUE_AS} (or by the name given with
		 * {@value ValueAsConfig#VALUE_AS}), and the values of the inputs of the column, of the
		 * table for a column without inputs of its own.
		 * </p>
		 *
		 * <p>
		 * The result is the name of a role: <code>error</code>, <code>warning</code>,
		 * <code>success</code> and <code>info</code> mark a state, <code>brand</code> sets a value
		 * apart, <code>neutral</code> names the role without a tint, and <code>category-1</code> to
		 * <code>category-8</code> tell values apart whose meaning the application defines. A
		 * classifier of an enumeration names the role its <code>&lt;color role="..."/&gt;</code>
		 * annotation names. Nothing, an empty text and a classifier without a role leave the cell
		 * without a role, a text naming no role is an error. The
		 * design system decides how a role looks in each theme. A cell with a role of its own is
		 * drawn in it, also within a row of another {@link RowRoleConfig#getRowRole() row role}.
		 * </p>
		 *
		 * <p>
		 * The role follows the cell: it is computed whenever the cell is built. A cell the user may
		 * not read and the header row of a group get no role. Unset (the default) leaves the cells
		 * without a role of their own. The {@link #getCellClass() cell class} next to it is the hook
		 * for the application's own stylesheet.
		 * </p>
		 *
		 * <p>
		 * Example marking the overdue dates of a column:
		 * </p>
		 *
		 * <pre>
		 * $value != null &amp;&amp; $value &lt; today() ? "error" : null
		 * </pre>
		 *
		 * <p>
		 * The script is evaluated with the rights of the user, like the value it styles: a role computed
		 * from data the user may not read would reveal that data. Where the script reads such a value,
		 * the cell gets no role.
		 * </p>
		 */
		@Name(CELL_ROLE)
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		@Supplies(value = ValueAsConfig.DEFAULT_VALUE_AS, renamedBy = ValueAsConfig.VALUE_AS)
		PolymorphicConfiguration<? extends CellFunction> getCellRole();

		/**
		 * The color role of the heading of the column: an expression computing the role the heading
		 * is tinted in.
		 *
		 * <p>
		 * The expression sees the values of the inputs of the column, of the table for a column
		 * without inputs of its own; it sees no row, the heading belongs to the whole column. The
		 * result names a role as the one of the {@link #getCellRole() cell role} does: a role name
		 * such as <code>warning</code> or <code>category-3</code>, or a classifier of an enumeration
		 * whose <code>&lt;color role="..."/&gt;</code> annotation names it. Nothing, an empty text
		 * and a classifier without a role leave the heading without a role, a text naming no role
		 * is an error.
		 * </p>
		 *
		 * <p>
		 * The role is put on the heading only, the data cells do not carry it. It follows the
		 * inputs: when one of them takes a new value, the heading is drawn in the role computed
		 * anew, without the table being built again. Unset (the default) leaves the heading without
		 * a role. The {@link #getHeaderClass() header class} next to it is the hook for the
		 * application's own stylesheet.
		 * </p>
		 *
		 * <p>
		 * Example tinting the heading of a column in the role of the classifier the input
		 * <code>phase</code> holds:
		 * </p>
		 *
		 * <pre>
		 * &lt;column attribute="effort" header-role="$phase"/&gt;
		 * </pre>
		 */
		@Name(HEADER_ROLE)
		PolymorphicConfiguration<? extends InputFunction> getHeaderRole();

		/**
		 * The CSS class of the heading of the column: an expression computing the class the
		 * heading carries.
		 *
		 * <p>
		 * The expression sees the variables of the {@link #getHeaderRole() header role}. The result
		 * is put on the heading as the one of the {@link #getCellClass() cell class} is put on a
		 * cell: nothing or an empty string gives the heading no class, a list all of its members as
		 * classes, any other value its text.
		 * </p>
		 *
		 * <p>
		 * The class is put on the heading only, the data cells do not carry it; it is the hook for
		 * the application's own stylesheet. It follows the inputs as the
		 * {@link #getHeaderRole() header role} does. Unset (the default) leaves the heading without
		 * a class of its own.
		 * </p>
		 */
		@Name(HEADER_CLASS)
		PolymorphicConfiguration<? extends InputFunction> getHeaderClass();

		/**
		 * How a cell of the column displays its value, in place of the display the type of the
		 * values derives.
		 *
		 * <p>
		 * The display is given the value of the cell and creates the control showing it - the same
		 * displays a <code>&lt;tree&gt;</code> shows its nodes with. It shows a value only: an empty
		 * cell, a cell the user may not read and a cell being edited keep the display of the type.
		 * The header row of a group formed by the column and the result of its
		 * {@link #getAggregate() aggregate} show their value through it as well. A display that
		 * computes a label for the value is also what the search of the table finds the cell by.
		 * Unset (the default), the cells show their values as the type of the values derives.
		 * </p>
		 *
		 * <p>
		 * The display is also given a value that is not of the type of the column. The rest of the
		 * column treats such a value as empty, and a warning in the log names the column.
		 * </p>
		 *
		 * <p>
		 * Example showing a device by its icon and a label of its own, computed with
		 * {@link com.top_logic.layout.view.element.ResourceDisplayByExpression}:
		 * </p>
		 *
		 * <pre>
		 * &lt;computed-column name="device" value="$row"&gt;
		 *     &lt;display class="com.top_logic.layout.view.element.ResourceDisplayByExpression"
		 *         label="$value.get(`my:Device#name`) + ' (' + $value.get(`my:Device#address`) + ')'"
		 *     /&gt;
		 * &lt;/computed-column&gt;
		 * </pre>
		 */
		@Name(DISPLAY)
		PolymorphicConfiguration<? extends ReactControlProvider> getDisplay();

		/**
		 * Whether the table can be sorted by this column.
		 *
		 * <p>
		 * {@code false} offers no sorting by the column, and a table grouped by it keeps its groups
		 * in the order of the rows the table is given, whatever the table is sorted by; a sort
		 * orders the rows within each group. Such a column has neither a {@link #getSort() sort direction} nor a
		 * {@link #getComparator() comparator}.
		 * </p>
		 */
		@Name(SORTABLE)
		@BooleanDefault(true)
		boolean getSortable();

		/**
		 * The side of its cells the column puts its content on.
		 *
		 * <p>
		 * Unset (the default), a column of numbers ends at the end of its cells, so that their
		 * digits line up, and every other column starts at the beginning. Set it where that is not
		 * what the column's values call for - a column computed by a script that yields a number,
		 * or a number that is an identifier and reads like text.
		 * </p>
		 */
		@Name(ALIGN)
		@Nullable
		@NullDefault
		ColumnAlignment getAlign();

	}

	private final ResKey _label;

	private final ResKey _emptyGroupLabel;

	private final ColumnBinding _binding;

	private final boolean _readonly;

	/** The compiled {@link Config#getCanUpdate() edit condition}, {@code null} for none. */
	private final ItemFunction _canUpdate;

	private final SortDirection _sort;

	private final int _width;

	private final ItemFunction _aggregate;

	private final ValueComparator _comparator;

	private final CellFunction _tooltip;

	private final ColumnAlignment _align;
	private final CellFunction _cellClass;

	private final CellFunction _cellRole;

	/** The compiled {@link Config#getHeaderRole() header role}, {@code null} for none. */
	private final InputFunction _headerRole;

	/** The compiled {@link Config#getHeaderClass() header class}, {@code null} for none. */
	private final InputFunction _headerClass;

	/**
	 * The inputs whose values the {@link #_headerRole} and the {@link #_headerClass} see, empty
	 * without either.
	 */
	private final List<InputRef> _headerInputs;

	/** The configured {@link Config#getDisplay() display}, {@code null} for the type-derived one. */
	private final ReactControlProvider _display;

	/**
	 * The inputs whose values the {@link #_canUpdate}, the {@link #_aggregate}, the
	 * {@link #_comparator}, the {@link #_tooltip}, the {@link #_cellClass} and the
	 * {@link #_cellRole} see, empty for a declaration setting none of them.
	 */
	private final List<InputRef> _scriptInputs;

	/** The compiled {@link Config#getExistsIf() existence condition}, {@code null} for none. */
	private final InputFunction _existsIf;

	/** The inputs whose values the {@link #_existsIf} sees, empty without one. */
	private final List<InputRef> _existsInputs;

	private final boolean _hiddenByDefault;

	/** See {@link Config#isHiddenWhenCompact()}. */
	private final boolean _hiddenWhenCompact;

	private final boolean _sortable;

	private final ColumnExport _export;

	/** The compiled {@link Config#getOnActivate() command of the cells}, {@code null} for none. */
	private final CellCommand _onActivate;

	/** The display annotations the declaration states, {@code null} where it states none. */
	private final AnnotationLookup _annotations;

	/** Reports the values not fitting their type, {@code null} for a column no configuration declares. */
	private final ValueMismatches _mismatches;

	/**
	 * Creates an {@link AbstractColumnDeclaration} from configuration.
	 *
	 * @param context
	 *        The context instantiating a configured filter, and reporting its problems.
	 * @param config
	 *        What the declared column looks like and what it can do.
	 */
	protected AbstractColumnDeclaration(InstantiationContext context, Config<?> config) {
		_label = config.getLabel();
		_emptyGroupLabel = config.getEmptyGroupLabel();
		_binding = binding(context, config.getFilter());
		_readonly = config.getReadonly();
		_canUpdate = context.getInstance(config.getCanUpdate());
		_sort = config.getSort();
		_width = config.getWidth();
		_aggregate = context.getInstance(config.getAggregate());
		_comparator = context.getInstance(config.getComparator());
		_tooltip = context.getInstance(config.getTooltip());
		_align = config.getAlign();
		_cellClass = context.getInstance(config.getCellClass());
		_cellRole = context.getInstance(config.getCellRole());
		_display = context.getInstance(config.getDisplay());
		boolean scripted = _canUpdate != null || _aggregate != null || _comparator != null || _tooltip != null
			|| _cellClass != null || _cellRole != null;
		_scriptInputs =
			scripted ? InputScript.inputs(config, config.descriptor().getProperty(Config.AGGREGATE)) : List.of();
		_existsIf = context.getInstance(config.getExistsIf());
		_existsInputs = _existsIf != null
			? InputScript.inputs(config, config.descriptor().getProperty(Config.EXISTS_IF)) : List.of();
		_headerRole = context.getInstance(config.getHeaderRole());
		_headerClass = context.getInstance(config.getHeaderClass());
		_headerInputs = _headerRole != null || _headerClass != null
			? InputScript.inputs(config, config.descriptor().getProperty(Config.HEADER_ROLE)) : List.of();
		_hiddenByDefault = !config.getVisible();
		_hiddenWhenCompact = config.isHiddenWhenCompact();
		_sortable = config.getSortable();
		_export = ColumnExport.of(context, config);
		_annotations = config.getAnnotations().isEmpty() ? null : config;
		_mismatches = ValueMismatches.of(config);
		_onActivate = CellCommand.compile(context, config);

		if (!_sortable && (_sort != null || _comparator != null)) {
			context.error("A column that is not '" + Config.SORTABLE + "' has neither a '" + Config.SORT
				+ "' direction nor a '" + Config.COMPARATOR + "': column at " + config.location() + ".");
		}
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The channels the declared filter reads, and the inputs of the column - of the table, for a
	 * column without inputs of its own - where the column computes its
	 * {@link Config#getCanUpdate() edit condition}, its {@link Config#getAggregate() aggregate}, its
	 * {@link Config#getComparator() order}, its {@link Config#getTooltip() tooltips}, its
	 * {@link Config#getCellClass() cell classes} or its {@link Config#getCellRole() cell roles} with a
	 * script: the script sees their values, so the
	 * cells follow them. Likewise the inputs its {@link Config#getExistsIf() existence condition}
	 * and its {@link Config#getHeaderRole() header role} and {@link Config#getHeaderClass() header
	 * class} see.
	 * </p>
	 */
	@Override
	public List<InputRef> inputs() {
		return union(_scriptInputs, _binding.inputs(), _existsInputs, _headerInputs);
	}

	/**
	 * The given lists of inputs joined, each input once, in the order of their first occurrence.
	 */
	@SafeVarargs
	protected static List<InputRef> union(List<InputRef>... inputs) {
		Set<InputRef> result = new LinkedHashSet<>();
		for (List<InputRef> list : inputs) {
			result.addAll(list);
		}
		return new ArrayList<>(result);
	}

	/**
	 * Creates the plain {@link AbstractColumnDeclaration} a table derives for a column no
	 * declaration of its own describes: the type-derived display, the label and width the column
	 * brings itself, no sorting, the type-derived order and no aggregate. Its cells are edited as
	 * far as its kind offers.
	 *
	 * @param hiddenByDefault
	 *        Whether the column is displayed only once the user selects it in the column selection.
	 */
	protected AbstractColumnDeclaration(boolean hiddenByDefault) {
		_label = null;
		_emptyGroupLabel = null;
		_binding = ColumnBinding.TYPE_DERIVED;
		_readonly = false;
		_canUpdate = null;
		_sort = null;
		_width = 0;
		_aggregate = null;
		_comparator = null;
		_tooltip = null;
		_align = null;
		_cellClass = null;
		_cellRole = null;
		_display = null;
		_scriptInputs = List.of();
		_existsIf = null;
		_existsInputs = List.of();
		_headerRole = null;
		_headerClass = null;
		_headerInputs = List.of();
		_hiddenByDefault = hiddenByDefault;
		_hiddenWhenCompact = false;
		_sortable = true;
		_export = ColumnExport.DEFAULT;
		_annotations = null;
		_mismatches = null;
		_onActivate = null;
	}

	/**
	 * The configured column header label, or {@code null} to keep the label the column derives.
	 */
	protected final ResKey label() {
		return _label;
	}

	/**
	 * The display annotations the declaration states, taking precedence over the ones of the
	 * attribute or type holding the values of its columns; empty where it states none.
	 */
	protected final AnnotationLookup declaredAnnotations() {
		return _annotations == null ? AnnotationContainer.EMPTY : _annotations;
	}

	@Override
	public List<String> hiddenWhenCompact() {
		return _hiddenWhenCompact ? declaredNames() : List.of();
	}

	@Override
	public List<SortColumn> defaultSort() {
		if (_sort == null) {
			return List.of();
		}
		boolean ascending = _sort == SortDirection.ASC;
		List<SortColumn> result = new ArrayList<>();
		for (String name : declaredNames()) {
			result.add(new SortColumn(name, ascending));
		}
		return result;
	}

	/**
	 * The descriptor of one of this declaration's columns: what the subclass says about the values,
	 * combined with what this declaration says about every column of its own.
	 *
	 * @param name
	 *        The column name.
	 * @param label
	 *        The header label the column derives, used when the declaration configures none.
	 * @param type
	 *        What the column's values are. The display annotations the declaration states take
	 *        precedence over the ones described there.
	 * @param value
	 *        Reads the cell value from a row.
	 * @param editing
	 *        How a cell of the column is edited, or {@code null} for a column offering no edit. A
	 *        column declared read-only is not edited, whatever its kind could offer, and a column
	 *        declaring an {@link Config#getCanUpdate() edit condition} only on the rows it accepts.
	 * @param scope
	 *        What the column is resolved against.
	 */
	protected final ColumnSetup setup(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			CellEditing editing, ColumnResolution scope) {
		return setup(name, label, type, value, editing, null, scope);
	}

	/**
	 * The descriptor of a column of this declaration that has a cell only for the rows the given
	 * test accepts, see {@link ColumnSetup#cellExists()}.
	 *
	 * @param cellExists
	 *        Whether the column has a cell for a row, {@code null} for every row.
	 * @see #setup(String, ResKey, ColumnType, Function, CellEditing, ColumnResolution)
	 */
	protected final ColumnSetup setup(String name, ResKey label, ColumnType type, Function<Object, Object> value,
			CellEditing editing, CellExistence<Object> cellExists, ColumnResolution scope) {
		ColumnType annotatedType = _annotations == null ? type : type.annotatedBy(_annotations);
		List<ViewChannel> inputs =
			_scriptInputs.isEmpty() ? List.of() : ChannelInputs.resolve(scope.context(), _scriptInputs);
		InputValues values = ChannelInputs.values(_scriptInputs, inputs);
		return new ColumnSetup(name, _label != null ? _label : label, annotatedType, value, scope.context(), _binding,
			_width, editing(editing, values), aggregate(_aggregate, values), comparator(_comparator, values),
			_hiddenByDefault, _export, tooltip(_tooltip, values),
			AnnotationCssClassProvider.join(attributeClass(annotatedType), cellClass(_cellClass, values)),
			cellRole(_cellRole, values), _display, _sortable, _align, exists(_existsIf, _existsInputs, scope),
			cellExists, header(scope), ChannelCondition.ALWAYS, _emptyGroupLabel, _mismatches, _onActivate);
	}

	/**
	 * How a cell of a column of this declaration is edited: as its kind offers, restricted to the
	 * rows the {@link Config#getCanUpdate() edit condition} accepts, and not at all for a column
	 * declared {@link Config#getReadonly() read-only}. A row on which the condition reads a value
	 * the user must not read ({@link ReadDenied}) is not edited.
	 *
	 * @param editing
	 *        How the kind of the column edits a cell, {@code null} for no edit.
	 * @param inputs
	 *        The values of the inputs of the condition.
	 */
	private CellEditing editing(CellEditing editing, InputValues inputs) {
		if (_readonly || editing == null) {
			return null;
		}
		ItemFunction canUpdate = _canUpdate;
		if (canUpdate == null) {
			return editing;
		}
		Predicate<Object> rows =
			row -> SearchExpression.isTrue(ReadDenied.orElse(() -> canUpdate.apply(inputs, row), false));
		return editing.restrictedTo(rows);
	}

	/**
	 * The heading of a column of this declaration, {@link ColumnHeader#NONE} for a declaration
	 * computing neither a {@link Config#getHeaderRole() header role} nor a
	 * {@link Config#getHeaderClass() header class}.
	 *
	 * @param scope
	 *        What the column is resolved against, holding the session the channels belong to.
	 */
	private ColumnHeader header(ColumnResolution scope) {
		if (_headerRole == null && _headerClass == null) {
			return ColumnHeader.NONE;
		}
		List<ViewChannel> channels = ChannelInputs.resolve(scope.context(), _headerInputs);
		InputValues values = ChannelInputs.values(_headerInputs, channels);
		InputFunction role = _headerRole;
		InputFunction cssClass = _headerClass;
		return ColumnHeader.of(role == null ? null : () -> role.compute(values),
			cssClass == null ? null : () -> cssClass.compute(values), channels);
	}

	/**
	 * The condition under which a column exists, {@link ChannelCondition#ALWAYS} for a column
	 * without one.
	 *
	 * @param function
	 *        The {@link ExistsIfConfig#getExistsIf() existence condition}, {@code null} for none.
	 * @param inputs
	 *        The inputs it sees.
	 * @param scope
	 *        What the column is resolved against, holding the session the channels belong to.
	 */
	static ChannelCondition exists(InputFunction function, List<InputRef> inputs, ColumnResolution scope) {
		if (function == null) {
			return ChannelCondition.ALWAYS;
		}
		List<ViewChannel> channels = ChannelInputs.resolve(scope.context(), inputs);
		InputValues values = ChannelInputs.values(inputs, channels);
		return ChannelCondition.of(() -> function.compute(values), channels);
	}

	/**
	 * The column integration for a declared filter: derived from the type of the column's values
	 * when none is declared, the filter's own integration when it provides one, and a value-text
	 * filter otherwise.
	 *
	 * <p>
	 * This single capability check is the only place filter kinds are distinguished.
	 * </p>
	 */
	static ColumnBinding binding(InstantiationContext context,
			PolymorphicConfiguration<? extends ColumnFilter<?>> filterConfig) {
		if (filterConfig == null) {
			return ColumnBinding.TYPE_DERIVED;
		}
		ColumnFilter<?> filter = context.getInstance(filterConfig);
		if (filter == null) {
			return ColumnBinding.TYPE_DERIVED;
		}
		return filter instanceof ColumnBinding binding ? binding : ColumnBinding.forValueFilter(filter);
	}

	/**
	 * The function computing the column's group cell, {@code null} for a column that aggregates
	 * nothing. Where the aggregation reads a value the user must not read ({@link ReadDenied}), the
	 * group cell holds the {@link ColumnProviderService#UNREADABLE} marker.
	 *
	 * @param executor
	 *        The {@link Config#getAggregate()}, applied to the member rows of every group.
	 * @param inputs
	 *        The values of its inputs.
	 */
	private static Function<List<Object>, Object> aggregate(ItemFunction executor, InputValues inputs) {
		if (executor == null) {
			return null;
		}
		return members -> ReadDenied.orElse(() -> executor.apply(inputs, members), ColumnProviderService.UNREADABLE);
	}

	/**
	 * The order the given comparison establishes, {@code null} for a column keeping its
	 * type-derived order.
	 *
	 * @param executor
	 *        The {@link Config#getComparator()}, applied to every pair of values compared.
	 * @param inputs
	 *        The values of its inputs.
	 */
	private static Comparator<Object> comparator(ValueComparator executor, InputValues inputs) {
		if (executor == null) {
			return null;
		}
		return order((value1, value2) -> executor.compare(inputs, value1, value2));
	}

	/**
	 * The function computing the tooltip of a cell from its row and its value, {@code null} for a
	 * column whose cells have none. Where the script reads a value the user must not read
	 * ({@link ReadDenied}), the tooltip is the {@link MaskedValues#placeholder()}.
	 *
	 * @param executor
	 *        The {@link Config#getTooltip()}.
	 * @param inputs
	 *        The values of its inputs.
	 */
	private static BiFunction<Object, Object, String> tooltip(CellFunction executor, InputValues inputs) {
		if (executor == null) {
			return null;
		}
		return (row, value) -> ReadDenied.orElseGet(() -> tooltipText(executor.apply(inputs, row, value)),
			MaskedValues::placeholder);
	}

	/**
	 * The function computing the CSS class of a cell from its row and its value, {@code null} for a
	 * column whose cells have none. The function answers {@code null} for a cell without a class,
	 * also where the script reads a value the user must not read ({@link ReadDenied}).
	 *
	 * @param executor
	 *        The {@link Config#getCellClass()}.
	 * @param inputs
	 *        The values of its inputs.
	 */
	private static BiFunction<Object, Object, String> cellClass(CellFunction executor, InputValues inputs) {
		if (executor == null) {
			return null;
		}
		return (row, value) -> ReadDenied.orElse(() -> cssClass(executor.apply(inputs, row, value)), null);
	}

	/**
	 * The function computing the CSS class the model annotates to the attribute of a column from the
	 * row and the value of a cell, {@code null} for a column over no attribute or over an attribute
	 * without such an annotation, see {@link AnnotationCssClassProvider}.
	 *
	 * @param type
	 *        What the column's values are, with the annotations the declaration states.
	 */
	private static BiFunction<Object, Object, String> attributeClass(ColumnType type) {
		TLStructuredTypePart part = type.part();
		if (part == null) {
			return null;
		}
		return AnnotationCssClassProvider.forAttribute(type.annotations(), part);
	}

	/**
	 * The function computing the color role of a cell from its row and its value, {@code null} for
	 * a column whose cells have none. The function answers {@code null} for a cell without a role,
	 * also where the script reads a value the user must not read ({@link ReadDenied}).
	 *
	 * @param executor
	 *        The {@link Config#getCellRole()}.
	 * @param inputs
	 *        The values of its inputs.
	 */
	private static BiFunction<Object, Object, ValueColor> cellRole(CellFunction executor, InputValues inputs) {
		if (executor == null) {
			return null;
		}
		return (row, value) -> ReadDenied.orElse(() -> valueColor(executor.apply(inputs, row, value)), null);
	}

	/**
	 * The color role a script computed, {@code null} for none.
	 *
	 * <p>
	 * A script names a role by its {@link ValueColor#getExternalName() external name}, such as
	 * <code>warning</code> or <code>category-3</code>, or by a classifier of an enumeration whose
	 * {@link TLColor} annotation names it; a {@link ValueColor} a Java function hands to the script
	 * is taken as it is. Nothing, an empty text and a classifier without a role name no role.
	 * </p>
	 *
	 * @param result
	 *        The result of the script.
	 * @return The role the result names, {@code null} for none.
	 * @throws TopLogicException
	 *         If the result names no role, so that a misspelled role does not leave the value
	 *         uncolored without notice.
	 */
	public static ValueColor valueColor(Object result) {
		if (result == null) {
			return null;
		}
		if (result instanceof ValueColor color) {
			return color;
		}
		if (result instanceof TLClassifier classifier) {
			return AnnotationValueColorProvider.INSTANCE.colorOf(classifier);
		}
		if (result instanceof CharSequence text) {
			String name = text.toString();
			if (name.isEmpty()) {
				return null;
			}
			ValueColor color = ValueColor.byExternalName(name);
			if (color != null) {
				return color;
			}
		}
		throw new TopLogicException(I18NConstants.ERROR_UNKNOWN_COLOR_ROLE__VALUE_ROLES.fill(result,
			Stream.of(ValueColor.values()).map(ValueColor::getExternalName).collect(Collectors.joining(", "))));
	}

	/**
	 * The CSS class of a cell a script computed, {@code null} for none.
	 *
	 * @see ToCssClass#toCssClass(Object)
	 */
	public static String cssClass(Object result) {
		return StringServices.nonEmpty(ToCssClass.toCssClass(result));
	}

	/**
	 * The text of a tooltip a script computed: the text itself, an internationalized text in the
	 * language of the user, the label of any other value, {@code null} for nothing at all.
	 */
	public static String tooltipText(Object result) {
		if (result == null) {
			return null;
		}
		if (result instanceof ResKey key) {
			return Resources.getInstance().getString(key);
		}
		if (result instanceof CharSequence text) {
			return text.toString();
		}
		return MetaLabelProvider.INSTANCE.getLabel(result);
	}

	/**
	 * The tooltip a script computed, written as HTML: the {@link #tooltipText(Object) text} of the
	 * result with a line break for each line break of the text, {@code null} for an empty or no
	 * text.
	 *
	 * <p>
	 * Markup in a text is shown as text. Only an {@link HTMLFragment} - what an HTML literal
	 * <code>{{{ … }}}</code> evaluates to - is HTML, which the application's safety check
	 * ({@link SafeHTML}) must accept. The tooltip is the message of the check otherwise.
	 * </p>
	 */
	public static String tooltipHtml(Object result) {
		if (result instanceof HTMLFragment fragment) {
			String html = HtmlValues.toHtml(fragment);
			try {
				SafeHTML.getInstance().check(html);
			} catch (I18NException ex) {
				return tooltipHtml(ex.getErrorKey());
			}
			return StringServices.nonEmpty(html);
		}
		String text = tooltipText(result);
		return text == null || text.isEmpty() ? null : HTMLUtil.encodeBRforNewLine(TagUtil.encodeXML(text));
	}

	/**
	 * The order a TL-Script comparison establishes, in the contract of TL-Script's
	 * <code>compare</code> function: the number it yields, taken as an integer, decides, and no
	 * result counts as equal. So does a comparison reading a value the user must not read
	 * ({@link ReadDenied}).
	 *
	 * @param comparison
	 *        Applies the comparison to two values.
	 */
	static Comparator<Object> order(BiFunction<Object, Object, Object> comparison) {
		return (value1, value2) -> {
			Object result = ReadDenied.orElse(() -> comparison.apply(value1, value2), null);
			if (result == null) {
				return 0;
			}
			return ((Number) result).intValue();
		};
	}

}
