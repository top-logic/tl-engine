/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.script.ScriptWithoutSecurity;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.controlprovider.ReactControlProvider;
import com.top_logic.layout.view.channel.ChannelCondition;
import com.top_logic.layout.view.channel.InputEnvironment;
import com.top_logic.layout.view.channel.InputFunction;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.Inputs;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.operations.ScriptConversions;
import com.top_logic.model.search.script.ScriptEnvironment;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.table.ColumnAlignment;
import com.top_logic.table.ColumnFilter;

/**
 * The {@code <dynamic-columns>} of a table: one column per element of a computed set of objects.
 *
 * <p>
 * A table of employees showing one column per month, a table of tasks showing one column per
 * milestone: which columns there are is decided by data, not by the configuration. Each of those
 * columns stands for one object - a month, a milestone - and shows what the row holds for it, which
 * the value expression computes from the row and that object.
 * </p>
 *
 * <p>
 * The columns are named after the declaration and the object each of them stands for, so that the
 * user's arrangement of a column is remembered under a name that stays with it. They share what the
 * declaration says about all of them: the type of their values, their display width and the side
 * their content stands on (or an expression computing any of these per column) and whether they
 * stay read-only while the rows are edited. Their filter is the one their type derives, or the one
 * the declaration states for all of them.
 * </p>
 *
 * <p>
 * The columns are those the expression yields when the table is built. A table whose rows follow an
 * input reads its rows again whenever that input changes; its columns are the ones it was built
 * with. Which of them currently exist is decided by the condition
 * {@value Config#COLUMN_EXISTS_IF}, which the table follows.
 * </p>
 *
 * @implNote The set of columns a declaration contributes is a {@link DynamicColumnSet}, computed
 *           for the scope the table resolves its columns against. The configured declaration
 *           computes it with TL-Script; the columns are built from it by
 *           {@link #columns(DynamicColumnSet, ColumnResolution)}, whatever produced it.
 */
@InApp
public class DynamicColumns implements ColumnDeclaration {

	/** The tag a set of computed columns is declared with. */
	public static final String TAG_NAME = "dynamic-columns";

	/** Separates the name of the declaration from the name of one of its columns. */
	private static final char NAME_SEPARATOR = '.';

