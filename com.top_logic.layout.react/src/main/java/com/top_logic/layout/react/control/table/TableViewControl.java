/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.table;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import jakarta.servlet.http.Part;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.react.control.identity.ObjectIdIndex;
import com.top_logic.layout.react.control.identity.ObjectIdentities;
import com.top_logic.layout.react.control.identity.PathIdentities;
import com.top_logic.layout.react.control.identity.ProjectionMode;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.LabelDescription;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.ScriptingModelKey;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ReactValueColor;
import com.top_logic.layout.react.control.ScriptingItem;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.control.dnd.DragSourceControl;
import com.top_logic.layout.react.control.dnd.DraggedObject;
import com.top_logic.layout.react.control.dnd.DropArguments;
import com.top_logic.layout.react.control.dnd.DropLocation;
import com.top_logic.layout.react.control.dnd.DropMarker;
import com.top_logic.layout.react.control.dnd.DropMode;
import com.top_logic.layout.react.control.dnd.DropPlace;
import com.top_logic.layout.react.control.dnd.DropProbeArguments;
import com.top_logic.layout.react.control.dnd.DropRequest;
import com.top_logic.layout.react.control.dnd.DropSupport;
import com.top_logic.layout.react.control.dnd.DropTarget;
import com.top_logic.layout.react.control.dnd.DropTreeNavigation;
import com.top_logic.layout.react.control.dnd.DropZone;
import com.top_logic.layout.react.control.dnd.FileDropProbeArguments;
import com.top_logic.layout.react.control.dnd.TreeDropPlace;
import com.top_logic.layout.react.control.button.MessageButtons;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.dnd.DropUploadArguments;
import com.top_logic.layout.react.control.layout.ReactInsetControl;
import com.top_logic.layout.react.control.overlay.ContextMenuSupport;
import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.ReactWindowControl;
import com.top_logic.layout.react.control.upload.UploadArguments;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.ColumnOption;
import com.top_logic.table.ColumnView;
import com.top_logic.table.FilterState;
import com.top_logic.table.GroupSpec;
import com.top_logic.table.Row;
import com.top_logic.table.RowHierarchy;
import com.top_logic.table.RowKind;
import com.top_logic.table.RowSource;
import com.top_logic.table.MatchCounts;
import com.top_logic.table.NamedFilter;
import com.top_logic.table.Selection;
import com.top_logic.table.SelectionMode;
import com.top_logic.table.SortColumn;
import com.top_logic.table.SortDirection;
import com.top_logic.table.SortSpec;
import com.top_logic.table.SubtreeSelection;
import com.top_logic.table.TableView;
import com.top_logic.table.TableViewState;
import com.top_logic.table.filter.ColumnFilterEditor;
import com.top_logic.table.filter.FilterEditors;
import com.top_logic.table.filter.TextFilterState;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

import de.haumacher.msgbuf.data.DataObject;

/**
 * Server-side React control rendering a green-field {@link TableView} with virtual
 * scrolling, driving the existing {@code TLTableView} client component.
 *
 * <p>
 * This is the React tier's binding to the green-field table model: it reads column
 * descriptors, the row count and row windows from a {@link TableView}, renders each cell
 * via {@link CellContentReactAdapter}, and maps the client commands (scroll, sort, select,
 * activate, resize, reorder, expand, freeze) back onto {@link TableView} commands. It depends only on
 * the green-field model, not on the legacy {@code TableModel}.
 * </p>
 *
 * <p>
 * Rows are dragged and dropped through the seam of
 * {@link com.top_logic.layout.react.control.dnd}: {@link #setDragSource(String, Predicate)} makes
 * the rows draggable as drags of a kind, {@link #setDropTarget(DropTarget)} accepts a drop of the
 * kinds its target accepts and applies it. A drag names client-side row keys only, and each control
 * resolves the keys it owns, so the two ends of a drag between two tables need know nothing of each
 * other. While a drag hovers the table, the client probes each row and {@link DropZone zone} it
 * passes for the {@link DropTarget#check(DropRequest) verdict} of a drop there, draws the
 * {@link DropMarker marker} of an accepted drop and shows a refusal with its reason.
 * </p>
 *
 * <p>
 * The table resolves a row and a zone into the {@link DropLocation} of each {@link DropMode} as a
 * flat list: a drop {@link DropMode#ONTO onto} a row in any of its zones is made onto that row; an
 * {@link DropMode#ORDERED insertion} in the upper part of a row inserts before it, in the lower part
 * before the next data row (at the end below the last one), and beside the rows at the end; a drop
 * on the {@link DropMode#CONTROL table as a whole} is one wherever it is made.
 * </p>
 *
 * <p>
 * A table whose rows form a tree - a {@link TableView#hierarchy() hierarchy} - resolves them by the
 * rules of a {@link TreeDropPlace} instead, as a tree does: an insertion is made under a parent row
 * before one of its children, and the client splits a row as a tree node (see
 * {@link #DROP_TREE_ZONES}).
 * </p>
 *
 * <p>
 * <b>Placement:</b> this control virtualizes - it renders only the row window that fits its
 * scroll viewport and scrolls internally - when it is given a container with a <em>definite
 * (bounded) height</em>. Its root fills its parent ({@code height: 100%}); if every ancestor up to
 * a bounded box is content-sized, the control expands to the full height of its rows and the
 * <em>surrounding</em> scroller (e.g. the tab content) scrolls them instead: the client then reports
 * the part of the rows visible in that scroller as its viewport, so the rows still page in as it
 * scrolls. Each window is limited to {@link #MAX_VIEWPORT_ROWS} rows plus the prefetched rows
 * around them. Inside the {@code com.top_logic.layout.view} layer, place it in a {@code <split-panel>}/
 * {@code <pane>} or a fill panel ({@code <panel fill="true">}) - the containers between such a
 * filling control and the next bounded box grow with it, so the chain holds however deeply it is
 * nested; standalone (e.g. in a JSP-rendered component) wrap it in a fixed- or flex-bounded
 * container as the React-table demo does.
 * </p>
 *
 * @param <R>
 *        The row business object type.
 */
public class TableViewControl<R> extends ReactControl implements DragSourceControl, UploadHandler {

	/**
	 * Notified when the set of selected row keys changes.
	 */
	public interface SelectionListener {

		/**
		 * Called after the selection changed, with the current selected {@link Row#key()
		 * keys}.
		 *
		 * <p>
		 * A listener refuses the change by throwing. The table then restores the selection it
		 * displayed before the refused change, both in its own state and in the {@link TableView},
		 * and rethrows. A {@link ChannelVetoException} - the unsaved changes of a form the
		 * selection would replace block it - is resolved by whoever catches it, who retries the
		 * whole selection change. Any other exception, e.g. a {@link TopLogicException} saying why
		 * the selection must stay, ends the change. A listener notified before the refusing one
		 * keeps what it was told; a listener that refuses changes for good is therefore registered
		 * before the listeners that pass the selection on.
		 * </p>
		 *
		 * <p>
		 * {@link TableViewControl#isUserSelectionChange()} tells during the notification whether the
		 * user made the change.
		 * </p>
		 */
		void selectionChanged(Set<Object> selectedKeys);
	}

	/**
	 * Notified when the user ends the edit of a row with a key in an editor of the row: saves it
	 * with {@code Enter}, discards its changes with {@code Escape}.
	 *
	 * @param <T>
	 *        The row business object type.
	 *
	 * @see TableViewControl#setRowEditHandler(RowEditHandler)
	 */
	public interface RowEditHandler<T> {

		/**
		 * The user pressed {@code Enter} in an editor of the given row.
		 *
		 * @param row
		 *        The business object of the row.
		 * @param column
		 *        The name of the column of the editor, {@code null} if unknown.
		 * @throws TopLogicException
		 *         If the row cannot be saved; reported to the client.
		 */
		void commitRow(T row, String column);

		/**
		 * The user pressed {@code Escape} in an editor of the given row.
		 *
		 * @param row
		 *        The business object of the row.
		 * @param column
		 *        The name of the column of the editor, {@code null} if unknown.
		 */
		void discardRow(T row, String column);
	}

	/**
	 * Notified when a row is activated: opened by a double-click, by {@code Enter} while it carries
	 * the keyboard cursor, or by a control acting on behalf of the row through
	 * {@link TableViewControl#activate(Object)}.
	 *
	 * @param <T>
	 *        The row business object type.
	 */
	@FunctionalInterface
	public interface ActivationHandler<T> {

		/**
		 * Called after the activated row became the table's selection - whether the row was
		 * activated by the gesture or through {@link TableViewControl#activate(Object)}. Not called
		 * for a row that is not {@link TableViewControl#setSelectable(Predicate) selectable}.
		 *
		 * @param row
		 *        The business object of the activated row.
		 * @throws TopLogicException
		 *         If the reaction fails in a way the user can act on; reported to the client (and
		 *         to a scripted replay).
		 */
		void rowActivated(T row);
	}

	/**
	 * Decides which cells offer to transfer their value to other rows, and transfers it when the
	 * user asks for it, see {@link TableViewControl#setValueTransferHandler(ValueTransferHandler)}.
	 *
	 * @param <T>
	 *        The row business object type.
	 */
	public interface ValueTransferHandler<T> {

		/**
		 * Whether the given cell offers to transfer its value.
		 *
		 * <p>
		 * Asked for the cells of the rows sent to the client, with every push of the rows.
		 * </p>
		 *
		 * @param row
		 *        The business object of the row of the cell.
		 * @param column
		 *        The name of the column of the cell.
		 */
		boolean offersTransfer(T row, String column);

		/**
		 * The user asked to transfer the value of the given cell.
		 *
		 * @param row
		 *        The business object of the row of the cell.
		 * @param column
		 *        The name of the column of the cell.
		 * @throws TopLogicException
		 *         If the value cannot be transferred; reported to the client.
		 */
		void transferValue(T row, String column);
	}

	private static final String COLUMNS = "columns";

	private static final String TOTAL_ROW_COUNT = "totalRowCount";

	private static final String VIEWPORT_START = "viewportStart";

	/**
	 * The first row of the window the client body showed last, so that a body mounted again (after a
	 * reload of the page) scrolls back to it. {@link #VIEWPORT_START} is the start of the rows sent,
	 * which lies before it by the prefetched rows.
	 */
	private static final String SCROLL_START = "scrollStart";

	/**
	 * The number of rows in the window the client body showed last, from {@link #SCROLL_START} on: a
	 * body mounted again keeps the selected row in view if it was among them.
	 */
	private static final String SCROLL_ROWS = "scrollRows";

	/**
	 * State key of the rows the client renders: the window of the rows around the displayed ones,
	 * starting at {@link #VIEWPORT_START}, each with its cell controls.
	 *
	 * <p>
	 * Pushed when the rows themselves change - the window is scrolled, the data, the filter, the
	 * sorting or the grouping changes, or a row's cells are built again. The selection is carried
	 * by {@link #SELECTED_ROWS}, so a selection change pushes no rows.
	 * </p>
	 */
	private static final String ROWS = "rows";

	/**
	 * State key of the selected rows among the {@link #ROWS rows sent}: the list of their
	 * {@link #ROW_INDEX indexes}, in the order of the rows.
	 *
	 * <p>
	 * A selected row outside the window of the rows sent is not listed; the key is pushed again
	 * whenever the selection or that window changes. Pushed together with {@link #SELECTED_COUNT}
	 * and {@link #CURSOR_INDEX}, each only when its value changed.
	 * </p>
	 */
	private static final String SELECTED_ROWS = "selectedRows";

	private static final String SELECTION_MODE = "selectionMode";

	private static final String SELECTED_COUNT = "selectedCount";

	/**
	 * State key of what the select-all checkbox of the header shows: {@link #SELECT_ALL_NONE},
	 * {@link #SELECT_ALL_SOME} or {@link #SELECT_ALL_ALL}.
	 *
	 * <p>
	 * Decided by how many of the rows {@link #CMD_SELECT_ALL} acts on are selected - the
	 * {@link TableView#matchingKeys() matching rows}, the members of a collapsed group included -
	 * not by the size of the selection: a selected row the filter hides takes no part in it, and a
	 * group header is no row. In a table with {@link #hasSubtreeSelection() subtree selection}, by
	 * how completely the subtrees of the top-level rows are selected, see
	 * {@link SubtreeSelection.Evaluation#tree()}. A row that is not
	 * {@link #setSelectable(Predicate) selectable} is not counted.
	 * </p>
	 */
	private static final String SELECT_ALL_STATE = "selectAllState";

	/** {@link #SELECT_ALL_STATE} while none of the matching rows is selected. */
	private static final String SELECT_ALL_NONE = "none";

	/** {@link #SELECT_ALL_STATE} while some, but not all of the matching rows are selected. */
	private static final String SELECT_ALL_SOME = "some";

	/** {@link #SELECT_ALL_STATE} while all of the matching rows, and at least one, are selected. */
	private static final String SELECT_ALL_ALL = "all";

	/**
	 * State key of how completely the subtrees of the {@link #ROWS rows sent} are selected, in a
	 * table with {@link #hasSubtreeSelection() subtree selection}: a list with an entry for each
	 * data row sent, telling its {@link #ROW_INDEX index} and its {@link #SUBTREE_DESCENDANTS
	 * descendants}.
	 *
	 * <p>
	 * Pushed with {@link #SELECTED_ROWS}, only when it changed; absent in every other table.
	 * </p>
	 *
	 * @see SubtreeSelection
	 */
	private static final String SUBTREE_SELECTION = "subtreeSelection";

	/**
	 * Key of an entry of {@link #SUBTREE_SELECTION}: how completely the rows of the subtree below
	 * the row are selected - {@link #SELECT_ALL_NONE}, {@link #SELECT_ALL_SOME} or
	 * {@link #SELECT_ALL_ALL}. Together with whether the row is selected itself, it decides what the
	 * checkbox of the row shows (see {@link #hasSubtreeSelection()}) and what a click on it does:
	 * with some of them selected, it toggles the row; with none, it selects the row - or, where the
	 * row is selected already, its subtree with {@link #CMD_SELECT_SUBTREE}; with all, it deselects
	 * the row - or, where the row is not selected, its subtree.
	 *
	 * @see SubtreeSelection.Evaluation#descendants(Row)
	 */
	private static final String SUBTREE_DESCENDANTS = "descendants";

	/**
	 * State key of the text telling how many rows the table has, and how many of them its filter
	 * lets pass; empty while the table shows no row count.
	 */
	private static final String ROW_COUNT = "rowCount";

	/**
	 * State key of the text telling how many rows are selected; empty while the table shows no row
	 * count, selects a single row only, or has nothing selected.
	 */
	private static final String ROW_COUNT_SELECTED = "rowCountSelected";

	/** State key for the keyboard focus/lead row index ({@code -1} when none). */
	private static final String CURSOR_INDEX = "cursorIndex";

	/**
	 * State key for the {@link #ROW_ID id} of the row at {@link #CURSOR_INDEX}, {@link #NOTHING}
	 * when no row has keyboard focus - the row a keyboard gesture on the cursor row addresses.
	 */
	private static final String CURSOR_ID = "cursorId";

	private static final String FROZEN_COLUMN_COUNT = "frozenColumnCount";

	private static final String TREE_MODE = "treeMode";

	/**
	 * State key telling the client to split a row into the {@link DropZone zones} of a tree node
	 * rather than those of an item of a flat list: a row whose drops are resolved by the rules of a
	 * {@link TreeDropPlace} has a middle third for an insertion into it.
	 */
	public static final String DROP_TREE_ZONES = "dropTreeZones";

	/**
	 * State key holding the names of the columns the rows are grouped by, outermost group level
	 * first, an empty list when they are not grouped.
	 */
	private static final String GROUPING = "grouping";

	/**
	 * Row entry holding the id the table displays the row under - the id every command on a row
	 * takes it by, the key of a dragged or dropped-on row included.
	 *
	 * <p>
	 * A row keeps its id while it is displayed - also when the rows are sorted or filtered anew
	 * and it stays among them -, so a gesture on a row hits that row even when the rows moved since
	 * the client rendered them. See {@link #objectIdentities()}.
	 * </p>
	 */
	private static final String ROW_ID = "id";

	/**
	 * Row entry holding the position of the row among the displayed rows, what the client lays the
	 * rows out by. No command takes a row by its position.
	 */
	private static final String ROW_INDEX = "index";

	/**
	 * Entry of a row in the agent projection of the rows (see {@link #scriptingScalarState(ProjectionMode)})
	 * telling whether the row is selected.
	 */
	private static final String ROW_SELECTED = "selected";

	/**
	 * Entry of a row in the agent projection of the rows of a table displaying a tree or groups,
	 * holding how deep the row is nested, {@code 0} for a top-level row.
	 */
	private static final String ROW_DEPTH = "depth";

	/**
	 * Row entry telling whether the row may be dragged, present while the rows are
	 * {@link #setDragSource(String, Predicate) draggable} at all.
	 */
	private static final String ROW_DRAGGABLE = "draggable";

	/**
	 * Row entry that is {@code true} for a data row that is not {@link #setSelectable(Predicate)
	 * selectable}, and absent for every other row. The client shows such a row without a checkbox.
	 *
	 * <p>
	 * The agent projection of the rows (see {@link #scriptingScalarState(ProjectionMode)}) has the
	 * same entry.
	 * </p>
	 */
	private static final String ROW_LOCKED = "locked";

	private static final String ROW_CELLS = "cells";

	/**
	 * Role of the node of a row in the headless projection, which holds the operable controls of
	 * the row's cells, see {@link #scriptingItems()}.
	 */
	public static final String ITEM_ROW = "row";

	/**
	 * Per-row state key holding the tooltip of the row's cells, by column name.
	 *
	 * <p>
	 * Holds an entry for the cells whose {@link CellContent#tooltip()} says something the cell does
	 * not display; the client shows that text where the cell is. A row whose cells all display what
	 * they have to say is sent without the key - the client then offers the cell's own text where it
	 * does not fit.
	 * </p>
	 */
	private static final String ROW_TOOLTIPS = "tooltips";

	/**
	 * Per-row state key holding the CSS class the client puts on the row's element.
	 *
	 * <p>
	 * Holds the {@link TableView#rowCssClass(Row) row class} of the table view; a row without one
	 * is sent without the key. The class is evaluated with every push of the rows, so it follows
	 * the row object's state.
	 * </p>
	 *
	 * @see #ROW_CELL_CLASSES
	 * @see ReactValueColor#ROLE
	 */
	private static final String ROW_CSS_CLASS = "cssClass";

	/**
	 * Per-row state key holding the CSS class of the row's cells, by column name.
	 *
	 * <p>
	 * Holds an entry for the cells that have a {@link TableView#cellCssClass(Row, String) cell
	 * class}; the client puts it on the cell's element next to the column's own class. A row none
	 * of whose cells has one is sent without the key. The classes are computed together with the
	 * row's {@link #ROW_CELLS cells}, so they follow the row's data whenever its cells are built
	 * again.
	 * </p>
	 *
	 * @see #ROW_CSS_CLASS
	 * @see #ROW_CELL_ROLES
	 */
	private static final String ROW_CELL_CLASSES = "cellClasses";

	/**
	 * Per-row state key holding the color role of the row's cells, by column name.
	 *
	 * <p>
	 * Holds the external name of the {@link TableView#cellColor(Row, String) cell color} for the
	 * cells that have one; the client draws the cell tinted in that role, in place of the row's
	 * role. A row none of whose cells has one is sent without the key. The roles are computed
	 * together with the row's {@link #ROW_CELLS cells}, like the {@link #ROW_CELL_CLASSES cell
	 * classes}, and are independent of them.
	 * </p>
	 *
	 * <p>
	 * The role of the row as a whole is the {@link TableView#rowColor(Row) row color}, sent under
	 * {@link ReactValueColor#ROLE} and evaluated with every push of the rows, like the
	 * {@link #ROW_CSS_CLASS row class}. A row without one is sent without that key.
	 * </p>
	 */
	private static final String ROW_CELL_ROLES = "cellRoles";

	/**
	 * Per-row state key holding the names of the columns whose cells offer to transfer their value,
	 * see {@link ValueTransferHandler#offersTransfer(Object, String)}.
	 *
	 * <p>
	 * Sent only while the table has a {@link #setValueTransferHandler(ValueTransferHandler) value
	 * transfer handler}, and only for a row with such a cell. Evaluated with every push of the rows,
	 * like the {@link #ROW_CSS_CLASS row class}.
	 * </p>
	 */
	private static final String ROW_TRANSFER_CELLS = "transferCells";

	/**
	 * State key of the number of selected rows the filter lets pass - the rows a value is
	 * transferred to, besides the row of the cell itself.
	 *
	 * <p>
	 * Present only while the table has a {@link #setValueTransferHandler(ValueTransferHandler) value
	 * transfer handler}; pushed whenever the selection or the filter changes.
	 * </p>
	 */
	private static final String TRANSFER_TARGETS = "transferTargets";

	private static final String TREE_DEPTH = "treeDepth";

	private static final String TREE_EXPANDABLE = "expandable";

	private static final String TREE_EXPANDED = "expanded";

	/**
	 * Per-row state key holding the number of rows in a group, present exactly on the group header
	 * rows a {@link #GROUPING} introduces.
	 */
	private static final String ROW_GROUP_COUNT = "groupCount";

	/**
	 * The type class of the design system the text of a group header row is drawn in: the header
	 * is strong where its text is set, since the text brings its own type class, which a class on
	 * the row could not override.
	 */
	private static final String GROUP_HEADER_TYPE_CLASS = "tl-type-body-strong";

	private static final int PREFETCH_ROWS = 20;

	/** Separates what the row count tells from the filter it names. */
	private static final String FOOTER_SEPARATOR = " \u00b7 ";

	/**
	 * The maximum number of rows in the headless projection, see
	 * {@link #scriptingScalarState(ProjectionMode)}.
	 */
	private static final int MAX_PROJECTED_ROWS = 100;

	/**
	 * The largest number of rows a viewport shows, whatever the client reports.
	 *
	 * <p>
	 * The client reports how many rows it shows, and every later update of the rows sends that many
	 * again. A client measuring a table body that is as high as all its rows would otherwise make
	 * every update send thousands of rows. No viewport on a screen shows more rows than this.
	 * </p>
	 */
	public static final int MAX_VIEWPORT_ROWS = 200;

	private static final int MIN_WIDTH = 50;

	/** State key telling the client whether to offer the column selection. */
	private static final String COLUMN_SELECT = "columnSelect";

