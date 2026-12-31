/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ButtonAppearance;
import com.top_logic.layout.react.control.table.CellContentReactAdapter;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.control.upload.FileChooserDisplay;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.table.CellContent;
import com.top_logic.table.CellExistence;
import com.top_logic.table.Column;
import com.top_logic.table.impl.DelegatingColumn;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;

/**
 * The commands the cell values of one table run when pressed, with their buttons following the
 * executability of the commands.
 *
 * <p>
 * Each {@link CellCommand} has one {@link ViewCommandModel} in the table, however many columns and
 * rows offer it. A cell decides for its own value, row and column when its button is built. When
 * something else the decision depends on changes, only the cells for which the command decides
 * differently are built again, see {@link CellStates}.
 * </p>
 *
 * @see CellCommandConfig#getOnActivate()
 */
public class CellCommands {

	private final ViewContext _context;

	private final Map<ViewCommand, ViewCommandModel> _models = new IdentityHashMap<>();

	/** The columns with a command, by their name. */
	private final Map<String, CommandColumn<?>> _columns = new HashMap<>();

	private final CellStates<Object> _states =
		// A cell showing an input or no value has no state, and no button that could be outdated.
		new CellStates<>((column, row) -> _columns.get(column).executability(row), false);

	/**
	 * Creates {@link CellCommands}.
	 *
	 * @param context
	 *        The context the commands run in.
	 */
	public CellCommands(ViewContext context) {
		_context = context;
	}

	/**
	 * The given column with the given command on the values of its cells. Only the content of the
	 * cells changes; what the column sorts, filters, searches and exports stays the same.
	 *
	 * @param column
	 *        The column to add the command to.
	 * @param command
	 *        The command to run.
	 * @param label
	 *        The heading of the column, {@code null} for none.
	 * @param cellValue
	 *        The cell value a value of the given column stands for, see
	 *        {@link ColumnBinding#cellValue(Object)}.
	 * @param edited
	 *        Whether the cell of a row shows an input, which takes the place of the button.
	 */
	public <V> Column<Object, V> decorate(Column<Object, V> column, CellCommand command, ResKey label,
			Function<Object, Object> cellValue, Predicate<Object> edited) {
		ViewCommandModel model =
			_models.computeIfAbsent(command.command(), unused -> command.createModel(_context));
		CommandColumn<V> result = new CommandColumn<>(column, command, model, label, cellValue, edited);
		_columns.put(column.name(), result);
		return result;
	}

	/**
	 * Keeps the buttons up to date while the given table is displayed.
	 *
	 * @param table
	 *        The table with the {@link #decorate decorated} columns.
	 * @param evaluation
	 *        Evaluates a decision about a cell as it is evaluated when the cell is built.
	 */
	public void follow(TableViewControl<?> table,
			Function<Supplier<ExecutableState>, ExecutableState> evaluation) {
		if (_columns.isEmpty()) {
			return;
		}
		_states.follow(table, () -> table, evaluation);
		for (ViewCommandModel model : _models.values()) {
			model.followForElements(table, _states::onChange);
		}
	}

	/**
	 * Whether the given cell value is one a command can be run for: neither nothing, nor a value the
	 * user may not see.
	 */
	private static boolean isOffered(Object value) {
		if (ColumnProviderService.isNoValue(value) || ColumnProviderService.hasUnreadable(value)) {
			return false;
		}
		if (value instanceof CharSequence text && text.toString().isBlank()) {
			return false;
		}
		if (value instanceof Iterable<?> values) {
			for (Object element : values) {
				if (!DiscoverRight.isMasked(element)) {
					return true;
				}
			}
			return false;
		}
		return !DiscoverRight.isMasked(value);
	}

	/**
	 * A column whose cell values run a command.
	 */
	private final class CommandColumn<V> extends DelegatingColumn<Object, V> {

		private final CellCommand _command;

		private final ViewCommandModel _model;

		private final ResKey _label;

		private final Function<Object, Object> _cellValue;

		private final Predicate<Object> _edited;

		CommandColumn(Column<Object, V> column, CellCommand command, ViewCommandModel model, ResKey label,
				Function<Object, Object> cellValue, Predicate<Object> edited) {
			super(column);
			_command = command;
			_model = model;
			_label = label;
			_cellValue = cellValue;
			_edited = edited;
		}

		@Override
		public CellContent renderCell(Object row) {
			CellContent content = super.renderCell(row);
			if (_edited.test(row) || !isOffered(commandValue(row))) {
				return content;
			}
			// The command decides when the cell is built: a table editing its rows may show an input
			// instead of this content.
			return new CellContent.Raw(new CellControlFactory() {
				@Override
				public ReactControl create(ReactContext context) {
					ExecutableState state = _states.decide(name(), row);
					return state.isHidden() ? CellContentReactAdapter.toControl(context, content)
						: button(row, content, state).create(context);
				}

				@Override
				public boolean update(ReactControl display) {
					ExecutableState state = _states.decide(name(), row);
					return !state.isHidden() && button(row, content, state).update(display);
				}
			}, content.tooltip());
		}

		/** The value the command runs with, {@code null} for a row the column has no cell for. */
		private Object commandValue(Object row) {
			CellExistence<Object> existence = existence().orElse(null);
			return existence != null && !existence.cellExists(row) ? null : _cellValue.apply(value(row));
		}

		/** The executability of the command for the cell of the given row. */
		ExecutableState executability(Object row) {
			Object value = commandValue(row);
			return isOffered(value) ? _model.executability(value, _command.arguments(row))
				: ExecutableState.NOT_EXEC_HIDDEN;
		}

		private CellControlFactory button(Object row, CellContent content, ExecutableState state) {
			return CellCommandButton.<Object> factory(_command, row, this::execute, (button, shown) -> {
				button.setLabel(accessibleName(shown));
				button.setContent(CellContentReactAdapter.toControl(button.getReactContext(), content));
				button.setAppearance(ButtonAppearance.LINK);
				button.setDisabled(!state.isExecutable());
				button.setTooltip(tooltip(state));
				button.setFileChooser(FileChooserDisplay.of(_model));
			});
		}

		private void execute(Object row) {
			Object value = commandValue(row);
			if (!isOffered(value)) {
				// The value is gone since the button was built.
				throw CommandErrors.notExecutable(ExecutableState.NOT_EXEC_HIDDEN);
			}
			_model.execute(value, _command.arguments(row));
		}

		/** The reason a disabled command gives; an enabled one leaves the tooltip to the cell. */
		private String tooltip(ExecutableState state) {
			if (state.isExecutable()) {
				return null;
			}
			ResKey reason = state.getI18NReasonKey();
			return reason == null || reason == ResKey.NONE ? null : Resources.getInstance().getString(reason);
		}

		/** What the button is called: the text of the value, followed by the heading of the column. */
		private String accessibleName(Object row) {
			Resources resources = Resources.getInstance();
			String heading = _label == null ? "" : resources.getString(_label);
			String text = searchText(row);
			if (text == null || text.isBlank()) {
				return heading;
			}
			return heading.isBlank() ? text
				: resources.getString(I18NConstants.CELL_COMMAND_NAME__VALUE_COLUMN.fill(text, heading));
		}

	}

}
