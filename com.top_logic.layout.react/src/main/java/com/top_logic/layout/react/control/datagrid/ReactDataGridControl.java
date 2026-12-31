/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.datagrid;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import jakarta.servlet.http.Part;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.scripting.recorder.ref.ModelName;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ScriptingItem;
import com.top_logic.layout.react.control.ScriptingModelKey;
import com.top_logic.layout.react.control.dnd.AcceptedKinds;
import com.top_logic.layout.react.control.dnd.DragSourceControl;
import com.top_logic.layout.react.control.dnd.DraggedObject;
import com.top_logic.layout.react.control.dnd.DropArguments;
import com.top_logic.layout.react.control.dnd.DropCell;
import com.top_logic.layout.react.control.dnd.DropEvent;
import com.top_logic.layout.react.control.dnd.DropLocation;
import com.top_logic.layout.react.control.dnd.DropMarker;
import com.top_logic.layout.react.control.dnd.DropMode;
import com.top_logic.layout.react.control.dnd.DropPlace;
import com.top_logic.layout.react.control.dnd.DropProbeArguments;
import com.top_logic.layout.react.control.dnd.DropRequest;
import com.top_logic.layout.react.control.dnd.DropSupport;
import com.top_logic.layout.react.control.dnd.DropTarget;
import com.top_logic.layout.react.control.dnd.DropUploadArguments;
import com.top_logic.layout.react.control.dnd.DropVerdict;
import com.top_logic.layout.react.control.dnd.DropZone;
import com.top_logic.layout.react.control.dnd.FileDropProbeArguments;
import com.top_logic.layout.react.control.identity.CombinedIdentities;
import com.top_logic.layout.react.control.identity.DisplayedObjectId;
import com.top_logic.layout.react.control.identity.ObjectIdIndex;
import com.top_logic.layout.react.control.identity.ObjectIdentities;
import com.top_logic.layout.react.control.identity.ProjectionMode;
import com.top_logic.layout.react.control.selection.ItemSelection;
import com.top_logic.layout.react.control.selection.ItemSelector;
import com.top_logic.layout.react.control.upload.UploadArguments;
import com.top_logic.table.SelectionMode;
import com.top_logic.tool.execution.ExecutableState;

import de.haumacher.msgbuf.data.DataObject;

/**
 * A grid of cards in columns and, optionally, rows (the client component {@link #REACT_MODULE}).
 *
 * <p>
 * The grid is model-agnostic: what it displays is handed to it either as a list of {@link Column
 * columns} ({@link #setColumns(List)}), each standing for a column value and holding the
 * {@link Card cards} of the objects in that column, or as the {@link ColumnHeader column headers}
 * together with a list of {@link Row rows} ({@link #setRows(List, List)}), each standing for a row
 * value and holding per column the cards of the cell of that row and column. The cards of a cell
 * are in display order. A card is an arbitrary control built by the caller around one object. The
 * grid keeps the client keys stable: a column value, a row value, a cell and an object keep their
 * key across updates for as long as they are displayed, so the client reuses what it renders for
 * them, even for a card that changes its cell. Equal objects may be displayed by several cards, each
 * with a key of its own, which are selected together.
 * </p>
 *
 * <p>
 * Clicking a card makes its object the {@link #getSelection() selection} and reports it to the
 * {@link #setSelectionListener(Consumer) selection listener}; the selected cards are highlighted.
 * {@link #setSelection(Collection)} highlights the cards of objects without a report, so a selection
 * that arrives from elsewhere is displayed as well. In the {@link #setSelectionMode(SelectionMode)
 * selection mode} {@link SelectionMode#MULTI}, a click that {@link SelectCardArguments#isToggle()
 * toggles} adds a card to the selection or takes it out again, and one that
 * {@link SelectCardArguments#isRange() extends} the selection adds the cards from the card clicked
 * last up to the clicked one, in display order: the rows from first to last, within a row the
 * columns from first to last, the cards of each cell from top to bottom.
 * </p>
 *
 * <p>
 * A {@link #setSelectable(Predicate) condition} locks single cards: such a card is displayed, but
 * cannot be selected.
 * </p>
 *
 * <p>
 * State:
 * </p>
 * <ul>
 * <li>{@link #COLUMNS}: the columns, each a map of {@link #COLUMN_KEY}, {@link #COLUMN_LABEL} and
 * {@link #COLUMN_COUNT} (the number of cards in the column, over all rows), and {@link #COLUMN_WIDTH}
 * for a column with a width of its own. In a grid without rows,
 * a column also holds its cards under {@link #COLUMN_CARDS}, a list of maps of {@link #CARD_KEY} and
 * {@link #CARD_CONTENT} (the card's child control), and {@link #CARD_LOCKED} for a card that cannot
 * be selected.</li>
 * <li>{@link #ROWS}: the rows of a grid with rows, empty for a grid without rows; each a map of
 * {@link #ROW_KEY}, {@link #ROW_LABEL}, {@link #ROW_COUNT} and {@link #ROW_CELLS}, the latter a
 * list of the row's cells in the order of the {@link #COLUMNS}, each a map of {@link #CELL_KEY} and
 * {@link #CELL_CARDS}, the cards as in a column of a grid without rows.</li>
 * <li>{@link #SHOW_COUNTS}, {@link #SHOW_COLUMN_HEADERS}, {@link #SHOW_ROW_HEADERS}: whether the
 * headers show the number of cards, and whether the headers of the columns and of the rows are
 * displayed at all; {@link #COLUMN_SIZING}: how wide the columns without a {@link #COLUMN_WIDTH}
 * are.</li>
 * <li>{@link #SELECTED}: the keys of the displayed selected cards.</li>
 * <li>{@link #MULTI_SELECT}: whether several cards may be selected.</li>
 * <li>{@link #DRAG_ENABLED}, {@link #DRAG_KIND}: whether cards are dragged, and the kind of such a
 * drag; while they are, each card descriptor tells by {@link #CARD_DRAGGABLE} whether that card
 * may be dragged.</li>
 * <li>{@link #DROP_ACCEPTS_ANY}, {@link #DROP_ACCEPTS}: whether a drop on the grid is accepted of
 * any drag, and otherwise the kinds a drop is accepted of;
 * {@link #REORDER}: whether a drop within a cell reorders it; {@link #DROP_VERDICTS}: the
 * answers to the probes of the running drag.</li>
 * <li>{@link #FILE_DROPS}: the operations offered for files dragged from outside the browser;
 * {@link #FILE_DROP_VERDICTS}: the answers to the probes of the dragged files.</li>
 * </ul>
 *
 * <p>
 * Cards are dragged like the rows of a table (the grid is a {@link DragSourceControl}), and a cell
 * is a drop target - in a grid without rows, the cell of a column is the column itself. A drop
 * names either the cell (by the key of the cell, in a grid without rows by the key of the column;
 * the {@link DropZone#NONE zone beside the cards}, appending to it) or a card of it and its
 * {@link DropZone#UPPER upper} or {@link DropZone#LOWER lower} part (inserting before or after that
 * card). A drop of objects coming from another cell, or from elsewhere, is applied by the
 * {@link #setDropTarget(DropTarget) drop target}: an operation {@link DropMode#ONTO onto an item}
 * receives the cell as its {@link DropLocation.Onto target}, a {@link DropCell} of the column value
 * and the row value ({@code null} in a grid without rows), an {@link DropMode#ORDERED insertion}
 * the column value as {@link DropLocation.Insert#parent() parent} and the card the objects are
 * inserted before, an operation on the {@link DropMode#CONTROL grid as a whole} no reference
 * object. Where the grid has a {@link #setReorder(Reorder) reorder function}, it then receives the
 * cell's objects in their new order, the dropped objects placed where they were dropped; a drop
 * within the cell the objects are already in is applied by the reorder function alone, and is not
 * accepted without one. The client moves a card by Alt and an arrow key as well, with the same command
 * a drop sends: up and down also into the cell of the previous or next row.
 * </p>
 *
 * <p>
 * Files dragged from outside the browser are dropped on the same places, and the drop target gets
 * the same locations for them. The target creates the objects a file becomes, so the reorder function
 * has no part in such a drop.
 * </p>
 */