	/**
	 * Configuration of a {@link DynamicColumns}.
	 */
	@TagName(TAG_NAME)
	public interface Config
			extends ColumnDeclaration.Config<DynamicColumns>, Inputs, ColumnExportConfig, CellCommandConfig {

		/** Configuration name for {@link #getColumnAs()}. */
		String COLUMN_AS = "column-as";

		/** Name of the variable holding the object a column stands for when no other name is given. */
		String DEFAULT_COLUMN_AS = "column";

		/** Configuration name for {@link #getName()}. */
		String NAME = "name";

		/** Configuration name for {@link #getType()}. */
		String TYPE = "type";

		/** Configuration name for {@link #getMultiple()}. */
		String MULTIPLE = "multiple";

		/** Configuration name for {@link #getColumnType()}. */
		String COLUMN_TYPE = "column-type";

		/** Configuration name for {@link #getWidth()}. */
		String WIDTH = "width";

		/** Configuration name for {@link #getAlign()}. */
		String ALIGN = AbstractColumnDeclaration.Config.ALIGN;

		/** Configuration name for {@link #getReadonly()}. */
		String READONLY = "readonly";

		/** Configuration name for {@link #getColumns()}. */
		String COLUMNS = "columns";

		/** Configuration name for {@link #getColumnName()}. */
		String COLUMN_NAME = "column-name";

		/** Configuration name for {@link #getColumnLabel()}. */
		String COLUMN_LABEL = "column-label";

		/** Configuration name for {@link #getColumnVisible()}. */
		String COLUMN_VISIBLE = "column-visible";

		/** Configuration name for {@link #getColumnExistsIf()}. */
		String COLUMN_EXISTS_IF = "column-exists-if";

		/** Configuration name for {@link #getValue()}. */
		String VALUE = "value";

		/** Configuration name for {@link #getUpdate()}. */
		String UPDATE = "update";

		/** Configuration name for {@link #getCanUpdate()}. */
		String CAN_UPDATE = "can-update";

		/** Configuration name for {@link #getOptions()}. */
		String OPTIONS = "options";

		/** Configuration name for {@link #getAggregate()}. */
		String AGGREGATE = "aggregate";

		/** Configuration name for {@link #getComparator()}. */
		String COMPARATOR = "comparator";

		/** Configuration name for {@link #getTooltip()}. */
		String TOOLTIP = AbstractColumnDeclaration.Config.TOOLTIP;

		/** Configuration name for {@link #getCellClass()}. */
		String CELL_CLASS = AbstractColumnDeclaration.Config.CELL_CLASS;

		/** Configuration name for {@link #getCellRole()}. */
		String CELL_ROLE = AbstractColumnDeclaration.Config.CELL_ROLE;

		/** Configuration name for {@link #getHeaderRole()}. */
		String HEADER_ROLE = AbstractColumnDeclaration.Config.HEADER_ROLE;

		/** Configuration name for {@link #getHeaderClass()}. */
		String HEADER_CLASS = AbstractColumnDeclaration.Config.HEADER_CLASS;

		/** Configuration name for {@link #getDisplay()}. */
		String DISPLAY = AbstractColumnDeclaration.Config.DISPLAY;

		/** Configuration name for {@link #getFilter()}. */
		String FILTER = AbstractColumnDeclaration.Config.FILTER;

		/** Configuration name for {@link #getSortable()}. */
		String SORTABLE = AbstractColumnDeclaration.Config.SORTABLE;

		@Override
		@ClassDefault(DynamicColumns.class)
		Class<? extends DynamicColumns> getImplementationClass();

		/**
		 * The name every column of this declaration is named after.
		 *
		 * <p>
		 * The name of a column is this name, a dot, and the name of the object the column stands
		 * for - so the columns of this declaration stay apart from the other columns of the table,
		 * whichever objects they are built for.
		 * </p>
		 */
		@Name(NAME)
		@Mandatory
		String getName();

		/**
		 * The type of the computed values, deciding how the columns display, sort and filter them.
		 *
		 * <p>
		 * All columns of this declaration show values of this type. Where they do not, the type is
		 * computed per column instead. Unset, and with no expression computing it either, nothing is
		 * known about the values and the columns show them by their display label.
		 * </p>
		 *
		 * <p>
		 * The cell of a value that is not of this type is empty, unless the columns have a
		 * {@link #getDisplay() display} of their own. A warning in the log names the first such
		 * column, the type and the class of the value.
		 * </p>
		 */
		@Name(TYPE)
		@Nullable
		TLModelPartRef getType();

		/**
		 * Whether a cell holds a collection of values of the declared type rather than a single
		 * one.
		 */
		@Name(MULTIPLE)
		boolean getMultiple();

		/**
		 * The name of the variable holding the object a column stands for in the expressions of this
		 * declaration.
		 *
		 * <p>
		 * Unset, the variable is named {@value #DEFAULT_COLUMN_AS}. With
		 * <code>column-as="milestone"</code>, a value reads
		 * <code>$row.get(`my:Task#done`).contains($milestone)</code>. An input of the same name is a
		 * configuration error and is renamed with <code>as</code>.
		 * </p>
		 */
		@Name(COLUMN_AS)
		@Nullable
		String getColumnAs();

		/**
		 * The expression computing the type of the values of one column.
		 *
		 * <p>
		 * The expression sees the object the column stands for as the variable
		 * {@value #DEFAULT_COLUMN_AS}, or by the name given with {@value #COLUMN_AS}, and the values
		 * of the {@link #getInputs() inputs} as variables named after their channels or by their
		 * <code>as</code> names. The result is a reference to a model type, e.g.
		 * <code>`tl.core:Integer`</code>. A declaration whose columns all show values of the same
		 * type names that type instead of computing it.
		 * </p>
		 */
		@Name(COLUMN_TYPE)
		@Nullable
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		PolymorphicConfiguration<? extends ItemFunction> getColumnType();

		/**
		 * The expression computing the default display width of one column, in pixels.
		 *
		 * <p>
		 * The expression sees the variables of the {@link #getColumnType() column type}. This is the
		 * width the user sees until they resize a column themselves; from then on their own width
		 * is remembered. A constant number, e.g. <code>130</code>, is the width of every column of
		 * this declaration; an expression gives each column its own width, e.g.
		 * <code>$column.get(`my:Field#kind`) == `my:Kind#DATE` ? 130 : 260</code>. The result is a
		 * non-negative number. Nothing at all or {@code 0} keeps the width the type of the values
		 * of the column derives; so does a declaration without a width.
		 * </p>
		 */
		@Name(WIDTH)
		@Nullable
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		PolymorphicConfiguration<? extends ItemFunction> getWidth();

		/**
		 * The expression computing the side of its cells one column puts its content on.
		 *
		 * <p>
		 * The expression sees the variables of the {@link #getColumnType() column type}. The result
		 * is <code>'start'</code> or <code>'end'</code>. A constant is a text of the expression
		 * language and stands in quotes: <code>align="'end'"</code> puts the content of every column
		 * of this declaration at the end of its cells. An expression decides it for each column, e.g.
		 * <code>$column['numeric'] ? 'end' : 'start'</code>. The heading and the aggregates of a
		 * column stand on the same side as its cells.
		 * </p>
		 *
		 * <p>
		 * Where the result is nothing at all, and in a declaration without this expression, the type
		 * of the values decides: a column of numbers ends at the end of its cells, every other column
		 * starts at the beginning.
		 * </p>
		 */
		@Name(ALIGN)
		@Nullable
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		PolymorphicConfiguration<? extends ItemFunction> getAlign();

		/**
		 * Whether the columns of this declaration stay read-only while the rows of the table are
		 * edited.
		 */
		@Name(READONLY)
		boolean getReadonly();

		/**
		 * The expression computing the objects the columns stand for, one column per object and in
		 * that order.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels or by their <code>as</code> names, so that the columns follow what is
		 * displayed elsewhere. An object is anything the other expressions of this declaration can
		 * work with - a model object, a date, a string.
		 * </p>
		 */
		@Name(COLUMNS)
		@Mandatory
		@NonNullable
		PolymorphicConfiguration<? extends InputFunction> getColumns();

		/**
		 * The expression computing the name of one column.
		 *
		 * <p>
		 * The expression sees the variables of the {@link #getColumnType() column type}. The result
		 * is a text that stays the same across sessions, as the user's arrangement of a column is
		 * remembered under its name. Unset, the display label of the object names its column.
		 * </p>
		 *
		 * <p>
		 * Like the {@link #getColumnLabel() header label}, the name is computed without the access
		 * rights of the current user: it identifies the column, and a column must keep its name when
		 * the rights of the user change.
		 * </p>
		 */
		@Name(COLUMN_NAME)
		@Nullable
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		PolymorphicConfiguration<? extends ColumnHeading> getColumnName();

		/**
		 * The expression computing the header label of one column.
		 *
		 * <p>
		 * The expression sees the variables of the {@link #getColumnType() column type}. The result
		 * is an internationalized text, a string, or any object shown by its display label. Unset,
		 * the object itself labels its column.
		 * </p>
		 *
		 * <p>
		 * Like every label, the header label is computed without the access rights of the current
		 * user, so that a user sees the label of a column object the user may only discover. The
		 * {@link #getColumns() columns} themselves, the cell values and the {@link #getTooltip()
		 * tooltips} are computed with the access rights of the current user.
		 * </p>
		 */
		@Name(COLUMN_LABEL)
		@Nullable
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		PolymorphicConfiguration<? extends ColumnLabel> getColumnLabel();

		/**
		 * A function computing a part of the heading of one column of a set of computed columns:
		 * its {@link #getColumnName() name}, {@link #getHeaderRole() role} or
		 * {@link #getHeaderClass() class}.
		 *
		 * <p>
		 * Implemented by a TL-Script, the function is an expression using the column object and
		 * the inputs as variables, see {@link InputEnvironment}. Like the {@link ColumnLabel label},
		 * the script is evaluated without the access rights of the current user: the heading
		 * identifies the column.
		 * </p>
		 */
		@FunctionalInterface
		interface ColumnHeading extends ItemFunction {

			@Override
			@ScriptWithoutSecurity
			Object apply(@ScriptEnvironment(InputEnvironment.class) InputValues inputs, Object column);

		}

		/**
		 * The function computing the header label of one column of a set of computed columns.
		 *
		 * <p>
		 * Implemented by a TL-Script, the function is an expression using the column object and
		 * the inputs as variables, see {@link InputEnvironment}. The script is evaluated without
		 * the access rights of the current user.
		 * </p>
		 */
		@FunctionalInterface
		interface ColumnLabel {

			/**
			 * Computes the header label of the given column.
			 *
			 * @param inputs
			 *        The current values of the inputs.
			 * @param column
			 *        The object the column stands for.
			 * @return The label: an internationalized text, a string, or an object shown by its
			 *         display label.
			 */
			@ScriptWithoutSecurity
			Object label(@ScriptEnvironment(InputEnvironment.class) InputValues inputs, Object column);

		}

		/**
		 * Whether one column is shown from the start: an expression yielding a boolean.
		 *
		 * <p>
		 * The expression sees the variables of the {@link #getColumnType() column type}. A column
		 * for which the expression yields {@code false} is offered in the column selection only:
		 * the table starts out without it, and the user shows it by selecting it there. A user's own
		 * arrangement of the table takes precedence. Unset, every column is shown from the start.
		 * </p>
		 *
		 * <p>
		 * Whether a column exists for the table at all is a matter of the condition
		 * {@value #COLUMN_EXISTS_IF}: a column that does not exist is not offered either.
		 * </p>
		 */
		@Name(COLUMN_VISIBLE)
		@Nullable
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		PolymorphicConfiguration<? extends ItemFunction> getColumnVisible();

		/**
		 * The condition under which one column exists for the table: an expression yielding a
		 * boolean.
		 *
		 * <p>
		 * The expression sees the variables of the {@link #getColumnType() column type}: the object
		 * the column stands for and the values of the {@link #getInputs() inputs}. While it does
		 * not hold, the column does not exist for the table: it is neither displayed nor offered in
		 * the column selection, and a sort, a filter or a grouping by it takes no effect. The
		 * condition is followed: as soon as one of the inputs takes a
		 * new value, the column appears or disappears, without the table being built again. The
		 * user's arrangement of the column is kept meanwhile and applies again as soon as it exists
		 * again. Nothing at all counts as <code>false</code>. Unset, every column exists.
		 * </p>
		 *
		 * <p>
		 * This is no choice of the user, in contrast to whether a column is shown from the start
		 * ({@value #COLUMN_VISIBLE}): a column that is not shown from the start is offered in the
		 * column selection, a column that does not exist is not. Which objects the columns stand
		 * for is computed when the table is built; the condition decides about each of them.
		 * </p>
		 *
		 * <p>
		 * Example showing only the columns of the milestones that are not done, unless the
		 * channel <code>showDone</code> holds <code>true</code>:
		 * </p>
		 *
		 * <pre>
		 * column-exists-if="$showDone || !$column.get(`my:Milestone#done`)"
		 * </pre>
		 */
		@Name(COLUMN_EXISTS_IF)
		@Nullable
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		PolymorphicConfiguration<? extends ItemFunction> getColumnExistsIf();

		/**
		 * The expression computing the cell value.
		 *
		 * <p>
		 * The expression sees the row as the variable {@value RowAsConfig#DEFAULT_ROW_AS}, or by the
		 * name the table gives it with {@value RowAsConfig#ROW_AS}, and the variables of the
		 * {@link #getColumnType() column type}.
		 * </p>
		 */
		@Name(VALUE)
		@Mandatory
		@NonNullable
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		PolymorphicConfiguration<? extends ColumnCellFunction> getValue();

		/**
		 * The expression writing an edited cell value.
		 *
		 * <p>
		 * The expression sees the variables of the {@link #getValue() value}, and the entered value
		 * as the variable {@value ValueAsConfig#DEFAULT_VALUE_AS}, or by the name given with
		 * {@value ValueAsConfig#VALUE_AS}. Unset, the columns are displayed but not edited.
		 * </p>
		 */
		@Name(UPDATE)
		@Nullable
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		@Supplies(value = ValueAsConfig.DEFAULT_VALUE_AS, renamedBy = ValueAsConfig.VALUE_AS)
		PolymorphicConfiguration<? extends ColumnCellValueFunction> getUpdate();

		/**
		 * Whether the cell of a row can be edited: an expression yielding whether the edit is
		 * offered there.
		 *
		 * <p>
		 * The expression sees the variables of the {@link #getValue() value}. Unset, every row of
		 * columns declaring an update is edited.
		 * </p>
		 */
		@Name(CAN_UPDATE)
		@Nullable
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		PolymorphicConfiguration<? extends ColumnCellFunction> getCanUpdate();

		/**
		 * The values an edited cell value of a row is chosen from.
		 *
		 * <p>
		 * The expression sees the variables of the {@link #getValue() value} - the row and the
		 * object the column stands for - and computes the options for the cell that is edited,
		 * when the edit begins. The options are offered in the order the expression computes them;
		 * deleted objects are not offered.
		 * </p>
		 *
		 * <p>
		 * Unset, a value of a class is chosen from the instances of the class, a value of an
		 * enumeration from its classifiers. Options are declared only for columns with an
		 * {@link #getUpdate() update}; they apply to the columns whose type is a class or an
		 * enumeration.
		 * </p>
		 */
		@Name(OPTIONS)
		@Nullable
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		PolymorphicConfiguration<? extends ColumnCellFunction> getOptions();

		/**
		 * What a column shows for a group of rows: an expression whose result is displayed in the
		 * group's header row.
		 *
		 * <p>
		 * The expression sees the list of the member rows of the group as the variable
		 * {@value AbstractColumnDeclaration.Config#MEMBERS_VARIABLE}, and the variables of the
		 * {@link #getColumnType() column type}. The result is one value of the kind the column
		 * holds, displayed exactly as a cell of that column is. Unset, the group cells stay empty.
		 * </p>
		 */
		@Name(AGGREGATE)
		@Nullable
		@Supplies(AbstractColumnDeclaration.Config.MEMBERS_VARIABLE)
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		PolymorphicConfiguration<? extends ColumnAggregate> getAggregate();

		/**
		 * The function computing the group cell of one column of a set of computed columns.
		 *
		 * <p>
		 * Implemented by a TL-Script, the function is an expression using the member rows of the
		 * group, the column object and the inputs as variables, see {@link InputEnvironment}.
		 * </p>
		 */
		@FunctionalInterface
		interface ColumnAggregate {

			/**
			 * Computes the group cell of the given column.
			 *
			 * @param inputs
			 *        The current values of the inputs.
			 * @param members
			 *        The member rows of the group.
			 * @param column
			 *        The object the column stands for.
			 * @return The value of the group cell.
			 */
			Object aggregate(@ScriptEnvironment(InputEnvironment.class) InputValues inputs, Object members,
					Object column);

		}

		/**
		 * The order of the values of every column: an expression comparing two cell values, by
		 * which a column sorts the rows and orders the groups it forms.
		 *
		 * <p>
		 * The expression sees the two values as the variables
		 * {@value AbstractColumnDeclaration.Config#LEFT_VARIABLE} and
		 * {@value AbstractColumnDeclaration.Config#RIGHT_VARIABLE}, and the values of the
		 * {@link #getInputs() inputs}. It yields a negative number, zero, or a positive number, as
		 * the first value comes before, together with, or after the second one - the result of
		 * TL-Script's <code>compare</code> function, so that an order by a key of the values is
		 * written <code>compare($left.get(`m:Type#position`), $right.get(`m:Type#position`))</code>.
		 * The values are never empty; rows without a value are ordered apart from them, a group
		 * without a value comes last. Unset, the columns keep the order derived from the type of
		 * their values. Columns that are not {@link #getSortable() sortable} have no comparator.
		 * </p>
		 */
		@Name(COMPARATOR)
		@Nullable
		@Supplies(AbstractColumnDeclaration.Config.LEFT_VARIABLE)
		@Supplies(AbstractColumnDeclaration.Config.RIGHT_VARIABLE)
		PolymorphicConfiguration<? extends ValueComparator> getComparator();

		/**
		 * The tooltip of a cell of every column: an expression computing what the user reads when
		 * pointing at the cell.
		 *
		 * <p>
		 * The expression sees the variables of the {@link #getValue() value} - the row and the
		 * object the column stands for - and the value of the cell as the variable
		 * {@value ValueAsConfig#DEFAULT_VALUE_AS}, or by the name given with
		 * {@value ValueAsConfig#VALUE_AS}. In the header row of a group formed by a column, it is
		 * evaluated for the value of the group, without a row. It yields a text or an
		 * internationalized text; nothing at all leaves the cell without a tooltip.
		 * </p>
		 */
		@Name(TOOLTIP)
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		@Supplies(value = ValueAsConfig.DEFAULT_VALUE_AS, renamedBy = ValueAsConfig.VALUE_AS)
		PolymorphicConfiguration<? extends ColumnCellValueFunction> getTooltip();

		/**
		 * The CSS class of a cell of every column: an expression computing the class from the row,
		 * the object the column stands for and the value of the cell.
		 *
		 * <p>
		 * The expression sees the variables of the {@link #getValue() value} - the row and the
		 * object the column stands for - and the value of the cell as the variable
		 * {@value ValueAsConfig#DEFAULT_VALUE_AS}, or by the name given with
		 * {@value ValueAsConfig#VALUE_AS}. Its result is put on the cell as the one of a single
		 * column's {@link AbstractColumnDeclaration.Config#getCellClass() cell class}: nothing or an
		 * empty string gives the cell no class, a list all of its members, any other value its
		 * text. A cell the user may not read and the header row of a group get no class.
		 * </p>
		 */
		@Name(CELL_CLASS)
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		@Supplies(value = ValueAsConfig.DEFAULT_VALUE_AS, renamedBy = ValueAsConfig.VALUE_AS)
		PolymorphicConfiguration<? extends ColumnCellValueFunction> getCellClass();

		/**
		 * The color role of a cell of every column: an expression computing the role the cell is
		 * tinted in from the row, the object the column stands for and the value of the cell.
		 *
		 * <p>
		 * The expression sees the variables of the {@link #getCellClass() cell class}. Its result
		 * names the role as the one of a single column's
		 * {@link AbstractColumnDeclaration.Config#getCellRole() cell role} does: a role name such as
		 * <code>error</code>, <code>warning</code>, <code>success</code>, <code>info</code>,
		 * <code>neutral</code>, <code>brand</code> or <code>category-1</code> to
		 * <code>category-8</code> or a classifier with a <code>&lt;color role="..."/&gt;</code>
		 * annotation, nothing for no role; a text naming no role is an error, and
		 * <code>neutral</code> names the role without a tint. A cell the user may not read and the
		 * header row of a group get no role.
		 * </p>
		 */
		@Name(CELL_ROLE)
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		@Supplies(value = ValueAsConfig.DEFAULT_VALUE_AS, renamedBy = ValueAsConfig.VALUE_AS)
		PolymorphicConfiguration<? extends ColumnCellValueFunction> getCellRole();

		/**
		 * The color role of the heading of every column: an expression computing the role the
		 * heading is tinted in from the object the column stands for.
		 *
		 * <p>
		 * The expression sees the variables of the {@link #getColumnType() column type} - the
		 * object the column stands for and the values of the {@link #getInputs() inputs}. Its
		 * result names the role as the one of a single column's
		 * {@link AbstractColumnDeclaration.Config#getHeaderRole() header role} does: a role name, a
		 * classifier with a <code>&lt;color role="..."/&gt;</code> annotation, nothing for no role;
		 * a text naming no role is an error. So each column's heading can be drawn in the role of
		 * the object it stands for, e.g. <code>$column.get(`my:Phase#status`)</code>.
		 * </p>
		 *
		 * <p>
		 * The role is put on the heading only, the data cells do not carry it. It follows the
		 * inputs without the table being built again. Unset, the headings have no role.
		 * </p>
		 *
		 * <p>
		 * Like the {@link #getColumnLabel() header label}, the role is computed without the access
		 * rights of the current user: it belongs to the heading that names the column.
		 * </p>
		 */
		@Name(HEADER_ROLE)
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		PolymorphicConfiguration<? extends ColumnHeading> getHeaderRole();

		/**
		 * The CSS class of the heading of every column: an expression computing the class from the
		 * object the column stands for.
		 *
		 * <p>
		 * The expression sees the variables of the {@link #getHeaderRole() header role}. Its result
		 * is put on the heading as the one of a single column's
		 * {@link AbstractColumnDeclaration.Config#getHeaderClass() header class}: nothing or an empty
		 * string gives the heading no class, a list all of its members, any other value its text.
		 * The data cells do not carry it. Unset, the headings have no class of their own.
		 * </p>
		 *
		 * <p>
		 * Like the {@link #getColumnLabel() header label}, the class is computed without the access
		 * rights of the current user.
		 * </p>
		 */
		@Name(HEADER_CLASS)
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		PolymorphicConfiguration<? extends ColumnHeading> getHeaderClass();

		/**
		 * How a cell of every column displays its value, in place of the display the type of the
		 * values derives.
		 *
		 * <p>
		 * The display is given the value of the cell, as the one of a single column's
		 * {@link AbstractColumnDeclaration.Config#getDisplay() display}: an empty cell, a cell the
		 * user may not read and a cell being edited keep the display of the type. Unset, the cells
		 * show their values as the type of the values derives.
		 * </p>
		 */
		@Name(DISPLAY)
		PolymorphicConfiguration<? extends ReactControlProvider> getDisplay();

		/**
		 * An application-defined filter of every column, in place of the filter the type of the
		 * values derives.
		 *
		 * <p>
		 * Each column filters by it as a single column filters by its
		 * {@link AbstractColumnDeclaration.Config#getFilter() filter}: a filter matching a text
		 * matches the text of the cell value, a filter integrating its own column - e.g. a
		 * {@link ScriptedFilter} - builds the column. Unset, every column filters by the filter its
		 * type derives.
		 * </p>
		 */
		@Name(FILTER)
		PolymorphicConfiguration<? extends ColumnFilter<?>> getFilter();

		/**
		 * Whether the table can be sorted by the columns.
		 *
		 * <p>
		 * {@code false} offers no sorting by any of the columns, and a table grouped by one of them
		 * keeps its groups in the order of the rows the table is given, whatever the table is sorted
		 * by; a sort orders the rows within each group. Such columns have no {@link #getComparator() comparator}.
		 * </p>
		 */
		@Name(SORTABLE)
		@BooleanDefault(true)
		boolean getSortable();

		/**
		 * The command a press on the value of a cell runs, see {@link CellCommandConfig}. In addition
		 * to the value of the cell and the row, it sees the object the column stands for as the
		 * variable {@value #DEFAULT_COLUMN_AS}, or by the name given with {@value #COLUMN_AS}.
		 *
		 * <p>
		 * Example opening the details of an amount computed for an account and a year:
		 * </p>
		 *
		 * <pre>
		 * &lt;dynamic-columns name="year" columns="$years" column-as="year" value="..." type="tl.core:Double"&gt;
		 *     &lt;on-activate class="com.top_logic.layout.view.command.GenericViewCommand"&gt;
		 *         &lt;execute-script function="{'account': $row, 'year': $year}"&gt;
		 *             &lt;with-result&gt;&lt;write-channel name="opened"/&gt;&lt;/with-result&gt;
		 *         &lt;/execute-script&gt;
		 *     &lt;/on-activate&gt;
		 * &lt;/dynamic-columns&gt;
		 * </pre>
		 */
		@Override
		@Supplies(value = ValueAsConfig.DEFAULT_VALUE_AS, renamedBy = ValueAsConfig.VALUE_AS)
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		PolymorphicConfiguration<? extends ViewCommand> getOnActivate();

	}