	/**
	 * State key of the column selection the view popover shows on its first page "Columns", a
	 * {@link ReactColumnSelectControl}; {@code null} while the popover is not open.
	 */
	private static final String COLUMN_SELECTION = "columnSelection";

	/**
	 * State key telling the client whether the table {@link TableView#isPersonalized() keeps its
	 * state}.
	 */
	private static final String VIEW_OPTIONS = "viewOptions";

	/** Per-column state key telling whether the rows can be grouped by that column. */
	private static final String COLUMN_GROUPABLE = "groupable";

	/** Per-column state key telling whether the column can be filtered. */
	private static final String COLUMN_FILTERABLE = "filterable";

	/** Per-column state key telling whether a {@link #COLUMN_FILTERABLE} column filters right now. */
	private static final String COLUMN_FILTER_ACTIVE = "filterActive";

	/**
	 * Per-column state key telling whether the column {@link ColumnView#pinnedEnd() keeps its place}
	 * at the end of the table, where the client renders it fixed to the right edge.
	 */
	private static final String COLUMN_PINNED_END = "pinnedEnd";

	/**
	 * Per-column state key telling whether the user may move the column in the table header: not the one pinned to
	 * the end, nor one the column selection does not offer.
	 */
	private static final String COLUMN_REORDERABLE = "reorderable";

	/**
	 * Per-column state key telling whether the column {@link ColumnView#required() requires a value}
	 * in the cells the user edits. Absent for a column that does not.
	 */
	private static final String COLUMN_REQUIRED = "required";

	/**
	 * Per-column state key holding the {@link ColumnView#cssClass() CSS class} the client puts on
	 * every cell of that column, its heading included. Absent for a column declaring none.
	 */
	private static final String COLUMN_CSS_CLASS = "cssClass";

	/**
	 * Per-column state key, {@code true} for a column the client leaves out while the window is
	 * compact, see {@link #setHiddenWhenCompact(Set)}. Absent for a column shown there as well.
	 */
	private static final String COLUMN_HIDE_WHEN_COMPACT = "hideWhenCompact";

	/**
	 * Per-column state key holding the {@link ColumnView#headerClass() CSS class} the client puts on
	 * the heading of that column only. Absent for a column whose heading has none.
	 */
	private static final String COLUMN_HEADER_CLASS = "headerClass";

	/**
	 * Per-column state key holding the {@link ValueColor#getExternalName() name} of the
	 * {@link ColumnView#headerRole() color role} the client tints the heading of that column in.
	 * Absent for a column whose heading has none.
	 */
	private static final String COLUMN_HEADER_ROLE = "headerRole";

	/**
	 * Per-column state key holding the description of the column's {@link ColumnView#label() label},
	 * which the client offers on the heading. Absent for a column whose label has none.
	 */
	private static final String COLUMN_TOOLTIP = "tooltip";

	/** State key telling the client whether to display the filter bar. */
	private static final String FILTER_BAR = "filterBar";

	/**
	 * State key telling the client that the table is as high as all its rows instead of filling
	 * its container, see {@link #setNaturalHeight(boolean)}.
	 */
	private static final String NATURAL_HEIGHT = "naturalHeight";

	/**
	 * State key telling the client whether the focus of a control in a cell selects the row the
	 * control stands in.
	 *
	 * @see #setSelectOnEditorFocus(boolean)
	 */
	private static final String SELECT_ON_EDITOR_FOCUS = "selectOnEditorFocus";

	/**
	 * State key telling the client whether a row is edited by selecting it, so that {@code Tab} at
	 * the end of a row selects the next one.
	 *
	 * @see #setEditOnSelect(boolean)
	 */
	private static final String EDIT_ON_SELECT = "editOnSelect";

	/** @see ContextMenuSupport#REPORTS_CONTEXT_MENU */
	private static final String REPORTS_CONTEXT_MENU = ContextMenuSupport.REPORTS_CONTEXT_MENU;

	/** State key holding the filters the table offers under a name, one map per filter. */
	private static final String NAMED_FILTERS = "namedFilters";

	/** Entry key of a {@link #NAMED_FILTERS} filter's {@link NamedFilter#id() identifier}. */
	private static final String NAMED_FILTER_ID = "id";

	/** Entry key of a {@link #NAMED_FILTERS} filter's displayed name. */
	private static final String NAMED_FILTER_LABEL = "label";

	/** Entry key telling whether a {@link #NAMED_FILTERS} filter may be deleted. */
	private static final String NAMED_FILTER_DELETABLE = "deletable";

	/**
	 * Entry key of a {@link #NAMED_FILTERS} filter's {@link NamedFilter#cssClass() CSS class}, put
	 * on its chip in either state. Present only for a filter that has one.
	 */
	private static final String NAMED_FILTER_CSS_CLASS = "cssClass";

	/**
	 * Entry key of the number of data rows a {@link NamedFilter#counted() counted}
	 * {@link #NAMED_FILTERS} filter selects on its own, see {@link TableView#matchCount(NamedFilter)}.
	 * Present only for a counted filter of a table whose rows can be counted.
	 */
	private static final String NAMED_FILTER_COUNT = "count";

	/**
	 * State key holding the {@link NamedFilter#id() identifier} of the filter the table currently
	 * matches, empty when it matches none of them.
	 */
	private static final String ACTIVE_NAMED_FILTER = "activeNamedFilter";

	/** State key holding the text the table searches its displayed columns for. */
	private static final String SEARCH = "search";

	/** State key telling the client whether the table keeps filters the user saves. */
	private static final String FILTER_SAVING = "filterSaving";

	/** Value of {@link #ACTIVE_NAMED_FILTER} and {@link #SEARCH} for "none". */
	private static final String NOTHING = "";

	/** State key telling the client whether the rows may be dragged. */
	private static final String DRAG_ENABLED = DropSupport.DRAG_ENABLED;

	/** @see DropSupport#DRAG_KIND */
	private static final String DRAG_KIND = DropSupport.DRAG_KIND;

	/** @see DropSupport#DROP_VERDICTS */
	private static final String DROP_VERDICTS = DropSupport.DROP_VERDICTS;

	/** @see DropSupport#FILE_DROP_VERDICTS */
	private static final String FILE_DROP_VERDICTS = DropSupport.FILE_DROP_VERDICTS;

	// Command names.
	/** The command opening the filter dialog of a column, see {@link OpenFilterArguments}. */
	public static final String CMD_OPEN_FILTER = "openFilter";

	/** The command the client sends when the view popover opens on its page of the column selection. */
	private static final String CMD_OPEN_COLUMNS = "openColumns";

	/** The command the client sends when that popover closes, on whichever of its pages. */
	private static final String CMD_CLOSE_COLUMNS = "closeColumns";

	private static final String CMD_SCROLL = "scroll";

	/** The command the client sends to sort by a column. */
	public static final String CMD_SORT = "sort";

	/**
	 * The command the client sends to group the rows by columns, or to show them ungrouped.
	 *
	 * @see GroupArguments
	 */
	public static final String CMD_GROUP = "group";

	/** The command the client sends when the user clicks a row. */
	public static final String CMD_SELECT = "select";

	/**
	 * The command the client sends when the user opens a row: a double-click, or {@code Enter} on
	 * the row carrying the keyboard cursor.
	 *
	 * @see ActivateRowArguments
	 */
	public static final String CMD_ACTIVATE = "activate";

	/**
	 * The command the client sends when the user asks for the context menu enclosing the table on a
	 * data row, by a right click or by the keyboard, before the menu itself is requested.
	 *
	 * @see RowContextMenuArguments
	 */
	public static final String CMD_CONTEXT_MENU = "contextMenu";

	/**
	 * The command the client sends when the user presses {@code Enter} in an editor of a row of a
	 * table with a {@link #setRowEditHandler(RowEditHandler) row edit handler}.
	 *
	 * @see CommitRowArguments
	 */
	public static final String CMD_COMMIT_ROW = "commitRow";

	/**
	 * The command the client sends when the user presses {@code Escape} in an editor of a row of a
	 * table with a {@link #setRowEditHandler(RowEditHandler) row edit handler}.
	 *
	 * @see DiscardRowArguments
	 */
	public static final String CMD_DISCARD_ROW = "discardRow";

	/**
	 * The command the client sends when the user asks to transfer the value of a cell of a table
	 * with a {@link #setValueTransferHandler(ValueTransferHandler) value transfer handler}.
	 *
	 * @see TransferValueArguments
	 */
	public static final String CMD_TRANSFER_VALUE = "transferValue";

	/**
	 * State key telling the client that {@code Enter} and {@code Escape} in an editor of a row
	 * send {@link #CMD_COMMIT_ROW} and {@link #CMD_DISCARD_ROW}.
	 *
	 * @see #setRowEditHandler(RowEditHandler)
	 */
	private static final String ROW_EDIT_KEYS = "rowEditKeys";

	/**
	 * State key of the last request to move the keyboard focus to a row, see
	 * {@link #focusRow(Object, boolean, String)}: its {@link #FOCUS_REQUEST_ID number}, the
	 * {@link #FOCUS_REQUEST_INDEX index} of the row, and the {@link #FOCUS_REQUEST_COLUMN column}.
	 */
	private static final String FOCUS_REQUEST = "focusRequest";

	/** Key of the number of a {@link #FOCUS_REQUEST}, telling one request from the next. */
	private static final String FOCUS_REQUEST_ID = "id";

	/** Key of the index of the row of a {@link #FOCUS_REQUEST}. */
	private static final String FOCUS_REQUEST_INDEX = "index";

	/** Key of the column of a {@link #FOCUS_REQUEST}, absent for the first editor of the row. */
	private static final String FOCUS_REQUEST_COLUMN = "col";

	/** Key telling whether the row of a {@link #FOCUS_REQUEST} shows an editor to take the focus. */
	private static final String FOCUS_REQUEST_EDITOR = "editor";

	/** The command the client sends for the keyboard navigation of the rows. */
	public static final String CMD_MOVE_SELECTION = "moveSelection";

	/**
	 * The command the client sends to move the cursor row one step by the keyboard, see
	 * {@link #handleMoveRow(MoveRowArguments)}.
	 */
	public static final String CMD_MOVE_ROW = "moveRow";

	/** The command the client sends for the header select-all checkbox and {@code Ctrl+A}. */
	public static final String CMD_SELECT_ALL = "selectAll";

	/**
	 * The command the client sends to select or deselect a row together with the rows below it, in
	 * a table with {@link #hasSubtreeSelection() subtree selection}.
	 *
	 * @see SelectSubtreeArguments
	 */
	public static final String CMD_SELECT_SUBTREE = "selectSubtree";

	/**
	 * The command the client sends to change the width of a column.
	 *
	 * @see ColumnResizeArguments
	 */
	public static final String CMD_COLUMN_RESIZE = "columnResize";

	/** The command the client sends to expand or collapse a tree node or a group header. */
	public static final String CMD_EXPAND = "expand";

	/**
	 * The command the client sends to fix a number of leading columns while the table scrolls
	 * horizontally.
	 *
	 * @see SetFrozenColumnCountArguments
	 */
	public static final String CMD_SET_FROZEN_COLUMN_COUNT = "setFrozenColumnCount";

	/**
	 * The command the client sends to return the table to the arrangement it is defined with: its
	 * columns, their widths, the frozen columns, the sort and the grouping. The filters stay.
	 */
	public static final String CMD_RESET_VIEW = "resetView";

	/** The command the client sends to filter the table by a named filter, see {@link ApplyNamedFilterArguments}. */
	public static final String CMD_APPLY_NAMED_FILTER = "applyNamedFilter";

	/** The command the client sends to clear every filter and the search. */
	public static final String CMD_CLEAR_FILTER = "clearFilter";

	/** The command the client sends to search the displayed columns for a text. */
	public static final String CMD_SEARCH = "search";

	/** The command the client sends to keep the criteria under a name, see {@link SaveNamedFilterArguments}. */
	public static final String CMD_SAVE_NAMED_FILTER = "saveNamedFilter";

	/** The command the client sends to delete a filter the user saved, see {@link DeleteNamedFilterArguments}. */
	public static final String CMD_DELETE_NAMED_FILTER = "deleteNamedFilter";

	private static final String CMD_DROP = DropSupport.CMD_DROP;

	/** @see DropSupport#CMD_DROP_PROBE */
	private static final String CMD_DROP_PROBE = DropSupport.CMD_DROP_PROBE;

	/** @see #handleFileDropProbe(FileDropProbeArguments) */
	private static final String CMD_FILE_DROP_PROBE = DropSupport.CMD_FILE_DROP_PROBE;

	// Navigation direction argument values.
	private static final String DIR_UP = "up";

	private static final String DIR_DOWN = "down";

	private static final String DIR_HOME = "home";

	private static final String DIR_END = "end";

	private static final String DIR_PAGE_UP = "pageUp";

	private static final String DIR_PAGE_DOWN = "pageDown";

	// Sort direction/accumulation argument values.
	private static final String SORT_ASC = "asc";

	private static final String SORT_DESC = "desc";

	private static final String SORT_MODE_ADD = SortArguments.MODE_ADD;

	private static final String SORT_MODE_REMOVE = SortArguments.MODE_REMOVE;

	private final TableView<R> _view;

	private final boolean _treeMode;

	private int _viewportStart;

	private int _viewportCount = 50;

	/** The {@link #ROW_INDEX index} of the first of the {@link #ROWS rows sent}. */
	private int _bufferedStart;

	/** The {@link Row#key() keys} of the {@link #ROWS rows sent}, starting at {@link #_bufferedStart}. */
	private List<Object> _bufferedKeys = List.of();

	/** @see #setSelectionMode(SelectionMode) */
	private SelectionMode _selectionMode;

	private final Set<Object> _selectedKeys = new LinkedHashSet<>();

	/** @see #setSubtreeSelection(SubtreeSelection) */
	private SubtreeSelection<R> _subtreeSelection = SubtreeSelection.everyRow();

	/**
	 * The evaluation of the {@link #_subtreeSelection} for the current rows and selection,
	 * {@code null} until it is asked for, and after a change of the rows.
	 *
	 * @see #subtreeEvaluation()
	 */
	private SubtreeSelection<R>.Evaluation _subtreeEvaluation;

	/**
	 * Which rows can be selected, {@code null} for all of them.
	 *
	 * @see #setSelectable(Predicate)
	 */
	private Predicate<? super R> _selectable;

	/** @see #setActivationColumns(Collection) */
	private Set<String> _activationColumns = Set.of();

	/**
	 * The number of {@link TableView#matchingKeys() matching rows} the {@link #_selectable}
	 * condition accepts, {@link RowSource#UNKNOWN_COUNT} until it is asked for, and after a change
	 * of the rows or the condition.
	 *
	 * @see #selectableMatchCount()
	 */
	private int _selectableMatches = RowSource.UNKNOWN_COUNT;

	/**
	 * The row a range selection starts at.
	 *
	 * <p>
	 * A click that leaves the selection as it is - on a group header or on a row that is not
	 * {@link #setSelectable(Predicate) selectable} - leaves the anchor, too: the next click with
	 * {@code Shift} still selects the range from the row the user selected last. A keyboard move
	 * without {@code Shift} takes the anchor along onto such a row; a range starting there leaves
	 * the row itself out.
	 * </p>
	 */
	private Place _anchor = Place.NONE;

	/**
	 * The keyboard focus/lead row. While the row is not displayed, the arrow keys continue at its
	 * {@link Place#gap() gap}.
	 */
	private Place _cursor = Place.NONE;

	private final List<SelectionListener> _selectionListeners = new CopyOnWriteArrayList<>();

	/**
	 * The selected keys the {@link #addSelectionListener(SelectionListener) selection listeners}
	 * have accepted, restored when one of them refuses a change.
	 */
	private Set<Object> _committedKeys = new LinkedHashSet<>();

	/** The {@link #_cursor} belonging to {@link #_committedKeys}. */
	private Place _committedCursor = Place.NONE;

	/** The {@link #_anchor} belonging to {@link #_committedKeys}. */
	private Place _committedAnchor = Place.NONE;

	/**
	 * Whether the selection change the {@link #addSelectionListener(SelectionListener) selection
	 * listeners} are notified of was made by the user, see {@link #isUserSelectionChange()}.
	 */
	private boolean _userChange;

	/** What a row activation runs, {@code null} for a table whose rows cannot be opened. */
	private ActivationHandler<R> _activationHandler;

	/** @see #setRowEditHandler(RowEditHandler) */
	private RowEditHandler<R> _rowEditHandler;

	/** @see #setValueTransferHandler(ValueTransferHandler) */
	private ValueTransferHandler<R> _valueTransferHandler;

	/** The number of the last {@link #focusRow(Object, boolean, String) focus request}. */
	private int _focusRequests;

	/** What is rendered in the cells of the currently buffered rows, keyed by row key. */
	private final Map<Object, RowCells> _cellCache = new LinkedHashMap<>();

	/**
	 * The names of the columns whose cells are built again with the next push of the rows, by the
	 * {@link Row#key() key} of their row, see {@link #rebuildCells(Map)}.
	 */
	private final Map<Object, Set<String>> _staleCells = new HashMap<>();

	/**
	 * Whether the rows or their objects changed since the cells were built, so that the next push of
	 * the rows updates or replaces every cell, see {@link #updateCells(List)}.
	 */
	private boolean _cellsOutdated;

	/**
	 * The {@link Row#key() keys} of the rows whose cell classes and cell roles are computed again
	 * with the next push of the rows, see {@link #refreshCellStyling(Collection)}.
	 */
	private final Set<Object> _staleCellStyling = new HashSet<>();

	/** View-supplied custom filter UIs, keyed by column name. */
	private final Map<String, ColumnFilterUI> _filterUIs = new LinkedHashMap<>();

	private FilterFieldFactory _filterFieldFactory = FilterFieldFactory.NONE;

	/** Whether the user may choose which columns are displayed, and in which order. */
	private boolean _columnSelect = true;

	/** The columns left out in the compact display, see {@link #setHiddenWhenCompact(Set)}. */
	private Set<String> _hiddenWhenCompact = Set.of();

	/** Whether the named filters, the search field and saving a filter are displayed. */
	private boolean _filterBar;

	/** Whether the table tells below its rows how many it has. */
	private boolean _rowCount = true;

	/** @see #setNaturalHeight(boolean) */
	private boolean _naturalHeight;

	/** @see #setRowCheck(Runnable) */
	private Runnable _rowCheck = () -> {
		// Nothing to check.
	};

	/** Whether rows may be dragged at all. */
	private boolean _dragEnabled;

	/** The kind of a drag of rows, {@code null} for a drag without a kind. */
	private String _dragKind;

	/**
	 * Which rows may be dragged while {@link #_dragEnabled} is set, {@code null} when every data row
	 * may be.
	 */
	private Predicate<? super R> _draggable;

	/** Tells an enclosing context menu the row it is opened on. */
	private final ContextMenuSupport _contextMenuSupport;

	/** The drop protocol shared with every control accepting drops. */
	private final DropSupport _dropSupport = new DropSupport(this);

	/**
	 * Ids of the displayed rows by their {@link Row#key() row keys}, the {@link #ROW_ID} the client
	 * sends back with a gesture on a row.
	 *
	 * <p>
	 * A row gets its id when the table first hands it out - with the rows sent, in the projection,
	 * on a lookup by object -, and loses it when it leaves the displayed rows (see
	 * {@link #retainDisplayedRowIds()}).
	 * </p>
	 */
	private final ObjectIdIndex _rowIds = new ObjectIdIndex(() -> getReactContext().allocateId());

	/** @see #objectIdentities() */
	private final ObjectIdentities _identities = new RowIdentities();

	/**
	 * Creates a {@link TableViewControl}.
	 *
	 * @param context
	 *        The React context.
	 * @param view
	 *        The green-field table view to render.
	 * @param treeMode
	 *        Whether the client should render tree/group affordances (indent + expand
	 *        toggles).
	 */
	public TableViewControl(ReactContext context, TableView<R> view, boolean treeMode) {
		super(context, null, "TLTableView");
		_view = view;
		_treeMode = treeMode;
		_selectionMode = view.state().getSelection().mode();
		_contextMenuSupport = new ContextMenuSupport(context);

		putState(SELECTION_MODE, _selectionMode.getExternalName());
		putState(COLUMN_SELECT, Boolean.valueOf(_columnSelect));
		putState(FILTER_BAR, Boolean.valueOf(_filterBar));
		putState(VIEW_OPTIONS, Boolean.valueOf(view.isPersonalized()));
		putState(REPORTS_CONTEXT_MENU, Boolean.valueOf(_contextMenuSupport.isEnclosed()));
		pushGrouping();
		buildFullState();
	}

	/**
	 * Registers a listener notified on selection changes.
	 *
	 * <p>
	 * All registered listeners are notified in registration order. A listener may register or
	 * unregister listeners while being notified; such a change takes effect for subsequent
	 * notifications.
	 * </p>
	 *
	 * @param listener
	 *        The listener to notify.
	 *
	 * @see #removeSelectionListener(SelectionListener)
	 */
	public void addSelectionListener(SelectionListener listener) {
		_selectionListeners.add(listener);
	}

	/**
	 * Unregisters a listener added through {@link #addSelectionListener(SelectionListener)}.
	 *
	 * @param listener
	 *        The listener to stop notifying.
	 */
	public void removeSelectionListener(SelectionListener listener) {
		_selectionListeners.remove(listener);
	}

	/**
	 * Sets what a row activation runs, replacing any handler set before.
	 *
	 * <p>
	 * The handler is called with the activated row's business object, after that row became the
	 * table's selection. Without one, a double-click and {@code Enter} select the row and do
	 * nothing further.
	 * </p>
	 *
	 * @param handler
	 *        The handler to call, {@code null} to make the rows unopenable again.
	 */
	public void setActivationHandler(ActivationHandler<R> handler) {
		_activationHandler = handler;
	}

	/**
	 * Sets what an enclosing context menu opened on a row acts on.
	 *
	 * @param targets
	 *        Computes the {@link ContextMenuTarget} from the {@link Row#key() key} of a data row,
	 *        {@code null} for a menu acting on the business object of the row alone.
	 *
	 * @see ContextMenuSupport#setTargets(Function)
	 */
	public void setContextMenuTargets(Function<Object, ContextMenuTarget> targets) {
		_contextMenuSupport.setTargets(targets);
	}

	/**
	 * Sets what {@code Enter} and {@code Escape} in an editor of a row do: save the row and discard
	 * its changes.
	 *
	 * <p>
	 * Without a handler, the keys keep their meaning in the editor and the table: {@code Enter}
	 * opens the cursor row where the editor does not take it.
	 * </p>
	 *
	 * @param handler
	 *        The handler to call, {@code null} for none.
	 */
	public void setRowEditHandler(RowEditHandler<R> handler) {
		_rowEditHandler = handler;
		putState(ROW_EDIT_KEYS, Boolean.valueOf(handler != null));
	}