public class ReactDataGridControl extends ReactControl implements DragSourceControl, ItemSelector, UploadHandler {

	/** Name of the client component rendering the grid. */
	public static final String REACT_MODULE = "TLDataGrid";

	/** State key of the list of column descriptors. */
	public static final String COLUMNS = "columns";

	/** State key of the list of row descriptors. */
	public static final String ROWS = "rows";

	/** State key of the list of the keys of the selected cards. */
	public static final String SELECTED = "selected";

	/** State key telling the client whether several cards may be selected. */
	public static final String MULTI_SELECT = "multiSelect";

	/** State key telling the client whether the headers show the number of cards. */
	public static final String SHOW_COUNTS = "showCounts";

	/** State key telling the client whether the headers of the columns are displayed. */
	public static final String SHOW_COLUMN_HEADERS = "showColumnHeaders";

	/** State key telling the client whether the headers of the rows are displayed. */
	public static final String SHOW_ROW_HEADERS = "showRowHeaders";

	/**
	 * State key of the {@link ColumnSizing#getExternalName() name} of the {@link ColumnSizing} of the
	 * columns without a {@link #COLUMN_WIDTH}.
	 */
	public static final String COLUMN_SIZING = "columnSizing";

	/** Key of a column descriptor holding the column's stable key. */
	public static final String COLUMN_KEY = "key";

	/** Key of a column descriptor holding the column's label. */
	public static final String COLUMN_LABEL = "label";

	/** Key of a column descriptor holding the number of cards in the column. */
	public static final String COLUMN_COUNT = "count";

	/**
	 * Key of a column descriptor holding the width of the column in pixels, absent for a column whose
	 * width the {@link #COLUMN_SIZING} decides.
	 */
	public static final String COLUMN_WIDTH = "width";

	/** Key of a column descriptor holding the list of card descriptors, in a grid without rows. */
	public static final String COLUMN_CARDS = "cards";

	/** Key of a row descriptor holding the row's stable key. */
	public static final String ROW_KEY = "key";

	/** Key of a row descriptor holding the row's label. */
	public static final String ROW_LABEL = "label";

	/** Key of a row descriptor holding the number of cards in the row. */
	public static final String ROW_COUNT = "count";

	/** Key of a row descriptor holding the list of cell descriptors, in the order of the columns. */
	public static final String ROW_CELLS = "cells";

	/** Key of a cell descriptor holding the cell's stable key. */
	public static final String CELL_KEY = "key";

	/** Key of a cell descriptor holding the list of card descriptors. */
	public static final String CELL_CARDS = "cards";

	/** Key of a card descriptor holding the card's stable key. */
	public static final String CARD_KEY = "key";

	/** Key of a card descriptor holding the card's content control. */
	public static final String CARD_CONTENT = "content";

	/**
	 * Role of the node of a card in the headless projection, which holds the operable controls of
	 * the card's content, see {@link #scriptingItems()}.
	 */
	public static final String ITEM_CARD = "card";

	/** Key of a card descriptor telling whether the card may be dragged, present while cards are. */
	public static final String CARD_DRAGGABLE = "draggable";

	/**
	 * Key of a card descriptor that is {@code true} for a card that cannot be
	 * {@link #setSelectable(Predicate) selected}, and absent for every other card. The card in the
	 * headless projection has the same entry.
	 */
	public static final String CARD_LOCKED = "locked";

	/** @see DropSupport#DRAG_ENABLED */
	public static final String DRAG_ENABLED = DropSupport.DRAG_ENABLED;

	/** @see DropSupport#DRAG_KIND */
	public static final String DRAG_KIND = DropSupport.DRAG_KIND;

	/** @see DropSupport#DROP_ACCEPTS_ANY */
	public static final String DROP_ACCEPTS_ANY = DropSupport.DROP_ACCEPTS_ANY;

	/** @see DropSupport#DROP_ACCEPTS */
	public static final String DROP_ACCEPTS = DropSupport.DROP_ACCEPTS;

	/** @see DropSupport#DROP_VERDICTS */
	public static final String DROP_VERDICTS = DropSupport.DROP_VERDICTS;

	/** @see DropSupport#FILE_DROPS */
	public static final String FILE_DROPS = DropSupport.FILE_DROPS;

	/** @see DropSupport#FILE_DROP_VERDICTS */
	public static final String FILE_DROP_VERDICTS = DropSupport.FILE_DROP_VERDICTS;

	/** State key telling the client whether a drop within a cell reorders it. */
	public static final String REORDER = "reorder";

	/** @see DropSupport#CMD_DROP */
	public static final String CMD_DROP = DropSupport.CMD_DROP;

	/** @see DropSupport#CMD_DROP_PROBE */
	public static final String CMD_DROP_PROBE = DropSupport.CMD_DROP_PROBE;

	/** @see DropSupport#CMD_FILE_DROP_PROBE */
	public static final String CMD_FILE_DROP_PROBE = DropSupport.CMD_FILE_DROP_PROBE;

	/** Command selecting a card by its key, see {@link SelectCardArguments}. */
	public static final String CMD_SELECT_CARD = "selectCard";

	/**
	 * A column of a grid without rows.
	 *
	 * @param value
	 *        The value the column stands for; its key on the client stays the same as long as the
	 *        value is displayed.
	 * @param label
	 *        The label displayed in the column's header.
	 * @param width
	 *        The width of the column in pixels, {@code null} for a column whose width the
	 *        {@link ReactDataGridControl#setColumnSizing(ColumnSizing) column sizing} decides.
	 * @param cards
	 *        The cards of the column, in display order.
	 */
	public record Column(Object value, String label, Double width, List<Card> cards) {

		/**
		 * Creates a {@link Column} without a width of its own.
		 */
		public Column(Object value, String label, List<Card> cards) {
			this(value, label, null, cards);
		}
	}

	/**
	 * The header of a column of a grid with rows.
	 *
	 * @param value
	 *        The value the column stands for; its key on the client stays the same as long as the
	 *        value is displayed.
	 * @param label
	 *        The label displayed in the column's header.
	 * @param width
	 *        The width of the column in pixels, {@code null} for a column whose width the
	 *        {@link ReactDataGridControl#setColumnSizing(ColumnSizing) column sizing} decides.
	 */
	public record ColumnHeader(Object value, String label, Double width) {

		/**
		 * Creates a {@link ColumnHeader} of a column without a width of its own.
		 */
		public ColumnHeader(Object value, String label) {
			this(value, label, null);
		}
	}