	private final String _name;

	private final boolean _readonly;

	private final ColumnExport _export;

	private final boolean _sortable;

	private final Function<ColumnResolution, DynamicColumnSet> _columns;

	/** @see #inputs() */
	private final List<InputRef> _inputs;

	/** How the cells display their values, {@code null} for the display their type derives. */
	private final ReactControlProvider _display;

	/** How every column is built, deciding its filter. */
	private final ColumnBinding _binding;

	/** Reports the values not fitting their type. */
	private final ValueMismatches _mismatches;

	/** The command of the cells, {@code null} for none. */
	private final CellCommand _onActivate;

	/**
	 * Creates a {@link DynamicColumns} showing one column per object of the given set.
	 *
	 * @param name
	 *        The name every column is named after, ahead of the name of the object it stands for.
	 * @param readonly
	 *        Whether the columns stay read-only while the rows of the table are edited.
	 * @param export
	 *        How every column takes part in an export of the table.
	 * @param columns
	 *        The columns to show, computed for what the table resolves its columns against.
	 */
	public DynamicColumns(String name, boolean readonly, ColumnExport export,
			Function<ColumnResolution, DynamicColumnSet> columns) {
		this(name, readonly, export, columns, List.of());
	}

	/**
	 * Creates a {@link DynamicColumns} showing one column per object of the given set, computed
	 * with the values of the given channels.
	 *
	 * @param name
	 *        The name every column is named after, ahead of the name of the object it stands for.
	 * @param readonly
	 *        Whether the columns stay read-only while the rows of the table are edited.
	 * @param export
	 *        How every column takes part in an export of the table.
	 * @param columns
	 *        The columns to show, computed for what the table resolves its columns against.
	 * @param inputs
	 *        The channels the given columns are computed with, see {@link #inputs()}.
	 */
	public DynamicColumns(String name, boolean readonly, ColumnExport export,
			Function<ColumnResolution, DynamicColumnSet> columns, List<InputRef> inputs) {
		this(name, readonly, export, true, columns, inputs);
	}