	/**
	 * Sets which cells offer to transfer their value to other rows, and what a request of the user
	 * to transfer it does, see {@link #CMD_TRANSFER_VALUE}.
	 *
	 * <p>
	 * While a handler is set, the client learns which cells of a row offer the transfer
	 * ({@link #ROW_TRANSFER_CELLS}) and how many selected rows the filter lets pass
	 * ({@link #TRANSFER_TARGETS}). The rows are pushed again, their cell controls stay as they are.
	 * </p>
	 *
	 * @param handler
	 *        The handler to call, {@code null} for a table that transfers no values.
	 */
	public void setValueTransferHandler(ValueTransferHandler<R> handler) {
		if (handler == _valueTransferHandler) {
			return;
		}
		_valueTransferHandler = handler;
		refreshSelectionCounts();
		repaintRows();
	}

	/**
	 * Moves the keyboard focus to the row displaying the given business object, once the client
	 * shows it: into the editor of the given column, into the first editor of the row without a
	 * column, onto the row itself where the row shows no editor.
	 *
	 * <p>
	 * This is for an action that changed the rows on behalf of the user - a saved or added row, say
	 * - so that the user continues where the row is. The keyboard cursor goes to the row as well.
	 * Of several rows displaying the object, the selected one gets the focus. An object the table
	 * displays in no row moves nothing.
	 * </p>
	 *
	 * @param row
	 *        The business object of the row.
	 * @param editor
	 *        Whether the row shows an editor: the focus then waits for the row to be displayed with
	 *        its editors; otherwise the row itself takes it.
	 * @param column
	 *        The name of the column whose editor takes the focus, {@code null} for the first editor
	 *        of the row.
	 */
	public void focusRow(R row, boolean editor, String column) {
		if (row == null) {
			return;
		}
		int index = rowIndexOfData(row);
		if (index < 0) {
			return;
		}
		_cursor = placeAt(index);
		pushSelectionState();
		Map<String, Object> request = new HashMap<>();
		request.put(FOCUS_REQUEST_ID, Integer.valueOf(++_focusRequests));
		request.put(FOCUS_REQUEST_INDEX, Integer.valueOf(index));
		request.put(FOCUS_REQUEST_EDITOR, Boolean.valueOf(editor));
		if (column != null) {
			request.put(FOCUS_REQUEST_COLUMN, column);
		}
		putState(FOCUS_REQUEST, request);
	}

	/**
	 * Whether the table offers the column selection (which columns are displayed, in which order).
	 *
	 * <p>
	 * Switch this off for a table whose columns are part of what it means - a matrix over a fixed
	 * set of columns, or a table whose rows are only meaningful next to a specific neighbour.
	 * </p>
	 */
	public void setColumnSelect(boolean columnSelect) {
		_columnSelect = columnSelect;
		putState(COLUMN_SELECT, Boolean.valueOf(columnSelect));
	}

	/**
	 * Sets the columns the table leaves out in the compact display, on a phone, by name.
	 *
	 * <p>
	 * The client shows them as soon as the window is wide enough again; the arrangement of the
	 * table - which columns it displays, in which order, how many frozen - is the same in both
	 * displays.
	 * </p>
	 */
	public void setHiddenWhenCompact(Set<String> columns) {
		_hiddenWhenCompact = Set.copyOf(columns);
		refreshColumns();
	}

	/**
	 * Whether the focus of a control in a cell - an editor, a button - selects the row the control
	 * stands in.
	 *
	 * <p>
	 * Switch this on for a table whose rows are all edited at once: the row the user works in is
	 * then the selected row, which the commands on the selection act on. The selection is a plain
	 * {@link #CMD_SELECT selection} of that row, sent only for a row not selected yet; it leaves the
	 * focused control and its value alone. Without it, operating a control in a cell does not change
	 * the selection.
	 * </p>
	 *
	 * @see #SELECT_ON_EDITOR_FOCUS
	 */
	public void setSelectOnEditorFocus(boolean selectOnEditorFocus) {
		putState(SELECT_ON_EDITOR_FOCUS, Boolean.valueOf(selectOnEditorFocus));
	}

	/**
	 * Whether exactly the selected row shows editors, so that a row is edited by selecting it.
	 *
	 * <p>
	 * {@code Tab} at the end of a row then selects the next one and goes to its first editor,
	 * {@code Shift+Tab} at the start the previous one. A row that shows no editors when it is selected
	 * - it is locked by another user, say - is passed. Without it, {@code Tab} leaves the selection
	 * alone and goes to the next control in a cell, or out of the table behind the last one.
	 * </p>
	 *
	 * @see #EDIT_ON_SELECT
	 */
	public void setEditOnSelect(boolean editOnSelect) {
		putState(EDIT_ON_SELECT, Boolean.valueOf(editOnSelect));
	}

	/**
	 * Whether the table is as high as all its rows instead of filling the height its container
	 * offers.
	 *
	 * <p>
	 * For a table standing among the fields of a form: it shows all its rows - an empty table its
	 * empty-state text - and the form around it scrolls, as a table does in a flow region of the
	 * client. A filling table keeps a minimum height of a few rows, which leaves a short table with
	 * blank space below its rows.
	 * </p>
	 */
	public void setNaturalHeight(boolean naturalHeight) {
		_naturalHeight = naturalHeight;
		putState(NATURAL_HEIGHT, Boolean.valueOf(naturalHeight));
	}

	/**
	 * @see #setNaturalHeight(boolean)
	 */
	public boolean isNaturalHeight() {
		return _naturalHeight;
	}

	/**
	 * Whether the table displays its filter bar: the {@link TableView#namedFilters() named filters}
	 * it offers, the free-text search over its displayed columns, and saving the current filter
	 * under a name.
	 */
	public void setFilterBar(boolean filterBar) {
		Object update = beginUpdate();
		try {
			_filterBar = filterBar;
			putState(FILTER_BAR, Boolean.valueOf(filterBar));
			refreshFilterBar();
		} finally {
			commitUpdate(update);
		}
	}

	/**
	 * Makes all data rows draggable as drags of the given kind.
	 *
	 * @param dragKind
	 *        The {@link #dragKind() kind} of a drag, {@code null} for a drag without a kind.
	 *
	 * @see #setDragSource(String, Predicate)
	 */
	public void setDragSource(String dragKind) {
		setDragSource(dragKind, null);
	}

	/**
	 * Makes the rows draggable as drags of the given kind.
	 *
	 * <p>
	 * Dragging a selected row drags the whole {@link #getSelectedKeys() selection}, an unselected row
	 * drags itself. What a receiving {@link DropTarget} gets are the row business objects; the kind
	 * is what it accepts the drop by.
	 * </p>
	 *
	 * <p>
	 * A row the given predicate refuses offers no drag, and a drag of a selection including such a
	 * row is refused as a whole (see {@link DragSourceControl#isDraggable(Object)}). Group headers are
	 * never draggable.
	 * </p>
	 *
	 * @param dragKind
	 *        The {@link #dragKind() kind} of a drag, {@code null} for a drag without a kind.
	 * @param draggable
	 *        Which row business objects may be dragged, {@code null} for all of them. Asked whenever
	 *        rows are rendered; when its answer changes for other reasons, call
	 *        {@link #refreshDragSource()}.
	 *
	 * @see #setDragEnabled(boolean)
	 */
	public void setDragSource(String dragKind, Predicate<? super R> draggable) {
		Object update = beginUpdate();
		try {
			_dragKind = dragKind;
			_draggable = draggable;
			putState(DRAG_KIND, dragKind);
			setDragEnabled(true);
		} finally {
			commitUpdate(update);
		}
	}

	/**
	 * Sets what brings the rows up to date before the owner of the table lets it draw them again.
	 *
	 * <p>
	 * What the owner reads to decide about columns, filters and dragging may change before it has
	 * learned that the rows themselves changed. The table therefore runs the given action first
	 * whenever a method that draws the rows at hand again is called: {@link #setAbsentColumns(Set)},
	 * {@link #applyNamedFilter(String)}, {@link #clearFilter()}, {@link #search(String)},
	 * {@link #refreshFilters()}, {@link #repaintRows()}, {@link #setDragEnabled(boolean)} and
	 * {@link #refreshDragSource()}.
	 * </p>
	 *
	 * @param rowCheck
	 *        Takes the rows out that must not be drawn any more, and calls {@link #refreshData()} if
	 *        there were any. Called again from within that refresh, it must find nothing to do.
	 */
	public void setRowCheck(Runnable rowCheck) {
		_rowCheck = rowCheck;
	}

	/**
	 * Switches dragging of rows on or off, keeping the kind and the predicate given to
	 * {@link #setDragSource(String, Predicate)}.
	 */
	public void setDragEnabled(boolean enabled) {
		_rowCheck.run();
		Object update = beginUpdate();
		try {
			_dragEnabled = enabled;
			putState(DRAG_ENABLED, Boolean.valueOf(enabled));
			updateViewport(_viewportStart, _viewportCount);
		} finally {
			commitUpdate(update);
		}
	}

	/**
	 * Asks the {@link #setDragSource(String, Predicate) draggable predicate} again for the rendered
	 * rows, after its answer may have changed.
	 */
	public void refreshDragSource() {
		_rowCheck.run();
		updateViewport(_viewportStart, _viewportCount);
	}

	/**
	 * Makes the table accept a drop of the objects the given target accepts, and applies such a drop
	 * through it.
	 *
	 * @param dropTarget
	 *        What dropped objects are done with, or {@code null} to accept no drop again.
	 */
	public void setDropTarget(DropTarget dropTarget) {
		_dropSupport.setTarget(dropTarget);
		refreshDropTarget();
	}

	/**
	 * Announces the {@link DropTarget#acceptedKinds() accepted kinds}, the
	 * {@link DropTarget#dropModes() modes} of the drop operations and the
	 * {@link DropTarget#fileDrops() file drops} to the client again, after the
	 * {@link #setDropTarget(DropTarget) drop target's} answers changed.
	 */
	public void refreshDropTarget() {
		Object update = beginUpdate();
		try {
			_dropSupport.targetState().forEach(this::putState);
		} finally {
			commitUpdate(update);
		}
	}

	/**
	 * The currently selected {@link Row#key() row keys}, in selection order.
	 */
	public Set<Object> getSelectedKeys() {
		return Collections.unmodifiableSet(_selectedKeys);
	}

	/**
	 * Whether the selection change the {@link #addSelectionListener(SelectionListener) selection
	 * listeners} are notified of right now was made by the user: a click, a key or the activation
	 * of a row, and not a call of {@link #selectRows(Collection)}.
	 *
	 * @return {@code false} outside of a notification.
	 */
	public boolean isUserSelectionChange() {
		return _userChange;
	}

	/**
	 * Whether this table lets the user select one row at a time, or any number of them.
	 *
	 * <p>
	 * The mode is what the {@link TableView#state() view state} was seeded with when this control
	 * was created, until {@link #setSelectionMode(SelectionMode)} changes it.
	 * </p>
	 */
	public SelectionMode getSelectionMode() {
		return _selectionMode;
	}

	/**
	 * Changes whether the user may select one row at a time, or any number of them.
	 *
	 * <p>
	 * The rows, their filter, sorting, grouping and expansion stay as they are. A table going over
	 * to {@link SelectionMode#SINGLE} while several rows are selected keeps the first of them
	 * selected only, as {@link #selectRows(Collection)} does it: the
	 * {@link #addSelectionListener(SelectionListener) selection listeners} learn about the change.
	 * </p>
	 *
	 * @param selectionMode
	 *        The new mode.
	 */
	public void setSelectionMode(SelectionMode selectionMode) {
		if (selectionMode == _selectionMode) {
			return;
		}
		_selectionMode = selectionMode;
		putState(SELECTION_MODE, selectionMode.getExternalName());
		if (selectionMode == SelectionMode.SINGLE && _selectedKeys.size() > 1) {
			selectRows(List.of(_selectedKeys.iterator().next()));
		} else {
			selectInView(_selectedKeys);
			// The count of the selected rows is shown for a multiple selection only.
			commitSelection();
		}
	}

	/**
	 * Whether more than one row may be selected at a time.
	 */
	private boolean multiSelection() {
		return _selectionMode == SelectionMode.MULTI;
	}

	/**
	 * Sets the rules by which the checkbox of a row selects the rows below it, see
	 * {@link #hasSubtreeSelection()}.
	 *
	 * <p>
	 * Without a call, every row below a row counts for its subtree.
	 * </p>
	 *
	 * @param subtreeSelection
	 *        The rules: which rows count for a subtree and below which rows it stops.
	 */
	public void setSubtreeSelection(SubtreeSelection<R> subtreeSelection) {
		_subtreeSelection = Objects.requireNonNull(subtreeSelection);
		resetSelectionEvaluation();
		refreshSelectionCounts();
		pushSelectionState();
	}

	/**
	 * Restricts which rows can be selected.
	 *
	 * <p>
	 * A row the condition refuses is locked, in both {@link SelectionMode}s: it has no checkbox,
	 * and it is part of no selection, neither one the user makes nor one made by
	 * {@link #selectRows(Collection)}. A click on it moves the keyboard cursor there and leaves the
	 * selection as it is; moving the cursor onto it with an arrow key alone leaves an empty
	 * selection, as on a group header. A range, "select all" and the selection of a subtree leave
	 * it out, but reach the selectable rows below it. It cannot be {@link #activate(Object)
	 * activated} either.
	 * </p>
	 *
	 * <p>
	 * A selected row the condition refuses leaves the selection without the
	 * {@link #addSelectionListener(SelectionListener) selection listeners} being notified, exactly
	 * as {@link #refreshData()} drops a row that is gone from the data: the caller, who knows about
	 * the change, reads what is left from {@link #getSelectedKeys()}.
	 * </p>
	 *
	 * @param selectable
	 *        Accepts the {@link Row#data() business objects} of the rows that can be selected,
	 *        {@code null} for all rows. Asked whenever rows are rendered or selected; when its
	 *        answer changes for other reasons than a {@link #refreshData() change of the data},
	 *        call {@link #repaintRows()}.
	 */
	public void setSelectable(Predicate<? super R> selectable) {
		Object update = beginUpdate();
		try {
			_selectable = selectable;
			reevaluateSelection();
			updateViewport(_viewportStart, _viewportCount);
		} finally {
			commitUpdate(update);
		}
	}

	/**
	 * The condition restricting which rows can be selected, {@code null} for none.
	 *
	 * @see #setSelectable(Predicate)
	 */
	public Predicate<? super R> getSelectable() {
		return _selectable;
	}

	/**
	 * Those of the given keys that belong to a data row of the table, displayed or not, which the
	 * {@link #setSelectable(Predicate) condition} refuses. A key without a row is not among them.
	 *
	 * @param keys
	 *        The {@link Row#key() row keys} to look up.
	 */
	public Set<Object> lockedKeys(Collection<?> keys) {
		if (_selectable == null || keys.isEmpty()) {
			return Set.of();
		}
		Set<Object> result = new LinkedHashSet<>();
		for (Map.Entry<Object, R> entry : _view.containedData(keys).entrySet()) {
			if (!_selectable.test(entry.getValue())) {
				result.add(entry.getKey());
			}
		}
		return result;
	}

	/**
	 * Names the columns whose cells offer the activation of their row, e.g. a button calling
	 * {@link #activate(Object)}.
	 *
	 * <p>
	 * A row that is not {@link #setSelectable(Predicate) selectable} cannot be activated, so its
	 * cells in these columns are empty. They are built again when the row becomes selectable or
	 * ceases to be.
	 * </p>
	 *
	 * @param columns
	 *        The {@link Column#name() names} of the columns, empty for none. To be set before the
	 *        rows are rendered.
	 */
	public void setActivationColumns(Collection<String> columns) {
		_activationColumns = Set.copyOf(columns);
	}

	/**
	 * Whether the given row can be selected: a data row the {@link #setSelectable(Predicate)
	 * condition} accepts.
	 */
	private boolean isSelectable(Row<R> row) {
		return row.kind() == RowKind.DATA && (_selectable == null || _selectable.test(row.data()));
	}

	/**
	 * Whether the given row is a data row the {@link #setSelectable(Predicate) condition} refuses.
	 */
	private boolean isLocked(Row<R> row) {
		return row.kind() == RowKind.DATA && !isSelectable(row);
	}

	/**
	 * The given keys that belong to a data row of the table that can be selected, displayed or not.
	 */
	private Set<Object> selectableKeys(Collection<?> keys) {
		if (_selectable == null) {
			return _view.containedKeys(keys);
		}
		Set<Object> result = new LinkedHashSet<>();
		for (Map.Entry<Object, R> entry : _view.containedData(keys).entrySet()) {
			if (_selectable.test(entry.getValue())) {
				result.add(entry.getKey());
			}
		}
		return result;
	}

	/**
	 * The rules of the {@link #setSubtreeSelection(SubtreeSelection) subtree selection}, in which
	 * only rows that can be selected count.
	 */
	private SubtreeSelection<R> subtreeRules() {
		return _subtreeSelection.restrictedTo(_selectable);
	}

	/**
	 * Forgets what was computed about the selection from the rows and the rules of the selection.
	 */
	private void resetSelectionEvaluation() {
		_subtreeEvaluation = null;
		_selectableMatches = RowSource.UNKNOWN_COUNT;
	}

	/**
	 * Brings the selection up to date after the answers of its rules may have changed, the rows
	 * being the same: drops the rows that are locked and pushes the counts.
	 *
	 * @implNote Drops the locked rows from the {@link #_committedKeys accepted selection}, too, so
	 *           that no refused change restores them, but accepts nothing else: a listener may call
	 *           this while it is notified of a change another listener still refuses.
	 */
	private void reevaluateSelection() {
		resetSelectionEvaluation();
		if (_selectable != null) {
			Set<Object> candidates = new LinkedHashSet<>(_selectedKeys);
			candidates.addAll(_committedKeys);
			Set<Object> locked = lockedKeys(candidates);
			_committedKeys.removeAll(locked);
			if (_selectedKeys.removeAll(locked)) {
				selectInView(_selectedKeys);
			}
		}
		refreshSelectionCounts();
	}

	/**
	 * Whether the checkboxes select subtrees: in a table selecting {@link SelectionMode#MULTI
	 * several rows} whose rows form a tree.
	 *
	 * <p>
	 * The checkbox of a row then cycles through selecting the row, its subtree, deselecting the row
	 * and its subtree (see {@link #SUBTREE_DESCENDANTS}), and shows two facts: its mark tells
	 * whether the row is selected (a tick) or, where it is not, whether some row below it is (a
	 * dash); its fill tells whether all rows below it are selected (filled) or not (outlined). The
	 * checkbox of the header selects and deselects the subtrees of all top-level rows, the rows
	 * below collapsed ones included. Which rows belong to a subtree,
	 * {@link #setSubtreeSelection(SubtreeSelection)} decides.
	 * </p>
	 */
	public boolean hasSubtreeSelection() {
		return multiSelection() && rowTree() != null;
	}

	/**
	 * How completely the subtrees of the rows are selected, {@code null} in a table without
	 * {@link #hasSubtreeSelection() subtree selection}.
	 *
	 * <p>
	 * Computed once for the current rows and selection.
	 * </p>
	 */
	private SubtreeSelection<R>.Evaluation subtreeEvaluation() {
		if (!hasSubtreeSelection()) {
			return null;
		}
		SubtreeSelection<R>.Evaluation result = _subtreeEvaluation;
		if (result == null || !result.selection().equals(_selectedKeys)) {
			result = subtreeRules().evaluate(rowTree(), new HashSet<>(_selectedKeys));
			_subtreeEvaluation = result;
		}
		return result;
	}

	/**
	 * Builds all cells of the given rows again and re-renders the current viewport (e.g. after a
	 * row's editability changed). A cell whose content
	 * {@link CellControlFactory#update(ReactControl) updates} its control keeps it.
	 *
	 * @param rowKeys
	 *        The {@link Row#key() keys} of the rows whose cells are stale.
	 */
	public void invalidateRowCells(Collection<Object> rowKeys) {
		Map<Object, Set<String>> columnsByRow = new HashMap<>();
		for (Object key : rowKeys) {
			RowCells cells = _cellCache.get(key);
			if (cells != null) {
				columnsByRow.put(key, cells.controls().keySet());
			}
		}
		rebuildCells(columnsByRow);
	}

	/**
	 * Builds single cells again and re-renders the current viewport, keeping the controls of all
	 * other cells of their rows.
	 *
	 * <p>
	 * For a change of what some cells of a row display, while other cells of the same row must stay
	 * as they are - the inputs of a row being edited, with their focus and what is being typed. The
	 * styling of the rows is computed again as well, as by {@link #refreshCellStyling(Collection)}.
	 * The order and the selection of the rows stay. A row without cells and a column that is not
	 * displayed are left alone.
	 * </p>
	 *
	 * <p>
	 * A cell whose content {@link CellControlFactory#update(ReactControl) updates} its control keeps
	 * it, the replaced controls are disposed. A caller learning about the change from a listener must
	 * wait until the notification has completed, since a control being disposed may be notified as
	 * well, see {@link com.top_logic.layout.react.servlet.DeliveryScope#afterInteraction(Runnable)}.
	 * </p>
	 *
	 * @param columnsByRow
	 *        For the {@link Row#key() key} of each row with stale cells, the names of their columns.
	 *
	 * @see #invalidateRowCells(Collection) Building all cells of a row again.
	 */
	public void rebuildCells(Map<Object, ? extends Collection<String>> columnsByRow) {
		boolean changed = false;
		for (Map.Entry<Object, ? extends Collection<String>> entry : columnsByRow.entrySet()) {
			RowCells cells = _cellCache.get(entry.getKey());
			if (cells == null) {
				continue;
			}
			Set<String> stale = new HashSet<>(entry.getValue());
			stale.retainAll(cells.controls().keySet());
			if (!stale.isEmpty()) {
				_staleCells.put(entry.getKey(), stale);
				changed = true;
			}
		}
		if (changed) {
			updateViewport(_viewportStart, _viewportCount);
		}
	}