	/**
	 * A row of a grid with rows.
	 *
	 * @param value
	 *        The value the row stands for; its key on the client stays the same as long as the
	 *        value is displayed.
	 * @param label
	 *        The label displayed in the row's header.
	 * @param cells
	 *        The cards of the row's cells, one list per column in the order of the columns, each in
	 *        display order.
	 */
	public record Row(Object value, String label, List<List<Card>> cells) {
		// Pure data.
	}

	/**
	 * A card of the grid.
	 *
	 * @param item
	 *        The object the card displays; its key on the client stays the same as long as the
	 *        object is displayed.
	 * @param content
	 *        The control rendering the card. Its life cycle belongs to the caller: a content control
	 *        that is no longer displayed is not cleaned up by the grid.
	 */
	public record Card(Object item, ReactControl content) {
		// Pure data.
	}

	/**
	 * Puts the objects of a cell into a new order.
	 */
	@FunctionalInterface
	public interface Reorder {

		/**
		 * Gives the objects of a cell the given order.
		 *
		 * @param column
		 *        The column value of the cell.
		 * @param row
		 *        The row value of the cell, {@code null} in a grid without rows.
		 * @param objects
		 *        The objects of the cell in their new order: the objects it displayed when the drop
		 *        was made, with the dropped objects at the position they were dropped at.
		 */
		void reorder(Object column, Object row, List<?> objects);

	}

	/**
	 * A drop resolved to what it does on the grid: either the request to put to the drop target
	 * together with the target cell and its new order, or the reason it cannot be made.
	 *
	 * @param request
	 *        The drop as put to the drop target, {@code null} if it is refused.
	 * @param moved
	 *        The client keys of the displayed cards of the dropped objects, one for each object,
	 *        {@code null} for an object the grid does not display; {@code null} if it is refused.
	 * @param cell
	 *        The cell the drop is made in, {@code null} if it is refused.
	 * @param place
	 *        Where on the grid the drop is made: the column of the target cell as parent and the
	 *        card the objects are inserted before, {@code null} if it is refused.
	 * @param order
	 *        The objects of the target cell in the order the drop gives them, {@code null} if it is
	 *        refused.
	 * @param refusal
	 *        Why the drop cannot be made, {@code null} if it can.
	 */
	private record GridDrop(DropRequest request, List<String> moved, DropCell cell, DropLocation.Insert place,
			List<Object> order, ResKey refusal) {

		static GridDrop refused(ResKey reason) {
			return new GridDrop(null, null, null, null, null, reason);
		}

	}

	/**
	 * A place on the grid a drop is made at: a cell, beside its cards or at one of them, or beside the
	 * cells.
	 *
	 * @param cell
	 *        The cell, {@code null} beside the cells.
	 * @param cellKey
	 *        The client key of the cell, {@code null} beside the cells.
	 * @param cardKey
	 *        The client key of the card the drop names, {@code null} beside the cards.
	 * @param zone
	 *        The zone of the card, or of the cell: {@link DropZone#NONE} beside its cards,
	 *        {@link DropZone#MIDDLE} for the cell taken as a whole.
	 * @param beforeKey
	 *        The client key of the card an insertion is made before, {@code null} for appending.
	 * @param before
	 *        The object of that card, {@code null} for appending.
	 */
	private record GridDropPlace(DropCell cell, String cellKey, String cardKey, DropZone zone, String beforeKey,
			Object before) implements DropPlace {

		/**
		 * The {@link DropMode#ORDERED insertion} made here, {@code null} if the place is not one
		 * between or beside the cards.
		 */
		DropLocation.Insert insertion() {
			if (cell == null) {
				return null;
			}
			boolean inserting =
				cardKey == null ? zone == DropZone.NONE : zone == DropZone.UPPER || zone == DropZone.LOWER;
			return inserting ? new DropLocation.Insert(cell.column(), before) : null;
		}

		@Override
		public DropLocation location(DropMode mode) {
			return switch (mode) {
				case CONTROL -> new DropLocation.Control();
				case ONTO -> cell == null ? null : new DropLocation.Onto(cell);
				case ORDERED -> insertion();
			};
		}

		@Override
		public DropMarker marker(DropLocation location) {
			if (location instanceof DropLocation.Control) {
				return DropMarker.CONTROL;
			}
			if (location instanceof DropLocation.Insert && cardKey != null) {
				return zone == DropZone.UPPER ? DropMarker.BEFORE : DropMarker.AFTER;
			}
			return DropMarker.INTO;
		}

		@Override
		public String markerKey(DropMarker marker) {
			return switch (marker) {
				case CONTROL -> null;
				case INTO -> cellKey;
				case BEFORE, AFTER -> cardKey;
			};
		}

	}

	/** Client keys of the displayed column values. */
	private final ObjectIdIndex _columnKeys;

	/** Client keys of the displayed row values, empty in a grid without rows. */
	private final ObjectIdIndex _rowKeys;

	/** Client keys of the displayed cells, empty in a grid without rows. */
	private final ObjectIdIndex _cellKeys;

	/** The identities of the displayed cards, columns, cells and rows, see {@link #objectIdentities()}. */
	private final ObjectIdentities _identities;

	/** Cell of each displayed card, by the client key of the card. */
	private final Map<String, DropCell> _cellOfCard = new HashMap<>();

	/** The client keys of the displayed cards of each cell, in display order. */
	private final Map<DropCell, List<String>> _cardsOfCell = new HashMap<>();

	/** The displayed column headers. */
	private List<ColumnHeader> _columns = List.of();

	/**
	 * The displayed rows; in a grid without rows, a single row of the value {@code null} holding the
	 * cards of the columns.
	 */
	private List<Row> _rows = List.of();

	/** Whether the grid displays rows, see {@link #setRows(List, List)}. */
	private boolean _hasRows;

	/** Whether cards may be dragged at all. */
	private boolean _dragEnabled;

	/** The kind of a drag of cards, {@code null} for a drag without a kind. */
	private String _dragKind;

	/** Which objects may be dragged while {@link #_dragEnabled} is set, {@code null} for all. */
	private Predicate<Object> _draggable;

	/** What a drop gives a cell a new order with, {@code null} while cells are not reordered. */
	private Reorder _reorder;

	/**
	 * The drop protocol shared with every control accepting drops. Its {@link DropSupport#getTarget()
	 * target} is what a drop of files or of objects from another cell is done with.
	 */
	private final DropSupport _dropSupport = new DropSupport(this);

	/** The client keys of the displayed objects and the selection among them. */
	private final ItemSelection _cards;

	/**
	 * Creates an empty {@link ReactDataGridControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 */
	public ReactDataGridControl(ReactContext context) {
		super(context, null, REACT_MODULE);
		_cards = new ItemSelection(context::allocateId, keys -> putState(SELECTED, keys));
		_columnKeys = new ObjectIdIndex(context::allocateId);
		_rowKeys = new ObjectIdIndex(context::allocateId);
		_cellKeys = new CellIndex(context::allocateId);
		_identities = new CombinedIdentities(_cards.identities(), _columnKeys, _cellKeys, _rowKeys);
		putState(COLUMNS, List.of());
		putState(ROWS, List.of());
		putState(SELECTED, List.of());
		putState(MULTI_SELECT, Boolean.FALSE);
		setShowCounts(true);
		setShowColumnHeaders(true);
		setShowRowHeaders(true);
		setColumnSizing(ColumnSizing.FILL);
		putState(DRAG_ENABLED, Boolean.FALSE);
		putState(DROP_ACCEPTS_ANY, Boolean.FALSE);
		putState(DROP_ACCEPTS, List.of());
		_dropSupport.fileTargetState().forEach(this::putState);
		putState(REORDER, Boolean.FALSE);
	}