	/**
	 * Creates a {@link DynamicColumns} showing one column per object of the given set, computed
	 * with the values of the given channels.
	 *
	 * @param name
	 *        The name every column is named after, ahead of the name of the object it stands for.
	 * @param readonly
	 *        Whether the columns stay read-only while the rows of the table are edited.
	 * @param export
	 *        How every column takes part in an export of the table.
	 * @param sortable
	 *        Whether the table can be sorted by the columns, see {@link ColumnSetup#sortable()}.
	 * @param columns
	 *        The columns to show, computed for what the table resolves its columns against.
	 * @param inputs
	 *        The channels the given columns are computed with, see {@link #inputs()}.
	 */
	public DynamicColumns(String name, boolean readonly, ColumnExport export, boolean sortable,
			Function<ColumnResolution, DynamicColumnSet> columns, List<InputRef> inputs) {
		this(name, readonly, export, sortable, columns, inputs, null);
	}

	/**
	 * Creates a {@link DynamicColumns} showing one column per object of the given set, computed
	 * with the values of the given channels, whose cells display their values through the given
	 * display.
	 *
	 * @param name
	 *        The name every column is named after, ahead of the name of the object it stands for.
	 * @param readonly
	 *        Whether the columns stay read-only while the rows of the table are edited.
	 * @param export
	 *        How every column takes part in an export of the table.
	 * @param sortable
	 *        Whether the table can be sorted by the columns, see {@link ColumnSetup#sortable()}.
	 * @param columns
	 *        The columns to show, computed for what the table resolves its columns against.
	 * @param inputs
	 *        The channels the given columns are computed with, see {@link #inputs()}.
	 * @param display
	 *        How the cells display their values, {@code null} for the display their type derives,
	 *        see {@link ColumnSetup#display()}.
	 */
	public DynamicColumns(String name, boolean readonly, ColumnExport export, boolean sortable,
			Function<ColumnResolution, DynamicColumnSet> columns, List<InputRef> inputs,
			ReactControlProvider display) {
		this(name, readonly, export, sortable, columns, inputs, display, ColumnBinding.TYPE_DERIVED);
	}