	/**
	 * Builds the cells of the given columns again that are outdated, see {@link #rebuildCells(Map)}.
	 *
	 * @param columns
	 *        The names of the columns to check.
	 * @param outdated
	 *        Whether the cell of the given row in the column of the given name is outdated. Only asked
	 *        for rows that have cells, see {@link #rowsWithCells()}, and stand for an object.
	 */
	public void rebuildCells(Collection<String> columns, BiPredicate<? super R, String> outdated) {
		int start = Math.max(0, _viewportStart - PREFETCH_ROWS);
		int end = Math.min(_view.rowCount(), _viewportStart + _viewportCount + PREFETCH_ROWS);
		if (_cellCache.isEmpty() || start >= end) {
			return;
		}
		Map<Object, Set<String>> stale = new HashMap<>();
		for (Row<R> row : _view.rows(start, end)) {
			RowCells cells = _cellCache.get(row.key());
			if (cells == null || row.kind() != RowKind.DATA) {
				continue;
			}
			for (String column : columns) {
				if (cells.controls().containsKey(column) && outdated.test(row.data(), column)) {
					stale.computeIfAbsent(row.key(), x -> new HashSet<>()).add(column);
				}
			}
		}
		rebuildCells(stale);
	}

	/**
	 * The {@link Row#key() keys} of the rows that have cells: the displayed rows and those around
	 * them kept ready for scrolling.
	 */
	public Set<Object> rowsWithCells() {
		return Collections.unmodifiableSet(_cellCache.keySet());
	}

	/**
	 * Computes the styling the cells of the given rows take from their values again - their
	 * {@link TableView#cellCssClass(Row, String) CSS classes} and their
	 * {@link TableView#cellColor(Row, String) color roles} - and re-renders the current viewport,
	 * keeping the cell controls of those rows as they are.
	 *
	 * <p>
	 * For a change of a value in a row whose cells must not be built again - a row being edited,
	 * whose inputs keep their focus and what is being typed -, while the classes and the roles of
	 * its cells follow the value. A row without cells is left alone: its styling is computed when
	 * its cells are built.
	 * </p>
	 *
	 * @param rowKeys
	 *        The {@link Row#key() keys} of the rows whose cell styling is stale.
	 *
	 * @see #invalidateRowCells(Collection) Building the cells of a row again.
	 */
	public void refreshCellStyling(Collection<Object> rowKeys) {
		boolean changed = false;
		for (Object key : rowKeys) {
			if (_cellCache.containsKey(key)) {
				_staleCellStyling.add(key);
				changed = true;
			}
		}
		if (changed) {
			updateViewport(_viewportStart, _viewportCount);
		}
	}

	/**
	 * Pushes the table again after the {@link TableView#namedFilters() named filters} were replaced
	 * on the {@link #getView() view} directly, the rows and their content staying as they are.
	 *
	 * <p>
	 * The filter bar displays the replaced filters - with the numbers of rows they select -, and
	 * an active declared filter is applied again with its replaced criteria, so the displayed rows
	 * are pushed again as well. No cell control is built again, in contrast to
	 * {@link #refreshData()}.
	 * </p>
	 */
	public void refreshFilters() {
		_rowCheck.run();
		followRows(_bufferedStart, _bufferedKeys);
		buildFullState();
	}

	/**
	 * Pushes the rows of the current window again, with the cell controls built for them.
	 *
	 * <p>
	 * For a change that leaves the rows and their cells as they are but changes what is evaluated
	 * with every push of the rows, such as the {@link TableView#rowCssClass(Row) row class} or the
	 * {@link TableView#rowColor(Row) row color}: no cell
	 * control is built again, in contrast to {@link #refreshData()}.
	 * </p>
	 *
	 * <p>
	 * The {@link #setSelectable(Predicate) selectable condition} is asked again as well: a selected
	 * row it refuses leaves the selection, without the selection listeners being notified.
	 * </p>
	 */
	public void repaintRows() {
		_rowCheck.run();
		if (_selectable != null || hasSubtreeSelection()) {
			// The rules of the selection may read what changed.
			reevaluateSelection();
		}
		updateViewport(_viewportStart, _viewportCount);
	}

	/**
	 * Selects exactly the row with the given {@link Row#key() row key} (clearing any other selection),
	 * or clears the selection when {@code key} is {@code null} or names no row of the table's data
	 * that is {@link #setSelectable(Predicate) selectable}.
	 * Pushes the change to the client, scrolls the row into view and notifies the
	 * {@link #addSelectionListener(SelectionListener) selection listeners}.
	 *
	 * @param key
	 *        The row key to select, or {@code null} to clear.
	 *
	 * @see #selectRows(Collection)
	 */
	public void selectRow(Object key) {
		selectRows(key == null ? Set.of() : Collections.singleton(key));
	}

	/**
	 * Selects exactly the rows whose {@link Row#key() row key} is among the given ones (clearing any
	 * other selection), leaving out the keys the table's data has no row for and the rows that are
	 * not {@link #setSelectable(Predicate) selectable}. Pushes the change to the client, scrolls the
	 * first displayed selected row into view and notifies the
	 * {@link #addSelectionListener(SelectionListener) selection listeners}.
	 *
	 * <p>
	 * A row of the data that is not displayed - hidden by a filter, or inside a collapsed group or
	 * tree node - is selected as well (see {@link TableView#containedKeys(Collection)}); it shows as
	 * selected once it is displayed again. The keyboard cursor and the range anchor go to the first
	 * displayed selected row, and to no row when none of the selected rows is displayed. Clearing the
	 * selection leaves the cursor where it is, so that the arrow keys continue from there.
	 * </p>
	 *
	 * <p>
	 * A selection of more than one row is what {@link SelectionMode#MULTI} allows; in
	 * {@link SelectionMode#SINGLE} the caller is responsible for passing at most one key.
	 * </p>
	 *
	 * @param keys
	 *        The row keys to select, empty to clear the selection.
	 */
	public void selectRows(Collection<?> keys) {
		_selectedKeys.clear();
		if (!keys.isEmpty()) {
			_selectedKeys.addAll(selectableKeys(keys));
		}
		// The first displayed selected row carries the cursor and is the range anchor, so a
		// keyboard range extension continues from where the selection starts.
		if (!keys.isEmpty()) {
			_cursor = placeAt(firstSelectedRowIndex());
		}
		_anchor = _cursor;
		pushSelection(false);
		// Scroll the selected row into view when it lies outside the current viewport (e.g. a row
		// selected programmatically after a create), centering it; keep the viewport otherwise.
		int cursorIndex = _cursor.index();
		if (!keys.isEmpty() && cursorIndex >= 0
			&& (cursorIndex < _viewportStart || cursorIndex >= _viewportStart + _viewportCount)) {
			updateViewport(Math.max(0, cursorIndex - _viewportCount / 2), _viewportCount);
		}
	}

	/**
	 * Expands the rows with the given {@link Row#key() row keys}, as the user does with their
	 * toggles, and re-renders the rows.
	 *
	 * <p>
	 * A row is expanded in the order the keys are given, so a row below another one becomes
	 * displayed when the keys name the row above it first. A key of a row that is expanded already
	 * changes nothing.
	 * </p>
	 *
	 * @param keys
	 *        The keys of the rows to expand.
	 */
	public void expandRows(Collection<?> keys) {
		if (keys.isEmpty()) {
			return;
		}
		changeRows(() -> {
			for (Object key : keys) {
				_view.setExpanded(key, true);
			}
		});
	}

	/**
	 * Sets the factory creating the inputs of values and the displays of options in the filter
	 * dialog of a column, see {@link ColumnFilterDialog}.
	 *
	 * @param factory
	 *        The factory, {@code null} for {@link FilterFieldFactory#NONE}.
	 */
	public void setFilterFieldFactory(FilterFieldFactory factory) {
		_filterFieldFactory = factory == null ? FilterFieldFactory.NONE : factory;
	}

	/**
	 * Registers a view-supplied custom filter UI for a column, used instead of the built-in filter
	 * editor when the column's funnel is opened.
	 */
	public void setFilterUI(String column, ColumnFilterUI ui) {
		_filterUIs.put(column, ui);
	}

	/**
	 * Whether the table tells below its rows how many rows it has: how many the filter lets pass
	 * of how many there are while it is filtered, and how many are selected in a table selecting
	 * several rows.
	 *
	 * <p>
	 * The rows counted are the business objects, not the displayed lines: the header of a group is
	 * not counted, a row of a collapsed group is. A table whose rows cannot be counted without
	 * loading them shows no count.
	 * </p>
	 */
	public void setRowCount(boolean rowCount) {
		_rowCount = rowCount;
		refreshSelectionCounts();
	}

	/**
	 * The table this control displays.
	 *
	 * <p>
	 * What the table is - its columns, its rows, what it is filtered and sorted by - is the view's
	 * business; this control renders it and turns the user's gestures into calls on it. A caller
	 * reads the view to learn the displayed state and observes it to follow a change of that state,
	 * but changes it through this control, so that what the client displays follows.
	 * </p>
	 */
	public TableView<R> getView() {
		return _view;
	}

	// -- State building --

	private void buildFullState() {
		resetSelectionEvaluation();
		refreshColumns();
		refreshFilterBar();
		putState(TOTAL_ROW_COUNT, Integer.valueOf(_view.rowCount()));
		retainDisplayedRowIds();
		updateViewport(_viewportStart, _viewportCount);
		refreshSelectionCounts();
	}

	private void refreshColumns() {
		putState(COLUMNS, columnsState());
		putState(FROZEN_COLUMN_COUNT, Integer.valueOf(_view.frozenColumnCount()));
	}

	/**
	 * Sends the state of the columns again, for a change of what their headings show - such as
	 * their {@link ColumnView#headerClass() class} or {@link ColumnView#headerRole() color role} -
	 * that leaves the columns and the rows as they are.
	 *
	 * <p>
	 * Neither a row nor a cell control is built again. Nothing is sent when the columns state the
	 * client holds is unchanged.
	 * </p>
	 */
	public void refreshColumnHeaders() {
		putChangedState(COLUMNS, columnsState());
	}

	/**
	 * The state of the displayed columns, one map per column, in display order.
	 */
	private List<Map<String, Object>> columnsState() {
		Resources resources = Resources.getInstance();
		// Grouping buckets rows by a column's value, which is meaningful for the columns the user
		// may choose at all - an action column carries the row itself, and would yield one group
		// per row - that are groupable. A tree is structured by its nodes already and is not grouped
		// at all.
		Set<String> groupable = new HashSet<>();
		Set<String> arrangeable = new HashSet<>();
		for (ColumnOption option : _view.columnOptions()) {
			arrangeable.add(option.name());
			if (!_treeMode && option.groupable()) {
				groupable.add(option.name());
			}
		}
		List<Map<String, Object>> columns = new ArrayList<>();
		for (ColumnView column : _view.columns()) {
			ColumnDef def = new ColumnDef(column.name(), label(resources, column.label()));
			def.setWidth(column.width());
			def.setSortable(column.sortable());
			if (column.sortDirection() == SortDirection.ASC) {
				def.setSortDirection(SORT_ASC);
			} else if (column.sortDirection() == SortDirection.DESC) {
				def.setSortDirection(SORT_DESC);
			}
			def.setSortPriority(column.sortPriority());
			def.setAlignment(column.alignment());
			def.setAggregates(column.aggregates());
			Map<String, Object> columnState = def.toStateMap();
			columnState.put(COLUMN_FILTERABLE, Boolean.valueOf(column.filterable()));
			columnState.put(COLUMN_FILTER_ACTIVE, Boolean.valueOf(isFilterActive(column.name())));
			columnState.put(COLUMN_GROUPABLE, Boolean.valueOf(groupable.contains(column.name())));
			columnState.put(COLUMN_PINNED_END, Boolean.valueOf(column.pinnedEnd()));
			columnState.put(COLUMN_REORDERABLE, Boolean.valueOf(arrangeable.contains(column.name())));
			if (column.required()) {
				columnState.put(COLUMN_REQUIRED, Boolean.TRUE);
			}
			if (column.cssClass() != null) {
				columnState.put(COLUMN_CSS_CLASS, column.cssClass());
			}
			if (_hiddenWhenCompact.contains(column.name())) {
				columnState.put(COLUMN_HIDE_WHEN_COMPACT, Boolean.TRUE);
			}
			if (column.headerClass() != null) {
				columnState.put(COLUMN_HEADER_CLASS, column.headerClass());
			}
			if (column.headerRole() != null) {
				columnState.put(COLUMN_HEADER_ROLE, column.headerRole().getExternalName());
			}
			String tooltip = LabelDescription.description(resources, column.label());
			if (!StringServices.isEmpty(tooltip)) {
				columnState.put(COLUMN_TOOLTIP, tooltip);
			}
			columns.add(columnState);
		}
		return columns;
	}

	private boolean isFilterActive(String column) {
		FilterState state = _view.state().getFilters().get(column);
		return state != null && !state.isEmpty();
	}

	/**
	 * Pushes what the filter bar displays: the offered {@link NamedFilter}s, which of them the
	 * table's criteria currently are, the search term, and whether saving a filter is offered.
	 *
	 * <p>
	 * Called from {@link #buildFullState()}, so every command that changes the rows refreshes the
	 * bar as well: which named filter is active is derived from the live criteria, hence a column
	 * filter set in the per-column dialog ends the match just like applying another named filter
	 * does.
	 * </p>
	 *
	 * <p>
	 * The number of rows a {@link NamedFilter#counted() counted} filter selects is computed here
	 * as well, so it follows every change of the rows - a {@link #refreshData()} after the
	 * displayed objects changed, a {@link #refreshFilters()} after the declared filters were
	 * resolved anew.
	 * </p>
	 */
	private void refreshFilterBar() {
		if (!_filterBar) {
			return;
		}
		Object update = beginUpdate();
		try {
			Resources resources = Resources.getInstance();
			List<Map<String, Object>> filters = new ArrayList<>();
			for (NamedFilter filter : _view.namedFilters()) {
				Map<String, Object> filterState = new LinkedHashMap<>();
				filterState.put(NAMED_FILTER_ID, filter.id());
				filterState.put(NAMED_FILTER_LABEL, label(resources, filter.label()));
				filterState.put(NAMED_FILTER_DELETABLE,
					Boolean.valueOf(filter.origin() == NamedFilter.Origin.SAVED));
				if (filter.cssClass() != null) {
					filterState.put(NAMED_FILTER_CSS_CLASS, filter.cssClass());
				}
				if (filter.counted()) {
					int count = _view.matchCount(filter);
					if (count != RowSource.UNKNOWN_COUNT) {
						filterState.put(NAMED_FILTER_COUNT, Integer.valueOf(count));
					}
				}
				filters.add(filterState);
			}
			putState(NAMED_FILTERS, filters);

			NamedFilter active = _view.activeNamedFilter();
			putState(ACTIVE_NAMED_FILTER, active == null ? NOTHING : active.id());

			TextFilterState search = _view.state().getSearch();
			putState(SEARCH, search == null ? NOTHING : search.pattern());
			putState(FILTER_SAVING, Boolean.valueOf(_view.savesNamedFilters()));
		} finally {
			commitUpdate(update);
		}
	}

	private static String label(Resources resources, ResKey key) {
		return key == null ? "" : resources.getString(key);
	}

	/**
	 * Pushes the {@link #ROWS rows} of the window around the given viewport, the viewport itself
	 * and the {@link #SELECTED_ROWS selection} within the window.
	 *
	 * <p>
	 * Called where the rows change; the selection is carried by {@link #SELECTED_ROWS}, so a
	 * selection change pushes no rows.
	 * </p>
	 *
	 * @param start
	 *        The index of the first displayed row, a negative one is taken as the first row.
	 * @param count
	 *        The number of displayed rows, limited to the range from one row to
	 *        {@link #MAX_VIEWPORT_ROWS}.
	 */
	private void updateViewport(int start, int count) {
		// The rows are pushed completely even if a cell that is replaced fails to be disposed.
		TeardownScope.run(() -> replaceViewport(start, count));
	}

	private void replaceViewport(int start, int count) {
		start = Math.max(0, start);
		count = Math.max(1, Math.min(MAX_VIEWPORT_ROWS, count));
		int total = _view.rowCount();
		int bufferedStart = Math.max(0, start - PREFETCH_ROWS);
		int bufferedEnd = Math.min(total, start + count + PREFETCH_ROWS);

		List<Row<R>> rows = bufferedStart < bufferedEnd ? _view.rows(bufferedStart, bufferedEnd) : List.of();

		List<Object> bufferedKeyList = new ArrayList<>(rows.size());
		for (Row<R> row : rows) {
			bufferedKeyList.add(row.key());
		}
		Set<Object> bufferedKeys = new HashSet<>(bufferedKeyList);
		// Drop cell controls for rows that left the buffer.
		for (Object cached : new ArrayList<>(_cellCache.keySet())) {
			if (!bufferedKeys.contains(cached)) {
				RowCells cells = _cellCache.remove(cached);
				if (cells != null) {
					cells.dispose();
				}
			}
		}
		if (_cellsOutdated) {
			updateCells(rows);
			_cellsOutdated = false;
		}

		List<Map<String, Object>> rowStates = new ArrayList<>();
		int index = bufferedStart;
		for (Row<R> row : rows) {
			boolean locked = isLocked(row);
			RowCells cells = _cellCache.get(row.key());
			if (cells != null && cells.locked() != locked && !_activationColumns.isEmpty()) {
				_staleCells.computeIfAbsent(row.key(), x -> new HashSet<>()).addAll(_activationColumns);
			}
			if (cells == null) {
				cells = createCells(row, locked);
				_cellCache.put(row.key(), cells);
			} else if (_staleCells.containsKey(row.key())) {
				cells = rebuildCells(row, locked, cells, _staleCells.get(row.key()));
				_cellCache.put(row.key(), cells);
			} else if (_staleCellStyling.contains(row.key())) {
				cells = cells.withStyling(cellCssClasses(row), cellRoles(row));
				_cellCache.put(row.key(), cells);
			}

			Map<String, Object> rowState = new LinkedHashMap<>();
			rowState.put(ROW_ID, rowId(row));
			rowState.put(ROW_INDEX, Integer.valueOf(index));
			if (_dragEnabled) {
				rowState.put(ROW_DRAGGABLE, Boolean.valueOf(isDraggableRow(row)));
			}
			if (locked) {
				rowState.put(ROW_LOCKED, Boolean.TRUE);
			}
			if (treeMode()) {
				rowState.put(TREE_DEPTH, Integer.valueOf(row.depth()));
				rowState.put(TREE_EXPANDABLE, Boolean.valueOf(row.expandable()));
				if (row.expandable()) {
					rowState.put(TREE_EXPANDED, Boolean.valueOf(row.expanded()));
				}
			}
			if (row.kind() == RowKind.GROUP_HEADER) {
				rowState.put(ROW_GROUP_COUNT, Integer.valueOf(row.group().size()));
			}
			rowState.put(ROW_CELLS, cells.controls());
			if (!cells.tooltips().isEmpty()) {
				rowState.put(ROW_TOOLTIPS, cells.tooltips());
			}
			if (!cells.cssClasses().isEmpty()) {
				rowState.put(ROW_CELL_CLASSES, cells.cssClasses());
			}
			if (!cells.roles().isEmpty()) {
				rowState.put(ROW_CELL_ROLES, cells.roles());
			}
			String rowCssClass = _view.rowCssClass(row);
			if (!StringServices.isEmpty(rowCssClass)) {
				rowState.put(ROW_CSS_CLASS, rowCssClass);
			}
			ValueColor rowColor = _view.rowColor(row);
			if (rowColor != null) {
				rowState.put(ReactValueColor.ROLE, rowColor.getExternalName());
			}
			List<String> transferCells = transferCells(row);
			if (!transferCells.isEmpty()) {
				rowState.put(ROW_TRANSFER_CELLS, transferCells);
			}
			rowStates.add(rowState);
			index++;
		}

		// The cells of a row that left the buffer are gone, and those of every other row are current.
		_staleCells.clear();
		_staleCellStyling.clear();

		_viewportStart = start;
		_viewportCount = count;
		_bufferedStart = bufferedStart;
		_bufferedKeys = bufferedKeyList;

		putState(VIEWPORT_START, Integer.valueOf(bufferedStart));
		putState(SCROLL_START, Integer.valueOf(start));
		putState(SCROLL_ROWS, Integer.valueOf(count));
		putState(ROWS, rowStates);
		pushSelectionState();
	}

	/**
	 * Pushes the selection as the client displays it - {@link #SELECTED_ROWS},
	 * {@link #SELECTED_COUNT}, {@link #CURSOR_INDEX} and {@link #CURSOR_ID} - each only when it
	 * changed.
	 *
	 * <p>
	 * Called when the selection changes and when the window of the {@link #ROWS rows sent} does.
	 * </p>
	 */
	private void pushSelectionState() {
		List<Integer> selectedRows = new ArrayList<>();
		if (!_selectedKeys.isEmpty()) {
			for (int n = 0, cnt = _bufferedKeys.size(); n < cnt; n++) {
				if (_selectedKeys.contains(_bufferedKeys.get(n))) {
					selectedRows.add(Integer.valueOf(_bufferedStart + n));
				}
			}
		}
		putChangedState(SELECTED_ROWS, selectedRows);
		pushSubtreeSelection();
		putChangedState(SELECTED_COUNT, Integer.valueOf(_selectedKeys.size()));
		putChangedState(CURSOR_INDEX, Integer.valueOf(_cursor.index()));
		String cursorId = rowIdAt(_cursor.index());
		putChangedState(CURSOR_ID, cursorId == null ? NOTHING : cursorId);
	}

	/**
	 * Pushes {@link #SUBTREE_SELECTION} for the data rows sent, in a table with
	 * {@link #hasSubtreeSelection() subtree selection}.
	 */
	private void pushSubtreeSelection() {
		SubtreeSelection<R>.Evaluation evaluation = subtreeEvaluation();
		if (evaluation == null) {
			return;
		}
		List<Map<String, Object>> entries = new ArrayList<>();
		if (!_bufferedKeys.isEmpty()) {
			int index = _bufferedStart;
			for (Row<R> row : _view.rows(_bufferedStart, _bufferedStart + _bufferedKeys.size())) {
				if (row.kind() == RowKind.DATA) {
					Map<String, Object> entry = new LinkedHashMap<>();
					entry.put(ROW_INDEX, Integer.valueOf(index));
					entry.put(SUBTREE_DESCENDANTS, stateName(evaluation.descendants(row)));
					entries.add(entry);
				}
				index++;
			}
		}
		putChangedState(SUBTREE_SELECTION, entries);
	}

	/**
	 * The name the client knows a {@link SubtreeSelection.State} by.
	 */
	private static String stateName(SubtreeSelection.State state) {
		return switch (state) {
			case NONE -> SELECT_ALL_NONE;
			case SOME -> SELECT_ALL_SOME;
			case ALL -> SELECT_ALL_ALL;
		};
	}