	/**
	 * Displays a grid without rows: replaces the displayed columns and cards.
	 *
	 * <p>
	 * A column value or an object that was displayed before keeps its client key. A card content
	 * that is no longer displayed is not cleaned up, since the caller may display it again; a caller
	 * dropping it for good calls {@link #cleanupTree()} on it.
	 * </p>
	 *
	 * @param columns
	 *        The columns to display, in display order.
	 */
	public void setColumns(List<Column> columns) {
		List<ColumnHeader> headers = new ArrayList<>(columns.size());
		List<List<Card>> cells = new ArrayList<>(columns.size());
		for (Column column : columns) {
			headers.add(new ColumnHeader(column.value(), column.label(), column.width()));
			cells.add(column.cards());
		}
		_columns = List.copyOf(headers);
		_rows = List.of(new Row(null, null, cells));
		_hasRows = false;
		pushGrid();
	}

	/**
	 * Displays a grid with rows: replaces the displayed columns, rows and cards.
	 *
	 * <p>
	 * A column value, a row value, a cell or an object that was displayed before keeps its client
	 * key. A card content that is no longer displayed is not cleaned up, since the caller may
	 * display it again; a caller dropping it for good calls {@link #cleanupTree()} on it.
	 * </p>
	 *
	 * @param columns
	 *        The headers of the columns to display, in display order.
	 * @param rows
	 *        The rows to display, in display order, each with one cell per column.
	 */
	public void setRows(List<ColumnHeader> columns, List<Row> rows) {
		for (Row row : rows) {
			if (row.cells().size() != columns.size()) {
				throw new IllegalArgumentException(
					"Row '" + row.label() + "' has " + row.cells().size() + " cells for " + columns.size() + " columns.");
			}
		}
		_columns = List.copyOf(columns);
		_rows = List.copyOf(rows);
		_hasRows = true;
		pushGrid();
	}

	/**
	 * Sets whether the headers of the columns and rows show the number of their cards, which they do
	 * by default.
	 */
	public void setShowCounts(boolean showCounts) {
		putState(SHOW_COUNTS, Boolean.valueOf(showCounts));
	}

	/**
	 * Sets whether the headers of the columns are displayed, which they are by default.
	 *
	 * <p>
	 * The labels of the columns stay available to a screen reader, which names the cells by them.
	 * </p>
	 */
	public void setShowColumnHeaders(boolean showColumnHeaders) {
		putState(SHOW_COLUMN_HEADERS, Boolean.valueOf(showColumnHeaders));
	}

	/**
	 * Sets whether the headers of the rows are displayed, which they are by default. Without effect in
	 * a grid without rows.
	 *
	 * <p>
	 * The labels of the rows stay available to a screen reader, which names the rows and cells by
	 * them.
	 * </p>
	 */
	public void setShowRowHeaders(boolean showRowHeaders) {
		putState(SHOW_ROW_HEADERS, Boolean.valueOf(showRowHeaders));
	}

	/**
	 * Sets how wide the columns are that have no {@link ColumnHeader#width() width} of their own;
	 * {@link ColumnSizing#FILL} by default.
	 */
	public void setColumnSizing(ColumnSizing columnSizing) {
		putState(COLUMN_SIZING, columnSizing.getExternalName());
	}

	/**
	 * Publishes the {@link #_columns displayed columns} and {@link #_rows rows} to the client.
	 */
	private void pushGrid() {
		_cellOfCard.clear();
		_cardsOfCell.clear();

		List<Object> items = new ArrayList<>();
		List<Object> rowValues = new ArrayList<>(_rows.size());
		List<DropCell> cells = new ArrayList<>();
		for (Row row : _rows) {
			rowValues.add(row.value());
			for (int n = 0; n < _columns.size(); n++) {
				cells.add(new DropCell(_columns.get(n).value(), row.value()));
				for (Card card : row.cells().get(n)) {
					items.add(card.item());
				}
			}
		}
		_cards.setItems(items);
		Iterator<String> cardKeys = _cards.itemKeys().iterator();
		List<Object> columnValues = new ArrayList<>(_columns.size());
		for (ColumnHeader column : _columns) {
			columnValues.add(column.value());
		}
		_columnKeys.setObjects(columnValues);
		_rowKeys.setObjects(_hasRows ? rowValues : List.of());
		_cellKeys.setObjects(_hasRows ? cells : List.of());

		int[] columnCounts = new int[_columns.size()];
		List<List<Map<String, Object>>> columnCards = new ArrayList<>(_columns.size());
		List<Map<String, Object>> rowDescriptors = new ArrayList<>(_rows.size());
		for (Row row : _rows) {
			List<Map<String, Object>> cellDescriptors = new ArrayList<>(_columns.size());
			int rowCount = 0;
			for (int n = 0; n < _columns.size(); n++) {
				DropCell cell = new DropCell(_columns.get(n).value(), row.value());
				List<Card> cards = row.cells().get(n);
				List<String> cellCards = new ArrayList<>(cards.size());
				_cardsOfCell.put(cell, cellCards);
				List<Map<String, Object>> cardDescriptors = new ArrayList<>(cards.size());
				for (Card card : cards) {
					String cardKey = cardKeys.next();
					_cellOfCard.put(cardKey, cell);
					cellCards.add(cardKey);
					cardDescriptors.add(cardDescriptor(cardKey, card));
				}
				columnCounts[n] += cards.size();
				rowCount += cards.size();
				columnCards.add(cardDescriptors);

				Map<String, Object> cellDescriptor = new LinkedHashMap<>();
				cellDescriptor.put(CELL_KEY, _cellKeys.idOf(cell));
				cellDescriptor.put(CELL_CARDS, cardDescriptors);
				cellDescriptors.add(cellDescriptor);
			}

			Map<String, Object> rowDescriptor = new LinkedHashMap<>();
			rowDescriptor.put(ROW_KEY, _rowKeys.idOf(row.value()));
			rowDescriptor.put(ROW_LABEL, row.label());
			rowDescriptor.put(ROW_COUNT, Integer.valueOf(rowCount));
			rowDescriptor.put(ROW_CELLS, cellDescriptors);
			rowDescriptors.add(rowDescriptor);
		}

		List<Map<String, Object>> columnDescriptors = new ArrayList<>(_columns.size());
		for (int n = 0; n < _columns.size(); n++) {
			ColumnHeader column = _columns.get(n);
			Map<String, Object> columnDescriptor = new LinkedHashMap<>();
			columnDescriptor.put(COLUMN_KEY, _columnKeys.idOf(column.value()));
			columnDescriptor.put(COLUMN_LABEL, column.label());
			columnDescriptor.put(COLUMN_COUNT, Integer.valueOf(columnCounts[n]));
			if (column.width() != null) {
				columnDescriptor.put(COLUMN_WIDTH, column.width());
			}
			if (!_hasRows) {
				columnDescriptor.put(COLUMN_CARDS, columnCards.get(n));
			}
			columnDescriptors.add(columnDescriptor);
		}
		putState(COLUMNS, columnDescriptors);
		putState(ROWS, _hasRows ? rowDescriptors : List.of());
		putState(SELECTED, _cards.selectedKeys());
	}

