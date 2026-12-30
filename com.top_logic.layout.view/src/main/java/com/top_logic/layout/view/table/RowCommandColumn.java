/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.ButtonAppearance;
import com.top_logic.layout.react.control.button.ButtonDisplayMode;
import com.top_logic.layout.react.control.button.ButtonSize;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.upload.FileChooserDisplay;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;

/**
 * Table columns offering a command on every row: one icon-only button per row, running the
 * command's action for that row.
 *
 * <p>
 * Such a column is {@link Column#pinnedEnd() pinned} to the end of the table - it acts on a row
 * instead of showing what the row is, so it stays at the right edge, out of the arrangement the
 * user makes. Each button follows the command's executability for its own row: a row the rules
 * reject shows a disabled button naming the reason as tooltip, a row they hide shows none.
 * </p>
 *
 * <p>
 * The columns are built from {@link ViewCommandModel}s, so any place holding configured commands
 * can offer them per row - a table's activation command, a row action, a row-level workflow step.
 * The model decides the button's icon, label, tooltip and state for a row (see
 * {@link ViewCommandModel#label(Object)}, {@link ViewCommandModel#tooltip(Object)},
 * {@link ViewCommandModel#image(Object)}, {@link ViewCommandModel#executability(Object)}); what pressing the button does is
 * the {@link RowCommand#action() action} of the command. A plain command runs its model with the
 * row as input ({@link RowCommand#of(ViewCommandModel, ThemeImage, ResKey)}); a
 * table's activation command activates the row through its table instead, so the row becomes the
 * selection before the command runs, exactly as for the activation gesture.
 * </p>
 *
 * @see RowCommands
 */
public class RowCommandColumn {

	/**
	 * Prefix of the generated {@link Column#name() column names}, one column per command.
	 *
	 * <p>
	 * The leading underscore keeps a generated name apart from the attribute names the data columns
	 * carry.
	 * </p>
	 */
	private static final String COLUMN_NAME_PREFIX = "_command-";

	/**
	 * The display width of a command column in pixels: room for one icon-only button, the width the
	 * action columns of an editable table use.
	 */
	public static final int WIDTH = 48;

	/**
	 * The {@link Column#cssClass() CSS class} of a command column.
	 *
	 * <p>
	 * A cell of such a column holds a button rather than text: it drops the padding a text cell
	 * needs and centers the button in the width the column has. The class is the shape the design
	 * system gives such a cell ({@code tl-table__cell--command}); it lands on the header cell of the
	 * column as well as on its data cells.
	 * </p>
	 */
	public static final String CSS_CLASS = "tl-table__cell--command";

	/**
	 * A command offered on every row of a table.
	 *
	 * @param <R>
	 *        The type of the rows.
	 * @param model
	 *        Decides the button's icon, label, tooltip and state for a row.
	 * @param action
	 *        What pressing the button of a row runs, called with that row.
	 * @param image
	 *        The button's icon for a command that has none for the row.
	 * @param label
	 *        The button's label for a command that has none for the row.
	 */
	public record RowCommand<R>(ViewCommandModel model, Consumer<? super R> action,
			ThemeImage image, ResKey label) {

		/**
		 * A row command whose button runs the given model with its row as input.
		 *
		 * @param model
		 *        The command to offer, deciding the button's state and run on a press.
		 * @param image
		 *        See {@link #image()}.
		 * @param label
		 *        See {@link #label()}.
		 */
		public static <R> RowCommand<R> of(ViewCommandModel model, ThemeImage image,
				ResKey label) {
			return new RowCommand<>(model, row -> model.execute(row), image, label);
		}
	}

	/**
	 * Builds one column per given command, in the given order.
	 *
	 * <p>
	 * A cell holds a single button, so each command becomes a column of its own: the buttons then
	 * line up in columns the user recognizes, and a command hidden for a row leaves an empty cell
	 * instead of shifting the buttons beside it.
	 * </p>
	 *
	 * @param commands
	 *        The commands to offer, in display order.
	 * @return The columns, to be appended to the table's columns.
	 */
	public static <R> List<Column<R, R>> columns(List<? extends RowCommand<R>> commands) {
		List<Column<R, R>> result = new ArrayList<>(commands.size());
		for (int n = 0, cnt = commands.size(); n < cnt; n++) {
			result.add(column(columnName(n), commands.get(n)));
		}
		return result;
	}