	/**
	 * Pushes what the select-all checkbox shows and the texts of the row count.
	 *
	 * <p>
	 * Called where what it reports on changes, and nowhere else: from {@link #buildFullState()},
	 * which every change of the rows ends in - the data, the filter, the search, a named filter,
	 * the grouping - and from {@link #commitSelection()}, which every accepted change of the
	 * selection ends in. Scrolling changes neither, so it computes nothing here. A value is only
	 * pushed when it changed.
	 * </p>
	 *
	 * @implNote Checking the selection against the filter costs a lookup per selected key; an empty
	 *           selection costs nothing. In a table with a {@link #setSelectable(Predicate)
	 *           condition}, the selectable rows are counted once for the current rows.
	 */
	private void refreshSelectionCounts() {
		int selectedCount = _selectedKeys.size();
		// Only the selection needs checking against the filter, so an empty selection - the common
		// case while scrolling - costs nothing.
		int selectedMatching = selectedCount == 0 ? 0 : _view.matchingKeys(_selectedKeys).size();

		String selectAll;
		SubtreeSelection<R>.Evaluation evaluation = subtreeEvaluation();
		if (evaluation != null) {
			// The header checkbox stands for the subtrees of the top-level rows.
			selectAll = stateName(evaluation.tree());
		} else if (selectedMatching == 0) {
			selectAll = SELECT_ALL_NONE;
		} else {
			selectAll = selectedMatching == selectableMatchCount() ? SELECT_ALL_ALL : SELECT_ALL_SOME;
		}
		putChangedState(SELECT_ALL_STATE, selectAll);

		String rows = NOTHING;
		String selected = NOTHING;
		int matching = _view.matchCount();
		int total = _view.dataCount();
		if (_rowCount && matching != RowSource.UNKNOWN_COUNT && total != RowSource.UNKNOWN_COUNT) {
			Resources resources = Resources.getInstance();
			int activeFilters = activeFilterCount();
			rows = resources.getString(activeFilters > 0
				? I18NConstants.TABLE_ROW_COUNT_FILTERED__MATCHING_TOTAL.fill(matching, total)
				: I18NConstants.TABLE_ROW_COUNT__COUNT.fill(total));
			if (activeFilters > 0) {
				rows += FOOTER_SEPARATOR + activeFilterText(resources, activeFilters);
			}
			if (_selectionMode == SelectionMode.MULTI && selectedCount > 0) {
				int filteredOut = selectedCount - selectedMatching;
				selected = resources.getString(filteredOut == 0
					? I18NConstants.TABLE_ROW_COUNT_SELECTED__COUNT.fill(selectedCount)
					: I18NConstants.TABLE_ROW_COUNT_SELECTED_FILTERED__COUNT_FILTERED.fill(selectedCount,
						filteredOut));
			}
		}
		putChangedState(ROW_COUNT, rows);
		putChangedState(ROW_COUNT_SELECTED, selected);
		putChangedState(TRANSFER_TARGETS,
			_valueTransferHandler == null ? null : Integer.valueOf(selectedMatching));
	}

	/**
	 * The number of rows a "select all" selects in a table without {@link #hasSubtreeSelection()
	 * subtree selection}: the rows the filter lets pass that can be selected.
	 */
	private int selectableMatchCount() {
		if (_selectable == null) {
			int matching = _view.matchCount();
			return matching == RowSource.UNKNOWN_COUNT ? _view.matchingKeys().size() : matching;
		}
		if (_selectableMatches == RowSource.UNKNOWN_COUNT) {
			_selectableMatches = selectableKeys(_view.matchingKeys()).size();
		}
		return _selectableMatches;
	}

	/**
	 * The number of criteria narrowing the table's rows: the column filters, and the search when it
	 * has a term - which is what a named filter applies as well.
	 */
	private int activeFilterCount() {
		TableViewState state = _view.state();
		int result = state.getSearch() != null ? 1 : 0;
		for (FilterState filter : state.getFilters().values()) {
			if (filter != null && !filter.isEmpty()) {
				result++;
			}
		}
		return result;
	}

	/**
	 * Names what narrows the rows: the {@link TableView#activeNamedFilter() named filter} the
	 * criteria are, or else how many criteria there are.
	 */
	private String activeFilterText(Resources resources, int activeFilters) {
		NamedFilter preset = _view.activeNamedFilter();
		if (preset != null) {
			return resources.getString(
				I18NConstants.TABLE_FILTER_PRESET__NAME.fill(label(resources, preset.label())));
		}
		return resources.getString(I18NConstants.TABLE_FILTERS_ACTIVE__COUNT.fill(activeFilters));
	}

	/** Pushes the given state value unless the client already has it. */
	private void putChangedState(String key, Object value) {
		if (!Objects.equals(getState(key), value)) {
			putState(key, value);
		}
	}

	/**
	 * Adds an agent-facing {@link #ROWS} projection to the headless state.
	 *
	 * <p>
	 * The regular {@link #ROWS} state holds cell <em>controls</em> (so it is stripped from the agent
	 * projection, which omits control-bearing state). Here each row of the current viewport is
	 * projected as plain text - its identity, {@link #ROW_SELECTED} and the per-column cell text -
	 * so an agent can read the table and pick a row for {@link #CMD_SELECT}, {@link #CMD_ACTIVATE}
	 * or {@link #CMD_EXPAND}. A row that can neither be selected nor activated is marked with
	 * {@link #ROW_LOCKED}. In a table displaying a tree or groups, a row also tells its
	 * {@link #ROW_DEPTH}, whether it is {@link #TREE_EXPANDABLE expandable} and, if so, whether it
	 * is {@link #TREE_EXPANDED expanded}. A group header has the
	 * {@link TableView#groupText(com.top_logic.table.Group) value of its group} as the text of its
	 * first cell and the size of the group under {@link #ROW_GROUP_COUNT}. The identity of a data row is, in {@link ProjectionMode#AGENT}, the
	 * {@link #ROW_ID} the commands take the row by, with the label of its object; in
	 * {@link ProjectionMode#KEY} the business key of its object, or its {@link #ROW_ID} if the
	 * object has none. A group header stands for no object: it is projected with its
	 * {@link #ROW_ID} in {@link ProjectionMode#AGENT} and with its cells only in
	 * {@link ProjectionMode#KEY}.
	 * </p>
	 *
	 * <p>
	 * The projection holds at most {@link #MAX_PROJECTED_ROWS} rows; {@link #TOTAL_ROW_COUNT}, part
	 * of the projected state, tells how many rows the table displays, so an agent knows of the rows beyond them, which
	 * {@link #CMD_SCROLL} brings into the viewport.
	 * </p>
	 */
	@Override
	public Map<String, Object> scriptingScalarState(ProjectionMode mode) {
		Map<String, Object> result = super.scriptingScalarState(mode);
		result.put(ROWS, scriptingRows(mode));
		return result;
	}

	/**
	 * The rows of the headless projection: the rows of the viewport, at most
	 * {@link #MAX_PROJECTED_ROWS}.
	 */
	private List<Row<R>> projectedRows() {
		int total = _view.rowCount();
		int start = Math.max(0, Math.min(_viewportStart, total));
		int count = _viewportCount > 0 ? _viewportCount : MAX_PROJECTED_ROWS;
		int end = Math.min(total, start + Math.min(count, MAX_PROJECTED_ROWS));
		if (start >= end) {
			return List.of();
		}
		return _view.rows(start, end);
	}

	/**
	 * The children of the table without the controls of its cells, which are the controls of its
	 * {@link #scriptingItems() items}.
	 */
	@Override
	public List<ReactControl> scriptingChildren() {
		List<ReactControl> children = super.scriptingChildren();
		if (_cellCache.isEmpty()) {
			return children;
		}
		Set<ReactControl> cells = Collections.newSetFromMap(new IdentityHashMap<>());
		for (RowCells rowCells : _cellCache.values()) {
			cells.addAll(rowCells.controls().values());
		}
		List<ReactControl> result = new ArrayList<>(children.size());
		for (ReactControl child : children) {
			if (!cells.contains(child)) {
				result.add(child);
			}
		}
		return result;
	}

	/**
	 * The {@link #projectedRows() projected rows} with the controls of their cells, as items of
	 * the role {@link #ITEM_ROW}.
	 *
	 * <p>
	 * The {@link #ROW_CELLS cells} of a row in the projected {@link #ROWS} carry the text of each
	 * cell, so the projection shows a cell control only where the user can operate it - an editable
	 * field, a button or a link -, addressed under the row by its {@link #ROW_ID}, e.g.
	 * {@code tableView/row[v12]/button[Open]}.
	 * </p>
	 */
	@Override
	public List<ScriptingItem> scriptingItems() {
		if (_cellCache.isEmpty()) {
			return List.of();
		}
		List<ScriptingItem> result = new ArrayList<>();
		for (Row<R> row : projectedRows()) {
			RowCells cells = _cellCache.get(row.key());
			if (cells == null) {
				continue;
			}
			Object object = row.kind() == RowKind.DATA ? row.data() : null;
			result.add(new ScriptingItem(ITEM_ROW, rowId(row), object, List.copyOf(cells.controls().values())));
		}
		return result;
	}

	private List<Map<String, Object>> scriptingRows(ProjectionMode mode) {
		List<Map<String, Object>> out = new ArrayList<>();
		for (Row<R> row : projectedRows()) {
			Map<String, Object> rowState = new LinkedHashMap<>();
			if (row.kind() == RowKind.DATA) {
				ScriptingModelKey.putIdentity(rowState, mode, objectIdentities(), null, row.data(), ROW_ID,
					rowId(row));
			} else if (mode.projectsIds(objectIdentities())) {
				rowState.put(ROW_ID, rowId(row));
			}
			rowState.put(ROW_SELECTED, Boolean.valueOf(_selectedKeys.contains(row.key())));
			if (isLocked(row)) {
				rowState.put(ROW_LOCKED, Boolean.TRUE);
			}
			if (treeMode()) {
				rowState.put(ROW_DEPTH, Integer.valueOf(row.depth()));
				rowState.put(TREE_EXPANDABLE, Boolean.valueOf(row.expandable()));
				if (row.expandable()) {
					rowState.put(TREE_EXPANDED, Boolean.valueOf(row.expanded()));
				}
			}
			boolean groupHeader = row.kind() == RowKind.GROUP_HEADER;
			if (groupHeader) {
				rowState.put(ROW_GROUP_COUNT, Integer.valueOf(row.group().size()));
			}
			Map<String, Object> cells = new LinkedHashMap<>();
			for (ColumnView column : _view.columns()) {
				String text = cellText(row, column.name());
				if (groupHeader && cells.isEmpty() && text.isEmpty()) {
					// The header shows the value of its group in the first column, also where the
					// column displays the value by a control.
					text = _view.groupText(row.group());
				}
				cells.put(column.name(), text);
			}
			rowState.put(ROW_CELLS, cells);
			out.add(rowState);
		}
		return out;
	}

	/**
	 * The text the given cell shows, for the headless projection.
	 *
	 * <p>
	 * A cell whose content carries no text of its own - a control the column builds for the value,
	 * see {@link CellControlFactory} - is projected by the {@link Column#searchText(Object) text the
	 * column derives for the row}, the text the user sees in the cell.
	 * </p>
	 */
	private String cellText(Row<R> row, String columnName) {
		String text = contentText(_view.cell(row, columnName));
		if (text != null) {
			return text;
		}
		if (row.kind() == RowKind.DATA) {
			Column<R, ?> column = _view.column(columnName);
			String derived = column == null ? null : column.searchText(row.data());
			if (derived != null) {
				return derived;
			}
		}
		return "";
	}

	/**
	 * The text the given cell content carries itself, {@code null} if it carries none.
	 */
	private static String contentText(CellContent content) {
		if (content instanceof CellContent.Text text) {
			return text.text();
		}
		if (content instanceof CellContent.Labeled labeled) {
			return labeled.text();
		}
		if (content instanceof CellContent.Placeholder placeholder) {
			return placeholder.text();
		}
		if (content instanceof CellContent.Editable editable) {
			Object value = editable.field().getValue();
			return value == null ? "" : String.valueOf(value);
		}
		if (content instanceof CellContent.Raw raw) {
			Object payload = raw.payload();
			if (payload instanceof String || payload instanceof Number || payload instanceof Boolean) {
				return String.valueOf(payload);
			}
		}
		return null;
	}

	/**
	 * The names of the columns whose cells of the given row offer to transfer their value, see
	 * {@link #ROW_TRANSFER_CELLS}; empty while the table has no value transfer handler.
	 */
	private List<String> transferCells(Row<R> row) {
		ValueTransferHandler<R> handler = _valueTransferHandler;
		if (handler == null || row.kind() != RowKind.DATA) {
			return List.of();
		}
		List<String> result = new ArrayList<>();
		for (ColumnView column : _view.columns()) {
			if (handler.offersTransfer(row.data(), column.name())) {
				result.add(column.name());
			}
		}
		return result;
	}

	private RowCells createCells(Row<R> row, boolean locked) {
		Map<String, ReactControl> controls = new LinkedHashMap<>();
		Map<String, String> tooltips = new LinkedHashMap<>();
		for (ColumnView column : _view.columns()) {
			createCell(row, locked, column.name(), null, controls, tooltips);
		}
		return new RowCells(controls, tooltips, cellCssClasses(row), cellRoles(row), locked);
	}

	/**
	 * Takes the cells built before the rows or their objects changed up to the given rows: a cell its
	 * column {@link TableView#updateCell(Row, String, Object) updates} stays, every other one is
	 * outdated and taken up with the push of the rows, see {@link #rebuildCells(Map)}. The cells of
	 * the columns no longer displayed are disposed.
	 */
	private void updateCells(List<Row<R>> rows) {
		Set<String> displayed = new HashSet<>();
		for (ColumnView column : _view.columns()) {
			displayed.add(column.name());
		}
		for (Row<R> row : rows) {
			RowCells cells = _cellCache.get(row.key());
			if (cells == null) {
				continue;
			}
			Map<String, ReactControl> remaining = new LinkedHashMap<>();
			Map<String, String> tooltips = new LinkedHashMap<>();
			Set<String> stale = new HashSet<>(displayed);
			cells.controls().forEach((column, control) -> {
				if (!displayed.contains(column)) {
					return;
				}
				remaining.put(column, control);
				if (_view.updateCell(row, column, control)) {
					stale.remove(column);
					putTooltip(tooltips, column, _view.cell(row, column));
				}
			});
			// Only now, so that a column failing to update its cell leaves the cells of the row complete.
			_cellCache.put(row.key(), new RowCells(remaining, tooltips, Map.of(), Map.of(), cells.locked()));
			_staleCells.put(row.key(), stale);
			cells.controls().forEach((column, control) -> {
				if (!remaining.containsKey(column)) {
					control.cleanupTree();
				}
			});
		}
	}

	/**
	 * The given cells of a row with those in the given columns brought up to date: a cell whose
	 * control its content {@link CellControlFactory#update(ReactControl) updates} keeps it, every
	 * other one is built again and its former control, if any, disposed.
	 *
	 * @param locked
	 *        See {@link #isLocked(Row)}.
	 */
	private RowCells rebuildCells(Row<R> row, boolean locked, RowCells cells, Set<String> columns) {
		Map<String, ReactControl> controls = new LinkedHashMap<>();
		Map<String, String> tooltips = new LinkedHashMap<>(cells.tooltips());
		for (ColumnView columnView : _view.columns()) {
			String column = columnView.name();
			ReactControl control = cells.controls().get(column);
			if (columns.contains(column)) {
				createCell(row, locked, column, control, controls, tooltips);
			} else if (control != null) {
				controls.put(column, control);
			}
		}
		return new RowCells(controls, tooltips, cellCssClasses(row), cellRoles(row), locked);
	}

	/**
	 * Builds the cell of the given row in the given column, and enters it in the given maps of the
	 * controls and the tooltips by column name.
	 *
	 * @param locked
	 *        See {@link #isLocked(Row)}.
	 * @param former
	 *        The control the cell has displayed so far, {@code null} for none. It stays if the content
	 *        of the cell {@link CellControlFactory#update(ReactControl) updates} it, and is disposed
	 *        otherwise.
	 */
	private void createCell(Row<R> row, boolean locked, String column, ReactControl former,
			Map<String, ReactControl> controls, Map<String, String> tooltips) {
		CellContent content =
			locked && _activationColumns.contains(column) ? CellContent.EMPTY : _view.cell(row, column);
		if (former != null && content instanceof CellContent.Raw raw
			&& raw.payload() instanceof CellControlFactory factory && factory.update(former)) {
			controls.put(column, former);
		} else {
			if (former != null) {
				former.cleanupTree();
			}
			String typeClass = row.kind() == RowKind.GROUP_HEADER ? GROUP_HEADER_TYPE_CLASS : null;
			controls.put(column, CellContentReactAdapter.toControl(getReactContext(), content, typeClass));
		}
		putTooltip(tooltips, column, content);
	}

	/**
	 * Enters the tooltip of a cell of the given column with the given content in the given map, if it
	 * has one.
	 */
	private static void putTooltip(Map<String, String> tooltips, String column, CellContent content) {
		String tooltip = content.tooltip();
		if (StringServices.isEmpty(tooltip)) {
			tooltips.remove(column);
		} else {
			tooltips.put(column, tooltip);
		}
	}

	/**
	 * The external name of the {@link TableView#cellColor(Row, String) color role} of each cell of
	 * the given row that has one, by column name.
	 */
	private Map<String, String> cellRoles(Row<R> row) {
		Map<String, String> roles = new LinkedHashMap<>();
		for (ColumnView column : _view.columns()) {
			ValueColor color = _view.cellColor(row, column.name());
			if (color != null) {
				roles.put(column.name(), color.getExternalName());
			}
		}
		return roles;
	}

	/**
	 * The {@link TableView#cellCssClass(Row, String) CSS class} of each cell of the given row that
	 * has one, by column name.
	 */
	private Map<String, String> cellCssClasses(Row<R> row) {
		Map<String, String> cssClasses = new LinkedHashMap<>();
		for (ColumnView column : _view.columns()) {
			String cssClass = _view.cellCssClass(row, column.name());
			if (!StringServices.isEmpty(cssClass)) {
				cssClasses.put(column.name(), cssClass);
			}
		}
		return cssClasses;
	}

	/**
	 * What is rendered in the cells of one row: the cell controls, for the cells that say more than
	 * they display their tooltips, and for the cells that are marked their CSS classes and color
	 * roles.
	 *
	 * <p>
	 * All are built once per row, so the row is rendered once however often its state is pushed.
	 * They are built again when the row's cells are invalidated - by
	 * {@link #invalidateRowCells(Collection)}, {@link #refreshData()} unless their column
	 * {@link Column#updateCell(Object, Object) updates} them, or the row leaving the
	 * buffered window; single cells of the row by {@link #rebuildCells(Map)}. A cell whose content
	 * {@link CellControlFactory#update(ReactControl) updates} its control keeps it. The CSS classes and
	 * the color roles alone are computed again by {@link #refreshCellStyling(Collection)}. The
	 * {@link TableView#rowCssClass(Row) row class} and the {@link TableView#rowColor(Row) row
	 * color}, in contrast, are evaluated with every push.
	 * </p>
	 *
	 * @param controls
	 *        The cell control of each column, by column name.
	 * @param tooltips
	 *        The {@link CellContent#tooltip() tooltip} of a cell that has one, by column name;
	 *        empty when no cell of the row has one.
	 * @param cssClasses
	 *        The {@link TableView#cellCssClass(Row, String) CSS class} of a cell that has one, by
	 *        column name; empty when no cell of the row has one.
	 * @param roles
	 *        The external name of the {@link TableView#cellColor(Row, String) color role} of a
	 *        cell that has one, by column name; empty when no cell of the row has one.
	 * @param locked
	 *        Whether the row was {@link #isLocked(Row) locked} when its cells in the
	 *        {@link #setActivationColumns(Collection) activation columns} were built.
	 */
	private record RowCells(Map<String, ReactControl> controls, Map<String, String> tooltips,
			Map<String, String> cssClasses, Map<String, String> roles, boolean locked) {

		/** These cells with the given CSS classes and color roles in place of their own. */
		RowCells withStyling(Map<String, String> newCssClasses, Map<String, String> newRoles) {
			return new RowCells(controls(), tooltips(), newCssClasses, newRoles, locked());
		}

		/** Disposes the cell controls. */
		void dispose() {
			controls().values().forEach(ReactControl::cleanupTree);
		}

	}

	/**
	 * Also disposes the cells built for rows outside the current viewport: only the rendered rows are
	 * part of the state, the others are only reachable through the cache.
	 */
	@Override
	protected void cleanupChildren() {
		super.cleanupChildren();
		for (RowCells cells : _cellCache.values()) {
			cells.dispose();
		}
		_cellCache.clear();
	}

	// -- Filter dialog --

