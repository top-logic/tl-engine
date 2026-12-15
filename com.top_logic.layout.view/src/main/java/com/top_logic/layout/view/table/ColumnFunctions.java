/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.AttributeOptions;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.TLType;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.util.error.TopLogicException;

/**
 * The functions a column computes its cells from: the value a row shows, what an edit of that value
 * writes, which rows offer the edit, and which options an edited value is chosen from.
 *
 * <p>
 * Every function sees the values of the inputs, then the row, then
 * whatever the column binds behind it - the object one column of a computed set stands for, for
 * instance. An update sees the entered value last. A column computing its value from the row alone
 * binds nothing and is described by the same functions.
 * </p>
 */
public class ColumnFunctions {

	/**
	 * A function of a cell, taking the values of the inputs, the row and what the column binds
	 * behind the row.
	 */
	private interface Cell {
		/**
		 * Applies the function to the given row.
		 */
		Object apply(InputValues inputs, Object row, Object[] bound);
	}

	/**
	 * The function writing a value entered into a cell, taking the values of the inputs, the row,
	 * what the column binds behind the row and the entered value.
	 */
	private interface Update {
		/**
		 * Writes the given entered value for the given row.
		 */
		Object apply(InputValues inputs, Object row, Object[] bound, Object edited);
	}

	private final Cell _value;

	private final Update _update;

	private final Cell _canUpdate;

	private final Cell _options;

	private final List<InputRef> _inputs;

	/**
	 * Creates the {@link ColumnFunctions} of a column computing its cells from the row alone, which
	 * binds nothing behind the row.
	 *
	 * @param value
	 *        Computes the cell value, applied to every row of the column.
	 * @param update
	 *        Writes an edited cell value, {@code null} for a column that is displayed but not
	 *        edited.
	 * @param canUpdate
	 *        Decides whether the cell of a row is edited, {@code null} where every row of an edited
	 *        column offers the edit, and for a column whose edit condition is applied by its
	 *        declaration, see {@link AbstractColumnDeclaration.Config#getCanUpdate()}.
	 * @param options
	 *        Computes the options an edited value is chosen from, {@code null} where the options
	 *        are those of the type of the values.
	 * @param inputs
	 *        References to the channels whose values the functions see, see
	 *        {@link InputScript#inputs(com.top_logic.basic.config.ConfigurationItem, com.top_logic.basic.config.PropertyDescriptor)}.
	 */
	public static ColumnFunctions ofRow(ItemFunction value, CellFunction update, ItemFunction canUpdate,
			ItemFunction options, List<InputRef> inputs) {
		return new ColumnFunctions(
			value == null ? null : (values, row, bound) -> value.apply(values, row),
			update == null ? null : (values, row, bound, edited) -> update.apply(values, row, edited),
			canUpdate == null ? null : (values, row, bound) -> canUpdate.apply(values, row),
			options == null ? null : (values, row, bound) -> options.apply(values, row),
			inputs);
	}

	/**
	 * Creates the {@link ColumnFunctions} of a set of computed columns, each of which binds the
	 * object it stands for behind the row.
	 *
	 * @param value
	 *        Computes the cell value, applied to every row of a column.
	 * @param update
	 *        Writes an edited cell value, {@code null} for columns that are displayed but not
	 *        edited.
	 * @param canUpdate
	 *        Decides whether the cell of a row is edited, {@code null} where every row of an edited
	 *        column offers the edit.
	 * @param options
	 *        Computes the options an edited value is chosen from, {@code null} where the options
	 *        are those of the type of the values.
	 * @param inputs
	 *        References to the channels whose values the functions see, see
	 *        {@link InputScript#inputs(com.top_logic.basic.config.ConfigurationItem, com.top_logic.basic.config.PropertyDescriptor)}.
	 */
	public static ColumnFunctions ofColumn(ColumnCellFunction value, ColumnCellValueFunction update,
			ColumnCellFunction canUpdate, ColumnCellFunction options, List<InputRef> inputs) {
		return new ColumnFunctions(
			value == null ? null : (values, row, bound) -> value.apply(values, row, bound[0]),
			update == null ? null : (values, row, bound, edited) -> update.apply(values, row, bound[0], edited),
			canUpdate == null ? null : (values, row, bound) -> canUpdate.apply(values, row, bound[0]),
			options == null ? null : (values, row, bound) -> options.apply(values, row, bound[0]),
			inputs);
	}

	private ColumnFunctions(Cell value, Update update, Cell canUpdate, Cell options, List<InputRef> inputs) {
		_value = value;
		_update = update;
		_canUpdate = canUpdate;
		_options = options;
		_inputs = inputs;
	}

	/**
	 * Reports options declared where nothing is chosen from them: at a column that is not edited,
	 * or at one whose values are of a named type that is entered rather than chosen - a type other
	 * than a class or an enumeration.
	 *
	 * @param context
	 *        Where a misconfiguration is reported.
	 * @param config
	 *        The configuration of the column.
	 * @param update
	 *        The name of the property writing an edited cell value.
	 * @param options
	 *        The name of the property computing the options.
	 * @param type
	 *        The type the column names for its values, {@code null} where it names none.
	 * @param column
	 *        How a message refers to the column.
	 */
	public static void checkOptions(InstantiationContext context, ConfigurationItem config, String update,
			String options, TLModelPartRef type, String column) {
		if (config.value(config.descriptor().getProperty(options)) == null) {
			return;
		}
		if (config.value(config.descriptor().getProperty(update)) == null) {
			context.error("Options are chosen from in an edited cell only, but " + column + " declares '"
				+ options + "' without '" + update + "'.");
		}
		if (type == null) {
			return;
		}
		TLType resolved;
		try {
			resolved = type.resolveType();
		} catch (TopLogicException ex) {
			context.error("The type '" + type.qualifiedName() + "' of " + column + " cannot be resolved.", ex);
			return;
		}
		if (resolved != null && !AttributeOptions.isStructuralSelect(resolved)) {
			context.error("A value of type '" + type.qualifiedName() + "' is entered rather than chosen, but " + column
				+ " declares '" + options + "'.");
		}
	}