	/**
	 * Creates a {@link DynamicColumns} showing one column per object of the given set, computed
	 * with the values of the given channels, whose cells display their values through the given
	 * display, every column built by the given binding.
	 *
	 * @param name
	 *        The name every column is named after, ahead of the name of the object it stands for.
	 * @param readonly
	 *        Whether the columns stay read-only while the rows of the table are edited.
	 * @param export
	 *        How every column takes part in an export of the table.
	 * @param sortable
	 *        Whether the table can be sorted by the columns, see {@link ColumnSetup#sortable()}.
	 * @param columns
	 *        The columns to show, computed for what the table resolves its columns against.
	 * @param inputs
	 *        The channels the given columns are computed with, see {@link #inputs()}.
	 * @param display
	 *        How the cells display their values, {@code null} for the display their type derives,
	 *        see {@link ColumnSetup#display()}.
	 * @param binding
	 *        How every column is built, e.g. with a declared filter, see
	 *        {@link ColumnSetup#binding()}. The channels it reads are inputs of the columns.
	 */
	public DynamicColumns(String name, boolean readonly, ColumnExport export, boolean sortable,
			Function<ColumnResolution, DynamicColumnSet> columns, List<InputRef> inputs,
			ReactControlProvider display, ColumnBinding binding) {
		this(name, readonly, export, sortable, columns, inputs, display, binding, ValueMismatches.undeclared(), null);
	}