	/**
	 * Opens the filter dialog for a column.
	 *
	 * <p>
	 * The dialog is composed entirely from standard React controls: the body of the column's
	 * {@link ColumnFilterDialog} - the switch between the kinds of filter of the column and the
	 * fields of the active kind -, inset by a {@link ReactInsetControl} and wrapped in a
	 * {@link ReactWindowControl} with reset / cancel / apply {@link MessageButtons}, and shown through
	 * the {@link DialogManager}. The inputs of values and the displays of options depending on the
	 * type of the column come from the {@link #setFilterFieldFactory(FilterFieldFactory) filter field
	 * factory}.
	 * </p>
	 */
	@ReactCommandHandler(CMD_OPEN_FILTER)
	void handleOpenFilter(OpenFilterArguments args) {
		String column = args.getColumn();
		List<? extends ColumnFilter<?>> filters = _view.columnFilters(column);
		if (filters.isEmpty()) {
			return;
		}
		ReactContext context = getReactContext();
		DialogManager dialogs = context.getDialogManager();
		if (dialogs == null) {
			return;
		}
		Resources resources = Resources.getInstance();

		// A view-registered custom filter UI (e.g. a model-form, script-evaluated filter) builds its
		// own dialog body; otherwise the built-in editor pipeline derives one from the filter input.
		ReactControl body;
		Supplier<FilterState> readState;
		ColumnFilterUI customUI = _filterUIs.get(column);
		if (customUI != null) {
			body = customUI.buildForm(context);
			readState = customUI::read;
		} else {
			// Facet counts are value-based, so only meaningful for filters that opt in (e.g. options);
			// a predicate-based options filter (regexp) declines them to avoid misleading "(0)" labels.
			ColumnFilterEditor editor = FilterEditors.create(filters, _view.state().getFilters().get(column),
				kind -> countsMatches(filters, kind) ? _view.columnMatchCounts(column, kind) : MatchCounts.NONE);
			ColumnFilterDialog dialog = new ColumnFilterDialog(context, column, editor, _filterFieldFactory);
			body = dialog.body();
			readState = dialog::read;
		}

		ResKey customTitle = customUI != null ? customUI.title() : null;
		ResKey title = customTitle != null ? customTitle : I18NConstants.JS_TABLE_FILTER;
		ReactWindowControl window = new ReactWindowControl(context,
			resources.getString(title), DisplayDimension.px(380),
			() -> dialogs.closeTopDialog(DialogResult.cancelled()));
		// The window body is flush; the filter form keeps the page inset from its border.
		window.setChild(new ReactInsetControl(context, body));
		// Apply is the dialog's default action: primary-styled and Enter-bound, matching the legacy
		// filter popup (Enter applies from anywhere in the form).
		ReactButtonControl applyButton = MessageButtons.ok(context, ctx -> {
			FilterState state = readState.get();
			changeFilter(() -> {
				_view.filter(column, state);
				dialogs.closeTopDialog(DialogResult.ok(null));
			});
		});
		applyButton.markAsDefault();
		window.setActions(List.of(
			new ReactButtonControl(context, resources.getString(I18NConstants.JS_TABLE_CLEAR), ctx -> {
				changeFilter(() -> {
					_view.filter(column, null);
					dialogs.closeTopDialog(DialogResult.ok(null));
				});
			}),
			MessageButtons.cancel(context, ctx -> {
				dialogs.closeTopDialog(DialogResult.cancelled());
			}),
			applyButton));
		// A backdrop click dismisses the dialog, discarding edits just like Cancel / Escape.
		dialogs.openDialog(true, window, result -> {
			// Reset / Apply already acted; Cancel discards.
		});
	}

	/**
	 * Closes the page of the column selection when the table leaves the display: displayed again,
	 * the table shows no page nobody opened, and the content is released with it.
	 */
	@Override
	protected void onDetach() {
		super.onDetach();
		if (columnSelection() != null) {
			showColumnSelection(null);
		}
	}

	/**
	 * Whether the filter of the given kind among the given ones wants facet counts.
	 */
	private static boolean countsMatches(List<? extends ColumnFilter<?>> filters, String kind) {
		for (ColumnFilter<?> filter : filters) {
			if (filter.kind().equals(kind)) {
				return filter.countsMatches();
			}
		}
		return false;
	}

	// -- Column selection --

	/**
	 * Opens the column selection: which columns the table displays, in which order, which of them
	 * it freezes, and which columns the rows are grouped by.
	 *
	 * <p>
	 * The selection is the first page "Columns" of the view popover. It is held in the state, as a
	 * child of the table, while the popover is open - also while it shows its second page, the view
	 * -, and every gesture in it changes the table at once - the selection tells
	 * {@link #applyColumns(List, List, List)} the arrangement it now has -, so there is nothing to
	 * confirm and nothing to cancel.
	 * </p>
	 */
	@ReactCommandHandler(CMD_OPEN_COLUMNS)
	void handleOpenColumns() {
		if (!_columnSelect) {
			return;
		}
		ReactColumnSelectControl selection =
			new ReactColumnSelectControl(getReactContext(), _view.columnOptions(), lockedColumnNames(),
				getGroupedColumns(), !_treeMode);
		selection.setOnChange(
			() -> applyColumns(selection.visibleColumns(), selection.lockedColumns(), selection.groupedColumns()));
		showColumnSelection(selection);
	}

	/**
	 * Releases the column selection when the view popover closes. The table stays as it is: every
	 * change has taken effect already.
	 */
	@ReactCommandHandler(CMD_CLOSE_COLUMNS)
	void handleCloseColumns() {
		showColumnSelection(null);
	}

	/**
	 * Shows the given column selection, or none, and disposes the one shown before.
	 *
	 * <p>
	 * Replacing the state only forgets the previous selection; disposing it is the job of whoever
	 * replaces it.
	 * </p>
	 */
	private void showColumnSelection(ReactColumnSelectControl selection) {
		ReactColumnSelectControl previous = columnSelection();
		putState(COLUMN_SELECTION, selection);
		if (previous != null) {
			previous.cleanupTree();
		}
	}

	/** The column selection of the open view popover, {@code null} while it is not open. */
	private ReactColumnSelectControl columnSelection() {
		return getState(COLUMN_SELECTION) instanceof ReactColumnSelectControl selection ? selection : null;
	}

	/**
	 * Applies a new set of displayed columns, the columns to freeze and the grouping, and re-renders.
	 *
	 * @param columns
	 *        The columns to display, in display order.
	 * @param lockedColumns
	 *        The displayed columns to freeze; the table freezes up to the last of them in the new order.
	 * @param groupedColumns
	 *        The columns to group the rows by, displayed or not, outermost group level first; empty for
	 *        none.
	 */
	protected void applyColumns(List<String> columns, List<String> lockedColumns, List<String> groupedColumns) {
		GroupSpec grouping = new GroupSpec(groupedColumns);
		rearrange(() -> {
			_view.setColumnOrder(columns);
			_view.setFrozenColumnCount(frozenPrefixOf(lockedColumns));
			// A grouping by an absent column is not offered to the user, so leaving the grouping as
			// the dialog opened with keeps it.
			if (!grouping.columns().equals(effectiveGrouping())) {
				_view.group(grouping);
			}
		});
	}

	/**
	 * Lets the columns with the given names not exist for the table, and re-renders.
	 *
	 * <p>
	 * The columns, the frozen columns and the rows reach the client in one update, see
	 * {@link TableView#setAbsentColumns(Set)} for what an absent column means for the table. Nothing
	 * is persisted.
	 * </p>
	 *
	 * @param columns
	 *        The names of the absent columns, replacing the ones set before. An empty set lets all
	 *        columns exist.
	 */
	public void setAbsentColumns(Set<String> columns) {
		if (columns.equals(_view.absentColumns())) {
			return;
		}
		_rowCheck.run();
		rearrange(() -> _view.setAbsentColumns(columns));
	}

	/**
	 * Performs a change of the table's arrangement - its columns, its frozen columns, its sort, its
	 * grouping - and re-renders: the cell controls of the buffered rows belong to the previous
	 * arrangement, so they are rebuilt for the new one.
	 *
	 * <p>
	 * Columns, frozen count and rows must reach the client as one patch: a client that already knows a newly shown
	 * column but still holds the rows of the previous column set would render a cell that has no control yet.
	 * </p>
	 *
	 * <p>
	 * A change of the grouping that takes effect rearranges the rows, it does not replace them: the
	 * selected rows are the same objects under the same keys, at other positions, and stay selected
	 * also when they are not displayed.
	 * </p>
	 *
	 * @param change
	 *        The change, performed through the {@link TableView}.
	 */
	private void rearrange(Runnable change) {
		List<String> grouping = effectiveGrouping();
		List<Object> formerKeys = keysToFollow();
		Object update = beginUpdate();
		try {
			change.run();
			followRows(0, formerKeys);
			if (!effectiveGrouping().equals(grouping)) {
				pushGrouping();
				pushSelection(false);
			}
			rebuildAfterRowChange();
		} finally {
			commitUpdate(update);
		}
	}

	/**
	 * The number of leading displayed columns up to and including the last of the given ones.
	 */
	private int frozenPrefixOf(List<String> lockedColumns) {
		int result = 0;
		List<ColumnView> displayed = _view.columns();
		for (int n = 0; n < displayed.size(); n++) {
			if (lockedColumns.contains(displayed.get(n).name())) {
				result = n + 1;
			}
		}
		return result;
	}

	/**
	 * The names of the columns the table freezes now - the locks the column selection opens with.
	 */
	protected Set<String> lockedColumnNames() {
		Set<String> result = new HashSet<>();
		List<ColumnView> displayed = _view.columns();
		for (int n = 0; n < Math.min(_view.frozenColumnCount(), displayed.size()); n++) {
			result.add(displayed.get(n).name());
		}
		return result;
	}

	/**
	 * Rebuilds the row count and viewport after the backing data changed externally (e.g. an
	 * object was created or deleted and the row source was refreshed).
	 *
	 * <p>
	 * A selected key whose object is gone from the data is dropped from the selection. A selected
	 * row the table merely does not display - hidden by a filter, or inside a collapsed group or
	 * tree node - is still part of the data and stays selected (see
	 * {@link TableView#containedKeys(Collection)}). A selected row that is no longer
	 * {@link #setSelectable(Predicate) selectable} is dropped as well.
	 * </p>
	 *
	 * <p>
	 * The keyboard cursor stays on its row, wherever that row is now. When the row is gone, no row has
	 * the cursor, and the arrow keys continue at the gap: down at the row that moved up into it, up at
	 * the row before. Displayed again, the row has the cursor again, unless the user has moved on.
	 * </p>
	 *
	 * <p>
	 * The cells of the rows are built again, except for those whose column updates the control they
	 * are displayed with, see {@link Column#updateCell(Object, Object)}.
	 * </p>
	 */
	public void refreshData() {
		resetSelectionEvaluation();
		if (_selectedKeys.retainAll(selectableKeys(_selectedKeys))) {
			selectInView(_selectedKeys);
		}
		followRows(_bufferedStart, _bufferedKeys);
		commitSelection();
		rebuildAfterRowChange();
	}

	/** The {@link Place} of the row at the given index, {@link Place#NONE} when there is none. */
	private Place placeAt(int rowIndex) {
		Object key = keyAt(rowIndex);
		return key == null ? Place.NONE : new Place(rowIndex, key, -1, null);
	}

	/**
	 * Performs a change of the displayed rows - another order, filter or expansion - and re-renders
	 * them.
	 *
	 * <p>
	 * The cursor and the range anchor stay on their rows, see {@link #followRows(int, List)}. The
	 * viewport stays where it is.
	 * </p>
	 *
	 * @param change
	 *        The change, performed through the {@link TableView}.
	 */
	private void changeRows(Runnable change) {
		List<Object> formerKeys = keysToFollow();
		try {
			change.run();
		} finally {
			// Also where the change was refused: the rows in force replace what the client shows.
			followRows(0, formerKeys);
			rebuildAfterRowChange();
		}
	}

	/**
	 * The {@link Row#key() keys} of the displayed rows for {@link #followRows(int, List)}, empty when
	 * there is no row to follow.
	 */
	private List<Object> keysToFollow() {
		if (_cursor.key() == null && _anchor.key() == null) {
			return List.of();
		}
		List<Object> result = new ArrayList<>();
		for (Row<R> row : _view.rows(0, _view.rowCount())) {
			result.add(row.key());
		}
		return result;
	}

	/**
	 * Moves the cursor and the range anchor, the current and the accepted ones, to where their rows
	 * are after the displayed rows have changed.
	 *
	 * @param formerStart
	 *        The former index of the first of the former rows.
	 * @param formerKeys
	 *        The {@link Row#key() keys} of the rows displayed before the change, or of a part of them:
	 *        they tell which rows were beside one that is not displayed any more.
	 */
	private void followRows(int formerStart, List<Object> formerKeys) {
		if (isInPlace(_cursor) && isInPlace(_anchor) && isInPlace(_committedCursor) && isInPlace(_committedAnchor)) {
			return;
		}
		Map<Object, Integer> indexes = new HashMap<>();
		List<Row<R>> rows = _view.rows(0, _view.rowCount());
		for (int n = 0, cnt = rows.size(); n < cnt; n++) {
			indexes.put(rows.get(n).key(), Integer.valueOf(n));
		}
		_cursor = follow(_cursor, indexes, formerStart, formerKeys);
		_anchor = follow(_anchor, indexes, formerStart, formerKeys);
		_committedCursor = follow(_committedCursor, indexes, formerStart, formerKeys);
		_committedAnchor = follow(_committedAnchor, indexes, formerStart, formerKeys);
	}

	private boolean isInPlace(Place place) {
		return place.key() == null || (place.index() >= 0 && place.key().equals(keyAt(place.index())));
	}

	/**
	 * The given place in the present rows.
	 *
	 * @param indexes
	 *        The present row index by {@link Row#key() row key}.
	 * @see #followRows(int, List)
	 */
	private Place follow(Place place, Map<Object, Integer> indexes, int formerStart, List<Object> formerKeys) {
		if (place.key() == null) {
			return place;
		}
		Integer index = indexes.get(place.key());
		if (index != null) {
			return new Place(index.intValue(), place.key(), -1, null);
		}
		int gap;
		if (place.index() >= 0) {
			gap = gapAt(place.index(), indexes, formerStart, formerKeys);
		} else {
			Integer behind = indexes.get(place.gapKey());
			gap = behind != null ? behind.intValue() : gapAt(place.gap(), indexes, formerStart, formerKeys);
		}
		return new Place(-1, place.key(), gap, keyAt(gap));
	}

	/**
	 * The index of the row behind the gap at the given former index.
	 *
	 * @see #follow(Place, Map, int, List)
	 */
	private int gapAt(int formerIndex, Map<Object, Integer> indexes, int formerStart, List<Object> formerKeys) {
		int former = formerIndex - formerStart;
		if (former >= 0 && former <= formerKeys.size()) {
			for (int n = former; n < formerKeys.size(); n++) {
				Integer behind = indexes.get(formerKeys.get(n));
				if (behind != null) {
					return behind.intValue();
				}
			}
			for (int n = former - 1; n >= 0; n--) {
				Integer before = indexes.get(formerKeys.get(n));
				if (before != null) {
					return before.intValue() + 1;
				}
			}
		}
		return Math.min(formerIndex, _view.rowCount());
	}

	private void rebuildAfterRowChange() {
		_cellsOutdated = true;
		buildFullState();
	}

	// -- Commands --

	/**
	 * Handles a viewport scroll request.
	 *
	 * <p>
	 * The viewport is limited to {@link #MAX_VIEWPORT_ROWS} rows.
	 * </p>
	 */
	@ReactCommandHandler(CMD_SCROLL)
	void handleScroll(ScrollArguments args) {
		updateViewport(args.getStart(), args.getCount());
	}

	/**
	 * Handles a sort request (single click replaces, shift-click adds/toggles, the header menu
	 * removes a column from the sort).
	 */
	@ReactCommandHandler(CMD_SORT)
	void handleSort(SortArguments args) {
		String column = args.getColumn();
		if (SORT_MODE_REMOVE.equals(args.getMode())) {
			List<SortColumn> sort = new ArrayList<>(_view.state().getSort());
			sort.removeIf(sortColumn -> sortColumn.column().equals(column));
			changeRows(() -> _view.sort(sort.isEmpty() ? _view.defaultSort() : new SortSpec(sort)));
			return;
		}
		boolean ascending = !SORT_DESC.equals(args.getDirection());
		boolean add = SORT_MODE_ADD.equals(args.getMode());

		List<SortColumn> sort = new ArrayList<>(add ? _view.state().getSort() : List.of());
		boolean found = false;
		for (int n = 0; n < sort.size(); n++) {
			if (sort.get(n).column().equals(column)) {
				sort.set(n, new SortColumn(column, ascending));
				found = true;
				break;
			}
		}
		if (!found) {
			sort.add(new SortColumn(column, ascending));
		}
		changeRows(() -> _view.sort(new SortSpec(sort)));
	}

	/**
	 * Groups the rows by columns, or shows them ungrouped again.
	 *
	 * <p>
	 * The grouping is part of what the user personalizes about the table, so it is persisted under
	 * the table's identity exactly like the sort order is.
	 * </p>
	 *
	 * @param args
	 *        The {@link GroupArguments#getColumns() columns} to group by, empty for no grouping.
	 */
	@ReactCommandHandler(CMD_GROUP)
	void handleGroup(GroupArguments args) {
		setGroupedColumns(args.getColumns());
	}

	/**
	 * Groups the rows by the given columns, or shows them ungrouped when there are none.
	 *
	 * @param columns
	 *        The names of the columns to group by, outermost group level first.
	 */
	public void setGroupedColumns(List<String> columns) {
		GroupSpec grouping = new GroupSpec(columns);
		if (grouping.columns().equals(effectiveGrouping())) {
			return;
		}
		rearrange(() -> _view.group(grouping));
	}

	/**
	 * The index of the first displayed row that is selected, {@code -1} when none of the selected
	 * rows is displayed.
	 */
	private int firstSelectedRowIndex() {
		if (_selectedKeys.isEmpty()) {
			return -1;
		}
		List<Row<R>> rows = _view.rows(0, _view.rowCount());
		for (int n = 0; n < rows.size(); n++) {
			Row<R> row = rows.get(n);
			if (row.kind() == RowKind.DATA && _selectedKeys.contains(row.key())) {
				return n;
			}
		}
		return -1;
	}

	/**
	 * The names of the columns the rows are grouped by, outermost group level first, empty when they
	 * are not grouped.
	 *
	 * <p>
	 * A grouping by a column that is {@link TableView#absentColumns() absent} takes no effect, so
	 * the rows are grouped by the grouping columns that exist.
	 * </p>
	 */
	public List<String> getGroupedColumns() {
		return effectiveGrouping();
	}

	/**
	 * The columns the rows are grouped by: the ones of the grouping of the state that are not
	 * {@link TableView#absentColumns() absent}.
	 */
	private List<String> effectiveGrouping() {
		List<String> columns = _view.state().getGrouping().columns();
		Set<String> absent = _view.absentColumns();
		if (absent.isEmpty()) {
			return columns;
		}
		List<String> result = new ArrayList<>(columns.size());
		for (String column : columns) {
			if (!absent.contains(column)) {
				result.add(column);
			}
		}
		return result;
	}

	/**
	 * Whether the client renders the tree/group affordances: the indent of the first column and the
	 * expansion toggles. A grouped table needs them for its group headers, whatever it was built
	 * as.
	 */
	private boolean treeMode() {
		return _treeMode || isGrouped();
	}

	/**
	 * Whether the rows are grouped by at least one column.
	 */
	private boolean isGrouped() {
		return !effectiveGrouping().isEmpty();
	}

	private void pushGrouping() {
		putState(GROUPING, new ArrayList<>(effectiveGrouping()));
		putState(TREE_MODE, Boolean.valueOf(treeMode()));
		putState(DROP_TREE_ZONES, Boolean.valueOf(rowTree() != null));
	}

	/**
	 * The tree the rows form, {@code null} while they form none - a flat table, and a grouped one,
	 * whose group headers stand for no object.
	 */
	private RowHierarchy<R> rowTree() {
		return isGrouped() ? null : _view.hierarchy();
	}

	/**
	 * Handles a row selection (single / ctrl-toggle / shift-range).
	 *
	 * <p>
	 * An id of no displayed row selects nothing. A row that is not {@link #setSelectable(Predicate)
	 * selectable} takes the cursor, whichever key is held, and the selection stays as it is.
	 * </p>
	 */
	@ReactCommandHandler(CMD_SELECT)
	void handleSelect(SelectRowArguments args) {
		int rowIndex = rowIndexOfId(args.getRowId());
		if (rowIndex < 0) {
			return;
		}
		boolean ctrlKey = args.isCtrlKey();
		boolean shiftKey = args.isShiftKey();
		Row<R> clicked = rowAt(rowIndex);
		if (clicked != null && clicked.kind() != RowKind.DATA) {
			// A group header stands for no object: the gesture that would select it collapses or
			// expands the group instead, and the selection stays what it was.
			_cursor = placeAt(rowIndex);
			commitSelection();
			toggleExpansion(clicked);
			return;
		}
		if (clicked != null && isLocked(clicked)) {
			_cursor = placeAt(rowIndex);
			commitSelection();
			return;
		}
		Set<Object> selection = clickSelection(rowIndex, ctrlKey, shiftKey);
		_cursor = placeAt(rowIndex);
		if (multiSelection() && !(shiftKey && _anchor.index() >= 0)) {
			_anchor = _cursor;
		}
		_selectedKeys.clear();
		_selectedKeys.addAll(selection);

		pushSelection(true);
	}

	/**
	 * The {@link Row#key() keys} of the rows a click on the selectable row at the given index
	 * selects, without changing the selection.
	 *
	 * <p>
	 * In {@link SelectionMode#MULTI}, a click with {@code Shift} adds the rows from the range
	 * anchor up to the clicked one, a click with {@code Ctrl} toggles the clicked row, and a plain
	 * click selects the clicked row only. In {@link SelectionMode#SINGLE}, a click selects the
	 * clicked row, and a click with {@code Ctrl} on the selected row clears the selection.
	 * </p>
	 */
	private Set<Object> clickSelection(int rowIndex, boolean ctrlKey, boolean shiftKey) {
		Object key = keyAt(rowIndex);
		Set<Object> result = new LinkedHashSet<>();
		if (multiSelection()) {
			if (shiftKey && _anchor.index() >= 0) {
				result.addAll(_selectedKeys);
				int from = Math.min(_anchor.index(), rowIndex);
				int to = Math.max(_anchor.index(), rowIndex);
				for (Row<R> row : _view.rows(from, to + 1)) {
					if (isSelectable(row)) {
						result.add(row.key());
					}
				}
			} else if (ctrlKey) {
				result.addAll(_selectedKeys);
				if (!result.remove(key)) {
					result.add(key);
				}
			} else {
				result.add(key);
			}
		} else {
			if (!(ctrlKey && _selectedKeys.contains(key))) {
				result.add(key);
			}
		}
		return result;
	}

	/**
	 * Activates a row: the row becomes the selection, and what
	 * {@link #setActivationHandler(ActivationHandler)} registered runs with the row's business
	 * object.
	 *
	 * <p>
	 * This is what a double-click on the row and {@code Enter} on the cursor row send. An id of no
	 * displayed row activates nothing, and neither does a row that is not
	 * {@link #setSelectable(Predicate) selectable}.
	 * </p>
	 */
	@ReactCommandHandler(CMD_ACTIVATE)
	void handleActivate(ActivateRowArguments args) {
		activateRow(rowIndexOfId(args.getRowId()));
	}

	/**
	 * Tells the enclosing context menu, which is opened by a request of its own, the row it is opened
	 * on. The selection stays what it is. An id of no displayed data row names nothing.
	 */
	@ReactCommandHandler(CMD_CONTEXT_MENU)
	void handleContextMenu(RowContextMenuArguments args) {
		Row<R> row = rowAt(rowIndexOfId(args.getRowId()));
		if (row == null || row.kind() != RowKind.DATA) {
			return;
		}
		_contextMenuSupport.report(row.key(), row.data());
	}