	/**
	 * References to the channels whose values each of the functions sees.
	 */
	public List<InputRef> inputs() {
		return _inputs;
	}

	/**
	 * Whether an edited cell value is written back, so that the column is edited at all.
	 */
	public boolean updates() {
		return _update != null;
	}

	/**
	 * These functions with the declared inputs resolved to the channels they name.
	 *
	 * @param scope
	 *        What the column is resolved against, holding the session the channels belong to.
	 */
	public Resolved resolve(ColumnResolution scope) {
		return new Resolved(ChannelInputs.resolve(scope.context(), _inputs));
	}

	/**
	 * The functions of a column with its inputs at hand, as the table applies them to its rows.
	 *
	 * <p>
	 * Each of them takes the arguments the column binds behind the row, so that one declaration
	 * standing for a whole set of columns tells its columns apart by what it binds.
	 * </p>
	 */
	public class Resolved {

		private final List<ViewChannel> _channels;

		private final InputValues _values;

		/**
		 * Creates a {@link Resolved} reading the given channels.
		 */
		Resolved(List<ViewChannel> channels) {
			_channels = channels;
			_values = ChannelInputs.values(_inputs, channels);
		}

		/**
		 * Reads the cell value from a row.
		 *
		 * <p>
		 * Where the value script reads a value the user must not read ({@link ReadDenied}), the
		 * cell value is the {@link ColumnProviderService#UNREADABLE} marker, so that the cell
		 * behaves like the cell of an attribute the user must not read: it shows the placeholder,
		 * is not edited, and is sorted, filtered and exported as such.
		 * </p>
		 *
		 * @param bound
		 *        The arguments the column binds behind the row.
		 */
		public Function<Object, Object> value(Object... bound) {
			Cell value = _value;
			return row -> ReadDenied.orElse(() -> value.apply(_values, row, bound), ColumnProviderService.UNREADABLE);
		}

		/**
		 * Writes an edited cell value, receiving the row and the entered value, or {@code null} for
		 * a column that is displayed but not edited.
		 *
		 * @param bound
		 *        The arguments the column binds behind the row, ahead of the entered value.
		 */
		public BiConsumer<Object, Object> update(Object... bound) {
			Update update = _update;
			if (update == null) {
				return null;
			}
			return (row, edited) -> update.apply(_values, row, bound, edited);
		}

		/**
		 * Which rows offer the edit, or {@code null} where every row does. A row on which the
		 * condition reads a value the user must not read ({@link ReadDenied}) does not offer it.
		 *
		 * @param bound
		 *        The arguments the column binds behind the row.
		 */
		public Predicate<Object> canUpdate(Object... bound) {
			Cell canUpdate = _canUpdate;
			if (canUpdate == null) {
				return null;
			}
			return row -> SearchExpression.isTrue(ReadDenied.orElse(() -> canUpdate.apply(_values, row, bound), false));
		}

		/**
		 * The options the edited value of a row is chosen from, or {@code null} where a value of
		 * the given type is entered rather than chosen, see
		 * {@link ValueCellEditing#options(ColumnType, Function)}.
		 *
		 * <p>
		 * An object deleted in the values the options are computed from is passed on as nothing.
		 * </p>
		 *
		 * @param type
		 *        What the column's values are.
		 * @param bound
		 *        The arguments the column binds behind the row.
		 */
		public ValueCellEditing.Options options(ColumnType type, Object... bound) {
			Cell options = _options;
			if (options == null) {
				return ValueCellEditing.options(type, null);
			}
			InputValues values = _values;
			InputValues existing = new InputValues() {
				@Override
				public List<String> names() {
					return values.names();
				}

				@Override
				public Object get(int index) {
					return DeletedObjects.withoutDeleted(values.get(index));
				}
			};
			return ValueCellEditing.options(type, row -> {
				Object[] existingBound = new Object[bound.length];
				for (int n = 0; n < bound.length; n++) {
					existingBound[n] = DeletedObjects.withoutDeleted(bound[n]);
				}
				return options.apply(existing, DeletedObjects.withoutDeleted(row), existingBound);
			});
		}

		/**
		 * How a cell of the column is edited: through the update function, on the rows the
		 * predicate accepts, choosing the value from the {@link #options(ColumnType, Object...)
		 * options} where it is not entered.
		 *
		 * @param type
		 *        What the column's values are, deciding which control enters them.
		 * @param value
		 *        Reads the cell value from a row, so that the edited field shows what the column
		 *        does.
		 * @param bound
		 *        The arguments the column binds behind the row.
		 * @return {@code null} for a column that is not edited, see
		 *         {@link ValueCellEditing#forUpdate(ColumnType, Function, BiConsumer, Predicate, ValueCellEditing.Options)}.
		 */
		public CellEditing editing(ColumnType type, Function<Object, Object> value, Object... bound) {
			return ValueCellEditing.forUpdate(type, value, update(bound), canUpdate(bound), options(type, bound));
		}

		/**
		 * The channels whose values the functions see.
		 */
		public List<ViewChannel> channels() {
			return _channels;
		}

		/**
		 * The current values of the inputs, as the functions see them.
		 */
		public InputValues values() {
			return _values;
		}

	}

}