	private DynamicColumns(String name, boolean readonly, ColumnExport export, boolean sortable,
			Function<ColumnResolution, DynamicColumnSet> columns, List<InputRef> inputs,
			ReactControlProvider display, ColumnBinding binding, ValueMismatches mismatches,
			CellCommand onActivate) {
		_name = name;
		_readonly = readonly;
		_export = export;
		_sortable = sortable;
		_columns = columns;
		_inputs = inputs;
		_display = display;
		_binding = binding;
		_mismatches = mismatches;
		_onActivate = onActivate;
	}

	/**
	 * Creates a {@link DynamicColumns} from configuration.
	 */
	@CalledByReflection
	public DynamicColumns(InstantiationContext context, Config config) {
		this(config.getName(), config.getReadonly(), ColumnExport.of(context, config),
			config.getSortable(), scripted(context, config), config.getInputs(),
			context.getInstance(config.getDisplay()),
			AbstractColumnDeclaration.binding(context, config.getFilter()), ValueMismatches.of(config),
			CellCommand.compile(context, config));
	}

	/**
	 * The columns the declared functions compute, reporting a declaration that says what its values
	 * are in more than one way, that edits values of a type nothing says, or that orders the values
	 * of columns that do not sort.
	 */
	private static Function<ColumnResolution, DynamicColumnSet> scripted(InstantiationContext context,
			Config config) {
		if (config.getType() != null && config.getColumnType() != null) {
			context.error("The type of the values is either named or computed, not both: columns '"
				+ config.getName() + "'.");
		}
		if (config.getUpdate() != null && config.getType() == null && config.getColumnType() == null) {
			context.error("Edited columns must declare the type of their values, so that it is known"
				+ " which control enters them: columns '" + config.getName() + "'.");
		}
		ColumnFunctions.checkOptions(context, config, Config.UPDATE, Config.OPTIONS, config.getType(),
			"columns '" + config.getName() + "'");
		if (!config.getSortable() && config.getComparator() != null) {
			context.error("Columns that are not '" + Config.SORTABLE + "' have no '" + Config.COMPARATOR
				+ "': columns '" + config.getName() + "'.");
		}
		return new ScriptedColumns(context, config);
	}