	/**
	 * The client descriptor of the given card displayed under the given client key.
	 */
	private Map<String, Object> cardDescriptor(String cardKey, Card card) {
		Map<String, Object> cardDescriptor = new LinkedHashMap<>();
		cardDescriptor.put(CARD_KEY, cardKey);
		cardDescriptor.put(CARD_CONTENT, card.content());
		if (_dragEnabled) {
			cardDescriptor.put(CARD_DRAGGABLE, Boolean.valueOf(isDraggable(card.item())));
		}
		addLocked(cardDescriptor, card.item());
		return cardDescriptor;
	}

	private void addLocked(Map<String, Object> cardDescriptor, Object item) {
		if (isLocked(item)) {
			cardDescriptor.put(CARD_LOCKED, Boolean.TRUE);
		}
	}

	/**
	 * The column value displayed under the given client key, {@code null} if none is.
	 */
	public Object columnValue(String columnKey) {
		return _columnKeys.objectOf(columnKey);
	}

	/**
	 * The row value displayed under the given client key, {@code null} if none is.
	 */
	public Object rowValue(String rowKey) {
		return _rowKeys.objectOf(rowKey);
	}

	/**
	 * The object whose card is displayed under the given client key, {@code null} if none is.
	 */
	public Object item(String cardKey) {
		return _cards.item(cardKey);
	}

	/**
	 * Whether the grid displays a card for the given object.
	 */
	@Override
	public boolean displays(Object item) {
		return _cards.displays(item);
	}

	/**
	 * Restricts which cards can be selected.
	 *
	 * <p>
	 * A card the condition refuses is locked: a click on it leaves the selection as it is, and a
	 * range leaves it out. The controls the card displays stay operable, and the card is dragged
	 * like any other.
	 * </p>
	 *
	 * <p>
	 * A selected card that is locked by a change stays selected until the owner of the grid takes it
	 * out: a binding to a selection channel together with the value of the channel, a grid without
	 * one by {@link #dropLockedCards()}.
	 * </p>
	 *
	 * @param selectable
	 *        Accepts the objects of the cards that can be selected, {@code null} for all cards.
	 *        Asked whenever cards are published or selected.
	 *
	 * @see ItemSelection#setSelectable(Predicate)
	 */
	public void setSelectable(Predicate<Object> selectable) {
		_cards.setSelectable(selectable);
		pushGrid();
	}

	/**
	 * Whether the grid displays a card for the given object that cannot be
	 * {@link #setSelectable(Predicate) selected}.
	 */
	@Override
	public boolean isLocked(Object item) {
		return _cards.isLocked(item);
	}

	/**
	 * Takes the {@link #isLocked(Object) locked} cards out of the selection, without reporting it
	 * to the {@link #setSelectionListener(Consumer) selection listener}.
	 *
	 * <p>
	 * To be called after the displayed cards were refreshed, by the owner of a grid whose selection
	 * nothing else keeps up to date.
	 * </p>
	 */
	public void dropLockedCards() {
		_cards.dropLocked();
	}

	/**
	 * The column value the given object is displayed in, {@code null} if it is not displayed.
	 */
	public Object columnOf(Object item) {
		DropCell cell = _cellOfCard.get(_cards.keyOf(item));
		return cell == null ? null : cell.column();
	}

	/**
	 * The row value the given object is displayed in, {@code null} if it is not displayed or the
	 * grid has no rows.
	 */
	public Object rowOf(Object item) {
		DropCell cell = _cellOfCard.get(_cards.keyOf(item));
		return cell == null ? null : cell.row();
	}

	/**
	 * Whether one card or several may be selected.
	 */
	@Override
	public SelectionMode getSelectionMode() {
		return _cards.getMode();
	}

	/**
	 * Sets whether one card or several may be selected.
	 */
	public void setSelectionMode(SelectionMode mode) {
		_cards.setMode(mode);
		putState(MULTI_SELECT, Boolean.valueOf(_cards.isMulti()));
	}

	/**
	 * The selected objects, empty if there are none.
	 *
	 * <p>
	 * The selection is kept while an object's card is not displayed, and highlighted again once it
	 * is.
	 * </p>
	 */
	@Override
	public Set<Object> getSelection() {
		return _cards.getSelection();
	}

	/**
	 * Highlights the cards of the given objects, without reporting them to the
	 * {@link #setSelectionListener(Consumer) selection listener}.
	 *
	 * @param items
	 *        The selected objects, empty for no selection. In the selection mode
	 *        {@link SelectionMode#SINGLE}, the caller passes at most one.
	 */
	@Override
	public void setSelection(Collection<?> items) {
		_cards.setSelection(items);
	}

	/**
	 * Sets the listener informed when the user changes the selection.
	 *
	 * @param listener
	 *        Receives the selected objects; {@code null} for no listener.
	 */
	@Override
	public void setSelectionListener(Consumer<Set<Object>> listener) {
		_cards.setListener(listener);
	}

	/**
	 * Selects the card with the given key, as the user clicks it.
	 *
	 * <p>
	 * A key that names no displayed card - the card left the grid while the click was on its way -
	 * changes nothing, and neither does a {@link #isLocked(Object) locked} card. A report the {@link #setSelectionListener(Consumer) selection listener}
	 * refuses - unsaved changes the selection would replace - restores the selection displayed
	 * before and propagates.
	 * </p>
	 *
	 * @see ItemSelection#select(String, boolean, boolean)
	 */
	@ReactCommandHandler(CMD_SELECT_CARD)
	void handleSelectCard(SelectCardArguments args) {
		_cards.select(args.getCard(), args.isToggle(), args.isRange());
	}

	/**
	 * The identities of the displayed cards, columns, cells and rows: the key
	 * {@link #CMD_SELECT_CARD} takes a card by, and the keys of a column and of a cell, by which -
	 * like by the key of a card - a {@link #CMD_DROP} names its target.
	 *
	 * <p>
	 * The business keys are those of the objects of the cards, of the values of the columns and
	 * rows, and for a cell the list of its column value and its row value. A key resolves only to a
	 * displayed card, column, cell or row; an object displayed in several of these roles resolves
	 * in the first of them, in this order.
	 * </p>
	 *
	 * @see DisplayedObjectId
	 */
	@Override
	public ObjectIdentities objectIdentities() {
		return _identities;
	}

	/**
	 * The client keys of the displayed {@link DropCell cells}, which name a cell by the list of its
	 * column value and its row value.
	 */
	private static final class CellIndex extends ObjectIdIndex {

		CellIndex(Supplier<String> idAllocator) {
			super(idAllocator);
		}

		@Override
		public ModelName keyOf(String id) {
			Object cell = objectOf(id);
			return cell == null ? null : ScriptingModelKey.name(keyContext(), nameOf((DropCell) cell));
		}

		@Override
		public String idOfKey(ModelName key) {
			Object located = ScriptingModelKey.locate(keyContext(), key);
			if (located instanceof List<?> values && values.size() == 2) {
				return idOf(new DropCell(values.get(0), values.get(1)));
			}
			return null;
		}