	/**
	 * Saves a row the user pressed {@code Enter} in an editor of, see
	 * {@link #setRowEditHandler(RowEditHandler)}. An id of no displayed data row saves nothing.
	 */
	@ReactCommandHandler(CMD_COMMIT_ROW)
	void handleCommitRow(CommitRowArguments args) {
		RowEditHandler<R> handler = _rowEditHandler;
		Row<R> row = rowAt(rowIndexOfId(args.getRowId()));
		if (handler == null || row == null || row.kind() != RowKind.DATA) {
			return;
		}
		handler.commitRow(row.data(), args.getColumn());
	}

	/**
	 * Discards the changes of a row the user pressed {@code Escape} in an editor of, see
	 * {@link #setRowEditHandler(RowEditHandler)}. An id of no displayed data row discards nothing.
	 */
	@ReactCommandHandler(CMD_DISCARD_ROW)
	void handleDiscardRow(DiscardRowArguments args) {
		RowEditHandler<R> handler = _rowEditHandler;
		Row<R> row = rowAt(rowIndexOfId(args.getRowId()));
		if (handler == null || row == null || row.kind() != RowKind.DATA) {
			return;
		}
		handler.discardRow(row.data(), args.getColumn());
	}

	/**
	 * Transfers the value of a cell the user asked for, see
	 * {@link #setValueTransferHandler(ValueTransferHandler)}. An id of no displayed data row
	 * transfers nothing.
	 */
	@ReactCommandHandler(CMD_TRANSFER_VALUE)
	void handleTransferValue(TransferValueArguments args) {
		ValueTransferHandler<R> handler = _valueTransferHandler;
		Row<R> row = rowAt(rowIndexOfId(args.getRowId()));
		if (handler == null || row == null || row.kind() != RowKind.DATA) {
			return;
		}
		handler.transferValue(row.data(), args.getColumn());
	}

	/**
	 * Activates the row displaying the given business object, as a double-click on that row does:
	 * the row becomes the sole selection, then what {@link #setActivationHandler(ActivationHandler)}
	 * registered runs with the object.
	 *
	 * <p>
	 * This is the entry for a control acting on behalf of a row - a button the row carries, say -
	 * so that whatever reads the table's selection while the activation runs sees that row. An
	 * object the table currently displays in no row activates nothing, and neither does the object
	 * of a row that is not {@link #setSelectable(Predicate) selectable}.
	 * </p>
	 *
	 * @param row
	 *        The business object of the row to activate.
	 * @throws ChannelVetoException
	 *         If selecting the row asks about unsaved changes; the row is activated by the
	 *         {@link ChannelVetoException#getContinuation() continuation}.
	 * @throws TopLogicException
	 *         The failure of the {@link ActivationHandler}.
	 */
	public void activate(R row) {
		if (row == null) {
			return;
		}
		activateRow(rowIndexOfData(row));
	}

	/**
	 * Activates the row at the given index.
	 *
	 * <p>
	 * Where the selection of the row asks about unsaved changes, the row is activated as a whole
	 * once they are saved or discarded, wherever it is displayed then.
	 * </p>
	 */
	private void activateRow(int rowIndex) {
		Row<R> row = rowAt(rowIndex);
		if (row == null) {
			return;
		}
		if (row.kind() != RowKind.DATA) {
			// A group header has nothing to open: activating it collapses or expands the group.
			_cursor = placeAt(rowIndex);
			commitSelection();
			toggleExpansion(row);
			return;
		}
		if (isLocked(row)) {
			return;
		}
		try {
			selectOnly(rowIndex);
		} catch (ChannelVetoException ex) {
			Object key = row.key();
			throw ex.withContinuation(() -> activateRow(rowIndexOfKey(key)));
		}
		ActivationHandler<R> handler = _activationHandler;
		if (handler == null) {
			return;
		}
		handler.rowActivated(row.data());
	}

	/**
	 * Makes the row at the given index the sole selection, the cursor and the range anchor, and
	 * pushes the change to the client.
	 */
	private void selectOnly(int rowIndex) {
		Row<R> row = rowAt(rowIndex);
		if (row == null || row.kind() != RowKind.DATA) {
			return;
		}
		Object key = row.key();
		_selectedKeys.clear();
		_selectedKeys.add(key);
		_cursor = placeAt(rowIndex);
		_anchor = _cursor;
		pushSelection(true);
	}

	/**
	 * Collapses an expanded row and expands a collapsed one, and re-renders what that changed.
	 */
	private void toggleExpansion(Row<R> row) {
		if (!row.expandable()) {
			return;
		}
		changeRows(() -> _view.setExpanded(row.key(), !row.expanded()));
	}

	/**
	 * The index of the row whose business object is the given one, or {@code -1} when no row
	 * displays it. Of several rows displaying the object, the selected one is preferred.
	 */
	private int rowIndexOfData(Object target) {
		List<Row<R>> rows = _view.rows(0, _view.rowCount());
		int result = -1;
		for (int i = 0; i < rows.size(); i++) {
			if (target.equals(rows.get(i).data())) {
				if (_selectedKeys.contains(rows.get(i).key())) {
					return i;
				}
				if (result < 0) {
					result = i;
				}
			}
		}
		return result;
	}

	/**
	 * The table's purely view-affecting commands (viewport scrolling, column geometry) are not user
	 * intent and must not clutter a recording — added to the {@link #nonRecordableCommands() chrome
	 * default}.
	 */
	@Override
	public Set<String> nonRecordableCommands() {
		Set<String> result = new LinkedHashSet<>(super.nonRecordableCommands());
		result.add(CMD_SCROLL);
		result.add(CMD_COLUMN_RESIZE);
		result.add(ReactColumnSelectControl.CMD_COLUMN_MOVE);
		result.add(CMD_SET_FROZEN_COLUMN_COUNT);
		return result;
	}

	/**
	 * Handles keyboard row navigation (arrow keys, Home/End, PageUp/PageDown) with a unified
	 * cursor/lead model.
	 *
	 * <p>
	 * Arguments: {@link MoveSelectionArguments#getDirection()} ({@link #DIR_UP}, {@link #DIR_DOWN},
	 * {@link #DIR_HOME}, {@link #DIR_END}, {@link #DIR_PAGE_UP}, {@link #DIR_PAGE_DOWN});
	 * {@link MoveSelectionArguments#isExtend()} (Shift: extend the range from the anchor);
	 * {@link MoveSelectionArguments#isMove()} (move the cursor without changing the
	 * selection, which asks no selection listener: Ctrl in a multiple selection, and every key where choosing a
	 * row replaces the table by what the row shows). The target index is resolved against the full row list, so it is correct
	 * even when the target row is outside the rendered window; the window is then scrolled to include
	 * it.
	 * </p>
	 */
	@ReactCommandHandler(CMD_MOVE_SELECTION)
	void handleMoveSelection(MoveSelectionArguments args) {
		KeyboardMove move = keyboardMove(args.getDirection(), args.isExtend(), args.isMove());
		if (move == null) {
			return;
		}
		_cursor = placeAt(move.cursor());
		if (move.anchor() != _anchor.index()) {
			_anchor = placeAt(move.anchor());
		}
		if (args.isMove()) {
			commitSelection();
		} else {
			_selectedKeys.clear();
			_selectedKeys.addAll(move.selection());
			pushSelection(true);
		}
		scrollIntoView(move.cursor());
	}

	/**
	 * The place of a row the user is at: where it is displayed, or the gap it has left while it is not
	 * displayed - because it was deleted, a filter hides it, or its group or parent is collapsed.
	 *
	 * @param index
	 *        The index of the row, {@code -1} while it is not displayed.
	 * @param key
	 *        The {@link Row#key() key} of the row, {@code null} for no row.
	 * @param gap
	 *        While the row is not displayed, the index of the row behind the gap, the number of rows for
	 *        a gap at the end; {@code -1} otherwise.
	 * @param gapKey
	 *        The {@link Row#key() key} of the row behind the gap, {@code null} if there is none.
	 */
	private record Place(int index, Object key, int gap, Object gapKey) {

		/** No row. */
		static final Place NONE = new Place(-1, null, -1, null);

	}

	/**
	 * The outcome of a keyboard navigation step: where the cursor and the range anchor go, and which
	 * rows are selected afterwards.
	 *
	 * @param cursor
	 *        The row index of the keyboard cursor.
	 * @param anchor
	 *        The row index the next range extension starts from.
	 * @param selection
	 *        The {@link Row#key() keys} of the selected rows.
	 */
	private record KeyboardMove(int cursor, int anchor, Set<Object> selection) {
		// Pure data.
	}

	/**
	 * What a {@link #CMD_MOVE_SELECTION} with the given arguments does, without doing it;
	 * {@code null} when it does nothing - the table has no rows, or the direction is unknown.
	 *
	 * @see MoveSelectionArguments
	 */
	private KeyboardMove keyboardMove(String direction, boolean extend, boolean move) {
		int total = _view.rowCount();
		if (total == 0) {
			return null;
		}
		int page = Math.max(1, _viewportCount);

		int from = _cursor.index();
		int gap = _cursor.gap();
		int target;
		if (from < 0 && gap >= 0) {
			// The row the cursor was on is not displayed: its neighbours are one step away.
			switch (direction) {
				case DIR_UP: target = gap - 1; break;
				case DIR_DOWN: target = gap; break;
				case DIR_HOME: target = 0; break;
				case DIR_END: target = total - 1; break;
				case DIR_PAGE_UP: target = gap - page; break;
				case DIR_PAGE_DOWN: target = gap + page - 1; break;
				default: return null;
			}
		} else if (from < 0) {
			// First navigation lands on the edge rather than stepping from an implicit position.
			target = DIR_END.equals(direction) ? total - 1 : 0;
		} else {
			switch (direction) {
				case DIR_UP: target = from - 1; break;
				case DIR_DOWN: target = from + 1; break;
				case DIR_HOME: target = 0; break;
				case DIR_END: target = total - 1; break;
				case DIR_PAGE_UP: target = from - page; break;
				case DIR_PAGE_DOWN: target = from + page; break;
				default: return null;
			}
		}
		target = Math.max(0, Math.min(total - 1, target));
		Object key = keyAt(target);

		int anchor = _anchor.index();
		Set<Object> selection = new LinkedHashSet<>();
		if (move) {
			// Move the cursor only; leave the selection untouched.
			selection.addAll(_selectedKeys);
		} else if (multiSelection() && extend) {
			if (anchor < 0) {
				anchor = from < 0 ? target : from;
			}
			int lo = Math.min(anchor, target);
			int hi = Math.max(anchor, target);
			for (Row<R> row : _view.rows(lo, hi + 1)) {
				if (isSelectable(row)) {
					selection.add(row.key());
				}
			}
		} else {
			// Plain move (and the single-selection case): selection follows the cursor - onto a
			// group header, which stands for no object, and onto a locked row, it follows as an
			// empty selection.
			Row<R> row = rowAt(target);
			if (key != null && row != null && isSelectable(row)) {
				selection.add(key);
			}
			anchor = target;
		}
		return new KeyboardMove(target, anchor, selection);
	}

	/**
	 * Handles the header select-all / deselect-all checkbox and {@code Ctrl+A}.
	 *
	 * <p>
	 * Acts on the rows the filter lets pass, the members of a collapsed group included - the rows
	 * {@link #SELECT_ALL_STATE} reports on; a row that is not {@link #setSelectable(Predicate)
	 * selectable} is not selected. In a table with {@link #hasSubtreeSelection() subtree
	 * selection}, selecting adds the subtrees of the top-level rows, and deselecting takes every
	 * row of the tree out of the selection, the rows below collapsed ones included. A selected row
	 * the filter hides is beyond the gesture: it stays selected either way, exactly as it stays
	 * selected while the filter hides it.
	 * </p>
	 *
	 * <p>
	 * In a table selecting a {@link SelectionMode#SINGLE single row}, the command does nothing.
	 * </p>
	 */
	@ReactCommandHandler(CMD_SELECT_ALL)
	void handleSelectAll(SelectAllArguments args) {
		if (!multiSelection()) {
			return;
		}
		Set<Object> selection = selectAllSelection(args.isSelected());
		_selectedKeys.clear();
		_selectedKeys.addAll(selection);
		pushSelection(true);
	}

	/**
	 * Selects the subtree of a row, or deselects the row and every row below it.
	 *
	 * <p>
	 * Selecting adds the rows of the subtree of the row to the selection, see
	 * {@link SubtreeSelection#subtreeKeys(RowHierarchy, Row)}; deselecting takes the row and every
	 * row below it out of the selection, also those the subtree does not reach, see
	 * {@link SubtreeSelection#allKeys(RowHierarchy, Row)}. The rows below collapsed rows take part.
	 * The row carries the cursor and becomes the range anchor afterwards.
	 * </p>
	 *
	 * <p>
	 * An id of no displayed data row, and a table without {@link #hasSubtreeSelection() subtree
	 * selection}, select nothing. The gesture is that of the checkbox of the row, so a row that is
	 * not {@link #setSelectable(Predicate) selectable} and has none takes no part in it.
	 * </p>
	 */
	@ReactCommandHandler(CMD_SELECT_SUBTREE)
	void handleSelectSubtree(SelectSubtreeArguments args) {
		if (!hasSubtreeSelection()) {
			return;
		}
		int rowIndex = rowIndexOfId(args.getRowId());
		Row<R> row = rowAt(rowIndex);
		if (row == null || !isSelectable(row)) {
			return;
		}
		RowHierarchy<R> tree = rowTree();
		if (args.isSelected()) {
			_selectedKeys.addAll(subtreeRules().subtreeKeys(tree, row));
		} else {
			_selectedKeys.removeAll(_subtreeSelection.allKeys(tree, row));
		}
		_cursor = placeAt(rowIndex);
		_anchor = _cursor;
		pushSelection(true);
	}

	/**
	 * The {@link Row#key() keys} of the rows {@link #CMD_SELECT_ALL} selects, without changing the
	 * selection.
	 *
	 * @param selected
	 *        Whether the rows the filter lets pass are added to the selection or taken out of it.
	 */
	private Set<Object> selectAllSelection(boolean selected) {
		Set<Object> result = new LinkedHashSet<>(_selectedKeys);
		if (hasSubtreeSelection()) {
			// The subtrees of the top-level rows, the rows below collapsed ones included.
			RowHierarchy<R> tree = rowTree();
			if (selected) {
				result.addAll(subtreeRules().treeKeys(tree));
			} else {
				result.removeAll(_subtreeSelection.allTreeKeys(tree));
			}
			return result;
		}
		List<Object> matching = _view.matchingKeys();
		if (selected) {
			result.addAll(_selectable == null ? matching : selectableKeys(matching));
		} else {
			matching.forEach(result::remove);
		}
		return result;
	}

	/**
	 * Handles a column resize.
	 */
	@ReactCommandHandler(CMD_COLUMN_RESIZE)
	void handleColumnResize(ColumnResizeArguments args) {
		String column = args.getColumn();
		int width = Math.max(MIN_WIDTH, args.getWidth());
		_view.resizeColumn(column, width);
		refreshColumns();
	}

	/**
	 * Handles the move of a column in the table header: it changes its position and whether it is frozen in one
	 * step.
	 *
	 * <p>
	 * The target index is a place in the displayed columns after the moved column was taken out of them. A frozen
	 * column ends up at the end of the frozen block at the latest, a movable one at the start of the rest at the
	 * earliest; the number of frozen columns follows the column across the border. The columns the user cannot
	 * decide about (a leading detail column) keep their place in front of the movable ones. A column pinned to the
	 * end, one the user cannot arrange and an unknown one are not moved, and neither is a column to be hidden:
	 * the header has no hidden zone.
	 * </p>
	 */
	@ReactCommandHandler(ReactColumnSelectControl.CMD_COLUMN_MOVE)
	void handleColumnMove(ColumnMoveArguments args) {
		String column = args.getColumn();
		if (!args.isVisible()) {
			return;
		}
		List<String> displayed = new ArrayList<>();
		int unpinned = 0;
		for (ColumnView view : _view.columns()) {
			displayed.add(view.name());
			if (!view.pinnedEnd()) {
				unpinned++;
			}
		}
		int from = displayed.indexOf(column);
		if (from < 0 || !isArrangeable(column)) {
			return;
		}
		// Leading columns the user cannot arrange stay in front of every movable column.
		int leading = 0;
		while (leading < unpinned && !isArrangeable(displayed.get(leading))) {
			leading++;
		}
		int frozen = Math.min(_view.frozenColumnCount(), unpinned);
		int remaining = frozen - (from < frozen ? 1 : 0);
		int block = Math.max(remaining, leading);
		int target = Math.min(Math.max(args.getTargetIndex(), leading), unpinned - 1);
		int count;
		if (args.isLocked()) {
			target = Math.min(target, block);
			count = block + 1;
		} else {
			target = Math.max(target, block);
			count = remaining;
		}
		int movedTo = target;
		int frozenCount = count;
		rearrange(() -> {
			_view.moveColumn(column, movedTo);
			_view.setFrozenColumnCount(frozenCount);
		});
	}