	@Override
	public List<String> declaredNames() {
		return List.of();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The channels every function of the declaration reads, the one computing the set of columns
	 * included, and the channels the declared filter reads.
	 * </p>
	 */
	@Override
	public List<InputRef> inputs() {
		return AbstractColumnDeclaration.union(_inputs, _binding.inputs());
	}

	@Override
	public List<ColumnSetup> resolve(ColumnResolution scope) {
		return columns(_columns.apply(scope), scope);
	}

	/**
	 * The columns standing for the objects of the given set: one column per object and in that
	 * order, each named after this declaration and the object it stands for, and each displayed as
	 * this declaration says.
	 *
	 * @param set
	 *        What the columns show.
	 * @param scope
	 *        What the columns are resolved against.
	 */
	public List<ColumnSetup> columns(DynamicColumnSet set, ColumnResolution scope) {
		List<ColumnSetup> result = new ArrayList<>();
		for (Object column : set.columns()) {
			if (column == null) {
				continue;
			}
			ColumnType type = set.type(column);
			Function<Object, Object> value = set.value(column);
			CellEditing editing = _readonly ? null
				: ValueCellEditing.forUpdate(type, value, set.update(column), set.canUpdate(column),
					set.options(column, type));

			result.add(new ColumnSetup(_name + NAME_SEPARATOR + set.name(column), set.label(column), type, value,
				scope.context(), _binding, set.width(column), editing, set.aggregate(column),
				set.comparator(column), !set.visible(column), _export, set.tooltip(column), set.cellClass(column),
				set.cellRole(column), _display, _sortable, set.align(column), set.exists(column), null, set.header(column),
				ChannelCondition.ALWAYS, null, _mismatches,
				_onActivate == null ? null : _onActivate.forColumn(column)));
		}
		return result;
	}

	/**
	 * The columns a configured {@link DynamicColumns} shows, computed by its declared functions.
	 */
	private static class ScriptedColumns implements Function<ColumnResolution, DynamicColumnSet> {

		private final InputFunction _columns;

		private final ItemFunction _columnName;

		private final Config.ColumnLabel _columnLabel;

		private final ItemFunction _columnType;

		private final ItemFunction _width;

		private final ItemFunction _align;

		private final ItemFunction _columnVisible;

		private final ItemFunction _columnExists;

		private final Config.ColumnAggregate _aggregate;

		private final ValueComparator _comparator;

		private final ColumnCellValueFunction _tooltip;

		private final ColumnCellValueFunction _cellClass;

		private final ColumnCellValueFunction _cellRole;

		private final ItemFunction _headerRole;

		private final ItemFunction _headerClass;

		private final ColumnFunctions _functions;

		private final TLModelPartRef _typeRef;

		private final boolean _multiple;

		private final String _name;

		/**
		 * Creates a {@link ScriptedColumns} from the declared expressions.
		 */
		ScriptedColumns(InstantiationContext context, Config config) {
			_columns = context.getInstance(config.getColumns());
			_columnName = context.getInstance(config.getColumnName());
			_columnLabel = context.getInstance(config.getColumnLabel());
			_columnType = context.getInstance(config.getColumnType());
			_width = context.getInstance(config.getWidth());
			_align = context.getInstance(config.getAlign());
			_columnVisible = context.getInstance(config.getColumnVisible());
			_columnExists = context.getInstance(config.getColumnExistsIf());
			_aggregate = context.getInstance(config.getAggregate());
			_comparator = context.getInstance(config.getComparator());
			_tooltip = context.getInstance(config.getTooltip());
			_cellClass = context.getInstance(config.getCellClass());
			_cellRole = context.getInstance(config.getCellRole());
			_headerRole = context.getInstance(config.getHeaderRole());
			_headerClass = context.getInstance(config.getHeaderClass());
			_functions = ColumnFunctions.ofColumn(context.getInstance(config.getValue()),
				context.getInstance(config.getUpdate()), context.getInstance(config.getCanUpdate()),
				context.getInstance(config.getOptions()),
				InputScript.inputs(config, config.descriptor().getProperty(Config.VALUE)));
			_typeRef = config.getType();
			_multiple = config.getMultiple();
			_name = config.getName();
		}

		@Override
		public DynamicColumnSet apply(ColumnResolution scope) {
			return new Resolved(scope);
		}

		/**
		 * The columns for one scope: the objects the declared function yields there, and what the
		 * other declared functions say about each of them.
		 */
		private class Resolved implements DynamicColumnSet {

			private final ColumnFunctions.Resolved _cells;

			private final List<?> _objects;

			private final ColumnType _declaredType;

			/**
			 * Creates a {@link Resolved} for the given scope.
			 */
			Resolved(ColumnResolution scope) {
				_cells = _functions.resolve(scope);
				// A denied read yields no dynamic columns, see InputScript.valueOrNone(...).
				_objects = SearchExpression.asList(InputScript.valueOrNone(_columns, _cells.values()));
				_declaredType = _typeRef == null ? ColumnType.UNRESOLVED
					: ColumnType.of(_typeRef.resolveType(scope.model()), _multiple);
			}

			@Override
			public List<?> columns() {
				return _objects;
			}

			@Override
			public String name(Object column) {
				if (_columnName != null) {
					return SearchExpression.asString(_columnName.apply(_cells.values(), column));
				}
				return MetaLabelProvider.INSTANCE.getLabel(column);
			}

			@Override
			public ResKey label(Object column) {
				Object label = _columnLabel == null ? column : _columnLabel.label(_cells.values(), column);
				if (label instanceof ResKey key) {
					return key;
				}
				return ResKey.text(MetaLabelProvider.INSTANCE.getLabel(label));
			}

			/**
			 * {@inheritDoc}
			 *
			 * <p>
			 * Where the type script reads a value the user must not read ({@link ReadDenied}), the
			 * type is unresolved, as for a script computing none.
			 * </p>
			 */
			@Override
			public ColumnType type(Object column) {
				if (_columnType == null) {
					return _declaredType;
				}
				Object type = ReadDenied.orElse(() -> _columnType.apply(_cells.values(), column), null);
				if (type == null) {
					return ColumnType.UNRESOLVED;
				}
				if (!(type instanceof TLType)) {
					throw new IllegalStateException("The columns of '" + _name + "' compute the type " + type
						+ ", which is not a model type.");
				}
				return ColumnType.of((TLType) type, _multiple);
			}

			/**
			 * {@inheritDoc}
			 *
			 * <p>
			 * Where the width script reads a value the user must not read ({@link ReadDenied}), the
			 * column has no declared width, as for a script computing none.
			 * </p>
			 */
			@Override
			public int width(Object column) {
				if (_width == null) {
					return 0;
				}
				Object width = ReadDenied.orElse(() -> _width.apply(_cells.values(), column), null);
				if (width == null) {
					return 0;
				}
				if (!(width instanceof Number number) || number.doubleValue() < 0) {
					throw new IllegalStateException("The columns of '" + _name + "' compute the width " + width
						+ ", which is not a non-negative number of pixels.");
				}
				return number.intValue();
			}

			/**
			 * {@inheritDoc}
			 *
			 * <p>
			 * Where the alignment script reads a value the user must not read ({@link ReadDenied}),
			 * the type of the values decides, as for a script computing none.
			 * </p>
			 */
			@Override
			public ColumnAlignment align(Object column) {
				if (_align == null) {
					return null;
				}
				Object align = ReadDenied.orElse(() -> _align.apply(_cells.values(), column), null);
				try {
					return ScriptConversions.toEnum(ColumnAlignment.class, align);
				} catch (ConfigurationException ex) {
					throw new IllegalStateException("The columns of '" + _name + "' compute the alignment '" + align
						+ "', which is none of: " + ScriptConversions.enumNames(ColumnAlignment.class) + ".", ex);
				}
			}

			/**
			 * {@inheritDoc}
			 *
			 * <p>
			 * Where the visibility script reads a value the user must not read ({@link ReadDenied}),
			 * the column is hidden.
			 * </p>
			 */
			@Override
			public boolean visible(Object column) {
				if (_columnVisible == null) {
					return true;
				}
				Object visible = ReadDenied.orElse(() -> _columnVisible.apply(_cells.values(), column), Boolean.FALSE);
				return visible == null || SearchExpression.isTrue(visible);
			}

			@Override
			public ChannelCondition exists(Object column) {
				ItemFunction exists = _columnExists;
				if (exists == null) {
					return ChannelCondition.ALWAYS;
				}
				InputValues values = _cells.values();
				return ChannelCondition.of(() -> exists.apply(values, column), _cells.channels());
			}

			@Override
			public Function<Object, Object> value(Object column) {
				return _cells.value(column);
			}

			@Override
			public BiConsumer<Object, Object> update(Object column) {
				return _cells.update(column);
			}

			@Override
			public Predicate<Object> canUpdate(Object column) {
				return _cells.canUpdate(column);
			}

			@Override
			public ValueCellEditing.Options options(Object column, ColumnType type) {
				return _cells.options(type, column);
			}

			@Override
			public Function<List<Object>, Object> aggregate(Object column) {
				if (_aggregate == null) {
					return null;
				}
				Config.ColumnAggregate aggregate = _aggregate;
				return members -> ReadDenied.orElse(() -> aggregate.aggregate(_cells.values(), members, column),
					ColumnProviderService.UNREADABLE);
			}

			@Override
			public Comparator<Object> comparator(Object column) {
				if (_comparator == null) {
					return null;
				}
				ValueComparator comparator = _comparator;
				return AbstractColumnDeclaration
					.order((value1, value2) -> comparator.compare(_cells.values(), value1, value2));
			}

			@Override
			public BiFunction<Object, Object, String> tooltip(Object column) {
				if (_tooltip == null) {
					return null;
				}
				ColumnCellValueFunction tooltip = _tooltip;
				return (row, value) -> ReadDenied.orElseGet(
					() -> AbstractColumnDeclaration.tooltipText(tooltip.apply(_cells.values(), row, column, value)),
					MaskedValues::placeholder);
			}

			@Override
			public BiFunction<Object, Object, String> cellClass(Object column) {
				if (_cellClass == null) {
					return null;
				}
				ColumnCellValueFunction cellClass = _cellClass;
				return (row, value) -> ReadDenied.orElse(
					() -> AbstractColumnDeclaration.cssClass(cellClass.apply(_cells.values(), row, column, value)),
					null);
			}

			@Override
			public BiFunction<Object, Object, ValueColor> cellRole(Object column) {
				if (_cellRole == null) {
					return null;
				}
				ColumnCellValueFunction cellRole = _cellRole;
				return (row, value) -> ReadDenied.orElse(
					() -> AbstractColumnDeclaration.valueColor(cellRole.apply(_cells.values(), row, column, value)),
					null);
			}

			@Override
			public ColumnHeader header(Object column) {
				ItemFunction role = _headerRole;
				ItemFunction cssClass = _headerClass;
				InputValues values = _cells.values();
				return ColumnHeader.of(role == null ? null : () -> role.apply(values, column),
					cssClass == null ? null : () -> cssClass.apply(values, column), _cells.channels());
			}

		}

	}

}