		/**
		 * The value a cell is named by: the list of its column value and its row value.
		 */
		static List<Object> nameOf(DropCell cell) {
			return Arrays.asList(cell.column(), cell.row());
		}

	}

	// -- Drag and drop --

	/**
	 * Makes the cards draggable as drags of the given kind.
	 *
	 * <p>
	 * A card the given predicate refuses offers no drag (see
	 * {@link DragSourceControl#isDraggable(Object)}).
	 * </p>
	 *
	 * @param dragKind
	 *        The {@link #dragKind() kind} of a drag, {@code null} for a drag without a kind.
	 * @param draggable
	 *        Which objects may be dragged, {@code null} for all of them. Asked whenever the columns
	 *        are published; when its answer changes for other reasons, call
	 *        {@link #refreshDragSource()}.
	 *
	 * @see #setDragEnabled(boolean)
	 */
	public void setDragSource(String dragKind, Predicate<Object> draggable) {
		_dragKind = dragKind;
		_draggable = draggable;
		putState(DRAG_KIND, dragKind);
		setDragEnabled(true);
	}

	/**
	 * Switches dragging of cards on or off, keeping the kind and the predicate given to
	 * {@link #setDragSource(String, Predicate)}.
	 */
	public void setDragEnabled(boolean enabled) {
		_dragEnabled = enabled;
		putState(DRAG_ENABLED, Boolean.valueOf(enabled));
		pushGrid();
		refreshDropTarget();
	}

	/**
	 * Asks the {@link #setDragSource(String, Predicate) draggable predicate} again for the displayed
	 * cards, after its answer may have changed.
	 */
	public void refreshDragSource() {
		pushGrid();
	}

	/**
	 * Makes the cells accept a drop of the objects and files the given target accepts, and applies a
	 * drop of files, or of objects coming from another cell or from elsewhere, through it.
	 *
	 * @param dropTarget
	 *        What dropped objects are done with, {@code null} to accept no drop from outside a
	 *        cell again.
	 */
	public void setDropTarget(DropTarget dropTarget) {
		_dropSupport.setTarget(dropTarget);
		refreshDropTarget();
	}

	/**
	 * Sets the function giving a cell a new order on a drop.
	 *
	 * @param reorder
	 *        Receives the new order of the cell a drop was made on; {@code null} for none, so that
	 *        a drop within a cell is not accepted and a drop from elsewhere leaves the order to the
	 *        {@link #setDropTarget(DropTarget) drop target}.
	 */
	public void setReorder(Reorder reorder) {
		_reorder = reorder;
		putState(REORDER, Boolean.valueOf(reorder != null));
		refreshDropTarget();
	}

	/**
	 * Announces the {@link #acceptedKinds() accepted kinds} and the {@link DropTarget#fileDrops() file
	 * drops} to the client again, after the {@link #setDropTarget(DropTarget) drop target's} answers
	 * changed.
	 */
	public void refreshDropTarget() {
		AcceptedKinds accepted = acceptedKinds();
		putState(DROP_ACCEPTS_ANY, Boolean.valueOf(accepted.any()));
		putState(DROP_ACCEPTS, List.copyOf(accepted.kinds()));
		_dropSupport.fileTargetState().forEach(this::putState);
	}

	/**
	 * The kinds a drop on the grid is accepted of: those of the {@link #setDropTarget(DropTarget)
	 * drop target}, and the kind of the grid's own drags where a drop reorders a cell.
	 *
	 * <p>
	 * The grid's own drags have no kind to be named by where the grid drags without one; a grid
	 * reordering its cells then accepts any drag, and the drop target decides over a drag from
	 * elsewhere.
	 * </p>
	 */
	private AcceptedKinds acceptedKinds() {
		DropTarget dropTarget = _dropSupport.getTarget();
		AcceptedKinds result = dropTarget == null ? AcceptedKinds.NONE : dropTarget.acceptedKinds();
		if (_reorder != null && _dragEnabled) {
			result = result.union(_dragKind == null ? AcceptedKinds.ANY : AcceptedKinds.of(List.of(_dragKind)));
		}
		return result;
	}

	@Override
	public boolean isDragEnabled() {
		return _dragEnabled;
	}

	@Override
	public String dragKind() {
		return _dragKind;
	}

	@Override
	public boolean isDraggable(Object object) {
		return _dragEnabled && (_draggable == null || _draggable.test(object));
	}

	@Override
	public List<DraggedObject> dragObjects(List<String> keys) {
		if (keys == null) {
			return List.of();
		}
		List<DraggedObject> result = new ArrayList<>(keys.size());
		for (String key : keys) {
			Object item = _cards.item(key);
			if (item != null) {
				result.add(DraggedObject.withoutTree(item));
			}
		}
		return result;
	}

	@Override
	public List<DraggedObject> dragSelection() {
		return dragObjects(_cards.displayedSelectedKeys());
	}

	/**
	 * Applies a drop the client made on a cell of the grid.
	 *
	 * <p>
	 * A drop the resolution or the check refuses is answered with a warning naming the reason and
	 * not applied.
	 * </p>
	 */
	@ReactCommandHandler(CMD_DROP)
	void handleDrop(DropArguments args) {
		applyDrop(resolveDrop(args));
	}

	/**
	 * Answers whether a drop right where a drag hovers would be accepted, without applying it.
	 *
	 * <p>
	 * The verdict is added to {@link #DROP_VERDICTS} under the
	 * {@link DropProbeArguments#getProbe() probe's identifier}. The probe is technical: it is neither
	 * recorded nor offered as an action.
	 * </p>
	 */
	@ReactCommandHandler(value = CMD_DROP_PROBE, technical = true)
	void handleDropProbe(DropProbeArguments args) {
		GridDrop drop = resolveDrop(args);
		ResKey refusal = drop.refusal() != null ? drop.refusal() : verdict(drop).reason();
		putState(DROP_VERDICTS, _dropSupport.answerProbe(args, refusal));
	}