	/**
	 * Whether the user may move the column with the given name in the table header: it is neither pinned to the end
	 * nor one of the columns the column selection does not offer.
	 */
	private boolean isArrangeable(String column) {
		for (ColumnOption option : _view.columnOptions()) {
			if (option.name().equals(column)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Handles a tree/group expand or collapse.
	 */
	@ReactCommandHandler(CMD_EXPAND)
	void handleExpand(ExpandArguments args) {
		setExpanded(rowIndexOfId(args.getRowId()), args.isExpanded());
	}

	private void setExpanded(int rowIndex, boolean expanded) {
		if (rowIndex < 0 || rowIndex >= _view.rowCount()) {
			return;
		}
		changeRows(() -> _view.setExpanded(keyAt(rowIndex), expanded));
	}

	/**
	 * Filters the table by the criteria of one of the {@link TableView#namedFilters() named
	 * filters} the bar offers.
	 *
	 * <p>
	 * The named filter replaces the whole filter, the search term included, so what the bar displays
	 * as active is what the table is filtered by - a column the filter does not mention ends up
	 * unfiltered, and a filter that names no term of its own leaves the table searching for nothing.
	 * </p>
	 */
	@ReactCommandHandler(CMD_APPLY_NAMED_FILTER)
	void handleApplyNamedFilter(ApplyNamedFilterArguments args) {
		applyNamedFilter(args.getId());
	}

	/**
	 * Filters the table by the criteria of one of the {@link TableView#namedFilters() named filters}
	 * it offers, and re-renders it.
	 *
	 * <p>
	 * The named filter replaces the whole filter, so what the bar displays as active is what the
	 * table is filtered by - a column the filter does not mention ends up unfiltered.
	 * </p>
	 *
	 * <p>
	 * No filter carries the given identifier - it is empty, or it names one this table does not (or
	 * no longer) offer - leaves the table {@link #clearFilter() unfiltered}: a name nothing carries
	 * selects nothing, and the table shows every row instead of keeping criteria that belong to no
	 * name.
	 * </p>
	 *
	 * @param id
	 *        The {@link NamedFilter#id() identifier} of the filter to apply, {@code null} to
	 *        unfilter the table.
	 */
	public void applyNamedFilter(String id) {
		if (id == null || id.isEmpty() || namedFilter(id) == null) {
			clearFilter();
			return;
		}
		_rowCheck.run();
		changeFilter(() -> _view.applyNamedFilter(id));
	}

	/**
	 * Performs a {@link #changeRows(Runnable) change} of what the table is filtered by.
	 *
	 * <p>
	 * The change may be refused, because a value elsewhere follows the filtering of the table. The
	 * {@link TableView} has gone back to its former filters then, and the table shows them in place of
	 * what the user has chosen. If the refusal asks about unsaved changes, the change is performed as a
	 * whole once the user has given them up.
	 * </p>
	 */
	private void changeFilter(Runnable change) {
		try {
			changeRows(change);
		} catch (ChannelVetoException ex) {
			throw ex.withContinuation(() -> changeFilter(change));
		}
	}

	/**
	 * The offered {@link NamedFilter} carrying the given {@link NamedFilter#id() identifier},
	 * {@code null} when none does.
	 */
	private NamedFilter namedFilter(String id) {
		for (NamedFilter filter : _view.namedFilters()) {
			if (id.equals(filter.id())) {
				return filter;
			}
		}
		return null;
	}

	@ReactCommandHandler(CMD_CLEAR_FILTER)
	void handleClearFilter() {
		clearFilter();
	}

	/**
	 * Unfilters the table - clears every column filter and the search term - and re-renders it.
	 *
	 * <p>
	 * This is what clicking the active chip in the filter bar does: the chip acts as a toggle, and a
	 * second click leaves the table showing every row again. It withdraws the criteria of the chip
	 * together with a text searched for on top of them, which is what the user sees the chip select.
	 * </p>
	 */
	public void clearFilter() {
		_rowCheck.run();
		changeFilter(_view::clearFilter);
	}

	@ReactCommandHandler(CMD_SEARCH)
	void handleSearch(SearchArguments args) {
		search(args.getTerm());
	}

	/**
	 * Searches the table's displayed columns for a text - or clears the search when the term is
	 * empty - and re-renders it.
	 *
	 * <p>
	 * The bar searches for a plain {@link TextFilterState#contains(String) case-insensitive
	 * substring}; the matching flags of a column's own text filter stay that column's business.
	 * </p>
	 *
	 * <p>
	 * The search narrows the rows within whatever the table is filtered by, and leaves that
	 * filtering alone: a {@link NamedFilter} the table matches goes on being the
	 * {@link TableView#activeNamedFilter() active} one while the text is searched for, so the bar
	 * keeps its chip marked and the table shows the rows of that filter holding the text.
	 * </p>
	 *
	 * @param term
	 *        The text to search for, {@code null} or empty to search for nothing.
	 */
	public void search(String term) {
		_rowCheck.run();
		changeFilter(() -> _view.search(term == null || term.isEmpty() ? null : TextFilterState.contains(term)));
	}

	/**
	 * Keeps the table's current criteria as a {@link NamedFilter} of the user's own, under the name
	 * they typed.
	 */
	@ReactCommandHandler(CMD_SAVE_NAMED_FILTER)
	void handleSaveNamedFilter(SaveNamedFilterArguments args) {
		String name = args.getFilterName().trim();
		if (name.isEmpty()) {
			return;
		}
		changeFilter(() -> _view.saveNamedFilter(name));
	}

	/**
	 * Deletes one of the filters the user saved. The rows stay as they are: the deleted filter's
	 * criteria are not withdrawn, only its name.
	 */
	@ReactCommandHandler(CMD_DELETE_NAMED_FILTER)
	void handleDeleteNamedFilter(DeleteNamedFilterArguments args) {
		String id = args.getId();
		changeFilter(() -> _view.deleteNamedFilter(id));
	}

	/**
	 * Handles the view reset: restores the arrangement the table is defined with - its columns,
	 * their widths, the frozen columns, the sort and the grouping - and keeps the filters.
	 */
	@ReactCommandHandler(CMD_RESET_VIEW)
	void handleResetView() {
		rearrange(_view::resetToDefaults);
	}

	/**
	 * Handles a change of the frozen column count.
	 */
	@ReactCommandHandler(CMD_SET_FROZEN_COLUMN_COUNT)
	void handleSetFrozenColumnCount(SetFrozenColumnCountArguments args) {
		int count = args.getCount();
		_view.setFrozenColumnCount(Math.max(0, count));
		refreshColumns();
	}

	// -- Drag and drop --

	@Override
	public boolean isDragEnabled() {
		return _dragEnabled;
	}

	@Override
	public String dragKind() {
		return _dragKind;
	}

	@Override
	@SuppressWarnings("unchecked")
	public boolean isDraggable(Object object) {
		return _dragEnabled && (_draggable == null || _draggable.test((R) object));
	}

	/** Whether the given row offers a drag, see {@link #setDragSource(String, Predicate)}. */
	private boolean isDraggableRow(Row<R> row) {
		return row.kind() == RowKind.DATA && row.data() != null && isDraggable(row.data());
	}

	@Override
	public List<DraggedObject> dragObjects(List<String> keys) {
		if (keys == null) {
			return List.of();
		}
		List<DraggedObject> result = new ArrayList<>(keys.size());
		for (String key : keys) {
			int rowIndex = rowIndexOfId(key);
			if (isDataRow(rowAt(rowIndex))) {
				result.add(new DraggedObject(path(rowIndex)));
			}
		}
		return result;
	}

	@Override
	public List<DraggedObject> dragSelection() {
		List<DraggedObject> result = new ArrayList<>(_selectedKeys.size());
		visitPaths((row, path) -> {
			if (_selectedKeys.contains(row.key())) {
				result.add(new DraggedObject(path));
			}
			return true;
		});
		return result;
	}

	/**
	 * The business objects from the top-level data row holding the row at the given index down to
	 * that row itself.
	 *
	 * <p>
	 * A row is held by the closest row above it that is less deep. Group headers stand for no object
	 * and are not part of the path, so the path of a row of a flat or grouped table is its own object
	 * alone.
	 * </p>
	 *
	 * @param rowIndex
	 *        The index of a displayed data row.
	 */
	private List<Object> path(int rowIndex) {
		Row<R> row = rowAt(rowIndex);
		LinkedList<Object> result = new LinkedList<>();
		result.add(row.data());
		int depth = row.depth();
		for (int n = rowIndex - 1; n >= 0 && depth > 0; n--) {
			Row<R> above = rowAt(n);
			if (above.depth() < depth) {
				depth = above.depth();
				if (isDataRow(above)) {
					result.addFirst(above.data());
				}
			}
		}
		return result;
	}

	/**
	 * Visits the displayed data rows in display order with the {@link #path(int) path} of each,
	 * going through the rows once.
	 *
	 * @param visitor
	 *        Receives a row and its path, valid during the call only, and tells whether to go on.
	 */
	private void visitPaths(BiPredicate<Row<R>, List<Object>> visitor) {
		List<Row<R>> holders = new ArrayList<>();
		List<Object> path = new ArrayList<>();
		for (Row<R> row : _view.rows(0, _view.rowCount())) {
			while (!holders.isEmpty() && holders.get(holders.size() - 1).depth() >= row.depth()) {
				if (isDataRow(holders.remove(holders.size() - 1))) {
					path.remove(path.size() - 1);
				}
			}
			holders.add(row);
			if (isDataRow(row)) {
				path.add(row.data());
				if (!visitor.test(row, path)) {
					return;
				}
			}
		}
	}

	/**
	 * Moves the cursor row before the row above it or behind the row below it - the keyboard
	 * alternative to dragging it there.
	 *
	 * <p>
	 * The move is a drop of the row onto the upper half of the row above or the lower half of the
	 * row below, applied like one made by the mouse (see
	 * {@link DropSupport#dropOwn(List, String, DropZone, DropPlace.Resolver)}): only a table that
	 * drags its rows and takes them back in an {@link DropMode#ORDERED ordered} drop moves them, and
	 * the {@link #setDropTarget(DropTarget) drop target} may refuse it with its reason. The cursor
	 * follows the row. At the first or last row nothing happens.
	 * </p>
	 */
	@ReactCommandHandler(CMD_MOVE_ROW)
	void handleMoveRow(MoveRowArguments args) {
		Row<R> row = rowAt(_cursor.index());
		if (row == null || !isDataRow(row)) {
			return;
		}
		boolean up = MoveRowArguments.UP.equals(args.getDirection());
		String target = rowIdAt(_cursor.index() + (up ? -1 : 1));
		if (target == null) {
			return;
		}
		_dropSupport.dropOwn(List.of(rowId(row)), target, up ? DropZone.UPPER : DropZone.LOWER, this::dropPlace);
		focusRow(row.data(), false, null);
	}

	/**
	 * Applies a drop the client made on this table.
	 *
	 * <p>
	 * The row the drop names is resolved into the place the drop was made at (see
	 * {@link #dropPlace(String, DropZone)}), everything else is
	 * {@link DropSupport#drop(DropArguments, DropPlace.Resolver) shared} with every control accepting
	 * drops.
	 * </p>
	 */
	@ReactCommandHandler(CMD_DROP)
	void handleDrop(DropArguments args) {
		_dropSupport.drop(args, this::dropPlace);
	}

	/**
	 * Answers whether a drop right where a drag hovers would be accepted, without applying it.
	 *
	 * <p>
	 * The verdict is added to {@link #DROP_VERDICTS} under the {@link DropProbeArguments#getProbe()
	 * probe's identifier}, see {@link DropSupport#probe(DropProbeArguments, DropPlace.Resolver)}. The
	 * probe is technical: it is neither recorded nor offered as an action, and it never fails, since
	 * a refusal is its answer.
	 * </p>
	 */
	@ReactCommandHandler(value = CMD_DROP_PROBE, technical = true)
	void handleDropProbe(DropProbeArguments args) {
		putState(DROP_VERDICTS, _dropSupport.probe(args, this::dropPlace));
	}

	/**
	 * Answers whether files hovering this table from outside the browser would be accepted, see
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
	 * The upload is a drop of files on this table, see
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

	/**
	 * The place of a drop made in the given zone of the row with the given client-side key, or
	 * beside the rows.
	 *
	 * @return The place, {@code null} if the key names a row this table no longer displays.
	 *
	 * @see DropPlace.Resolver#place(String, DropZone)
	 */
	private DropPlace dropPlace(String rowKey, DropZone zone) {
		RowHierarchy<R> tree = rowTree();
		if (tree != null) {
			return treePlace(tree, rowKey, zone);
		}
		if (rowKey == null) {
			return new RowPlace(-1, DropZone.NONE);
		}
		int rowIndex = rowIndexOfId(rowKey);
		if (rowIndex < 0) {
			return null;
		}
		return new RowPlace(rowIndex, zone);
	}

	/**
	 * The place of a drop on the rows of a tree, see {@link #dropPlace(String, DropZone)}.
	 */
	private DropPlace treePlace(RowHierarchy<R> tree, String rowKey, DropZone zone) {
		RowNavigation navigation = new RowNavigation(tree);
		if (rowKey == null) {
			return TreeDropPlace.beside(navigation);
		}
		Row<R> row = rowById(rowKey);
		if (!isDataRow(row)) {
			return null;
		}
		return new TreeDropPlace<>(navigation, row, rowKey, zone);
	}

	/**
	 * The rows of a tree as the {@link TreeDropPlace drop rules} see them.
	 */
	private static final class RowNavigation implements DropTreeNavigation<Row<?>> {

		private final RowHierarchy<?> _tree;

		RowNavigation(RowHierarchy<?> tree) {
			_tree = tree;
		}

		@Override
		public List<? extends Row<?>> topLevel() {
			return _tree.roots();
		}

		@Override
		public Object topLevelParent() {
			return _tree.rootParent();
		}

		@Override
		public Row<?> parent(Row<?> row) {
			return parentOf(_tree, row);
		}

		@Override
		public List<? extends Row<?>> children(Row<?> row) {
			return childrenOf(_tree, row);
		}

		@Override
		public boolean isExpanded(Row<?> row) {
			return row.expanded();
		}

		@Override
		public Object businessObject(Row<?> row) {
			return row.data();
		}

		@SuppressWarnings("unchecked")
		private static <T> Row<?> parentOf(RowHierarchy<T> tree, Row<?> row) {
			return tree.parent((Row<T>) row);
		}

		@SuppressWarnings("unchecked")
		private static <T> List<Row<T>> childrenOf(RowHierarchy<T> tree, Row<?> row) {
			return tree.children((Row<T>) row);
		}

	}

	/**
	 * A place of a drop in this table, resolved as in a flat list.
	 *
	 * <p>
	 * An insertion from the upper part of a row is marked before that row, one from its lower part
	 * after it, one beside the rows after the last data row - or on the table as a whole, if it has
	 * none.
	 * </p>
	 */
	private final class RowPlace implements DropPlace {

		/** The index of the row the drop was made on, {@code -1} for a drop beside the rows. */
		private final int _rowIndex;

		/** The zone of the row the drop was made in, {@link DropZone#NONE} without a row. */
		private final DropZone _zone;

		RowPlace(int rowIndex, DropZone zone) {
			_rowIndex = rowIndex;
			_zone = rowIndex < 0 ? DropZone.NONE : zone;
		}

		@Override
		public DropLocation location(DropMode mode) {
			return locationOf(mode, _rowIndex, _zone);
		}

		@Override
		public DropMarker marker(DropLocation location) {
			return markerOf(location, _rowIndex, _zone, markerRow());
		}

		@Override
		public String markerKey(DropMarker marker) {
			return marker == DropMarker.CONTROL ? null : rowIdAt(markerRow());
		}

		/** The index of the row a marker of an item is drawn at, {@code -1} if there is none. */
		private int markerRow() {
			return _rowIndex >= 0 ? _rowIndex : lastDataRowIndex();
		}

	}

	/**
	 * The location of a drop of the given mode made in the given zone of the given row, as in a flat
	 * list.
	 *
	 * @param rowIndex
	 *        The index of the row the drop was made on, {@code -1} for a drop beside the rows.
	 * @param zone
	 *        The zone of the row the drop was made in.
	 * @return The location, {@code null} if the place yields none for the mode.
	 */
	private DropLocation locationOf(DropMode mode, int rowIndex, DropZone zone) {
		switch (mode) {
			case CONTROL:
				return new DropLocation.Control();
			case ONTO: {
				Row<R> row = rowAt(rowIndex);
				if (row == null || zone == DropZone.NONE || row.kind() != RowKind.DATA || row.data() == null) {
					return null;
				}
				return new DropLocation.Onto(row.data());
			}
			case ORDERED:
				if (rowIndex < 0 || zone == DropZone.NONE) {
					return new DropLocation.Insert(null, null);
				}
				switch (zone) {
					case UPPER:
						return new DropLocation.Insert(null, dataAtOrAfter(rowIndex));
					case LOWER:
						return new DropLocation.Insert(null, dataAtOrAfter(rowIndex + 1));
					default:
						return null;
				}
		}
		throw new IllegalArgumentException("Unknown drop mode: " + mode);
	}

	/**
	 * The business object of the first data row at or after the given index, {@code null} if there
	 * is none.
	 */
	private R dataAtOrAfter(int index) {
		int count = _view.rowCount();
		for (int n = Math.max(0, index); n < count; n++) {
			Row<R> row = rowAt(n);
			if (isDataRow(row)) {
				return row.data();
			}
		}
		return null;
	}

	/** The index of the last data row, {@code -1} if there is none. */
	private int lastDataRowIndex() {
		for (int n = _view.rowCount() - 1; n >= 0; n--) {
			if (isDataRow(rowAt(n))) {
				return n;
			}
		}
		return -1;
	}

	private static boolean isDataRow(Row<?> row) {
		return row != null && row.kind() == RowKind.DATA && row.data() != null;
	}

	/**
	 * The marker the client draws for a drop accepted at the given location, made in the given zone
	 * of the row with the given index.
	 *
	 * @param rowIndex
	 *        The index of the row the drop was made on, {@code -1} for a drop beside the rows.
	 * @param markerRow
	 *        The index of the row a marker of an item is drawn at, {@code -1} if there is none.
	 */
	private static DropMarker markerOf(DropLocation location, int rowIndex, DropZone zone, int markerRow) {
		if (location instanceof DropLocation.Onto) {
			return DropMarker.INTO;
		}
		if (location instanceof DropLocation.Insert) {
			if (rowIndex >= 0 && zone == DropZone.UPPER) {
				return DropMarker.BEFORE;
			}
			if (markerRow >= 0) {
				return DropMarker.AFTER;
			}
		}
		return DropMarker.CONTROL;
	}

	private Object keyAt(int rowIndex) {
		Row<R> row = rowAt(rowIndex);
		return row == null ? null : row.key();
	}

	/** The row at the given index, or {@code null} when the index is outside the current rows. */
	private Row<R> rowAt(int rowIndex) {
		if (rowIndex < 0 || rowIndex >= _view.rowCount()) {
			return null;
		}
		List<Row<R>> single = _view.rows(rowIndex, rowIndex + 1);
		return single.isEmpty() ? null : single.get(0);
	}

	/**
	 * The displayed row with the given {@link #ROW_ID id}, {@code null} if no displayed row has it.
	 */
	private Row<R> rowById(String rowId) {
		return rowAt(rowIndexOfId(rowId));
	}

	/**
	 * The index of the displayed row with the given {@link #ROW_ID id}, {@code -1} if no displayed
	 * row has it.
	 */
	private int rowIndexOfId(String rowId) {
		Object key = rowId == null ? null : _rowIds.objectOf(rowId);
		return key == null ? -1 : rowIndexOfKey(key);
	}

	/**
	 * The index of the displayed row with the given {@link Row#key() row key}, {@code -1} if no
	 * displayed row has it.
	 *
	 * <p>
	 * A row the client was sent - the one a gesture is made on - is found among the
	 * {@link #_bufferedKeys rows sent}; any other displayed row by going through the rows.
	 * </p>
	 */
	private int rowIndexOfKey(Object key) {
		int buffered = _bufferedKeys.indexOf(key);
		if (buffered >= 0) {
			int index = _bufferedStart + buffered;
			Row<R> row = rowAt(index);
			if (row != null && key.equals(row.key())) {
				return index;
			}
		}
		List<Row<R>> rows = _view.rows(0, _view.rowCount());
		for (int n = 0, cnt = rows.size(); n < cnt; n++) {
			if (key.equals(rows.get(n).key())) {
				return n;
			}
		}
		return -1;
	}

	/**
	 * The {@link #ROW_ID id} of the given displayed row, allocated when the table first hands it
	 * out.
	 */
	private String rowId(Row<R> row) {
		return _rowIds.add(row.key());
	}

	/**
	 * The {@link #ROW_ID id} of the displayed row at the given index - the id the commands on a row
	 * take it by.
	 *
	 * @param index
	 *        The position of the row among the displayed rows.
	 * @return The id, {@code null} if the index is outside the displayed rows.
	 */
	public String rowIdAt(int index) {
		Row<R> row = rowAt(index);
		return row == null ? null : rowId(row);
	}

	/**
	 * Drops the {@link #ROW_ID ids} of the rows that are no longer displayed; a row that is
	 * displayed still keeps its id. So does the row the cursor returns to when it is displayed again:
	 * by its id, the client recognizes the cursor row and does not scroll to it.
	 *
	 * <p>
	 * Called whenever the displayed rows change, before the rows are sent again.
	 * </p>
	 *
	 * @implNote Goes through the displayed rows once, unless no row has an id yet.
	 */
	private void retainDisplayedRowIds() {
		if (_rowIds.isEmpty()) {
			return;
		}
		Set<Object> displayed = new HashSet<>();
		for (Row<R> row : _view.rows(0, _view.rowCount())) {
			displayed.add(row.key());
		}
		if (_cursor.key() != null) {
			displayed.add(_cursor.key());
		}
		_rowIds.retain(displayed);
	}

	/**
	 * The identities of the displayed rows: the {@link #ROW_ID} the commands take a row by, and the
	 * global business key of the row's object.
	 *
	 * <p>
	 * The rows are those of the current view - sorted and filtered, with the expanded groups and
	 * tree rows open -, also the ones outside the client's viewport, but not the rows inside a
	 * collapsed group or tree row and not the rows the filter hides. An id names a row, not its
	 * object: an object the table displays in two rows has two ids. A key naming the object
	 * resolves to the first row of that object in display order; another row of the object in a tree
	 * is named by the list of the objects on its path, see {@link PathIdentities}. Resolving a key neither expands,
	 * scrolls nor loads rows. A group header stands for no object and has no key.
	 * </p>
	 *
	 * @see com.top_logic.layout.react.control.identity.DisplayedObjectId
	 */
	@Override
	public ObjectIdentities objectIdentities() {
		return _identities;
	}

	/**
	 * {@link ObjectIdentities} of the displayed rows over {@link TableViewControl#_rowIds}, see
	 * {@link TableViewControl#objectIdentities()}.
	 */
	private final class RowIdentities extends PathIdentities {

		/**
		 * The business object of the displayed data row with the given id.
		 */
		@Override
		public Object objectOf(String id) {
			Row<R> row = rowById(id);
			return row == null || row.kind() != RowKind.DATA ? null : row.data();
		}

		/**
		 * The id of the first displayed data row, in display order, that stands for the given
		 * business object.
		 */
		@Override
		public String idOf(Object object) {
			if (object == null) {
				return null;
			}
			for (Row<R> row : _view.rows(0, _view.rowCount())) {
				if (row.kind() == RowKind.DATA && object.equals(row.data())) {
					return rowId(row);
				}
			}
			return null;
		}

		@Override
		protected List<?> pathOf(String id) {
			return path(rowIndexOfId(id));
		}

		@Override
		protected String idOfPath(List<?> path) {
			String[] result = { null };
			visitPaths((row, rowPath) -> {
				if (path.equals(rowPath)) {
					result[0] = rowId(row);
				}
				return result[0] == null;
			});
			return result[0];
		}

	}

	/**
	 * Re-buffers the viewport so the given row is within the rendered window, and re-renders the
	 * rows when that moved the viewport.
	 */
	private void scrollIntoView(int target) {
		int start = _viewportStart;
		if (target < start) {
			start = target;
		} else if (target >= start + _viewportCount) {
			start = target - _viewportCount + 1;
		}
		start = Math.max(0, start);
		if (start != _viewportStart) {
			updateViewport(start, _viewportCount);
		}
	}

	/**
	 * Publishes the current selection to the {@link TableView} and the
	 * {@link #addSelectionListener(SelectionListener) selection listeners}, as one change the
	 * listeners can refuse.
	 *
	 * <p>
	 * A listener refusing the change - with a {@link ChannelVetoException} or any other exception
	 * - restores the selection state of the last accepted change - the keys, the cursor, the range
	 * anchor and the {@link TableView}'s selection - and the exception is rethrown, so the table
	 * holds what it displays.
	 * </p>
	 *
	 * @param byUser
	 *        Whether the user made the change, see {@link #isUserSelectionChange()}.
	 */
	private void pushSelection(boolean byUser) {
		selectInView(_selectedKeys);
		boolean userChangeBefore = _userChange;
		_userChange = byUser;
		try {
			for (SelectionListener listener : _selectionListeners) {
				listener.selectionChanged(new LinkedHashSet<>(_selectedKeys));
			}
		} catch (RuntimeException ex) {
			_selectedKeys.clear();
			_selectedKeys.addAll(_committedKeys);
			_cursor = _committedCursor;
			_anchor = _committedAnchor;
			selectInView(_selectedKeys);
			pushSelectionState();
			throw ex;
		} finally {
			_userChange = userChangeBefore;
		}
		commitSelection();
	}

	/** Writes the given keys as the {@link TableView}'s selection. */
	private void selectInView(Set<Object> keys) {
		_view.select(new Selection(_selectionMode, new LinkedHashSet<>(keys)));
	}

	/**
	 * Makes the current selection state the one a refused change is restored to.
	 *
	 * <p>
	 * Called when the selection listeners have accepted a change, and wherever the table changes
	 * what it displays without asking them: it drops a key it has no row for any more, or it moves
	 * the cursor onto a group header. What the table gave up must not come back through a restore.
	 * </p>
	 */
	private void commitSelection() {
		_committedKeys = new LinkedHashSet<>(_selectedKeys);
		_committedCursor = _cursor;
		_committedAnchor = _anchor;
		// A refused change restores exactly this state, so the counts of the committed selection are
		// the ones the client keeps showing then.
		refreshSelectionCounts();
		pushSelectionState();
	}

	/**
	 * Rows are expanded and collapsed only in a table displaying a tree or groups: only there do its
	 * rows say whether they are {@link #TREE_EXPANDABLE expandable}, and {@link #CMD_EXPAND} takes
	 * such a row by its {@link #ROW_ID}. A context menu is requested on a row only where one encloses
	 * the table.
	 */
	@Override
	public ExecutableState scriptingCommandState(String command) {
		if (UploadArguments.COMMAND_NAME.equals(command)) {
			return _dropSupport.uploadState();
		}
		if (CMD_EXPAND.equals(command) && !treeMode()) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		if (CMD_CONTEXT_MENU.equals(command) && !_contextMenuSupport.isEnclosed()) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		return super.scriptingCommandState(command);
	}

	/**
	 * The answer to a drop probe names a row by its client-side id and is only of use to the client
	 * rendering the drag, and the row carrying the keyboard focus - {@link #CURSOR_INDEX} and
	 * {@link #CURSOR_ID} - is where the browser continues a keyboard navigation, and whether a
	 * context menu is told its row only directs the gesture on the client, so they are left out of
	 * the headless projection.
	 */
	@Override
	protected Set<String> scriptingPresentationKeys() {
		return presentationKeys(super.scriptingPresentationKeys(), DROP_VERDICTS, FILE_DROP_VERDICTS,
			CURSOR_INDEX, CURSOR_ID,
			NATURAL_HEIGHT, REPORTS_CONTEXT_MENU);
	}

}