	/**
	 * The name of the column offering the command at the given index.
	 */
	static String columnName(int index) {
		return COLUMN_NAME_PREFIX + index;
	}

	/**
	 * Builds the column offering a single command.
	 *
	 * @param name
	 *        The {@link Column#name() name} of the column.
	 * @param command
	 *        The command to offer on every row.
	 * @return The column holding one button per row.
	 * @see #columns(List)
	 */
	public static <R> Column<R, R> column(String name, RowCommand<R> command) {
		return column(name, command, command.model()::executability);
	}

	/**
	 * Builds the column offering a single command.
	 *
	 * @param executability
	 *        The executability of the command for a row, asked when its cell is built.
	 */
	static <R> Column<R, R> column(String name, RowCommand<R> command,
			Function<? super R, ExecutableState> executability) {
		return DefaultColumn.<R, R> builder(name, row -> row)
			// A button column carries no header label - it would not fit the narrow width, and the
			// button in the cell names the command itself.
			.label(ResKey.text(""))
			.renderer(row -> renderCell(command, row, executability.apply(row)))
			.width(WIDTH)
			.cssClass(CSS_CLASS)
			.pinnedEnd(true)
			.build();
	}

	/**
	 * The cell content for one row: the button, or nothing where the command is hidden for that
	 * row.
	 */
	private static <R> CellContent renderCell(RowCommand<R> command, R row, ExecutableState state) {
		if (state.isHidden()) {
			return CellContent.EMPTY;
		}
		return new CellContent.Raw(
			(CellControlFactory) cellContext -> button(cellContext, command, row, state));
	}

	/**
	 * The button of one cell.
	 *
	 * @param cellContext
	 *        The context the cell control is created in.
	 * @param state
	 *        The command's executability for {@code row}, already known to be visible.
	 */
	private static <R> ReactButtonControl button(ReactContext cellContext, RowCommand<R> command, R row,
			ExecutableState state) {
		ViewCommandModel model = command.model();
		String label = label(command, row);
		Consumer<? super R> action = command.action();
		ReactButtonControl button = new ReactButtonControl(cellContext, label, unused -> action.accept(row));
		ThemeImage image = model.image(row);
		button.setImage(image != null ? image : command.image());
		button.setTooltip(tooltip(command, row, state, label));
		button.setDisplayMode(ButtonDisplayMode.ICON_ONLY);
		button.setAppearance(ButtonAppearance.GHOST);
		button.setSize(ButtonSize.SMALL);
		button.setDisabled(!state.isExecutable());
		button.setFileChooser(FileChooserDisplay.of(model));
		return button;
	}

	/**
	 * The button's tooltip: the reason the rules gave for rejecting the given row, else the
	 * command's own tooltip for it, else the label.
	 *
	 * @param state
	 *        The command's executability for {@code row}.
	 * @param label
	 *        The button's {@link #label(RowCommand, Object) label}.
	 */
	private static <R> String tooltip(RowCommand<R> command, R row, ExecutableState state, String label) {
		if (!state.isExecutable()) {
			ResKey reason = state.getI18NReasonKey();
			if (reason != null && reason != ResKey.NONE) {
				String text = Resources.getInstance().getString(reason);
				if (!text.isEmpty()) {
					return text;
				}
			}
		}
		String tooltip = command.model().tooltip(row);
		return tooltip != null ? tooltip : label;
	}

	/**
	 * The button's label: the command's own for the given row, or the fallback the caller supplied
	 * for a command having none.
	 */
	private static <R> String label(RowCommand<R> command, R row) {
		String label = command.model().label(row);
		return label != null ? label : Resources.getInstance().getString(command.label());
	}

}