	/**
	 * Answers whether files hovering this grid from outside the browser would be accepted, see
	 * {@link DropSupport#probeFiles(FileDropProbeArguments, DropPlace.Resolver)}.
	 */
	@ReactCommandHandler(value = CMD_FILE_DROP_PROBE, technical = true)
	void handleFileDropProbe(FileDropProbeArguments args) {
		putState(FILE_DROP_VERDICTS, _dropSupport.probeFiles(args, this::dropPlace));
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The upload is a drop of files on this grid, see
	 * {@link DropSupport#upload(Collection, DropPlace.Resolver)}.
	 * </p>
	 */
	@Override
	public DataObject handleUpload(DisplayContext context, Collection<Part> parts) {
		_dropSupport.upload(parts, this::dropPlace);
		return null;
	}

	@Override
	public Class<? extends UploadArguments> uploadArgumentsType() {
		return DropUploadArguments.class;
	}

	@Override
	public ExecutableState scriptingCommandState(String command) {
		if (UploadArguments.COMMAND_NAME.equals(command)) {
			return _dropSupport.uploadState();
		}
		return super.scriptingCommandState(command);
	}

	/**
	 * Resolves the client-side identities a drop names: the dragged objects through the source
	 * control, the place through this grid.
	 */
	private GridDrop resolveDrop(DropArguments args) {
		DropSupport.Dragged dragged = _dropSupport.dragged(acceptedKinds(), args);
		if (dragged.refusal() != null) {
			return GridDrop.refused(dragged.refusal());
		}
		String targetKey = args.getTargetKey();
		DropZone zone = DropZone.fromWire(args.getZone());
		if (zone == null) {
			return GridDrop.refused(I18NConstants.ERROR_DROP_NOT_ACCEPTED);
		}
		GridDropPlace place = dropPlace(targetKey, zone);
		// Dragged objects always get a place in the order of a cell.
		if (place == null || place.insertion() == null) {
			return GridDrop.refused(DropSupport.unresolved(targetKey));
		}
		return gridDrop(dragged, movedCards(args, dragged), place);
	}

	/**
	 * The client keys of the displayed cards of the dragged objects, one for each of them,
	 * {@code null} for an object the grid does not display.
	 *
	 * <p>
	 * A drag of the grid's own cards names them. An object dragged from elsewhere is the card
	 * displaying it, the second one of equal objects the second card, and so on.
	 * </p>
	 */
	private List<String> movedCards(DropArguments args, DropSupport.Dragged dragged) {
		if (dragged.source() == this) {
			return args.isSelection() ? _cards.displayedSelectedKeys()
				: args.getKeys().stream().filter(key -> _cards.item(key) != null).toList();
		}
		List<String> result = new ArrayList<>(dragged.items().size());
		for (DraggedObject item : dragged.items()) {
			result.add(_cards.keysOf(item.object()).stream().filter(key -> !result.contains(key)).findFirst()
				.orElse(null));
		}
		return result;
	}

	/**
	 * The place of a drop made in the given zone of the card or cell with the given client key, or
	 * beside the cells.
	 *
	 * @return The place, {@code null} if the key designates neither a card nor a cell.
	 *
	 * @see DropPlace.Resolver#place(String, DropZone)
	 */
	private GridDropPlace dropPlace(String key, DropZone zone) {
		if (key == null) {
			return new GridDropPlace(null, null, null, zone, null, null);
		}
		DropCell cell = cellOf(key);
		if (cell == null) {
			return null;
		}
		String cellKey = _hasRows ? _cellKeys.idOf(cell) : _columnKeys.idOf(cell.column());
		Object item = _cards.item(key);
		if (item == null) {
			return new GridDropPlace(cell, cellKey, null, zone, null, null);
		}
		String before = switch (zone) {
			case UPPER -> key;
			case LOWER -> cardAfter(cell, key);
			case MIDDLE, NONE -> null;
		};
		return new GridDropPlace(cell, cellKey, key, zone, before, before == null ? null : _cards.item(before));
	}

	/**
	 * The cell a client drop names by the given key: the cell of the card of that key, the cell of
	 * that key, or - in a grid without rows - the column of that key.
	 *
	 * <p>
	 * A drop on a card names the card and its {@link DropZone#UPPER upper} part, inserting before
	 * the card, or its {@link DropZone#LOWER lower} part, inserting before the card following it (at
	 * the end below the last one); a drop on the cell beside its cards names the cell and appends to
	 * it.
	 * </p>
	 *
	 * @return The cell, {@code null} if the key designates neither a card nor a cell.
	 */
	private DropCell cellOf(String targetKey) {
		DropCell cell = _cellOfCard.get(targetKey);
		if (cell != null) {
			return cell;
		}
		if (_hasRows) {
			return (DropCell) _cellKeys.objectOf(targetKey);
		}
		Object column = _columnKeys.objectOf(targetKey);
		return column == null ? null : new DropCell(column, null);
	}

	/**
	 * The client key of the card displayed right after the given one in the given cell, {@code null}
	 * for the last card.
	 */
	private String cardAfter(DropCell cell, String card) {
		List<String> cards = _cardsOfCell.getOrDefault(cell, List.of());
		int index = cards.indexOf(card);
		return index >= 0 && index + 1 < cards.size() ? cards.get(index + 1) : null;
	}

	/**
	 * The drop of the given dragged objects at the given place in the order of a cell.
	 *
	 * @param moved
	 *        The {@link #movedCards(DropArguments, DropSupport.Dragged) cards} of the dragged objects.
	 * @param place
	 *        Where the drop is made, a place with an {@link GridDropPlace#insertion() insertion}.
	 */
	private GridDrop gridDrop(DropSupport.Dragged dragged, List<String> moved, GridDropPlace place) {
		DropCell cell = place.cell();
		DropRequest request = new DropRequest(dragged.source(), dragged.kind(), dragged.items(), place::location);
		return new GridDrop(request, moved, cell, place.insertion(),
			newOrder(cell, request.objects(), moved, place.beforeKey()), null);
	}

	/**
	 * The objects of the given cell in the order a drop gives them: the displayed objects without
	 * the dropped ones, with the dropped ones inserted before the first object that is not dropped,
	 * starting at the given one, or appended where there is none.
	 *
	 * @param moved
	 *        The {@link #movedCards(DropArguments, DropSupport.Dragged) cards} of the dropped objects.
	 * @param before
	 *        The client key of the card the drop inserts before, {@code null} for appending.
	 */
	private List<Object> newOrder(DropCell cell, List<?> objects, List<String> moved, String before) {
		Set<String> dropped = new HashSet<>(moved);
		List<Object> result = new ArrayList<>();
		int index = -1;
		boolean reached = false;
		for (String card : _cardsOfCell.getOrDefault(cell, List.of())) {
			reached |= card.equals(before);
			if (dropped.contains(card)) {
				continue;
			}
			if (reached && index < 0) {
				index = result.size();
			}
			result.add(_cards.item(card));
		}
		result.addAll(index < 0 ? result.size() : index, objects);
		return result;
	}

	/**
	 * Whether the given drop moves only cards that are displayed in its target cell already.
	 */
	private boolean withinCell(GridDrop drop) {
		for (String card : drop.moved()) {
			if (!drop.cell().equals(_cellOfCard.get(card))) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The objects of the cards of the given cell, in display order.
	 */
	private List<Object> itemsOf(DropCell cell) {
		return _cardsOfCell.getOrDefault(cell, List.of()).stream().map(_cards::item).toList();
	}

	/**
	 * The verdict on the given resolved drop.
	 *
	 * <p>
	 * A drop within a cell is accepted exactly when the grid reorders its cells, at the place it was
	 * made at; any other drop is decided by the {@link #setDropTarget(DropTarget) drop target}.
	 * </p>
	 */
	private DropVerdict verdict(GridDrop drop) {
		if (withinCell(drop)) {
			return _reorder != null ? DropVerdict.accepted(drop.place())
				: DropVerdict.refused(I18NConstants.ERROR_DROP_NOT_ACCEPTED);
		}
		DropTarget dropTarget = _dropSupport.getTarget();
		if (dropTarget == null) {
			return DropVerdict.refused(I18NConstants.ERROR_DROP_NOT_ACCEPTED);
		}
		return dropTarget.check(drop.request());
	}

	/**
	 * Applies the given resolved drop, unless it is refused.
	 *
	 * <p>
	 * Order of application: a drop within a cell runs the {@link #setReorder(Reorder) reorder
	 * function} alone. Any other drop is applied by the {@link #setDropTarget(DropTarget) drop
	 * target} first, at the location its check accepts the drop at; once that is applied, the
	 * reorder function - where there is one - receives the target cell in its new order.
	 * </p>
	 */
	private void applyDrop(GridDrop drop) {
		if (drop.refusal() != null) {
			throw DropSupport.refused(drop.refusal());
		}
		DropVerdict verdict = verdict(drop);
		if (!verdict.isAccepted()) {
			throw DropSupport.refused(verdict.reason());
		}
		DropCell cell = drop.cell();
		Reorder reorder = _reorder;
		List<Object> order = drop.order();
		if (withinCell(drop)) {
			if (!order.equals(itemsOf(cell))) {
				reorder.reorder(cell.column(), cell.row(), order);
			}
			return;
		}
		DropEvent event = drop.request().event(verdict.location());
		DropTarget dropTarget = _dropSupport.getTarget();
		if (reorder == null) {
			dropTarget.onDrop(event);
		} else {
			dropTarget.onDrop(event, () -> reorder.reorder(cell.column(), cell.row(), order));
		}
	}

	/**
	 * Projects the columns and rows with their cards, and the selection.
	 *
	 * <p>
	 * The {@link #COLUMNS} and {@link #ROWS} hold the controls of the cards, which are projected as
	 * nodes of their own; the projection lists the columns with their {@link #COLUMN_LABEL label}
	 * and {@link #COLUMN_COUNT count} and - in a grid without rows - the {@link #COLUMN_CARDS cards}
	 * of each column as entries identifying the card, a card that cannot be selected marked with
	 * {@link #CARD_LOCKED}. In a grid with rows, it lists the rows with
	 * their {@link #ROW_LABEL label}, {@link #ROW_COUNT count} and {@link #ROW_CELLS cells}, each
	 * cell with the {@link #CELL_CARDS cards} identified like those of a column. In the
	 * {@link ProjectionMode#AGENT agent projection}, a card is identified by the key
	 * {@link #CMD_SELECT_CARD} takes, a column, a row and a cell by its client key, all under
	 * {@link ScriptingModelKey#ID}, a card together with the label of its object under
	 * {@link ScriptingModelKey#LABEL}; in the {@link ProjectionMode#KEY key projection}, they are
	 * identified by the business keys of their objects under {@link ScriptingModelKey#KEY}, a cell
	 * by the list of its column value and its row value. The {@link #SELECTED} keys are the card
	 * keys in the agent projection and the business keys in the key projection.
	 * </p>
	 */
	@Override
	public Map<String, Object> scriptingScalarState(ProjectionMode mode) {
		Map<String, Object> result = super.scriptingScalarState(mode);
		ObjectIdentities identities = objectIdentities();
		int[] columnCounts = new int[_columns.size()];
		List<List<Map<String, Object>>> columnCards = new ArrayList<>(_columns.size());
		List<Map<String, Object>> rows = new ArrayList<>(_rows.size());
		Iterator<String> cardKeys = _cards.itemKeys().iterator();
		for (Row row : _rows) {
			List<Map<String, Object>> cells = new ArrayList<>(_columns.size());
			int rowCount = 0;
			for (int n = 0; n < _columns.size(); n++) {
				List<Map<String, Object>> cards = new ArrayList<>();
				for (Card card : row.cells().get(n)) {
					Map<String, Object> cardState = _cards.identifyItem(cardKeys.next(), mode, identities);
					addLocked(cardState, card.item());
					cards.add(cardState);
				}
				columnCounts[n] += cards.size();
				rowCount += cards.size();
				columnCards.add(cards);

				DropCell cell = new DropCell(_columns.get(n).value(), row.value());
				Map<String, Object> cellState = new LinkedHashMap<>();
				ScriptingModelKey.putIdentity(cellState, mode, identities, null, CellIndex.nameOf(cell), CELL_KEY,
					_cellKeys.idOf(cell));
				cellState.put(CELL_CARDS, cards);
				cells.add(cellState);
			}
			Map<String, Object> rowState = new LinkedHashMap<>();
			rowState.put(ROW_LABEL, row.label());
			ScriptingModelKey.putIdentity(rowState, mode, identities, null, row.value(), ROW_KEY,
				_rowKeys.idOf(row.value()));
			rowState.put(ROW_COUNT, Integer.valueOf(rowCount));
			rowState.put(ROW_CELLS, cells);
			rows.add(rowState);
		}

		List<Map<String, Object>> columns = new ArrayList<>(_columns.size());
		for (int n = 0; n < _columns.size(); n++) {
			ColumnHeader column = _columns.get(n);
			Map<String, Object> columnState = new LinkedHashMap<>();
			columnState.put(COLUMN_LABEL, column.label());
			ScriptingModelKey.putIdentity(columnState, mode, identities, null, column.value(), COLUMN_KEY,
				_columnKeys.idOf(column.value()));
			columnState.put(COLUMN_COUNT, Integer.valueOf(columnCounts[n]));
			if (!_hasRows) {
				columnState.put(COLUMN_CARDS, columnCards.get(n));
			}
			columns.add(columnState);
		}
		result.put(COLUMNS, columns);
		result.put(ROWS, _hasRows ? rows : List.of());
		_cards.identifyKeys(result, mode, identities, SELECTED);
		return result;
	}

	/**
	 * The children of the grid without the contents of its cards, which are the controls of its
	 * {@link #scriptingItems() items}.
	 */
	@Override
	public List<ReactControl> scriptingChildren() {
		Set<ReactControl> contents = Collections.newSetFromMap(new IdentityHashMap<>());
		for (Row row : _rows) {
			for (List<Card> cell : row.cells()) {
				for (Card card : cell) {
					contents.add(card.content());
				}
			}
		}
		List<ReactControl> result = new ArrayList<>();
		for (ReactControl child : super.scriptingChildren()) {
			if (!contents.contains(child)) {
				result.add(child);
			}
		}
		return result;
	}

	/**
	 * The cards with their contents, as items of the role {@link #ITEM_CARD}.
	 *
	 * <p>
	 * The projected {@link #COLUMNS} identify each card with the label of its object, so the
	 * projection shows the content of a card only where the user can operate it, e.g. a details
	 * button, addressed under the card by its {@link ScriptingModelKey#ID id}, e.g.
	 * {@code dataGrid/card[v12]/button[Details]}.
	 * </p>
	 */
	@Override
	public List<ScriptingItem> scriptingItems() {
		List<ScriptingItem> result = new ArrayList<>();
		Iterator<String> cardKeys = _cards.itemKeys().iterator();
		for (Row row : _rows) {
			for (List<Card> cell : row.cells()) {
				for (Card card : cell) {
					String cardKey = cardKeys.next();
					if (card.content() != null) {
						result.add(new ScriptingItem(ITEM_CARD, cardKey, card.item(), List.of(card.content())));
					}
				}
			}
		}
		return result;
	}

	/**
	 * The answer to a drop probe names a card by its client key and is only of use to the client
	 * rendering the drag, so it is left out of the headless projection. So is how the headers and the
	 * columns are drawn: the projection names the columns and rows whether their headers are displayed
	 * or not.
	 */
	@Override
	protected Set<String> scriptingPresentationKeys() {
		return presentationKeys(super.scriptingPresentationKeys(), DROP_VERDICTS, FILE_DROP_VERDICTS,
			SHOW_COUNTS, SHOW_COLUMN_HEADERS, SHOW_ROW_HEADERS, COLUMN_SIZING);
	}

}
