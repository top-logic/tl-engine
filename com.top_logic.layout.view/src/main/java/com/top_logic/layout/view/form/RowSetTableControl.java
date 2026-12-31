/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

import com.top_logic.element.meta.form.validation.AttributeInputs.Display;
import com.top_logic.layout.view.model.AnyChangeObserver;
import com.top_logic.layout.view.model.ChannelObjectObserver;
import com.top_logic.tool.execution.ExecutableState;
import org.apache.commons.collections4.MultiSet;
import org.apache.commons.collections4.multiset.HashMultiSet;

import com.top_logic.base.locking.handler.LockHandler;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.SelectFieldModel;
import com.top_logic.layout.provider.CombinedResourceProvider;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.provider.MetaResourceProvider;
import com.top_logic.layout.react.LabelDescription;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.control.button.ButtonAppearance;
import com.top_logic.layout.react.control.button.ButtonDisplayMode;
import com.top_logic.layout.react.control.button.ButtonSize;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.CommandTrigger;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.dnd.AcceptedKinds;
import com.top_logic.layout.react.control.dnd.DropEvent;
import com.top_logic.layout.react.control.dnd.DropLocation;
import com.top_logic.layout.react.control.dnd.DropMode;
import com.top_logic.layout.react.control.dnd.DropRequest;
import com.top_logic.layout.react.control.dnd.DropTarget;
import com.top_logic.layout.react.control.dnd.DropVerdict;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.layout.ReactToolbarControl;
import com.top_logic.layout.react.control.layout.ToolbarGroupDisplay;
import com.top_logic.layout.react.control.layout.ToolbarOverflow;
import com.top_logic.layout.react.control.overlay.ContextMenuTargetSink;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.control.select.SelectDisplay;
import com.top_logic.layout.react.control.table.CellContentReactAdapter;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.table.SortConfig;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.ViewMessages;
import com.top_logic.layout.view.ViewUnitControl;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.ObservingChannels;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.TypeChoice;
import com.top_logic.layout.view.element.AttributeTableElement;
import com.top_logic.layout.view.model.ChannelObjects;
import com.top_logic.layout.view.model.DisplayedRowsBinding;
import com.top_logic.layout.view.model.ReadValues;
import com.top_logic.layout.view.model.TableFilterBinding;
import com.top_logic.layout.view.model.TreePlaces;
import com.top_logic.layout.view.table.AttributeColumn;
import com.top_logic.layout.view.table.CellEditing;
import com.top_logic.layout.view.table.ColumnDeclaration;
import com.top_logic.layout.view.table.ColumnDeclarations;
import com.top_logic.layout.view.table.ColumnExistence;
import com.top_logic.layout.view.table.ColumnFilterFieldFactory;
import com.top_logic.layout.view.table.ColumnHeader;
import com.top_logic.layout.view.table.ColumnResolution;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ui.TLSortColumns;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.util.Pointer;
import com.top_logic.model.util.TLModelI18N;
import com.top_logic.table.Aggregator;
import com.top_logic.table.CellContent;
import com.top_logic.table.CellExistence;
import com.top_logic.table.CellRenderer;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnAlignment;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.Group;
import com.top_logic.table.GroupKey;
import com.top_logic.table.GroupSpec;
import com.top_logic.table.Selection;
import com.top_logic.table.SelectionMode;
import com.top_logic.table.Sort;
import com.top_logic.table.NamedFilter;
import com.top_logic.table.NamedFilterStore;
import com.top_logic.table.Row;
import com.top_logic.table.RowSource;
import com.top_logic.table.SortColumn;
import com.top_logic.table.SortSpec;
import com.top_logic.table.SubtreeSelection;
import com.top_logic.table.TableId;
import com.top_logic.table.TableViewState;
import com.top_logic.table.ViewStateStore;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.DelegatingColumn;
import com.top_logic.table.impl.TransientViewStateStore;
import com.top_logic.tool.export.ExcelCellRenderer;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Table presentation of a row set edited within a form.
 *
 * <p>
 * A {@link ReactPanelControl} with a {@link TableViewControl} as content. The editing (row
 * overlays, per-cell field models, validation, participation in the form's save) is the
 * {@link RowSetEditSession} the table displays, run by a {@link RowSetEditor} whose presentation
 * the table is; the membership semantics (row objects, add, remove, commit) come from the
 * configured {@link RowSetBinding}.
 * </p>
 *
 * <p>
 * Data columns come from the declarations the table is built with, and from the
 * {@link ColumnDeclarations#defaultColumns(TLStructuredTypePart, TLStructuredType) default columns}
 * of the reference holding the rows, or else of the row type, for a table declaring none; the table
 * offers the remaining columns of the row type where its creator
 * {@link #setOffersFurtherColumns(boolean) asks for it} (sortable, filterable, cells displayed
 * through the view-mode field display of the column's values). While the form is in edit
 * mode, the cells of rows covered by the {@link RowEditPolicy} render the input the column's
 * {@link CellEditing} builds, where it offers one.
 * An action column for row removal is appended in edit mode when the binding supports removal; a
 * detail-open column is prepended when a {@link #setDetailDialog detail dialog} is configured.
 * </p>
 *
 * <p>
 * A {@link #setFramed framed} table shows the bound attribute's label as panel title, offers row
 * creation as an Add button in its own toolbar and is sized by its rows; a frameless table shows
 * neither, fills the height its container offers, and its creator offers row creation through the
 * enclosing command scope instead. Optional wiring - column
 * personalization, a two-way selection channel, and automatic row refresh on model or input changes
 * - is configured through setters before {@link #init()}. While an edit session is running, the row
 * set is frozen (no automatic re-query), so edited rows stay in place; after save or cancel the rows
 * are re-read.
 * </p>
 *
 * <p>
 * Where the rows come from, how they follow the model and how the selection is bound to them is
 * the {@link RowArrangement} of the table: a {@link ListRowArrangement} configured through
 * {@link #setRowRefresh(Function, Set, List, List, List, List)}, or the arrangement set by
 * {@link #setRowArrangement(RowArrangement)}.
 * </p>
 *
 * <p>
 * A table over a bound attribute follows the display mode of the attribute, see
 * {@link RowSetEditor}: a hidden attribute hides the table with its title, an
 * attribute that may not be edited shows its rows view only while the form is edited, without
 * row commands, removal column and cell inputs. So does a table {@link #setReadOnly(boolean) set
 * read-only}.
 * </p>
 */
public class RowSetTableControl extends ReactPanelControl {

	/** Column name for the detail-open action column. */
	public static final String COLUMN_DETAIL = "_detail";

	/** Column name for the row-removal action column. */
	public static final String COLUMN_DELETE = "_delete";

	/** Column name for the row-copy action column. */
	public static final String COLUMN_COPY = "_copy";

	/** Display width in pixels of the detail, the row-copy and the row-removal action columns. */
	public static final int ACTION_COLUMN_WIDTH = 48;

	/** Command name for {@link #handleAddRow(ReactContext)}. */
	private static final String CMD_ADD_ROW = "addRow";

	/** Name of the {@link #getAddRowCommand() add-row command}. */
	public static final String COMMAND_ADD_ROW = "tableAddRow";

	/** Name of the {@link #getRemoveSelectedRowsCommand() command removing the selected rows}. */
	public static final String COMMAND_REMOVE_SELECTED_ROWS = "tableRemoveSelectedRows";

	/**
	 * Name of the {@link #getTransferValuesCommand() command switching the transfer of values} on
	 * and off.
	 */
	public static final String COMMAND_TRANSFER_VALUES = "tableTransferValues";

	/** Name of the toolbar group holding the commands changing the rows. */
	private static final String ROW_COMMANDS_GROUP = "rows";

	private final ViewContext _context;

	/** The editing of the rows the table displays. */
	private final RowSetEditor _editor;

	/** The declarations of the data columns, in display order. */
	private final List<ColumnDeclaration> _columns;

	private final RowEditPolicy _policy;

	/** @see #setOffersFurtherColumns(boolean) */
	private boolean _offersFurtherColumns;

	private String _fallbackTitle;

	private String _fieldTitle;

	private boolean _framed = true;

	private boolean _titled = true;

	private AttributeTableElement.DetailDialogConfig _detailDialogConfig;

	/** The {@link TableId} the choices of the user are kept under in the {@link #_choices}. */
	private static final TableId CHOICES_ID = new TableId("choices");

	/** @see #setPersonalization(ViewStateStore, Function) */
	private ViewStateStore _store;

	/** @see #setPersonalization(ViewStateStore, Function) */
	private Function<? super TLStructuredTypePart, TableId> _tableId = part -> null;

	/**
	 * Hands the choices of the user - the arrangement of the columns, the order, the grouping and
	 * the filters - from a table to the one replacing it when the content is built again, where no
	 * {@link #setPersonalization(ViewStateStore, TableId) personalization} does.
	 */
	private final ViewStateStore _choices = new TransientViewStateStore();

	/** @see #setNamedFilters(BiFunction, NamedFilterStore, String) */
	private BiFunction<List<? extends Column<?, ?>>, Set<String>, List<NamedFilter>> _declaredFilters;

	/** @see #setNamedFilters(BiFunction, NamedFilterStore, String) */
	private NamedFilterStore _filterStore;

	/** @see #setNamedFilters(BiFunction, NamedFilterStore, String) */
	private String _initialFilter;

	/** @see #setFilterBar(boolean) */
	private boolean _filterBar;

	/** @see #setRowCount(boolean) */
	private boolean _rowCount = true;

	private SortSpec _defaultSort = SortSpec.NONE;

	/**
	 * The beginning of the drag kind of the rows of a table whose rows are put into their order by
	 * dragging them, followed by the ID of the table: the rows are dropped within the table only.
	 */
	private static final String ROW_ORDER_KIND_PREFIX = "row-order:";

	/** The columns displayed only once the user selects them, taken from the resolved columns. */
	private Set<String> _hiddenByDefault = Set.of();

	/** @see #setFixedColumns(int) */
	private int _fixedColumns;

	/** @see #setSelectionChannel(ViewChannel) */
	private ViewChannel _selectionChannel;

	/** @see #setFilterChannels(ViewChannel, ViewChannel) */
	private ViewChannel _activePresetChannel;

	/** @see #setFilterChannels(ViewChannel, ViewChannel) */
	private ViewChannel _searchTermChannel;

	/** Binds the filter channels to the current {@link #_tableControl}. */
	private TableFilterBinding _filterBinding;

	/** @see #setDisplayedRowsChannel(ViewChannel) */
	private ViewChannel _displayedRowsChannel;

	/** Publishes the rows of the current {@link #_tableControl} on {@link #_displayedRowsChannel}. */
	private DisplayedRowsBinding _displayedRowsBinding;

	/**
	 * How the rows are arranged, followed and selected.
	 *
	 * @see #setRowRefresh(Function, Set, List, List, List, List)
	 * @see #setRowArrangement(RowArrangement)
	 */
	private RowArrangement _arrangement = new ListRowArrangement();

	private TableViewControl<TLObject> _tableControl;

	/**
	 * The setups of the data columns currently displayed.
	 *
	 * @see #getExportRenderers()
	 */
	private List<ColumnSetup> _dataSetups = List.of();

	/** What a row activation runs, {@code null} for a table whose rows cannot be opened. */
	private TableViewControl.ActivationHandler<TLObject> _activationHandler;

	/**
	 * Computes the grouping the table starts with, until a personalization of its own exists, from
	 * the columns built for the current user.
	 *
	 * @see #setGrouping(Function)
	 */
	private Function<List<? extends Column<?, ?>>, GroupSpec> _grouping = columns -> GroupSpec.NONE;

	/** @see #setSelectionMode(SelectionMode) */
	private SelectionMode _selectionMode = SelectionMode.SINGLE;

	/** Columns appended behind the data and action columns, see {@link #setTrailingColumns(List)}. */
	private List<? extends Column<TLObject, ?>> _trailingColumns = List.of();

	/** @see #setActivationColumns(Collection) */
	private Collection<String> _activationColumns = List.of();

	/** @see #setRowCssClass(Function) */
	private Function<? super TLObject, String> _rowCssClass;

	/** @see #setRowColor(Function) */
	private Function<? super TLObject, ValueColor> _rowColor;

	/** @see #setRowEditable(Predicate) */
	private Predicate<Object> _rowEditable;

	/** @see #setSelectable(Predicate) */
	private Predicate<Object> _selectable;

	/** @see #setRowInputs(List) */
	private List<ViewChannel> _rowInputs = List.of();

	/** The registration on the {@link #_rowInputs}, while displayed. */
	private Registration _rowInputRegistration = Registration.NONE;

	/** Observes the objects on the {@link #_rowInputs}, {@code null} without inputs. */
	private ChannelObjectObserver _rowInputObserver;

	/** @see #setCreationInputs(List) */
	private List<ViewChannel> _creationInputs = List.of();

	/** The registration on the {@link #_creationInputs}, while displayed. */
	private Registration _creationInputRegistration = Registration.NONE;

	/** Observes the objects on the {@link #_creationInputs}, {@code null} without inputs. */
	private ChannelObjectObserver _creationInputObserver;

	/** Whether the current {@link #_tableControl} has a {@link #COLUMN_COPY copy column}. */
	private boolean _hasCopyColumn;

	/** @see #setSubtreeSelection(SubtreeSelection) */
	private SubtreeSelection<TLObject> _subtreeSelection;

	/**
	 * The observation of the conditions deciding which of the data columns of the current
	 * {@link #_tableControl} exist, {@link Registration#NONE} while there is none.
	 */
	private Registration _existence = Registration.NONE;

	/**
	 * Asks again which of the data columns of the current {@link #_tableControl} exist and which
	 * declared filters are offered, see
	 * {@link #refreshColumnsAndDeclaredFilters(ColumnExistence, DefaultTableView, List)}; does
	 * nothing while there is no table.
	 */
	private Runnable _columnRefresh = () -> {
		// No table.
	};

	/**
	 * The observation of the channels the headings of the data columns of the current
	 * {@link #_tableControl} read, {@link Registration#NONE} while there is none.
	 */
	private Registration _headers = Registration.NONE;

	private final Set<Object> _selectedKeys = new java.util.LinkedHashSet<>();

	/**
	 * What was read while the cells of the rows of the edited table were built, by row, see
	 * {@link RowRecord}.
	 */
	private final Map<TLObject, RowRecord> _rowRecords = new IdentityHashMap<>();

	/**
	 * What was read while the subtotals in the header rows of the groups of the edited table were
	 * computed, by group.
	 */
	private final Map<GroupKey, GroupRecord> _groupRecords = new HashMap<>();

	/**
	 * What was read while the values of the groups of the edited table were displayed in their header
	 * rows.
	 */
	private final Map<GroupValue, CellRecord> _groupValues = new HashMap<>();

	/**
	 * The rows changed in the current interaction, see
	 * {@link #rowValueChanged(TLObject, TLStructuredTypePart)}.
	 */
	private final Set<TLObject> _changedRows = Collections.newSetFromMap(new IdentityHashMap<>());

	/** The attributes written in the form in the current interaction, on whatever object. */
	private final Set<TLStructuredTypePart> _changedParts = new HashSet<>();

	/** Whether values may have changed that are not among the {@link #_changedParts}. */
	private boolean _allChanged;

	/** Whether {@link #updateCells()} runs when the current interaction has completed. */
	private boolean _updateScheduled;

	/** Follows the values written elsewhere in the form, while this table is displayed. */
	private final FormControl.FieldChangeListener _formListener = (object, part) -> valueChanged(part);

	/**
	 * The model types of the rows the columns are resolved against, empty for the type of the
	 * binding, see {@link #setRowTypes(List)}.
	 */
	private List<TLStructuredType> _rowTypes = List.of();

	/** How the {@link #getAddRowCommand() add command} creates a row, see {@link #setRowCreation(RowCreation)}. */
	private RowCreation _creation = RowCreation.BINDING;

	/** The command adding a row, see {@link #getAddRowCommand()}. */
	private RowSetCommandModel _addRowCommand;

	/** The command removing the selected rows, see {@link #getRemoveSelectedRowsCommand()}. */
	private RowSetCommandModel _removeSelectedRowsCommand;

	/** The command switching the transfer of values on and off, see {@link #getTransferValuesCommand()}. */
	private RowSetCommandModel _transferValuesCommand;

	/** Whether values are transferred, see {@link #getTransferValuesCommand()}. */
	private boolean _valueTransfer;

	/**
	 * Offers the transfer of values in the cells of the table and transfers them, while values
	 * are transferred.
	 */
	private final TableViewControl.ValueTransferHandler<TLObject> _valueTransferHandler =
		new TableViewControl.ValueTransferHandler<>() {
			@Override
			public boolean offersTransfer(TLObject row, String column) {
				return transferableModel(row, column) != null;
			}

			@Override
			public void transferValue(TLObject row, String column) {
				RowSetTableControl.this.transferValue(row, column);
			}
		};

	/**
	 * The keys of the rows selected when the {@link #getTransferValuesCommand() transfer of values}
	 * was switched on, selected again when it is switched off.
	 */
	private final Set<Object> _selectionBeforeTransfer = new LinkedHashSet<>();

	/**
	 * The model of the choice of existing objects as new rows the toolbar of the panel shows, or
	 * {@code null} if it shows none, see {@link #offersRowChoice()}.
	 */
	private RowChoiceFieldModel _rowChoice;

	/**
	 * The edit of the rows one by one of a table editing its rows without a form, {@code null} for
	 * a table edited in a form.
	 */
	private final RowByRowEdit _rowEdit;

	/** The keys of the rows selected when the last new row was added in a table with a {@link #_rowEdit}. */
	private List<Object> _selectedBeforeAdd = List.of();

	/**
	 * The selected keys of the new row that was dropped, in whose place the {@link #_selectedBeforeAdd}
	 * are selected when the rows are read anew; empty for none.
	 */
	private Set<Object> _droppedKeys = Set.of();

	/**
	 * Creates a new {@link RowSetTableControl}.
	 *
	 * @param context
	 *        The view context (channels, model scope, React wiring).
	 * @param formModel
	 *        The model of the object holding the rows: the {@link FormControl} managing the editing
	 *        lifecycle, a model nested into a form such as an {@link ObjectFieldsControl}, or a
	 *        {@link ViewOnlyFormModel} displaying the rows only.
	 * @param binding
	 *        The row-set semantics (row objects, add, remove, commit).
	 * @param columns
	 *        The declarations of the data columns to display and edit.
	 * @param policy
	 *        Which rows are editable while the form is in edit mode.
	 */
	public RowSetTableControl(ViewContext context, FormModel formModel, RowSetBinding binding,
			List<ColumnDeclaration> columns, RowEditPolicy policy) {
		super(context, null, null, createToolbar(context), null, false, false, false);
		_context = context;
		_editor = new RowSetEditor(this, new Presentation(), formModel, binding);
		_columns = columns;
		_policy = policy;
		_rowEdit = null;
		initState();
	}

	/**
	 * Creates a {@link RowSetTableControl} of a table that edits its rows itself, without a form:
	 * each row is an edit of its own, see {@link RowByRowEdit}.
	 *
	 * @param context
	 *        The view context (channels, model scope, React wiring).
	 * @param lockHandler
	 *        Locks the object of the edited row, owned by the table alone.
	 * @param binding
	 *        The row-set semantics (row objects, add, remove).
	 * @param columns
	 *        The declarations of the data columns to display and edit.
	 * @param policy
	 *        Which rows are editable.
	 */
	public static RowSetTableControl forTable(ViewContext context, LockHandler lockHandler, RowSetBinding binding,
			List<ColumnDeclaration> columns, RowEditPolicy policy) {
		RowByRowEdit rowEdit = new RowByRowEdit(context, lockHandler);
		RowSetOwner owner = RowSetOwner.ofTable(rowEdit::rowStateChanged, rowEdit::rowStateChanged,
			rowEdit::inputLost, rowEdit.rights(), rowEdit.locks());
		return new RowSetTableControl(context, owner, rowEdit, binding, columns, policy);
	}

	private RowSetTableControl(ViewContext context, RowSetOwner owner, RowByRowEdit rowEdit, RowSetBinding binding,
			List<ColumnDeclaration> columns, RowEditPolicy policy) {
		super(context, null, null, createToolbar(context), null, false, false, false);
		_context = context;
		_editor = new RowSetEditor(this, new Presentation(), owner, binding);
		_columns = columns;
		_policy = policy;
		_rowEdit = rowEdit;
		rowEdit.setDisplay(new RowByRowEdit.Display() {
			@Override
			public RowSetEditSession session() {
				return RowSetTableControl.this.session();
			}

			@Override
			public void rowsChanged(Collection<TLObject> rows) {
				invalidateRows(rows);
			}

			@Override
			public void restart(RowByRowEdit.Focus focus) {
				restartRows(focus);
			}

			@Override
			public Collection<TLObject> selectedRows() {
				return RowSetTableControl.this.selectedRows();
			}

			@Override
			public boolean offersEditing() {
				return isEditing() && (offersRowCreation() || hasRows());
			}

			@Override
			public void newRowDropped(TLObject row) {
				Set<Object> dropped = new HashSet<>(_arrangement.keys(row));
				dropped.retainAll(_selectedKeys);
				if (!dropped.isEmpty()) {
					_droppedKeys = dropped;
				}
			}

			@Override
			public void focusError(TLObject row) {
				RowSetTableControl.this.focusError(row);
			}

			@Override
			public String description() {
				return _fallbackTitle;
			}
		});
		AnyChangeObserver.bind(this, context, rowEdit.rights()::recheck);
		initState();
	}

	/**
	 * Creates a {@link RowSetTableControl} displaying the given running session.
	 *
	 * <p>
	 * The table displays and edits the rows of the session, which outlives the table.
	 * </p>
	 *
	 * @param context
	 *        The view context (channels, model scope, React wiring).
	 * @param session
	 *        The session editing the rows.
	 * @param columns
	 *        The declarations of the data columns to display and edit.
	 * @param policy
	 *        Which rows are editable while the session runs.
	 */
	public RowSetTableControl(ViewContext context, RowSetEditSession session, List<ColumnDeclaration> columns,
			RowEditPolicy policy) {
		super(context, null, null, createToolbar(context), null, false, false, false);
		_context = context;
		_editor = new RowSetEditor(this, new Presentation(), session);
		_columns = columns;
		_policy = policy;
		_rowEdit = null;
		initState();
	}

	/**
	 * Sets the model types of the rows, which the columns are resolved against.
	 *
	 * <p>
	 * A table displaying rows of several types resolves an attribute column at the first of these
	 * types holding the attribute, see {@link ColumnResolution}. Without types, the columns are
	 * resolved against the {@link RowSetBinding#getRowType() row type of the binding}.
	 * </p>
	 *
	 * @param rowTypes
	 *        The model types of the rows, in their order, or an empty list.
	 */
	public void setRowTypes(List<TLStructuredType> rowTypes) {
		_rowTypes = List.copyOf(rowTypes);
	}

	/**
	 * Sets whether the table offers, in addition to its columns, the further columns of its row
	 * types in the column selection, see
	 * {@link ColumnDeclarations#offeredColumns(Collection, List)}.
	 *
	 * <p>
	 * By default, the table has the columns it is built with only: a creator deciding itself what
	 * the table offers passes the offered columns among them.
	 * </p>
	 *
	 * <p>
	 * A declared column covers its attribute also where it does not exist (see
	 * {@link com.top_logic.layout.view.table.ExistsIfConfig#getExistsIf()}): such an attribute is
	 * neither displayed nor offered.
	 * </p>
	 *
	 * @see com.top_logic.layout.view.table.OfferColumnsConfig#getOfferColumns()
	 */
	public void setOffersFurtherColumns(boolean value) {
		_offersFurtherColumns = value;
	}

	/**
	 * Builds the initial table.
	 *
	 * <p>
	 * Must be called after construction and configuration, see {@link RowSetEditor#init()}.
	 * </p>
	 */
	public void init() {
		_editor.init();
	}

	/**
	 * The displayed session, or {@code null} while no session runs.
	 */
	public RowSetEditSession session() {
		return _editor.session();
	}

	/**
	 * Adds a new row of the only type offered for new rows to the row set, initialized by the given
	 * function, without selecting it.
	 *
	 * @see RowSetEditor#addRow(Consumer)
	 */
	public TLObject addRow(Consumer<TLObject> initializer) {
		return _editor.addRow(initializer);
	}

	/**
	 * The form the rows are edited in, {@code null} for a table editing its rows itself.
	 */
	private FormControl formControl() {
		return _editor.formControl();
	}

	/**
	 * The row-set semantics of the table.
	 */
	private RowSetBinding binding() {
		return _editor.binding();
	}

	/**
	 * The field model holding the edited row list, {@code null} while no session runs.
	 */
	private CompositionFieldModel fieldModel() {
		return _editor.fieldModel();
	}

	/**
	 * Whether an edit session is running.
	 */
	private boolean isEditing() {
		return _editor.isEditing();
	}

	/**
	 * Whether an edit session is running in which the rows may be changed.
	 */
	private boolean isEditable() {
		return _editor.isEditable();
	}

	/**
	 * The row model tracking the given row object, {@code null} if unknown.
	 */
	private CompositionRowModel findRowModel(TLObject rowObject) {
		return _editor.findRowModel(rowObject);
	}

	/**
	 * Builds the editable control for a cell: the control the column's {@link CellEditing} says the
	 * value is entered with, bound to the field model of that cell, see
	 * {@link RowSetEditSession#cellModel(TLObject, ColumnSetup)}.
	 *
	 * @return The editable cell control, or {@code null} if the cell cannot be edited (the column
	 *         offers no edit on this row, or the row is not part of the session).
	 */
	private ReactControl buildEditCellControl(ReactContext context, TLObject row, ColumnSetup column) {
		RowSetEditSession session = session();
		if (session == null) {
			return null;
		}
		BoundFieldModel cellFieldModel = session.cellModel(row, column);
		if (cellFieldModel == null) {
			return null;
		}
		return column.createEditControl(context, row, cellFieldModel);
	}

	private void initState() {
		_addRowCommand = new RowSetCommandModel(COMMAND_ADD_ROW,
			Resources.getInstance().getString(I18NConstants.ATTRIBUTE_TABLE_ADD), Icons.ATTRIBUTE_TABLE_ADD,
			this::rowCreationState, this::addRowOfChosenType);
		_removeSelectedRowsCommand = new RowSetCommandModel(COMMAND_REMOVE_SELECTED_ROWS,
			Resources.getInstance().getString(I18NConstants.TABLE_REMOVE_SELECTED_ROWS),
			Icons.ATTRIBUTE_TABLE_DELETE, this::selectedRowsRemovalState, context -> removeSelectedRows());
		updateRemoveCommand();
		String transferValues = Resources.getInstance().getString(I18NConstants.TABLE_TRANSFER_VALUES);
		_transferValuesCommand = new RowSetCommandModel(COMMAND_TRANSFER_VALUES, transferValues,
			Icons.TABLE_TRANSFER_VALUES, this::valueTransferState, context -> setValueTransfer(!_valueTransfer));
		_transferValuesCommand.setDisplay(transferValues,
			Resources.getInstance().getString(I18NConstants.TABLE_TRANSFER_VALUES.tooltip()),
			Icons.TABLE_TRANSFER_VALUES);
		_transferValuesCommand.setToggle(() -> _valueTransfer);

		// Row-set tables should span the full form row.
		setFullLine(true);

		updateFill();
	}

	@Override
	protected void onAttach() {
		super.onAttach();
		_arrangement.attach(_context.getModelScope());
		observeRowInputs();
		observeCreationInputs();
		if (formControl() != null) {
			formControl().addFieldChangeListener(_formListener);
		}
		if (_rowEdit != null) {
			_rowEdit.observeLocks();
		}
		// Catches up with what changed while the table was not displayed.
		allValuesChanged();
	}

	@Override
	protected void onDetach() {
		// Pause the observation rather than dropping it: the table keeps its rows while it is not
		// displayed, and becoming displayed again resumes observing. Dropping it is reserved for a
		// table rebuild and for disposal, where a new observation begins (or none at all).
		_arrangement.detach();
		stopObservingRowInputs();
		stopObservingCreationInputs();
		if (formControl() != null) {
			formControl().removeFieldChangeListener(_formListener);
		}
		if (_rowEdit != null) {
			_rowEdit.ignoreLocks();
		}
		super.onDetach();
	}

	/**
	 * Pushes the bound attribute's validation error to the panel display.
	 *
	 * <p>
	 * Like regular fields, the error only becomes visible once the field model is revealed - on
	 * user interaction or on a save attempt.
	 * </p>
	 */
	private void updateCompositionErrorDisplay() {
		CompositionFieldModel fieldModel = fieldModel();
		if (fieldModel != null && fieldModel.hasError()) {
			setErrorMessage(Resources.getInstance().getString(fieldModel.getError()));
		} else {
			setErrorMessage(null);
		}
	}

	/**
	 * Sets the panel title used when the binding has no bound attribute to derive a label from.
	 */
	public void setFallbackTitle(String fallbackTitle) {
		_fallbackTitle = fallbackTitle;
	}

	/**
	 * Sets the panel title of a {@link #setTitled titled} table in place of the label of the bound
	 * attribute, {@code null} for that label.
	 */
	public void setFieldTitle(String fieldTitle) {
		_fieldTitle = fieldTitle;
	}

	/**
	 * Sets whether the table renders framed: with the bound attribute's label as panel title and
	 * row creation as an Add button in its own toolbar. A frameless table shows neither; its
	 * creator offers row creation through the enclosing command scope.
	 *
	 * <p>
	 * A framed table is a field among others: its panel is sized by its content and ends the fill
	 * chain, so the table shows all its rows and the enclosing form or dialog scrolls. A frameless
	 * table is a region of its own: it fills the height its container offers, so the table bounds
	 * its scroll viewport and scrolls internally. In the scrolling column of the stacked panes of a
	 * split panel, a frameless table shows all its rows as well.
	 * </p>
	 */
	public void setFramed(boolean framed) {
		_framed = framed;
		updateFill();
		if (_tableControl != null) {
			_tableControl.setNaturalHeight(framed);
		}
	}

	/**
	 * Sets whether a table in a form only displays its rows, also while the form is edited: it offers
	 * no command changing them, and none of its cells is an input.
	 *
	 * <p>
	 * Must be called before {@link #init()}.
	 * </p>
	 *
	 * @see RowSetEditor#setReadOnly(boolean)
	 */
	public void setReadOnly(boolean readOnly) {
		_editor.setReadOnly(readOnly);
	}

	/**
	 * Sets whether a {@link #setFramed framed} table shows the label of the bound attribute as its
	 * title.
	 *
	 * <p>
	 * A table without title keeps the rest of its frame - its toolbar with the Add button, the
	 * explanation of the attribute. It stands where the place of use already names the attribute,
	 * e.g. in a group titled with the label of the attribute.
	 * </p>
	 */
	public void setTitled(boolean titled) {
		_titled = titled;
	}

	/**
	 * Sets whether the panel {@link #setFill(Boolean) fills} for the current {@link #setFramed
	 * framed} setting: a framed table is content-sized, a frameless one follows its table, which
	 * fills wherever a height is offered.
	 */
	private void updateFill() {
		setFill(_framed ? Boolean.FALSE : null);
	}

	/**
	 * Configures the detail dialog opened from each row's detail button. Without it, no detail
	 * column is shown.
	 */
	public void setDetailDialog(AttributeTableElement.DetailDialogConfig detailDialogConfig) {
		_detailDialogConfig = detailDialogConfig;
	}

	/**
	 * Enables the personalization of the table (the displayed columns, their order and widths, the
	 * sort, the filters) under the given key.
	 *
	 * <p>
	 * Without a personalization, the choices of the user last as long as this control: they survive
	 * the switch between view and edit mode, but are not stored.
	 * </p>
	 */
	public void setPersonalization(ViewStateStore store, TableId tableId) {
		setPersonalization(store, part -> tableId);
	}

	/**
	 * Enables the personalization of the table (the displayed columns, their order and widths, the
	 * sort, the filters) under a key derived from the attribute holding the rows.
	 *
	 * <p>
	 * The personalization is kept in the store when the table is built again - for another mode of
	 * the form, after a save - so that the columns the user chose stay displayed.
	 * </p>
	 *
	 * @param store
	 *        Where the personalization is kept.
	 * @param tableId
	 *        The key of the table, computed from the {@link RowSetBinding#getBoundPart() bound
	 *        attribute} whenever the table is built; the attribute is {@code null} for rows no
	 *        attribute holds or an attribute not resolved yet. With a result of {@code null}, the
	 *        choices of the user last as long as this control.
	 */
	public void setPersonalization(ViewStateStore store, Function<? super TLStructuredTypePart, TableId> tableId) {
		_store = store;
		_tableId = tableId;
	}

	/**
	 * Offers named filters: the criteria the table declares, materialized over its columns by the
	 * given function, plus the ones the user saves themselves.
	 *
	 * @param declaredFilters
	 *        Materializes the declared filters over the table's columns, called whenever the columns
	 *        are rebuilt and whenever the rows are refreshed - the criteria a table declares can
	 *        depend on the inputs it is refreshed for. It is given the names of the columns the
	 *        access rights of the user withhold now, see {@link ColumnExistence#withheldColumns()},
	 *        on which no declared filter may filter.
	 * @param filterStore
	 *        Where the filters the user saves under a name are persisted, or {@code null} to offer
	 *        only the declared ones.
	 * @param initialFilter
	 *        The {@link NamedFilter#id() identifier} of the filter the table is filtered by until a
	 *        personalization of its own exists, or {@code null} to start out unfiltered.
	 */
	public void setNamedFilters(
			BiFunction<List<? extends Column<?, ?>>, Set<String>, List<NamedFilter>> declaredFilters,
			NamedFilterStore filterStore, String initialFilter) {
		_declaredFilters = declaredFilters;
		_filterStore = filterStore;
		_initialFilter = initialFilter;
	}

	/**
	 * Binds the table's filtering two-way to the given channels through a
	 * {@link TableFilterBinding}: the named filter it matches, and the text it searches for.
	 *
	 * <p>
	 * To be called before {@link #init()}: the binding is established for each
	 * {@link TableViewControl} this control builds.
	 * </p>
	 *
	 * @param activePreset
	 *        The channel holding the name of the matched filter, {@code null} to leave it
	 *        unpublished.
	 * @param searchTerm
	 *        The channel holding the searched text, {@code null} to leave it unpublished.
	 */
	public void setFilterChannels(ViewChannel activePreset, ViewChannel searchTerm) {
		_activePresetChannel = activePreset;
		_searchTermChannel = searchTerm;
	}

	/**
	 * Publishes the row objects the table displays, in display order, on the given channel
	 * through a {@link DisplayedRowsBinding}: the stored objects of the rows, also while they are
	 * edited, see {@link RowArrangement#channelObjects()}.
	 *
	 * <p>
	 * To be called before {@link #init()}: the binding is established for each
	 * {@link TableViewControl} this control builds.
	 * </p>
	 *
	 * @param displayedRows
	 *        The channel receiving the displayed row objects, {@code null} to leave them
	 *        unpublished.
	 */
	public void setDisplayedRowsChannel(ViewChannel displayedRows) {
		_displayedRowsChannel = displayedRows;
	}

	/**
	 * Whether the table displays its filter bar.
	 *
	 * @see TableViewControl#setFilterBar(boolean)
	 */
	public void setFilterBar(boolean filterBar) {
		_filterBar = filterBar;
	}

	/**
	 * Whether the table tells below its rows how many it has.
	 *
	 * @see TableViewControl#setRowCount(boolean)
	 */
	public void setRowCount(boolean rowCount) {
		_rowCount = rowCount;
	}

	/**
	 * The order the rows are displayed in until the user sorts the table themselves.
	 */
	public void setDefaultSort(SortSpec defaultSort) {
		_defaultSort = defaultSort;
	}

	/**
	 * How many of the leading data columns stay in place while the table is scrolled horizontally.
	 *
	 * <p>
	 * Counted among the data columns: a leading action column (the detail button) is carried along,
	 * because it sits left of them all.
	 * </p>
	 */
	public void setFixedColumns(int fixedColumns) {
		_fixedColumns = fixedColumns;
	}

	/**
	 * Binds the table's selection two-way to the given channel, see
	 * {@link RowArrangement#bindSelection(TableViewControl, ViewChannel)}.
	 *
	 * <p>
	 * The channel holds the stored objects of the selected rows, in view mode and in edit mode, and
	 * never a new row that is not saved yet: such a row is selected in the table only, and its
	 * stored object is written to the channel once it is saved.
	 * </p>
	 *
	 * <p>
	 * To be called before {@link #init()}: the binding is established for each
	 * {@link TableViewControl} this control builds.
	 * </p>
	 */
	public void setSelectionChannel(ViewChannel selectionChannel) {
		_selectionChannel = selectionChannel;
		if (_rowEdit != null && selectionChannel != null) {
			_rowEdit.setSelection(selectionChannel, this::keepsEditedRow);
		}
	}

	/**
	 * Whether writing the given value to the {@link #setSelectionChannel(ViewChannel) selection
	 * channel} leaves the edited row selected. A selection the table displays already is its own,
	 * the row left with it was saved.
	 */
	private boolean keepsEditedRow(Object selection) {
		TLObject row = _rowEdit.editedRow();
		if (row == null || _tableControl == null) {
			return true;
		}
		// The channel names objects, a tree displays each of them at any number of places.
		ChannelObjects channelObjects = _arrangement.channelObjects();
		return channelObjects.isDisplayed(TreePlaces.objects(_tableControl.getSelectedKeys()), selection)
			|| TreePlaces.objects(channelObjects.toKeys(selection)).contains(row);
	}

	/**
	 * Sets whether the user may select one row at a time, or any number of them.
	 *
	 * <p>
	 * To be called before {@link #init()}: the mode is part of the initial state of each
	 * {@link TableViewControl} this control builds, and it decides how the selection reaches the
	 * {@link #setSelectionChannel(ViewChannel) selection channel} - one selected row as that row's
	 * stored object, several as the set of them.
	 * </p>
	 */
	public void setSelectionMode(SelectionMode selectionMode) {
		_selectionMode = selectionMode;
	}

	/**
	 * Enables automatic row refresh outside edit sessions: the row function is re-evaluated when an
	 * observed object or input channel changes.
	 *
	 * <p>
	 * An input change that leaves the rows as they are - a change of a row-independent input, or
	 * of a cell-independent input yielding the same rows - keeps the cells: only the criteria of
	 * the declared filters are resolved again, and the rows are pushed again for their
	 * {@link #setRowCssClass(Function) CSS class} and their {@link #setRowColor(Function) color
	 * role}, where one is set. A change of any other input builds the cells again.
	 * </p>
	 *
	 * @param rowFunction
	 *        Computes the row objects from the values of all input channels, in their order.
	 * @param observedTypes
	 *        Types whose object changes trigger a refresh.
	 * @param inputChannels
	 *        Channels whose values the row function is called with.
	 * @param rowIndependentInputs
	 *        Those of the input channels whose changes cannot change the rows, e.g. the table's
	 *        own selection channel; their changes do not re-evaluate the row function.
	 * @param cellIndependentInputs
	 *        Those of the input channels no cell reads; a change of one of them that yields the
	 *        same rows keeps the cells.
	 * @param cellInputs
	 *        Channels the cells read that are no input channels; a change of one of them builds
	 *        the cells again and filters the rows anew, without computing the rows again.
	 *
	 * @see ListRowArrangement#ListRowArrangement(Function, Set, List, List, List, List)
	 */
	public void setRowRefresh(Function<Object[], Collection<?>> rowFunction,
			Set<TLStructuredType> observedTypes, List<ViewChannel> inputChannels,
			List<ViewChannel> rowIndependentInputs, List<ViewChannel> cellIndependentInputs,
			List<ViewChannel> cellInputs) {
		_arrangement = new ListRowArrangement(rowFunction, observedTypes, inputChannels, rowIndependentInputs,
			cellIndependentInputs, cellInputs);
	}

	/**
	 * Sets how the rows are arranged: where the {@link RowSource} of each table this control builds
	 * takes them from, how they follow the model outside an edit session, and how the selection is
	 * bound to them.
	 *
	 * <p>
	 * To be called before {@link #init()}, instead of
	 * {@link #setRowRefresh(Function, Set, List, List, List, List)}, which sets a
	 * {@link ListRowArrangement}.
	 * </p>
	 */
	public void setRowArrangement(RowArrangement arrangement) {
		_arrangement = arrangement;
	}

	/**
	 * Sets how the {@link #getAddRowCommand() add command} creates a row, {@link RowCreation#BINDING}
	 * by default.
	 *
	 * <p>
	 * To be called before {@link #init()}.
	 * </p>
	 */
	public void setRowCreation(RowCreation creation) {
		_creation = creation;
	}

	/**
	 * Sets the grouping the table starts with: one collapsible header row per value of the grouped
	 * column, aggregating the other columns over its rows.
	 *
	 * <p>
	 * To be called before {@link #init()}: the grouping is part of the initial state of each
	 * {@link TableViewControl} this control builds, so a grouping the user chose (and which is
	 * persisted under the table's identity) wins over it.
	 * </p>
	 *
	 * @param grouping
	 *        Computes the grouping from the columns built for the current user, called whenever the
	 *        columns are rebuilt - a declared grouping column the access rights of the user withhold
	 *        is not among them, see
	 *        {@link ColumnDeclarations#grouping(com.top_logic.basic.Log, String, GroupSpec, Collection, List)}.
	 */
	public void setGrouping(Function<List<? extends Column<?, ?>>, GroupSpec> grouping) {
		_grouping = grouping;
	}

	/**
	 * Sets what a row activation runs - a double-click on the row, or {@code Enter} while the row
	 * carries the keyboard cursor.
	 *
	 * <p>
	 * To be called before {@link #init()}: the handler is installed on each
	 * {@link TableViewControl} this control builds.
	 * </p>
	 *
	 * @see TableViewControl#setActivationHandler(TableViewControl.ActivationHandler)
	 */
	public void setActivationHandler(TableViewControl.ActivationHandler<TLObject> handler) {
		_activationHandler = handler;
	}

	/**
	 * Sets columns to append behind the ones this control builds itself.
	 *
	 * <p>
	 * The hook for what a caller offers on every row - the per-row buttons of a
	 * {@link com.top_logic.layout.view.table.RowCommandColumn}, say. The columns are appended
	 * whenever the table is (re-)built, so they survive the switch between view and edit mode.
	 * </p>
	 *
	 * <p>
	 * To be called before {@link #init()}.
	 * </p>
	 *
	 * @param columns
	 *        The columns to append, in display order.
	 */
	public void setTrailingColumns(List<? extends Column<TLObject, ?>> columns) {
		_trailingColumns = columns;
	}

	/**
	 * Names the {@link #setTrailingColumns(List) trailing columns} offering the activation of their
	 * row, see {@link TableViewControl#setActivationColumns(Collection)}. Takes effect when the table
	 * is built next.
	 *
	 * @param columns
	 *        The names of the columns, empty for none.
	 */
	public void setActivationColumns(Collection<String> columns) {
		_activationColumns = columns;
	}

	/**
	 * The renderers writing the values of the data columns into an Excel export, by column name; a
	 * column without an entry is written by the default renderer.
	 *
	 * <p>
	 * Follows the columns the table is currently built with, which differ between view and edit
	 * mode.
	 * </p>
	 */
	public Map<String, ExcelCellRenderer> getExportRenderers() {
		return ColumnDeclarations.exportRenderers(_dataSetups);
	}

	/**
	 * Sets the function computing the CSS class of a data row from its row object.
	 *
	 * <p>
	 * To be called before {@link #init()}: the function is installed on each
	 * {@link DefaultTableView} this control builds, so it survives the switch between view and
	 * edit mode.
	 * </p>
	 *
	 * @param rowCssClass
	 *        The function answering the class of a row object, or {@code null} for none.
	 *
	 * @see DefaultTableView#setRowCssClass(Function)
	 */
	public void setRowCssClass(Function<? super TLObject, String> rowCssClass) {
		_rowCssClass = rowCssClass;
	}

	/**
	 * Sets the function computing the color role of a data row from its row object.
	 *
	 * <p>
	 * To be called before {@link #init()}: the function is installed on each
	 * {@link DefaultTableView} this control builds, so it survives the switch between view and
	 * edit mode.
	 * </p>
	 *
	 * @param rowColor
	 *        The function answering the role of a row object, or {@code null} for none.
	 *
	 * @see DefaultTableView#setRowColor(Function)
	 */
	public void setRowColor(Function<? super TLObject, ValueColor> rowColor) {
		_rowColor = rowColor;
	}

	/**
	 * Sets which rows can be edited at all.
	 *
	 * <p>
	 * A refused row shows all of its cells read-only, whatever its columns offer, and cannot be
	 * removed: it has no delete button, and the {@link #getRemoveSelectedRowsCommand() removal of
	 * the selected rows} cannot be executed while it is selected. Rows can still be added below
	 * it. Takes effect when the columns are built next.
	 * </p>
	 *
	 * @param rowEditable
	 *        Whether a row can be edited, {@code null} for every row the columns offer the edit
	 *        on.
	 */
	public void setRowEditable(Predicate<Object> rowEditable) {
		_rowEditable = rowEditable;
	}

	/**
	 * Restricts which rows can be selected and activated, see
	 * {@link TableViewControl#setSelectable(Predicate)}.
	 *
	 * <p>
	 * The condition is asked for a row as it is currently edited, and asked again when an edited
	 * value or an input of the table changes. A row it refuses then leaves the selection and the
	 * {@link #setSelectionChannel(ViewChannel) selection channel}. Two kinds of rows can be selected
	 * whatever the condition says:
	 * </p>
	 *
	 * <ul>
	 * <li>a row added while the rows are edited, until it is saved,</li>
	 * <li>a row with unsaved changes, where the user edits a row by selecting it (see
	 * {@link RowEditPolicy#SELECTED}), or the table saves a row when the user leaves it (see
	 * {@link #getRowEdit()}): the user would otherwise lose the row by an input made in it.</li>
	 * </ul>
	 *
	 * <p>
	 * Takes effect when the table is built next.
	 * </p>
	 *
	 * @param selectable
	 *        Whether a row can be selected, {@code null} for every row.
	 */
	public void setSelectable(Predicate<Object> selectable) {
		_selectable = selectable;
	}

	/**
	 * Names the channels read by the functions that are computed with every push of the rows: the
	 * {@link #setRowCssClass(Function) CSS class} and the {@link #setRowColor(Function) color role}
	 * of a row, the {@link #setSubtreeSelection(SubtreeSelection) rules of the subtree selection} and
	 * the {@link #setSelectable(Predicate) condition of the selection}.
	 *
	 * <p>
	 * A change of such a channel, or of an object it holds, pushes the rows again while they are
	 * edited, where the rows themselves do not follow their inputs. Neither the rows nor their cells
	 * are built again. Outside an edit session, the {@link #setRowArrangement(RowArrangement)
	 * arrangement} observing the rows reports the change.
	 * </p>
	 *
	 * @param inputs
	 *        The channels, empty (the default) for functions reading none.
	 */
	public void setRowInputs(List<ViewChannel> inputs) {
		stopObservingRowInputs();
		_rowInputs = inputs;
		_rowInputObserver =
			inputs.isEmpty() ? null : new ChannelObjectObserver(inputs, Set.of(), this::rowInputChanged);
		if (isAttached()) {
			observeRowInputs();
		}
	}

	private void observeRowInputs() {
		if (_rowInputObserver != null) {
			_rowInputRegistration = ChannelInputs.observe(_rowInputs, this::rowInputChanged);
			_rowInputObserver.attach(_context.getModelScope());
			// The channels may have changed while the table was not displayed.
			rowInputChanged();
		}
	}

	private void stopObservingRowInputs() {
		_rowInputRegistration.dispose();
		_rowInputRegistration = Registration.NONE;
		if (_rowInputObserver != null) {
			_rowInputObserver.detach();
		}
	}

	/**
	 * Names the channels that decide where a new row is created, see
	 * {@link RowSetBinding#getRowPlace(TLObject)}.
	 *
	 * <p>
	 * A change of such a channel, or of an object it holds, decides again whether adding and copying
	 * a row is offered. The rows and their cells stay.
	 * </p>
	 *
	 * @param inputs
	 *        The channels, empty (the default) where no channel decides about it.
	 */
	public void setCreationInputs(List<ViewChannel> inputs) {
		stopObservingCreationInputs();
		_creationInputs = inputs;
		_creationInputObserver =
			inputs.isEmpty() ? null : new ChannelObjectObserver(inputs, Set.of(), this::creationInputChanged);
		if (isAttached()) {
			observeCreationInputs();
		}
	}

	private void observeCreationInputs() {
		if (_creationInputObserver != null) {
			_creationInputRegistration = ChannelInputs.observe(_creationInputs, this::creationInputChanged);
			_creationInputObserver.attach(_context.getModelScope());
			// The channels may have changed while the table was not displayed.
			creationInputChanged();
		}
	}

	private void stopObservingCreationInputs() {
		_creationInputRegistration.dispose();
		_creationInputRegistration = Registration.NONE;
		if (_creationInputObserver != null) {
			_creationInputObserver.detach();
		}
	}

	private void creationInputChanged() {
		_addRowCommand.fireStateChanged();
		if (_rowEdit != null) {
			_rowEdit.rowStateChanged();
		}
		if (isEditing()) {
			// Which rows are copied is decided with their cells.
			allValuesChanged();
			DeliveryScope.afterInteraction(this::updateCopyColumn);
		}
	}

	/**
	 * Builds the table again, if copying a row is offered now and was not before, or the other way
	 * round.
	 */
	private void updateCopyColumn() {
		if (_tableControl == null || !isEditing() || !session().isEditable() || _hasCopyColumn == offersRowCopy()) {
			return;
		}
		if (_rowEdit != null) {
			_rowEdit.rowsOutdated();
		} else {
			buildContent(session().currentRows(), true);
		}
	}

	private void rowInputChanged() {
		if (isEditing() && _tableControl != null) {
			repaintForInputs();
		}
	}

	/**
	 * Pushes the rows again, if something computed with every push may read the
	 * {@link #setRowInputs(List) inputs}.
	 */
	private void repaintForInputs() {
		if (_selectable != null) {
			// Pushes the rows as well.
			updateSelectability();
		} else if (_rowCssClass != null || _rowColor != null || _subtreeSelection != null) {
			_tableControl.repaintRows();
		}
	}

	/**
	 * Whether the given row can be selected now, see {@link #setSelectable(Predicate)}.
	 */
	private boolean isSelectable(TLObject row) {
		RowSetEditSession session = isEditing() ? session() : null;
		if (session != null && session.isAdded(row)) {
			return true;
		}
		if (_selectable.test(row)) {
			return true;
		}
		return session != null && (_policy == RowEditPolicy.SELECTED || _rowEdit != null) && session.isRowDirty(row);
	}

	/**
	 * Sets the rules by which the checkbox of a row selects the rows below it in a table whose rows
	 * form a tree, see {@link TableViewControl#setSubtreeSelection(SubtreeSelection)}.
	 *
	 * <p>
	 * The rules are taken to read the inputs of the table: a change of an input the rows stay
	 * unchanged for computes the state of the checkboxes again. Takes effect when the table is
	 * built next.
	 * </p>
	 *
	 * @param subtreeSelection
	 *        The rules, {@code null} for every row below a row counting for its subtree.
	 */
	public void setSubtreeSelection(SubtreeSelection<TLObject> subtreeSelection) {
		_subtreeSelection = subtreeSelection;
	}

	/**
	 * Whether the given row can be removed from the table while it is edited: the
	 * {@link #setRowEditable(Predicate) row condition} accepts it, and the current user may remove
	 * it. A table editing its rows itself deletes a removed row at once, see
	 * {@link RowByRowEdit#mayDelete(Object)}, so its object must not refuse the deletion either, see
	 * {@link RowByRowEdit#deleteVeto(Object)}. In a form, the remove semantics of the binding decide,
	 * see {@link RowSetEditSession#mayRemove(TLObject)}, and whether the object refuses its deletion
	 * is checked when the form is saved. Nothing is asked about a row whose object is deleted
	 * already.
	 */
	public boolean isRemovable(Object row) {
		Removal removal = removal(row);
		return removal.offered() && removal.refusal() == null;
	}

	private Removal removal(Object row) {
		if (DeletedObjects.isDeleted(row)) {
			return Removal.POSSIBLE;
		}
		if (_rowEditable != null && !_rowEditable.test(row)) {
			return new Removal(false, I18NConstants.ERROR_ROW_NOT_EDITABLE);
		}
		ResKey denied = removeRefusal(row);
		if (denied != null) {
			return new Removal(false, denied);
		}
		return new Removal(true, _rowEdit == null ? null : _rowEdit.deleteVeto(row));
	}

	/**
	 * Decision about the removal of a row.
	 *
	 * @param offered
	 *        Whether the row has a button for its removal. Without the right to remove it, there is
	 *        none.
	 * @param refusal
	 *        Why the row cannot be removed, {@code null} if it can be.
	 */
	private record Removal(boolean offered, ResKey refusal) {
		static final Removal POSSIBLE = new Removal(true, null);
	}

	/**
	 * Why the access rights or an approval rule keep the current user from removing the given row,
	 * {@code null} if they do not.
	 */
	private ResKey removeRefusal(Object row) {
		if (_rowEdit != null) {
			return _rowEdit.deleteRefusal(row);
		}
		RowSetEditSession session = session();
		return session == null || !(row instanceof TLObject rowObject) ? null : session.removeRefusal(rowObject);
	}

	/**
	 * The inner {@link TableViewControl}, or {@code null} if not yet initialized.
	 */
	public TableViewControl<TLObject> getTableControl() {
		return _tableControl;
	}

	/**
	 * Activates the row displaying the given object in the current inner table, as a double-click
	 * on that row does: the row becomes the selection, then the
	 * {@link #setActivationHandler(TableViewControl.ActivationHandler) activation handler} runs.
	 *
	 * @param row
	 *        The object of the row to activate.
	 * <p>
	 * Before {@link #init()} or when no row displays the object, nothing happens.
	 * </p>
	 *
	 * @see TableViewControl#activate(Object)
	 */
	public void activate(TLObject row) {
		TableViewControl<TLObject> table = _tableControl;
		if (table == null) {
			return;
		}
		table.activate(row);
	}

	/**
	 * Adds a new row to the table, see {@link #getAddRowCommand()}.
	 */
	@ReactCommandHandler(CMD_ADD_ROW)
	void handleAddRow(ReactContext context) {
		_addRowCommand.executeCommand(context);
	}

	/**
	 * The command adding a row to the table while it is edited.
	 *
	 * <p>
	 * The command is offered while the table creates rows in the running session (see
	 * {@link RowCreation#offersCreation(RowSetEditSession)}), and executable while the
	 * {@link #createTypes() types offered for new rows} are not empty. With a single type, it adds
	 * a row of that type. With several, it opens a menu listing the types by their labels, placed
	 * at the button the command was triggered from (see {@link CommandTrigger}), and adds a row of
	 * the type the user chooses. The new row is selected and displayed: the rows holding it are
	 * expanded, see {@link RowArrangement#ancestorKeys(Object)}.
	 * </p>
	 *
	 * <p>
	 * A {@link #setFramed framed} table shows the command as Add button in its own toolbar; the
	 * creator of a frameless table offers it through the enclosing command scope.
	 * </p>
	 */
	public CommandModel getAddRowCommand() {
		return _addRowCommand;
	}

	private boolean offersRowCreation() {
		RowSetEditSession session = session();
		return isEditing() && session.isEditable() && _creation.offersCreation(session);
	}

	/**
	 * Whether the table has rows, displayed or not.
	 */
	private boolean hasRows() {
		return isEditing() && !session().currentRows().isEmpty();
	}

	/**
	 * The types the user may choose from for a new row, for the rows selected now, see
	 * {@link RowCreation#createTypes(RowSetEditSession, List)}; empty while no edit session is
	 * running.
	 */
	public List<TLClass> createTypes() {
		if (!isEditing()) {
			return List.of();
		}
		return _creation.createTypes(session(), selectedRows());
	}

	/**
	 * The row objects of the selected rows, in the order of their selection.
	 */
	private List<TLObject> selectedRows() {
		return rowsOf(_selectedKeys);
	}

	/**
	 * The row objects of the rows with the given keys, each once: a tree may hold an object at
	 * several places.
	 */
	private List<TLObject> rowsOf(Collection<?> keys) {
		List<TLObject> rows = new ArrayList<>(keys.size());
		Set<TLObject> seen = Collections.newSetFromMap(new IdentityHashMap<>());
		for (Object key : keys) {
			TLObject row = _arrangement.row(key);
			if (row != null && seen.add(row)) {
				rows.add(row);
			}
		}
		return rows;
	}

	/**
	 * Those of the given rows that are displayed in none of the rows with the given other keys. The
	 * other keys may be those of a session that has ended: another row of the same object counts.
	 */
	private List<TLObject> rowsWithout(Collection<?> keys, Collection<?> otherKeys) {
		Set<TLObject> others = new HashSet<>(rowsOf(otherKeys));
		List<TLObject> result = new ArrayList<>(rowsOf(keys));
		result.removeIf(others::contains);
		return result;
	}

	/**
	 * The command saving the edited row of a table that edits its rows itself, see
	 * {@link RowByRowEdit#getSaveCommand()}; {@code null} for a table edited in a form.
	 */
	public CommandModel getSaveRowCommand() {
		return _rowEdit == null ? null : _rowEdit.getSaveCommand();
	}

	/**
	 * The command discarding the changes of the edited row of a table that edits its rows itself,
	 * see {@link RowByRowEdit#getDiscardCommand()}; {@code null} for a table edited in a form.
	 */
	public CommandModel getDiscardRowCommand() {
		return _rowEdit == null ? null : _rowEdit.getDiscardCommand();
	}

	/**
	 * The edit of the rows one by one of a table that edits its rows itself, {@code null} for a
	 * table edited in a form.
	 */
	public RowByRowEdit getRowEdit() {
		return _rowEdit;
	}

	/**
	 * Removes the given row: in a table edited in a form, from the row set, which applies its
	 * remove semantics when the form is saved; in a table editing its rows itself, by deleting it at
	 * once, after asking the user, see {@link RowByRowEdit#delete(Collection)}.
	 */
	public void removeRow(TLObject rowObject) {
		if (_rowEdit != null) {
			_rowEdit.delete(List.of(rowObject));
			return;
		}
		_editor.removeRow(rowObject);
	}

	/**
	 * Removes the given rows at once, see {@link #removeRow(TLObject)}.
	 */
	public void removeRows(Collection<? extends TLObject> rowObjects) {
		if (_rowEdit != null) {
			_rowEdit.delete(rowObjects);
			return;
		}
		_editor.removeRows(rowObjects);
	}

	/**
	 * Builds the cells of the given rows again.
	 */
	private void invalidateRows(Collection<TLObject> rows) {
		if (_tableControl == null) {
			return;
		}
		List<Object> keys = new ArrayList<>(rows.size());
		for (TLObject row : rows) {
			_rowRecords.remove(row);
			keys.addAll(_arrangement.keys(row));
		}
		_tableControl.invalidateRowCells(keys);
	}

	/**
	 * Reads the rows of a table editing its rows itself anew in a new session, keeping the selected
	 * rows selected.
	 *
	 * @param focus
	 *        Where the keyboard focus goes afterwards, {@code null} to leave it where it is.
	 */
	private void restartRows(RowByRowEdit.Focus focus) {
		List<Object> selectedBefore = new ArrayList<>(_selectedKeys);
		if (!_droppedKeys.isEmpty()) {
			// A deleted new row has left the selection already.
			selectedBefore.removeAll(_droppedKeys);
			if (selectedBefore.isEmpty()) {
				selectedBefore.addAll(_selectedBeforeAdd);
			}
			_droppedKeys = Set.of();
		}
		_editor.restartSession();
		RowSetEditSession session = session();
		if (_tableControl == null || session == null) {
			return;
		}
		// Also gives up the selection of the rows that are gone.
		_tableControl.selectRows(currentKeys(selectedBefore));
		if (focus != null) {
			TLObject target = focus.row() == null ? null : session.findRow(focus.row());
			if (target == null) {
				List<TLObject> selected = selectedRows();
				target = selected.isEmpty() ? null : selected.get(0);
			}
			focusRow(target, focus.column());
		}
	}

	/**
	 * Moves the keyboard focus to the given row: into the editor of the given column, its first
	 * editor without a column, or onto the row where it shows no editor.
	 */
	private void focusRow(TLObject row, String column) {
		if (row == null || _tableControl == null) {
			return;
		}
		_tableControl.focusRow(row, isEditable() && isRowEditable(row), column);
	}

	/**
	 * Moves the keyboard focus into the first cell of the given row showing an error.
	 */
	private void focusError(TLObject row) {
		RowSetEditSession session = session();
		if (session == null) {
			return;
		}
		for (ColumnSetup setup : _dataSetups) {
			BoundFieldModel cell = session.cellModel(row, setup);
			if (cell != null && cell.hasError()) {
				focusRow(row, setup.name());
				return;
			}
		}
	}

	/**
	 * The command removing all selected rows from the table while it is edited, with the
	 * {@link RowSetBinding#getRemoveMode() remove semantics} the per-row delete buttons apply.
	 *
	 * <p>
	 * The command is offered in edit mode of a table that removes rows and lets the user
	 * {@link SelectionMode#MULTI select several rows} (the header checkbox selects all of them);
	 * it is executable while rows are selected that can all be {@link #isRemovable(Object)
	 * removed}. While the user may not remove one of them, the disabled command gives the reason and,
	 * among several rows, the row. Without a selection, it says that there is none. Like
	 * the {@link #getAddRowCommand() add-row command}, a {@link #setFramed framed}
	 * table shows it in its own toolbar, the creator of a frameless table offers it through the
	 * enclosing command scope.
	 * </p>
	 */
	public CommandModel getRemoveSelectedRowsCommand() {
		return _removeSelectedRowsCommand;
	}

	/**
	 * Whether the table offers the {@link #getRemoveSelectedRowsCommand() removal of the selected
	 * rows}.
	 */
	public boolean offersSelectedRowsRemoval() {
		return isEditable() && _selectionMode == SelectionMode.MULTI
			&& binding().offersRemoval();
	}

	private void removeSelectedRows() {
		if (!selectedRowsRemovalState().isExecutable()) {
			return;
		}
		removeRows(selectedRows());
	}

	/**
	 * The state of the {@link #getRemoveSelectedRowsCommand() removal of the selected rows}.
	 */
	private ExecutableState selectedRowsRemovalState() {
		if (!offersSelectedRowsRemoval()) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		if (_selectedKeys.isEmpty()) {
			return ExecutableState.NO_EXEC_NO_MODEL;
		}
		List<TLObject> rows = selectedRows();
		for (TLObject row : rows) {
			Removal removal = removal(row);
			if (!removal.offered() || removal.refusal() != null) {
				return ExecutableState
					.createDisabledState(RowByRowEdit.rowRefusal(row, removal.refusal(), rows.size()));
			}
		}
		return ExecutableState.EXECUTABLE;
	}

	/**
	 * The state of the {@link #getAddRowCommand() add-row command}.
	 */
	private ExecutableState rowCreationState() {
		if (!offersRowCreation()) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		if (createTypes().isEmpty()) {
			ResKey refusal = _creation.createRefusal(session(), selectedRows());
			return ExecutableState
				.createDisabledState(refusal != null ? refusal : I18NConstants.ERROR_NO_ROW_CREATION);
		}
		return ExecutableState.EXECUTABLE;
	}

	/**
	 * The state of the {@link #getTransferValuesCommand() transfer of values}.
	 */
	private ExecutableState valueTransferState() {
		if (!offersValueTransfer()) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		if (!_valueTransfer && !hasRows()) {
			return ExecutableState.createDisabledState(I18NConstants.ERROR_TABLE_HAS_NO_ROWS);
		}
		return ExecutableState.EXECUTABLE;
	}

	/**
	 * The command switching the transfer of values on and off.
	 *
	 * <p>
	 * The command is offered while all rows of the table are edited at the same time: in a table
	 * edited in a form under the {@link RowEditPolicy#ALL} policy, while the rows may be changed. A
	 * table editing its rows one by one does not offer it. Like the {@link #getAddRowCommand()
	 * add-row command}, a {@link #setFramed framed} table shows it in its own toolbar, the creator
	 * of a frameless table offers it through the enclosing command scope.
	 * </p>
	 *
	 * <p>
	 * While the transfer is switched on, the selected rows are the rows a value is transferred to:
	 * </p>
	 * <ul>
	 * <li>The table lets the user select any number of rows, whatever its configured
	 * {@link #setSelectionMode(SelectionMode) selection mode}, and focusing an input of a row does
	 * not select the row.</li>
	 * <li>The selection of the table is decoupled from its {@link #setSelectionChannel(ViewChannel)
	 * selection channel}: the channel keeps the value it had when the transfer was switched on, so
	 * that what displays the selected object stays with it. When the transfer is switched off, the
	 * table returns to its configured selection mode, selects the rows selected before the
	 * transfer was switched on, and is bound to the channel again.</li>
	 * <li>The table transfers the value of a cell on request of the user, see
	 * {@link TableViewControl#CMD_TRANSFER_VALUE}: the value of the cell is set into the same column
	 * of the selected rows the filter lets pass, except the row of the cell itself, as if the user
	 * entered it there. A cell of a selected row that cannot be edited in its row, or whose options
	 * do not contain the value, keeps its value; the user is told how many cells were set and how
	 * many were skipped. A row checks the transferred value as an entered one, its errors are shown
	 * at its cell.</li>
	 * <li>A cell of a composition transfers its parts as they are edited: each row the value is
	 * transferred to gets a copy of its own of the parts, with the parts nested in them, which
	 * replaces the parts of the row, see {@link DialogCellModel#copyParts(Object)}.</li>
	 * </ul>
	 *
	 * <p>
	 * The transfer changes the edited values only: they are saved with the form, and discarded
	 * with it. The transfer ends when the form leaves edit mode.
	 * </p>
	 */
	public CommandModel getTransferValuesCommand() {
		return _transferValuesCommand;
	}

	/**
	 * Whether the table offers the {@link #getTransferValuesCommand() transfer of values}: all rows
	 * of the table are edited at the same time.
	 */
	public boolean offersValueTransfer() {
		return _rowEdit == null && _policy == RowEditPolicy.ALL && isEditable() && ownsRows();
	}

	/**
	 * Whether the rows are edited with the table: the rows of a binding that
	 * {@link RowSetBinding.AddMode#CHOOSE chooses} them are only referred to, their cells are
	 * displayed read-only whatever the {@link RowEditPolicy} says.
	 */
	private boolean ownsRows() {
		return binding().getAddMode() == RowSetBinding.AddMode.CREATE;
	}

	/**
	 * Lets a context menu opened on a row of the given table act on the stored object of that row,
	 * for as long as no selection channel is bound.
	 */
	private void offerRowsToContextMenu(TableViewControl<TLObject> table) {
		table.setContextMenuTargets(key -> _arrangement.channelObjects().contextMenuTarget(key));
	}

	/**
	 * Switches the {@link #getTransferValuesCommand() transfer of values} on or off.
	 */
	private void setValueTransfer(boolean on) {
		if (on == _valueTransfer || (on && !offersValueTransfer())) {
			return;
		}
		TableViewControl<TLObject> table = _tableControl;
		if (on) {
			_selectionBeforeTransfer.addAll(_selectedKeys);
			_valueTransfer = true;
			if (table != null) {
				_arrangement.unbindSelection();
				offerRowsToContextMenu(table);
				table.setSelectOnEditorFocus(false);
				table.setSelectionMode(SelectionMode.MULTI);
				table.setValueTransferHandler(_valueTransferHandler);
			}
		} else {
			List<Object> before = new ArrayList<>(_selectionBeforeTransfer);
			endValueTransfer();
			if (table != null) {
				table.setValueTransferHandler(null);
				table.selectRows(before);
				table.setSelectionMode(_selectionMode);
				table.setSelectOnEditorFocus(_policy == RowEditPolicy.ALL);
				_arrangement.bindSelection(table, _selectionChannel);
			}
		}
		_transferValuesCommand.fireStateChanged();
	}

	/**
	 * Switches the {@link #getTransferValuesCommand() transfer of values} off without touching
	 * the table: the rows selected before it was switched on become the selected rows of this
	 * control.
	 */
	private void endValueTransfer() {
		_valueTransfer = false;
		_selectedKeys.clear();
		_selectedKeys.addAll(_selectionBeforeTransfer);
		_selectionBeforeTransfer.clear();
	}

	/**
	 * Sets the value of the given cell into the same column of the selected rows, see
	 * {@link #getTransferValuesCommand()}.
	 *
	 * @param source
	 *        The row of the cell.
	 * @param column
	 *        The name of the column of the cell.
	 */
	private void transferValue(TLObject source, String column) {
		BoundFieldModel sourceModel = transferableModel(source, column);
		if (sourceModel == null) {
			return;
		}
		RowSetEditSession session = session();
		ColumnSetup setup = dataSetup(column);
		Object value = sourceModel.getValue();
		int set = 0;
		int skipped = 0;
		for (TLObject target : transferTargets(source)) {
			BoundFieldModel targetModel = session.cellModel(target, setup);
			if (accepts(targetModel, value)) {
				targetModel.setValue(copy(targetModel, value));
				set++;
			} else {
				skipped++;
			}
		}
		if (set + skipped > 0) {
			ViewMessages.info(_context, I18NConstants.TABLE_VALUES_TRANSFERRED__SET_SKIPPED.fill(set, skipped));
		}
	}

	/**
	 * The field model of the given cell while values are transferred and the cell can transfer
	 * its value, see {@link #isTransferable(BoundFieldModel)}; {@code null} otherwise.
	 */
	private BoundFieldModel transferableModel(TLObject row, String column) {
		RowSetEditSession session = session();
		ColumnSetup setup = dataSetup(column);
		if (!_valueTransfer || session == null || setup == null) {
			return null;
		}
		BoundFieldModel model = session.cellModel(row, setup);
		return isTransferable(model) ? model : null;
	}

	/**
	 * Whether the value of a cell with the given field model can be transferred to other rows, or a
	 * value transferred to it: the column offers the edit of the cell in its row, and the value is
	 * changed as the user enters it.
	 *
	 * @param model
	 *        The field model of the cell, see {@link RowSetEditSession#cellModel(TLObject, ColumnSetup)};
	 *        {@code null} where the cell cannot be edited.
	 */
	private static boolean isTransferable(BoundFieldModel model) {
		return model != null && model.isEditable() && !model.isDisabled() && model.isVisible();
	}

	/**
	 * Whether the given value can be transferred to a cell with the given field model: the cell
	 * {@link #isTransferable(BoundFieldModel) can take a value}, and a value chosen from options is
	 * among the options of the cell.
	 */
	private static boolean accepts(BoundFieldModel model, Object value) {
		if (!isTransferable(model)) {
			return false;
		}
		return !(model instanceof SelectFieldModel select)
			|| select.getOptions().containsAll(SelectionValues.selection(value));
	}

	/**
	 * A value of its own for each cell a value is transferred to, so that a collection is not
	 * shared between the cells, and the parts of a composition are not shared between the rows,
	 * see {@link DialogCellModel#copyParts(Object)}.
	 *
	 * @param target
	 *        The field model of the cell the value is transferred to.
	 * @param value
	 *        The transferred value.
	 */
	private static Object copy(BoundFieldModel target, Object value) {
		if (target instanceof DialogCellModel dialog && dialog.isComposition()) {
			return dialog.copyParts(value);
		}
		if (value instanceof Set<?> set) {
			return new LinkedHashSet<>(set);
		}
		if (value instanceof Collection<?> collection) {
			return new ArrayList<>(collection);
		}
		return value;
	}

	/**
	 * The rows a value of the given row is transferred to: the selected rows the filter lets pass,
	 * without the given row.
	 */
	private List<TLObject> transferTargets(TLObject source) {
		List<TLObject> result = new ArrayList<>();
		if (_tableControl == null) {
			return result;
		}
		for (TLObject row : rowsOf(_tableControl.getView().matchingKeys(_selectedKeys))) {
			if (row != source) {
				result.add(row);
			}
		}
		return result;
	}

	/**
	 * The setup of the displayed data column with the given name, {@code null} if there is none.
	 */
	private ColumnSetup dataSetup(String column) {
		for (ColumnSetup setup : _dataSetups) {
			if (setup.name().equals(column)) {
				return setup;
			}
		}
		return null;
	}

	private void addRowOfChosenType(ReactContext context) {
		List<TLClass> types = createTypes();
		if (types.size() <= 1) {
			if (!types.isEmpty()) {
				addRowOfType(types.get(0));
			}
			return;
		}

		ReactContext menuContext = context != null && context.getContextMenuOpener() != null ? context : _context;
		// Without a triggering button, the menu hangs off the table.
		if (!TypeChoice.open(menuContext, types, getID(), this::addRowOfType, null)) {
			Logger.warn("No context menu overlay available to choose the type of a new row.",
				RowSetTableControl.class);
		}
	}

	/**
	 * Adds a new transient row of the only type offered for new rows to the table and selects it,
	 * so it is immediately editable under the {@link RowEditPolicy#SELECTED} policy.
	 */
	public TLObject addRow() {
		List<TLClass> types = createTypes();
		return types.size() == 1 ? addRowOfType(types.get(0)) : null;
	}

	/**
	 * Adds a new transient row of the given type to the table, as the {@link RowCreation} of the
	 * table does for the selected rows, and selects it, so it is immediately editable under the
	 * {@link RowEditPolicy#SELECTED} policy.
	 *
	 * @return The new row, {@code null} if the type is none of the {@link #createTypes() types
	 *         offered} for the selected rows.
	 */
	public TLObject addRowOfType(TLClass type) {
		if (!createTypes().contains(type)) {
			return null;
		}
		// The new row is selected, which leaves the edited row: the row must not be added if it
		// cannot be selected.
		checkLeaving(selectedRows());
		if (_rowEdit != null) {
			// A row left without selecting another one, the focus having moved on, say.
			_rowEdit.saveOrShowError();
			_rowEdit.restartIfPending();
			_selectedBeforeAdd = List.copyOf(_selectedKeys);
		}
		Object origin = _selectedKeys.isEmpty() ? null : _selectedKeys.iterator().next();
		TLObject newRow = locked(_creation.addRow(session(), type, selectedRows()));
		selected(newRow, origin);
		if (newRow != null && _rowEdit != null) {
			// After the selection, whose channel may be one the rows depend on.
			_rowEdit.added(newRow, false);
		}
		// The user goes on with the new row: typing right away enters its first value.
		focusRow(newRow, null);
		return newRow;
	}

	/**
	 * Whether the table offers to copy its rows now: while it is edited, where its
	 * {@link RowCreation} copies rows, see {@link RowCreation#offersCopy(RowSetEditSession)}.
	 */
	public boolean offersRowCopy() {
		return isEditing() && _creation.offersCopy(session());
	}

	/**
	 * Whether the given row can be copied now, see
	 * {@link RowCreation#offersCopy(RowSetEditSession, TLObject, Object)}.
	 */
	private boolean isCopyable(TLObject row, Object rowKey) {
		return offersRowCopy() && _creation.offersCopy(session(), row, rowKey);
	}

	/**
	 * The keys of the rows displaying the given row object that {@link #isCopyable(TLObject, Object)
	 * can be copied}: it depends on where the row is.
	 */
	private Set<Object> copyableKeys(TLObject row) {
		Set<Object> result = new HashSet<>();
		for (Object key : _arrangement.keys(row)) {
			if (isCopyable(row, key)) {
				result.add(key);
			}
		}
		return result;
	}

	/**
	 * Adds a copy of the given row to the table where a new row of its type goes, see
	 * {@link RowCreation#copyRow(RowSetEditSession, TLObject, Object)}, and selects it, as
	 * {@link #addRowOfType(TLClass)} does with a new row.
	 *
	 * <p>
	 * Of several rows displaying the object, the first one is copied.
	 * </p>
	 *
	 * @param rowObject
	 *        The row object (the overlay it is edited in) to copy.
	 * @return The copy, {@code null} if the row is not copied.
	 */
	public TLObject copyRow(TLObject rowObject) {
		Iterator<Object> keys = _arrangement.keys(rowObject).iterator();
		return keys.hasNext() ? copyRow(rowObject, keys.next()) : null;
	}

	/**
	 * Adds a copy of the row with the given key, see {@link #copyRow(TLObject)}.
	 *
	 * @param rowObject
	 *        The row object (the overlay it is edited in) to copy.
	 * @param rowKey
	 *        The {@link Row#key() key} of the row displaying it.
	 * @return The copy, {@code null} if the row is not copied.
	 */
	public TLObject copyRow(TLObject rowObject, Object rowKey) {
		if (!isCopyable(rowObject, rowKey)) {
			return null;
		}
		// The copy is selected, which leaves the edited row: the copy must not be added if it
		// cannot be selected.
		checkLeaving(selectedRows());
		TLObject source = rowObject;
		if (_rowEdit != null) {
			_rowEdit.saveOrShowError();
			TLObject saved = session().savedObject(rowObject);
			_rowEdit.restartIfPending();
			// The row was read anew, if one was saved.
			source = session().findRow(saved != null ? saved : TLFormObjectBase.editedObject(rowObject));
			if (source == null) {
				return null;
			}
			_selectedBeforeAdd = List.copyOf(_selectedKeys);
		}
		Object origin = _arrangement.currentKey(rowKey);
		TLObject newRow = locked(_creation.copyRow(session(), source, origin));
		selected(newRow, origin);
		if (newRow != null && _rowEdit != null) {
			// After the selection, whose channel may be one the rows depend on.
			_rowEdit.added(newRow, true);
		}
		focusRow(newRow, null);
		return newRow;
	}

	/**
	 * The given new row, with the locks a table editing its rows itself needs to save it, see
	 * {@link RowByRowEdit#lockChangedWith(TLObject)}; {@code null} for a row taken out again because
	 * someone else holds one of them.
	 */
	private TLObject locked(TLObject newRow) {
		if (newRow == null || _rowEdit == null || _rowEdit.lockChangedWith(newRow)) {
			return newRow;
		}
		session().withdrawNewRow(newRow);
		return null;
	}

	/**
	 * Displays and selects an added row, see {@link RowArrangement#addedKey(TLObject, Object)}.
	 */
	private void selected(TLObject newRow, Object origin) {
		if (newRow != null && _tableControl != null) {
			Object key = _arrangement.addedKey(newRow, origin);
			_tableControl.expandRows(_arrangement.ancestorKeys(key));
			_tableControl.selectRow(key);
		}
	}

	/**
	 * Follows a change of the state of the form, after the rows followed it.
	 */
	private void formStateChanged() {
		// The types offered for new rows, the removal of rows and the transfer of values follow the
		// edit session.
		_addRowCommand.fireStateChanged();
		_removeSelectedRowsCommand.fireStateChanged();
		_transferValuesCommand.fireStateChanged();
	}

	/**
	 * Sets the panel title: the bound attribute's display label if available, else the fallback
	 * title. A frameless table shows no title.
	 *
	 * <p>
	 * The {@link LabelDescription description} of the bound attribute explains the table: a framed
	 * table offers it at its title, a frameless one through an info icon beside the table. In edit
	 * mode it is offered as help text as well, as the help of a field.
	 * </p>
	 *
	 * @param editMode
	 *        Whether the table is edited.
	 */
	private void updateTitle(boolean editMode) {
		TLStructuredTypePart boundPart = binding().getBoundPart();
		String explanation =
			boundPart == null ? null : LabelDescription.description(TLModelI18N.getI18NKey(boundPart));
		setExplanation(explanation, editMode);

		if (!_framed || !_titled) {
			setTitle(null);
			return;
		}
		String title = _fieldTitle != null ? _fieldTitle : _fallbackTitle;
		if (_fieldTitle == null && boundPart != null) {
			String label = MetaLabelProvider.INSTANCE.getLabel(boundPart);
			if (label != null) {
				title = label;
			}
		}
		setTitle(title);
	}

	/**
	 * Tells the session that the columns {@link #display(TLObject, TLStructuredTypePart) displaying}
	 * its rows changed.
	 */
	private void displayChanged() {
		if (isEditing()) {
			session().inputsChanged();
		}
	}

	/**
	 * How the columns of the table display the given attribute of a row, whether or not the user has
	 * chosen to show them.
	 */
	private Display display(TLObject row, TLStructuredTypePart part) {
		Display result = Display.NONE;
		Set<String> absent = _tableControl == null ? Set.of() : _tableControl.getView().absentColumns();
		for (ColumnSetup setup : _dataSetups) {
			if (setup.type().part() == null || !setup.name().equals(part.getName()) || absent.contains(setup.name())) {
				continue;
			}
			CellEditing editing = setup.editing();
			result = result.and(editing != null && editing.canEdit(row) ? Display.EDITABLE : Display.READ_ONLY);
		}
		return result;
	}

	// -- Table Building --

	private void buildContent(List<? extends TLObject> rowObjects, boolean editMode) {
		// The table is replaced completely even if the one before fails to be disposed.
		TeardownScope.run(() -> replaceContent(rowObjects, editMode));
	}

	private void replaceContent(List<? extends TLObject> rowObjects, boolean editMode) {
		updateTitle(editMode);
		if (_valueTransfer && !(editMode && offersValueTransfer())) {
			// The rows are no longer edited all at once, e.g. the form left edit mode.
			endValueTransfer();
		}

		List<Column<TLObject, ?>> columns = new ArrayList<>();

		// Detail action column (first, when a detail dialog is configured). Action columns carry no
		// header label - it would not fit their narrow width; the buttons in the cells label the
		// action themselves.
		if (_detailDialogConfig != null) {
			columns.add(DefaultColumn.<TLObject, TLObject> builder(COLUMN_DETAIL, row -> row)
				.label(ResKey.text(""))
				.renderer(row -> new CellContent.Raw((CellControlFactory) (ctx -> createDetailButton(ctx, row))))
				.width(ACTION_COLUMN_WIDTH)
				.frozenEligible(false)
				// Holds a per-row button, not data: nothing to offer in the column selection.
				.selectable(false)
				.build());
		}

		ColumnResolution scope = columnResolution();
		if (scope == null) {
			// The type of the rows was deleted while the table is displayed: its rows went with it.
			rowObjects = List.of();
		}
		List<ColumnSetup> setups = new ArrayList<>(_columns.size());
		columns.addAll(createDataColumns(scope, editMode, isEditing(), setups));
		_hiddenByDefault = ColumnDeclarations.hiddenByDefault(setups);
		_dataSetups = setups;

		// Copy action column (edit mode only, when rows are copied, no header label - see detail
		// column). Like every per-row command column it is pinned to the end of the table: it keeps
		// its width, and the last data column takes the room the columns leave.
		_hasCopyColumn = editMode && offersRowCopy();
		if (_hasCopyColumn) {
			columns.add(new DelegatingColumn<>(DefaultColumn.<TLObject, TLObject> builder(COLUMN_COPY, row -> row)
				.label(ResKey.text(""))
				.width(ACTION_COLUMN_WIDTH)
				.pinnedEnd(true)
				.build()) {
				@Override
				public CellContent renderCell(TLObject row) {
					return CellContent.empty();
				}

				@Override
				public String searchText(TLObject row) {
					return null;
				}

				@Override
				public CellContent renderRowCell(Row<TLObject> tableRow) {
					TLObject row = tableRow.data();
					Object key = tableRow.key();
					return decide(row, COLUMN_COPY, () -> copyableKeys(row)).contains(key)
						? new CellContent.Raw((CellControlFactory) (ctx -> createCopyButton(ctx, row, key)))
						: CellContent.empty();
				}
			});
		}

		// Removal action column (edit mode only, when the binding supports removal).
		if (editMode && binding().offersRemoval()) {
			columns.add(DefaultColumn.<TLObject, TLObject> builder(COLUMN_DELETE, row -> row)
				.label(ResKey.text(""))
				.renderer(row -> {
					Removal removal = decide(row, COLUMN_DELETE, () -> removal(row));
					return removal.offered()
						? new CellContent.Raw((CellControlFactory) (ctx -> createDeleteButton(ctx, row, removal.refusal())))
						: CellContent.empty();
				})
				.width(ACTION_COLUMN_WIDTH)
				.pinnedEnd(true)
				.build());
		}

		for (Column<TLObject, ?> column : _trailingColumns) {
			columns.add(isEditing() ? followingEdit(column) : column);
		}

		// Create or replace the row source and table control (column set may change between
		// edit/view mode).
		clearRecords();
		Set<Object> newRowsBefore = new HashSet<>(_selectedKeys);
		newRowsBefore.removeIf(key -> !(TreePlaces.object(key) instanceof TLObject object && EditLevel.isNew(object)));
		RowSource<TLObject> source =
			_arrangement.createSource(rowObjects, isEditing() ? session() : null, columns);
		TableViewState initialState =
			DefaultTableView.initialState(columns, defaultSort(columns), _hiddenByDefault);
		initialState.setGrouping(_grouping.apply(columns));
		initialState.setSelection(Selection.none(_valueTransfer ? SelectionMode.MULTI : _selectionMode));
		if (_fixedColumns > 0) {
			// The configured number counts data columns; a leading action column has to be added on
			// top of it, or freezing "the first two columns" would freeze the detail button and one
			// data column.
			int leadingActions = 0;
			for (Column<TLObject, ?> column : columns) {
				if (column.selectable()) {
					break;
				}
				leadingActions++;
			}
			initialState.setFrozenCount(Math.min(_fixedColumns + leadingActions, columns.size()));
		}
		// The columns that do not exist must not be displayed from the first state on, and no
		// declared filter may refer to a column withheld from the user.
		ColumnExistence existence = ColumnExistence.of(setups);
		List<NamedFilter> declaredFilters =
			_declaredFilters == null ? List.of() : _declaredFilters.apply(columns, existence.withheldColumns());
		TableId tableId = _store == null || scope == null ? null : _tableId.apply(binding().getBoundPart());
		boolean personalized = tableId != null;
		DefaultTableView<TLObject> view = new DefaultTableView<>(columns, source, initialState,
			personalized ? _store : _choices, personalized ? tableId : CHOICES_ID, _hiddenByDefault,
			// The filters the user saves are stored under the identity of the personalized table.
			declaredFilters, personalized ? _filterStore : null, _initialFilter);
		view.setRowCssClass(rowStyle(_rowCssClass, record -> record._cssClasses));
		view.setRowColor(rowStyle(_rowColor, record -> record._colors));
		view.setAbsentColumns(existence.absentColumns());

		disposeExistence();
		disposeHeaders();
		_arrangement.release();
		disposeFilterBinding();
		disposeDisplayedRowsBinding();
		if (_tableControl != null) {
			_tableControl.cleanupTree();
		}
		_tableControl = new TableViewControl<>(_context, view, view.hierarchy() != null);
		TableViewControl<TLObject> shown = _tableControl;
		_columnRefresh = () -> refreshColumnsAndDeclaredFilters(existence, view, columns);
		_existence = existence.observe(absent -> {
			// A notification in progress may still reach the observation of a replaced table.
			if (_tableControl == shown) {
				shown.setAbsentColumns(absent);
				displayChanged();
			}
		});
		_headers = ColumnHeader.observe(setups, () -> {
			// A notification in progress may still reach the observation of a replaced table.
			if (_tableControl == shown) {
				shown.refreshColumnHeaders();
			}
		});
		_tableControl.setFilterBar(_filterBar);
		_tableControl.setFilterFieldFactory(ColumnFilterFieldFactory.of(setups));
		// Where all rows are edited, the row of the focused editor is the row the commands act on.
		// While values are transferred, the selected rows are the rows they are transferred to.
		_tableControl.setSelectOnEditorFocus(_policy == RowEditPolicy.ALL && editMode && !_valueTransfer);
		_tableControl.setEditOnSelect(_policy == RowEditPolicy.SELECTED && editMode && ownsRows());
		if (_rowEdit != null && editMode) {
			// Enter saves the row edited, Escape discards its changes.
			_tableControl.setRowEditHandler(new TableViewControl.RowEditHandler<>() {
				@Override
				public void commitRow(TLObject row, String column) {
					if (row == _rowEdit.editedRow()) {
						_rowEdit.saveEditedRow(column);
					}
				}

				@Override
				public void discardRow(TLObject row, String column) {
					if (row == _rowEdit.editedRow()) {
						_rowEdit.discardEditedRow(column);
					}
				}
			});
		}
		_tableControl.setRowCount(_rowCount);
		if (isEditing() && session().offersReorder()) {
			// The rows of an ordered reference are put into their order by dragging them.
			String kind = ROW_ORDER_KIND_PREFIX + getID();
			_tableControl.setDragSource(kind);
			_tableControl.setDropTarget(new RowOrderDrop(_tableControl, kind));
		}
		// A framed table is a field among others, as high as its rows in every mode.
		_tableControl.setNaturalHeight(_framed);
		_tableControl.setActivationHandler(_activationHandler);
		if (_subtreeSelection != null) {
			_tableControl.setSubtreeSelection(_subtreeSelection);
		}
		if (_selectable != null) {
			_tableControl.setActivationColumns(_activationColumns);
			_tableControl.setSelectable(this::isSelectable);
		}

		setChild(_tableControl);
		displayChanged();

		offerRowsToContextMenu(_tableControl);
		_tableControl.addSelectionListener(this::handleSelectionChanged);
		// The new table selects what the table before selected as far as it has these rows, so that
		// the rows editable under the SELECTED policy are the ones displayed as selected. The
		// selection channel bound next has the last word.
		List<Object> selectedBefore = new ArrayList<>(_selectedKeys);
		_tableControl.selectRows(currentKeys(selectedBefore));
		if (_valueTransfer) {
			// The selection is decoupled from the channel while values are transferred.
			_tableControl.setValueTransferHandler(_valueTransferHandler);
		} else {
			bindSelection(newRowsBefore);
		}
		if (_activePresetChannel != null || _searchTermChannel != null) {
			_filterBinding =
				new TableFilterBinding(_tableControl, _activePresetChannel, _searchTermChannel);
		}
		if (_displayedRowsChannel != null) {
			_displayedRowsBinding =
				new DisplayedRowsBinding(view, _displayedRowsChannel, _arrangement.channelObjects());
		}

		// Let each column contribute any per-session UI (e.g. a custom filter dialog).
		for (ColumnSetup setup : setups) {
			setup.binding().installUI(setup, _tableControl);
		}

		// Refresh rows on model or input changes - but only outside edit sessions: while editing,
		// the row set is frozen so edited rows (overlays) stay in place until save or cancel, and
		// changes only as the arrangement computes it from the edited values.
		TableViewControl<TLObject> table = _tableControl;
		RowArrangement.Display display = new RowArrangement.Display() {
			@Override
			public void rowsReplaced() {
				// The criteria a table declares can depend on the inputs it is refreshed for, so
				// they are resolved again for their new values; whether a column exists may depend
				// on the access rights of the user, which change with the model.
				refreshColumnsAndDeclaredFilters(existence, view, columns);
				clearRecords();
				table.refreshData();
				selectionReduced();
			}

			@Override
			public void inputsChanged() {
				// The rows and their cells stay; what is computed from the inputs apart from the
				// rows is computed again.
				if (refreshColumnsAndDeclaredFilters(existence, view, columns)) {
					// Pushes the rows again as well, for their row class and role.
					table.refreshFilters();
					updateSelectability();
				} else {
					repaintForInputs();
				}
			}
		};
		if (isEditing()) {
			_arrangement.followSession(display);
			if (_rowEdit != null) {
				// The session of a table editing its rows itself runs while the table is displayed,
				// so its rows follow the model and the inputs as well.
				_arrangement.followModel(new RowArrangement.Display() {
					@Override
					public void rowsReplaced() {
						_rowEdit.rowsOutdated();
					}

					@Override
					public void inputsChanged() {
						display.inputsChanged();
					}
				});
				if (isAttached()) {
					_arrangement.attachRebuilt(_context.getModelScope());
				}
			}
		} else {
			_arrangement.observe(display);
			// The rows of an edit session stay until the session gives them up.
			_tableControl.setRowCheck(_arrangement::dropDeletedRows);
			if (isAttached()) {
				_arrangement.attach(_context.getModelScope());
			}
		}

		// Update toolbar: a framed table offers its row commands in edit mode in its own toolbar.
		updateToolbar(_framed && editMode);
		_addRowCommand.fireStateChanged();
		_removeSelectedRowsCommand.fireStateChanged();
		_transferValuesCommand.fireStateChanged();
		if (_rowEdit != null) {
			_rowEdit.rowStateChanged();
		}
	}

	/**
	 * Binds the selection of the table built anew to the selection channel.
	 *
	 * <p>
	 * The channel does not name a new row, see {@link RowChannelObjects}. A selected new row that
	 * has been saved is therefore dropped from the selection when the channel is applied. Where the
	 * channel names all else that was selected, nobody chose another selection meanwhile: the saved
	 * row is selected again, which writes its stored object to the channel.
	 * </p>
	 *
	 * @param newRowsBefore
	 *        The keys of the new rows selected in the table before.
	 */
	private void bindSelection(Set<Object> newRowsBefore) {
		Set<Object> selected = new LinkedHashSet<>(_tableControl.getSelectedKeys());
		_arrangement.bindSelection(_tableControl, _selectionChannel);
		if (_selectionChannel == null) {
			return;
		}
		Set<Object> published = new LinkedHashSet<>(selected);
		published.removeAll(currentKeys(newRowsBefore));
		if (published.size() < selected.size() && published.equals(_tableControl.getSelectedKeys())) {
			_tableControl.selectRows(selected);
		}
	}

	/**
	 * The keys the rows with the given keys in a table built before have now, see
	 * {@link RowArrangement#currentKey(Object)}.
	 */
	private List<Object> currentKeys(Collection<?> keys) {
		List<Object> result = new ArrayList<>(keys.size());
		for (Object key : keys) {
			result.add(_arrangement.currentKey(key));
		}
		return result;
	}

	/**
	 * Asks again which columns exist, see {@link ColumnExistence#recheck()}, and resolves the
	 * criteria of the declared filters again for the current input values and the columns withheld
	 * from the user now.
	 *
	 * @return Whether the table declares filters, so that they were replaced on the given view.
	 */
	private boolean refreshColumnsAndDeclaredFilters(ColumnExistence existence, DefaultTableView<TLObject> view,
			List<Column<TLObject, ?>> columns) {
		existence.recheck();
		if (_declaredFilters == null) {
			return false;
		}
		view.setDeclaredFilters(_declaredFilters.apply(columns, existence.withheldColumns()));
		return true;
	}

	/**
	 * What the data columns are resolved against: the {@link #setRowTypes(List) row types}, or the
	 * binding's current row type (the bound attribute may resolve only once the form has an
	 * object), without the types deleted meanwhile.
	 *
	 * @return The resolution against the row types still alive, {@code null} when all row types
	 *         are deleted - the table then shows neither data columns nor rows until it is built
	 *         for other types.
	 */
	private ColumnResolution columnResolution() {
		List<? extends TLStructuredType> types;
		if (_rowTypes.isEmpty()) {
			TLStructuredType rowType = binding().getRowType();
			types = rowType == null ? List.of() : List.of(rowType);
		} else {
			types = _rowTypes;
		}
		List<TLStructuredType> alive = new ArrayList<>(types.size());
		for (TLStructuredType type : types) {
			if (type.tValid()) {
				alive.add(type);
			}
		}
		if (alive.isEmpty() && !types.isEmpty()) {
			return null;
		}
		return new ColumnResolution(alive, _context);
	}

	/**
	 * Builds the data columns for the current mode.
	 *
	 * @param scope
	 *        What the columns are resolved against, see {@link #columnResolution()}; {@code null}
	 *        builds no data columns.
	 * @param editMode
	 *        Whether the rows may be changed, so that editable cells render their inputs.
	 * @param edited
	 *        Whether the rows are edited, so that read-only cells show the pending changes.
	 * @param setups
	 *        Collects the resolved {@link ColumnSetup}s, for per-session UI installation.
	 */
	private List<Column<TLObject, ?>> createDataColumns(ColumnResolution scope, boolean editMode, boolean edited,
			List<ColumnSetup> setups) {
		if (scope == null) {
			return List.of();
		}
		List<Column<TLObject, ?>> columns = new ArrayList<>(_columns.size());
		List<ColumnDeclaration> declarations = new ArrayList<>(withSortColumns(
			_columns.isEmpty() ? ColumnDeclarations.defaultColumns(binding().getBoundPart(), scope.rowType()) : _columns,
			scope.rowType()));
		if (_offersFurtherColumns) {
			declarations.addAll(ColumnDeclarations.offeredColumns(
				ColumnDeclarations.declaredNames(declarations), scope.rowTypes()));
		}
		for (ColumnSetup resolved : ColumnDeclarations.resolve(declarations, scope)) {
			ColumnSetup setup = _rowEditable == null ? resolved : resolved.restrictedTo(_rowEditable);
			setups.add(setup);
			columns.add(adapt(setup.buildColumn(), setup, editMode, edited));
		}
		return columns;
	}

	/**
	 * The given declarations, with a column {@link AttributeColumn#offered(TLStructuredTypePart)
	 * offered} for each of the {@link #sortColumns() sort columns} none of them shows, so that the
	 * rows can be sorted by it.
	 */
	private List<ColumnDeclaration> withSortColumns(List<ColumnDeclaration> declarations, TLStructuredType rowType) {
		List<SortColumn> sortColumns = sortColumns();
		if (sortColumns.isEmpty() || rowType == null) {
			return declarations;
		}
		Set<String> declared = new HashSet<>();
		for (ColumnDeclaration declaration : declarations) {
			declared.addAll(declaration.declaredNames());
		}
		List<ColumnDeclaration> result = new ArrayList<>(declarations);
		for (SortColumn sortColumn : sortColumns) {
			TLStructuredTypePart part = rowType.getPart(sortColumn.column());
			if (part != null && declared.add(sortColumn.column())) {
				result.add(AttributeColumn.offered(part));
			}
		}
		return result;
	}

	/**
	 * The order of the rows until the user sorts the table: the {@link #setDefaultSort(SortSpec)
	 * default sort} of the table, else the {@link #sortColumns() sort columns} of the reference
	 * holding the rows, as far as the table has these columns.
	 */
	private SortSpec defaultSort(List<Column<TLObject, ?>> columns) {
		if (!_defaultSort.columns().isEmpty()) {
			return _defaultSort;
		}
		Set<String> names = new HashSet<>();
		for (Column<TLObject, ?> column : columns) {
			names.add(column.name());
		}
		List<SortColumn> result = new ArrayList<>();
		for (SortColumn sortColumn : sortColumns()) {
			if (names.contains(sortColumn.column())) {
				result.add(sortColumn);
			}
		}
		return result.isEmpty() ? SortSpec.NONE : new SortSpec(result);
	}

	/**
	 * The columns the rows are sorted by as the {@link TLSortColumns} annotation of the reference
	 * holding them - at the reference, else at the type of its values - says.
	 *
	 * <p>
	 * The rows of an {@link TLStructuredTypePart#isOrdered() ordered} reference keep the order the
	 * user gave them: they are not sorted, but can be put into another order by dragging them.
	 * </p>
	 */
	private List<SortColumn> sortColumns() {
		TLStructuredTypePart part = binding().getBoundPart();
		if (part == null || part.isOrdered()) {
			return List.of();
		}
		TLSortColumns annotation = FieldControlService.annotation(part, part.getType(), TLSortColumns.class);
		if (annotation == null) {
			return List.of();
		}
		List<SortColumn> result = new ArrayList<>();
		for (SortConfig sort : annotation.getOrder()) {
			result.add(new SortColumn(sort.getColumnName(), sort.getAscending()));
		}
		return result;
	}

	/**
	 * The drop putting the rows of an {@link RowSetEditSession#offersReorder() ordered reference}
	 * into another order: the rows dragged within the table are moved before the row they are
	 * dropped before, see {@link RowSetEditSession#moveRows(Collection, TLObject)}.
	 *
	 * <p>
	 * The drag kind is the table's own, so no other table drops rows into it. A table sorted or
	 * grouped by a column does not show the order of the rows, and refuses the drop. The move of
	 * the cursor row by the keyboard ({@link TableViewControl#CMD_MOVE_ROW}) is such a drop as well.
	 * </p>
	 */
	private final class RowOrderDrop implements DropTarget {

		private final TableViewControl<TLObject> _table;

		private final String _kind;

		RowOrderDrop(TableViewControl<TLObject> table, String kind) {
			_table = table;
			_kind = kind;
		}

		@Override
		public AcceptedKinds acceptedKinds() {
			return AcceptedKinds.of(List.of(_kind));
		}

		@Override
		public Set<DropMode> dropModes() {
			return Set.of(DropMode.ORDERED);
		}

		@Override
		public DropVerdict check(DropRequest request) {
			RowSetEditSession session = session();
			if (request.source() != _table || session == null || !session.offersReorder()) {
				return DropVerdict.refused(com.top_logic.layout.react.I18NConstants.ERROR_DROP_NOT_ACCEPTED);
			}
			TableViewState state = _table.getView().state();
			if (!state.getSort().isEmpty() || !state.getGrouping().columns().isEmpty()) {
				return DropVerdict.refused(I18NConstants.ERROR_ROW_ORDER_HIDDEN_BY_SORT);
			}
			return DropTarget.super.check(request);
		}

		@Override
		public void onDrop(DropEvent event) {
			RowSetEditSession session = session();
			if (session == null || !(event.location() instanceof DropLocation.Insert insert)) {
				return;
			}
			List<TLObject> rows = new ArrayList<>();
			for (Object object : event.objects()) {
				if (object instanceof TLObject row) {
					rows.add(row);
				}
			}
			session.moveRows(rows, insert.before() instanceof TLObject before ? before : null);
		}
	}

	private <V> Column<TLObject, V> adapt(Column<Object, V> inner, ColumnSetup setup, boolean editable,
			boolean edited) {
		return new EditAwareColumn<>(inner, setup, editable, edited);
	}

	/**
	 * The given column without edit, its cells built again when a value they were built from
	 * changes while the rows are edited.
	 */
	@SuppressWarnings("unchecked")
	private <V> Column<TLObject, V> followingEdit(Column<TLObject, V> column) {
		return new EditAwareColumn<>((Column<Object, V>) (Column<?, V>) column, null, false, true);
	}

	private void refreshRows() {
		if (!isEditing()) {
			return;
		}
		_arrangement.setRows(fieldModel().getCurrentList());
		if (_tableControl != null) {
			_columnRefresh.run();
			clearRecords();
			_tableControl.refreshData();
			selectionReduced();
		}
		// A row set taking a limited number of rows offers a new row depending on the rows it holds.
		_addRowCommand.fireStateChanged();
		updateRowChoice();
		_removeSelectedRowsCommand.fireStateChanged();
		_transferValuesCommand.fireStateChanged();
		if (_rowEdit != null) {
			_rowEdit.rowStateChanged();
		}
		if (_valueTransfer) {
			dropRemovedBeforeTransfer();
		} else {
			_arrangement.rowsRefreshed();
		}
	}

	/**
	 * Follows a selection the table reduced without reporting it: it gives up the selection of rows
	 * that are gone or cannot be selected any more, see {@link TableViewControl#refreshData()}.
	 */
	private void selectionReduced() {
		Set<Object> selected = _tableControl.getSelectedKeys();
		if (!selected.containsAll(_selectedKeys)) {
			Set<Object> remaining = new LinkedHashSet<>(_selectedKeys);
			remaining.retainAll(selected);
			takeSelection(remaining);
		}
	}

	/**
	 * Asks again which rows {@link #setSelectable(Predicate) can be selected}, after a value or an
	 * input the condition may read has changed, and lets the selection and its channel follow.
	 */
	private void updateSelectability() {
		if (_selectable == null) {
			return;
		}
		_tableControl.repaintRows();
		selectionReduced();
		if (_valueTransfer) {
			dropRemovedBeforeTransfer();
		} else {
			_arrangement.selectabilityChanged();
		}
	}

	/**
	 * Drops the rows that are gone or cannot be selected any more from the
	 * {@link #_selectionBeforeTransfer}, which the selection channel names while values are
	 * transferred, and lets the channel follow.
	 */
	private void dropRemovedBeforeTransfer() {
		if (_tableControl == null) {
			return;
		}
		ChannelObjects channelObjects = _arrangement.channelObjects();
		boolean onChannel = _selectionChannel != null
			&& channelObjects.isDisplayed(TreePlaces.objects(_selectionBeforeTransfer), _selectionChannel.get());
		Set<Object> remaining = new HashSet<>(_tableControl.getView().containedKeys(_selectionBeforeTransfer));
		remaining.removeAll(_tableControl.lockedKeys(_selectionBeforeTransfer));
		if (_selectionBeforeTransfer.retainAll(remaining) && onChannel) {
			_selectionChannel.set(channelObjects.toValue(_selectionBeforeTransfer));
		}
	}

	/**
	 * Whether the given row is currently editable: in edit mode, all rows under
	 * {@link RowEditPolicy#ALL}, exactly the selected row under {@link RowEditPolicy#SELECTED} -
	 * at every place a tree displays its object, since all are edited through one buffer; no row of a
	 * binding that {@link RowSetBinding.AddMode#CHOOSE chooses} its rows.
	 */
	private boolean isRowEditable(TLObject row) {
		if (!ownsRows()) {
			return false;
		}
		if (_rowEdit != null && _rowEdit.isReadOnly(row)) {
			return false;
		}
		if (_policy == RowEditPolicy.SELECTED) {
			return _arrangement.keys(row).stream().anyMatch(_selectedKeys::contains);
		}
		return true;
	}

	private void handleSelectionChanged(Set<Object> selectedKeys) {
		if (_tableControl != null && _tableControl.isUserSelectionChange()) {
			checkLeaving(rowsWithout(_selectedKeys, selectedKeys));
		} else if (_rowEdit != null && _rowEdit.editedRow() != null
			&& _arrangement.keys(_rowEdit.editedRow()).stream().noneMatch(selectedKeys::contains)) {
			// Another writer of the selection left the row; one with input was saved before.
			_rowEdit.dropUntouched();
		}
		if (_rowEdit != null && isEditing()) {
			// Clicking the selected row again asks again who holds the lock on it.
			boolean again = _tableControl != null && _tableControl.isUserSelectionChange()
				&& _selectedKeys.equals(selectedKeys);
			for (TLObject row : again ? rowsOf(selectedKeys) : rowsWithout(selectedKeys, _selectedKeys)) {
				_rowEdit.enter(row);
			}
		}

		takeSelection(selectedKeys);
	}

	/**
	 * Takes the given keys as the selected rows, on which the commands act and which are edited under
	 * the {@link RowEditPolicy#SELECTED} policy.
	 */
	private void takeSelection(Set<Object> selectedKeys) {
		// Rows whose selection state flips change their editability under the SELECTED policy, so
		// their cells must re-render.
		Set<Object> flipped = new java.util.LinkedHashSet<>(_selectedKeys);
		Set<Object> unchanged = new HashSet<>(flipped);
		unchanged.retainAll(selectedKeys);
		flipped.addAll(selectedKeys);
		flipped.removeAll(unchanged);
		// The row of a deleted object keeps its cells until the rows are read anew: nothing can be
		// displayed of an object that is gone.
		flipped.removeIf(key -> DeletedObjects.isDeleted(TreePlaces.object(key)));
		// A tree edits the rows of an object together, wherever one of them is selected.
		for (TLObject row : rowsOf(flipped)) {
			Collection<Object> keys = _arrangement.keys(row);
			if (keys.stream().anyMatch(_selectedKeys::contains) == keys.stream().anyMatch(selectedKeys::contains)) {
				flipped.removeAll(keys);
			} else {
				flipped.addAll(keys);
			}
		}

		_selectedKeys.clear();
		_selectedKeys.addAll(selectedKeys);
		_removeSelectedRowsCommand.fireStateChanged();
		// The types offered for a new row may depend on the selected rows.
		_addRowCommand.fireStateChanged();

		if (_policy == RowEditPolicy.SELECTED && isEditing() && _tableControl != null
			&& !flipped.isEmpty()) {
			for (Object key : flipped) {
				_rowRecords.remove(_arrangement.row(key));
			}
			_tableControl.invalidateRowCells(flipped);
		}
	}

	/**
	 * Refuses to leave edited rows that have errors.
	 *
	 * <p>
	 * Under the {@link RowEditPolicy#SELECTED} policy, only the selected row is editable. A row
	 * whose cells show errors would no longer show them once another row is selected, so the user
	 * cannot leave it: the rows are {@link RowSetEditSession#checkRowErrors(TLObject) checked},
	 * which also reveals errors the user has not seen yet, and the first row with errors refuses
	 * with its errors. Rows that are gone from the session, e.g. because they were removed, are not
	 * checked.
	 * </p>
	 *
	 * @param leftRows
	 *        The row objects that are no longer selected after the change.
	 * @throws TopLogicException
	 *         If a row has errors.
	 */
	private void checkLeaving(Collection<TLObject> leftRows) {
		if (_rowEdit != null && isEditing()) {
			for (TLObject row : leftRows) {
				_rowEdit.leave(row);
			}
			return;
		}
		if (_policy != RowEditPolicy.SELECTED || !isEditing()) {
			return;
		}
		RowSetEditSession session = session();
		for (TLObject row : leftRows) {
			List<ResKey> errors = session.checkRowErrors(row);
			if (!errors.isEmpty()) {
				throw ValidationErrors.refusal(
					com.top_logic.layout.view.command.I18NConstants.ERROR_ROW_HAS_VALIDATION_ERRORS, errors);
			}
		}
	}

	/**
	 * Stops following the conditions deciding which columns of the current table exist.
	 */
	private void disposeExistence() {
		_existence.dispose();
		_existence = Registration.NONE;
		_columnRefresh = () -> {
			// No table.
		};
	}

	/**
	 * Stops following the channels the headings of the current table read.
	 */
	private void disposeHeaders() {
		_headers.dispose();
		_headers = Registration.NONE;
	}

	/**
	 * Detaches the {@link TableFilterBinding} from the table it was created for.
	 */
	private void disposeFilterBinding() {
		if (_filterBinding != null) {
			_filterBinding.dispose();
			_filterBinding = null;
		}
	}

	/**
	 * Detaches the {@link DisplayedRowsBinding} from the table it was created for.
	 */
	private void disposeDisplayedRowsBinding() {
		if (_displayedRowsBinding != null) {
			_displayedRowsBinding.dispose();
			_displayedRowsBinding = null;
		}
	}

	/**
	 * Shows the commands changing the rows of a framed table in its toolbar: the
	 * {@link #getAddRowCommand() add-row command}, the
	 * {@link #getRemoveSelectedRowsCommand() removal of the selected rows} and the
	 * {@link #getTransferValuesCommand() transfer of values}, as far as the table offers them.
	 */
	private void updateToolbar(boolean showRowCommands) {
		disposeRowChoice();
		// The binding is resolved against the form object by now.
		updateRemoveCommand();

		List<ReactControl> buttons = new ArrayList<>();
		if (showRowCommands) {
			if (offersRowCreation()) {
				buttons.add(_addRowCommand.createButton(_context));
			}
			if (offersRowChoice()) {
				buttons.add(createRowChoice());
			}
			if (offersSelectedRowsRemoval()) {
				buttons.add(_removeSelectedRowsCommand.createButton(_context));
			}
			if (offersValueTransfer()) {
				buttons.add(_transferValuesCommand.createButton(_context));
			}
			if (_rowEdit != null) {
				buttons.add(_rowEdit.getSaveCommand().createButton(_context));
				buttons.add(_rowEdit.getDiscardCommand().createButton(_context));
			}
		}
		// The panel shows its toolbar while the toolbar holds a command.
		ReactToolbarControl rowCommands = createToolbar(_context);
		if (!buttons.isEmpty()) {
			rowCommands.addGroup(ROW_COMMANDS_GROUP, ToolbarGroupDisplay.INLINE, null, null, buttons);
		}
		getToolbar().replaceGroups(rowCommands);
	}

	/**
	 * An empty toolbar for the title bar of the table, which gives way as the toolbar of a panel does:
	 * where the commands do not fit beside the title, they show their icons only and then move into
	 * the overflow menu.
	 */
	private static ReactToolbarControl createToolbar(ViewContext context) {
		ReactToolbarControl result = new ReactToolbarControl(context);
		result.setOverflow(ToolbarOverflow.TRAILING);
		return result;
	}

	/**
	 * Whether the table offers to choose existing objects as new rows: while it is edited, for a
	 * binding that {@link RowSetBinding.AddMode#CHOOSE chooses} its rows, as long as the row set
	 * takes a further row, see {@link RowSetEditSession#offersChoice()}.
	 *
	 * <p>
	 * A {@link #setFramed framed} table offers the choice in its toolbar, as a button that opens
	 * the options of the bound attribute, see {@link SelectDisplay#BUTTON}: the user picks one or
	 * more of the objects that are no rows yet, and they become rows of the running edit, saved
	 * with the form.
	 * </p>
	 */
	public boolean offersRowChoice() {
		return isEditing() && session().offersChoice();
	}

	/**
	 * Whether the toolbar must be built again because the {@link #offersRowChoice() choice of new
	 * rows} is offered now and was not, or the other way round.
	 */
	private void updateRowChoice() {
		if (_framed && isEditing() && offersRowChoice() != (_rowChoice != null)) {
			updateToolbar(true);
		}
	}

	private ReactControl createRowChoice() {
		TLStructuredTypePart part = binding().getBoundPart();
		_rowChoice = new RowChoiceFieldModel(session(), part == null || part.isMultiple());
		LabelProvider optionLabels = AttributeOptions.labelsFor(part);
		LabelProvider labels = optionLabels == null ? MetaResourceProvider.INSTANCE
			: new CombinedResourceProvider(MetaResourceProvider.INSTANCE, optionLabels);
		Comparator<?> order = part == null ? AttributeOptions.byLabel() : AttributeOptions.orderFor(part);
		if (optionLabels != null) {
			order = SelectControlProvider.withLabels(order, optionLabels);
		}
		ReactDropdownSelectControl choice =
			new ReactDropdownSelectControl(_context, _rowChoice, labels, order, false, SelectDisplay.BUTTON);
		choice.setLabel(Resources.getInstance().getString(I18NConstants.ATTRIBUTE_TABLE_ADD));
		choice.setButtonImage(Icons.ATTRIBUTE_TABLE_ADD);
		choice.setButtonLabelShown(true);
		return choice;
	}

	private void disposeRowChoice() {
		if (_rowChoice != null) {
			_rowChoice.dispose();
			_rowChoice = null;
		}
	}

	private ReactButtonControl createDetailButton(ReactContext ctx, Object rowObject) {
		String label = Resources.getInstance().getString(I18NConstants.ATTRIBUTE_TABLE_DETAIL);
		ReactButtonControl button = new ReactButtonControl(ctx, label, context -> {
			openDetailDialog(rowObject);
		});
		button.setImage(Icons.ATTRIBUTE_TABLE_DETAIL);
		button.setDisplayMode(ButtonDisplayMode.ICON_ONLY);
		button.setAppearance(ButtonAppearance.GHOST);
		button.setSize(ButtonSize.SMALL);
		return button;
	}

	/**
	 * Opens the detail dialog for the given row object.
	 *
	 * <p>
	 * Follows the {@link com.top_logic.layout.view.command.OpenDialogAction} pattern: loads the
	 * configured view XML, creates a fresh {@link ViewContext}, injects channels for the row object
	 * and edit mode, and opens the dialog via {@link DialogManager}.
	 * </p>
	 *
	 * @param rowObject
	 *        The row object (the overlay it is edited in) to display in the dialog.
	 */
	private void openDetailDialog(Object rowObject) {
		if (_detailDialogConfig == null) {
			Logger.info("No detail dialog configured for row-set table.", RowSetTableControl.class);
			return;
		}

		DialogManager mgr = _context.getDialogManager();
		if (mgr == null) {
			Logger.warn("No DialogManager available, cannot open detail dialog.", RowSetTableControl.class);
			return;
		}

		// Load the dialog view from the configured layout path.
		String viewPath = _detailDialogConfig.getLayout().fullPath();
		ViewElement dialogView;
		try {
			dialogView = ViewLoader.getOrLoadView(viewPath);
		} catch (ConfigurationException ex) {
			throw new RuntimeException("Failed to load detail dialog view: " + viewPath, ex);
		}

		// Create a fresh ViewContext for the dialog scope.
		// The dialog is no part of the region of a context menu around the table.
		ViewContext dialogContext =
			new DefaultViewContext(_context).withScope(ContextMenuTargetSink.class, null);
		List<ViewChannel> dialogChannels = new ArrayList<>();

		// Inject the row object into the configured input channel.
		String inputChannelName = _detailDialogConfig.getInputChannel();
		if (inputChannelName != null && rowObject != null) {
			DefaultViewChannel inputChannel = new DefaultViewChannel(inputChannelName);
			inputChannel.set(rowObject);
			dialogContext.registerChannel(inputChannelName, inputChannel);
			dialogChannels.add(inputChannel);
		}

		// Inject the edit mode state into the configured edit-mode channel.
		String editModeChannelName = _detailDialogConfig.getEditModeChannel();
		if (editModeChannelName != null && !editModeChannelName.isEmpty()) {
			DefaultViewChannel editModeChannel = new DefaultViewChannel(editModeChannelName);
			// A table that is displayed view only while the form is edited opens its rows view only, so
			// does a table whose rows are objects it only refers to.
			editModeChannel.set(Boolean.valueOf(isEditable() && ownsRows()));
			dialogContext.registerChannel(editModeChannelName, editModeChannel);
			dialogChannels.add(editModeChannel);
		}

		// Create the dialog control tree from the view definition.
		ReactControl dialogControl = ViewUnitControl.forView(dialogContext, viewPath, dialogView);
		ObservingChannels.observeWhileDisplayed(dialogControl, dialogChannels, dialogContext);

		// Open the dialog.
		mgr.openDialog(false, dialogControl, result -> {
			// After dialog close, refresh the row's cell models.
			// The dialog's store-form-state may have applied changes to the row overlay
			// without going through the cell's AttributeFieldModel.setValue(), so the
			// cached values in the cell models may be stale.
			if (rowObject instanceof TLObject row) {
				CompositionRowModel rowModel = findRowModel(row);
				if (rowModel != null) {
					rowModel.refreshColumnModels();
				}
			}
		});
	}

	/**
	 * Renders a read-only cell of the given row of the edited table as the objects it shows are
	 * currently edited.
	 *
	 * <p>
	 * A cell shows stored objects, also when they are edited in the same form as rows of this
	 * table: the cell of a container showing its parts, say. The cell is built in a
	 * {@link TracingScope} over the overlays of the form, which answers the read of an edited
	 * object from its buffer, so the cell shows the pending changes. The scope records the
	 * attribute values read, so a later change of one of them builds the cell again, see
	 * {@link #updateCells()}. A cell control built later on, when the cell is displayed, is built in
	 * such a scope as well.
	 * </p>
	 *
	 * @param column
	 *        The name of the column of the cell.
	 */
	private CellContent renderAsEdited(TLObject row, String column, Supplier<CellContent> render) {
		RowRecord record = record(row);
		return record == null ? render.get() : renderAsEdited(record.cell(column), render);
	}

	/**
	 * Computes a value from the objects as they are currently edited, see
	 * {@link #renderAsEdited(TLObject, String, Supplier)}, without following what it reads.
	 */
	public <T> T computeAsEdited(Supplier<T> computation) {
		OverlayLookup overlays = editedOverlays();
		if (overlays == null) {
			return computation.get();
		}
		try (TracingScope scope = TracingScope.open(null, overlays)) {
			return computation.get();
		}
	}

	private static CellContent renderAsEdited(CellRecord cell, Supplier<CellContent> render) {
		Reads reads = cell._shown;
		CellContent content = reads.trace(render);
		if (content instanceof CellContent.Raw raw && raw.payload() instanceof CellControlFactory factory) {
			return new CellContent.Raw((CellControlFactory) context -> reads.trace(() -> factory.create(context)),
				raw.tooltip());
		}
		return content;
	}

	/**
	 * Computes the CSS class or the color role of a row of the edited table, or of one of its cells, as the
	 * objects are currently edited, so that it follows the values it is computed from and the rights
	 * of the user to read them, see {@link #updateCells()}. The row of a deleted object has no style.
	 *
	 * @param styles
	 *        Where the style is recorded.
	 * @param column
	 *        The name of the column of the cell, {@link RowRecord#WHOLE_ROW} for the row itself.
	 */
	private <T> T styleAsEdited(TLObject row, Function<RowRecord, Map<String, Decision>> styles, String column,
			Supplier<T> style) {
		if (DeletedObjects.isDeleted(row)) {
			return null;
		}
		RowRecord record = record(row);
		return record == null ? style.get() : record.style(styles.apply(record), column).take(style);
	}

	/**
	 * The given function computing the CSS class or the color role of a row, following the edits of
	 * the form, see {@link #styleAsEdited(TLObject, Function, String, Supplier)}.
	 *
	 * @param style
	 *        The function, {@code null} for none.
	 */
	private <T> Function<TLObject, T> rowStyle(Function<? super TLObject, T> style,
			Function<RowRecord, Map<String, Decision>> styles) {
		return style == null ? null
			: row -> styleAsEdited(row, styles, RowRecord.WHOLE_ROW, () -> style.apply(row));
	}

	/**
	 * Takes a decision about the edit of the given row while its cells are built - whether a cell
	 * of it is edited, whether it can be removed - and records it, together with the attribute
	 * values it was taken from.
	 *
	 * <p>
	 * A decision may depend on values of the row that are edited - the condition of a
	 * {@link ColumnSetup#editing() column} or the {@link #setRowEditable(Predicate) row
	 * condition} reading an attribute of the row. When one of these values changes, the decision
	 * is taken again, and the cell is built again if it turns out differently, see
	 * {@link #updateCells()}.
	 * </p>
	 *
	 * @param row
	 *        The row the decision is about.
	 * @param column
	 *        The name of the column whose cell it decides.
	 * @param decision
	 *        Takes the decision.
	 * @return The decision taken.
	 */
	private <T> T decide(TLObject row, String column, Supplier<T> decision) {
		RowRecord record = record(row);
		return record == null ? decision.get() : record.cell(column)._edited.take(decision);
	}

	/**
	 * Remembers what the user sees of the value of a read-only cell about to be built, so that the
	 * cell is built again when the rights of the user change that while the rows are edited, see
	 * {@link #rightsChecked()}.
	 *
	 * @param row
	 *        The row of the cell.
	 * @param column
	 *        The name of the column of the cell.
	 * @param value
	 *        Reads the value of the cell.
	 */
	private void observeVisible(TLObject row, String column, Supplier<?> value) {
		RowRecord record = record(row);
		if (record != null) {
			record.cell(column)._visible.take(() -> DeletedObjects.isDeleted(row) ? new HashMultiSet<>() : visible(value.get()));
		}
	}

	/**
	 * The record of the given row, {@code null} while the rows are not edited.
	 */
	private RowRecord record(TLObject row) {
		OverlayLookup overlays = editedOverlays();
		return overlays == null ? null : _rowRecords.computeIfAbsent(row, x -> new RowRecord(overlays));
	}

	private OverlayLookup editedOverlays() {
		return isEditing() ? session().overlays() : null;
	}

	private void clearRecords() {
		_rowRecords.clear();
		_groupRecords.clear();
		_groupValues.clear();
	}

	/**
	 * Renders the subtotal of a column over the rows of a group as these rows are currently edited.
	 * The cell is built again like a {@link #renderAsEdited(TLObject, String, Supplier) read-only
	 * cell} of a row: when a value it was computed from changes, and when the rights of the user to
	 * see the subtotal change.
	 *
	 * @param subtotal
	 *        Computes the subtotal, {@code null} if it is not known apart from its display.
	 */
	private CellContent renderSubtotal(Group<TLObject> group, String column, Supplier<?> subtotal,
			Supplier<CellContent> render) {
		OverlayLookup overlays = editedOverlays();
		if (overlays == null) {
			return render.get();
		}
		GroupRecord record =
			_groupRecords.computeIfAbsent(group.key(), x -> new GroupRecord(overlays, group.members()));
		CellRecord cell = record.cell(column);
		if (subtotal != null) {
			cell._visible.take(() -> visible(subtotal.get()));
		}
		return renderAsEdited(cell, render);
	}

	/**
	 * Renders the value the rows of a group have in common as the object it names is currently
	 * edited, see {@link #renderAsEdited(TLObject, String, Supplier)}.
	 */
	private CellContent renderGroupValue(String groupColumn, Object value, Supplier<CellContent> render) {
		OverlayLookup overlays = editedOverlays();
		if (overlays == null || DeletedObjects.isDeleted(value)) {
			return render.get();
		}
		CellRecord cell =
			_groupValues.computeIfAbsent(new GroupValue(groupColumn, value), x -> new CellRecord(overlays));
		cell._visible.take(() -> visible(value));
		return renderAsEdited(cell, render);
	}

	/**
	 * What the user sees of the given cell value: its elements, those {@link Withheld withheld} from
	 * the user marked. A computed value contains only what the user may read.
	 *
	 * <p>
	 * The order of the elements is no part of it, an unordered reference delivers them in any order.
	 * A deleted object has no rights to ask for and is left out.
	 * </p>
	 */
	private static MultiSet<Object> visible(Object value) {
		Collection<?> elements = value instanceof Collection<?> collection ? collection : Collections.singletonList(value);
		MultiSet<Object> result = new HashMultiSet<>();
		for (Object element : elements) {
			if (!DeletedObjects.isDeleted(element)) {
				result.add(ColumnProviderService.isPlaceholder(element) ? new Withheld(element) : element);
			}
		}
		return result;
	}

	/**
	 * A value shown by a placeholder, see {@link ColumnProviderService#isPlaceholder(Object)}.
	 */
	private record Withheld(Object value) {
		// Pure marker.
	}

	/**
	 * What was read while the cells of a row of the edited table were built.
	 *
	 * @see #updateCells()
	 */
	private static class RowRecord {

		/** Stands for the row itself where its cells are recorded by the name of their column. */
		static final String WHOLE_ROW = "";

		private final OverlayLookup _overlays;

		final Map<String, CellRecord> _cells = new HashMap<>();

		/** The CSS classes of the cells, by the name of their column, and of the {@link #WHOLE_ROW row}. */
		final Map<String, Decision> _cssClasses = new HashMap<>();

		/** The color roles of the cells, by the name of their column, and of the {@link #WHOLE_ROW row}. */
		final Map<String, Decision> _colors = new HashMap<>();

		RowRecord(OverlayLookup overlays) {
			_overlays = overlays;
		}

		/** The record of a CSS class or color role in the given ones. */
		Decision style(Map<String, Decision> styles, String column) {
			return styles.computeIfAbsent(column, x -> new Decision(_overlays));
		}

		/**
		 * Whether the row or a cell would get another CSS class or color role now, see
		 * {@link #staleColumns(Predicate, boolean)}.
		 */
		boolean isStylingStale(Predicate<Reads> changed, boolean decideAgain) {
			return Stream.concat(_cssClasses.values().stream(), _colors.values().stream())
				.anyMatch(style -> style.isOutdated(changed, decideAgain));
		}

		CellRecord cell(String column) {
			return _cells.computeIfAbsent(column, x -> new CellRecord(_overlays));
		}

		/**
		 * The names of the columns whose cells would be built differently now.
		 *
		 * @param changed
		 *        Whether one of the given values has changed.
		 * @param decideAgain
		 *        Whether decisions are taken again also where no value has changed, because the
		 *        rights of the user may have.
		 */
		Set<String> staleColumns(Predicate<Reads> changed, boolean decideAgain) {
			Set<String> result = new HashSet<>();
			for (Map.Entry<String, CellRecord> entry : _cells.entrySet()) {
				if (entry.getValue().isStale(changed, decideAgain)) {
					result.add(entry.getKey());
				}
			}
			return result;
		}
	}

	/**
	 * What was read while the subtotals in the header row of a group were computed.
	 */
	private static final class GroupRecord extends RowRecord {

		private final List<TLObject> _members;

		GroupRecord(OverlayLookup overlays, List<TLObject> members) {
			super(overlays);
			_members = members;
		}

		/** Whether a row of the group was deleted, so that nothing can be computed over the rows. */
		boolean isOutdated() {
			return _members.stream().anyMatch(DeletedObjects::isDeleted);
		}
	}

	/**
	 * A value the rows of a group have in common.
	 *
	 * @param column
	 *        The name of the grouping column holding the value.
	 * @param value
	 *        The value.
	 */
	private record GroupValue(String column, Object value) {

		/** Whether the value is the one displayed in the header row of the given group. */
		boolean isValueOf(GroupKey group) {
			List<Object> values = group.values();
			return !values.isEmpty() && Objects.equals(values.get(values.size() - 1), value);
		}
	}

	/**
	 * What a cell of a row of the edited table was built from.
	 */
	private static final class CellRecord {

		/** Read for the display of a read-only cell. */
		final Reads _shown;

		/** Whether the cell is edited - for the removal column, the {@link Removal}. */
		final Decision _edited;

		/** What the user sees of the value of a read-only cell, see {@link RowSetTableControl#visible(Object)}. */
		final Decision _visible;

		CellRecord(OverlayLookup overlays) {
			_shown = new Reads(overlays);
			_edited = new Decision(overlays);
			_visible = new Decision(overlays);
		}

		/** See {@link RowRecord#staleColumns(Predicate, boolean)}. */
		boolean isStale(Predicate<Reads> changed, boolean decideAgain) {
			return changed.test(_shown) || _edited.isOutdated(changed, decideAgain)
				|| _visible.isOutdated(changed, decideAgain);
		}
	}

	/**
	 * Something decided while a cell was built, with the values it was decided from.
	 */
	private static final class Decision {

		private final OverlayLookup _overlays;

		private Reads _reads;

		private Supplier<?> _decision;

		private Object _taken;

		Decision(OverlayLookup overlays) {
			_overlays = overlays;
		}

		<T> T take(Supplier<T> decision) {
			_reads = new Reads(_overlays);
			T result = _reads.trace(decision);
			_decision = decision;
			_taken = result;
			return result;
		}

		/**
		 * Whether the decision turns out differently when taken again now. If not, it is observed
		 * with the values read now.
		 *
		 * @param changed
		 *        Whether one of the given values has changed.
		 * @param decideAgain
		 *        Whether to take the decision again also if no value has changed.
		 */
		boolean isOutdated(Predicate<Reads> changed, boolean decideAgain) {
			if (_decision == null || !(decideAgain || changed.test(_reads))) {
				return false;
			}
			Reads reads = new Reads(_overlays);
			if (!Objects.equals(reads.trace(_decision), _taken)) {
				return true;
			}
			_reads = reads;
			return false;
		}
	}

	/**
	 * The values read by a computation that runs in a {@link TracingScope} over the edits of the
	 * form.
	 */
	private static final class Reads {

		private final OverlayLookup _overlays;

		private final ReadValues _values;

		/** The attributes read by the running computation, {@code null} while none runs. */
		private Set<Pointer> _running;

		Reads(OverlayLookup overlays) {
			_overlays = overlays;
			_values = new ReadValues(overlays);
		}

		/** Runs the given computation, adding what it reads. */
		<T> T trace(Supplier<T> computation) {
			Set<Pointer> outer = _running;
			Set<Pointer> attributes = new LinkedHashSet<>();
			_running = attributes;
			T result;
			try (TracingScope scope = TracingScope.open(this::read, _overlays)) {
				result = computation.get();
			} finally {
				_running = outer;
			}
			_values.remember(attributes);
			return result;
		}

		private void read(Pointer attribute) {
			if (_running != null) {
				_running.add(attribute);
			} else {
				// A control reads on after it was created, see ModelDisplay.ofCurrentScope().
				_values.remember(List.of(attribute));
			}
		}

		boolean changed() {
			return _values.changed();
		}

		boolean changed(Collection<TLStructuredTypePart> attributes) {
			for (TLStructuredTypePart attribute : attributes) {
				if (_values.changed(attribute)) {
					return true;
				}
			}
			return false;
		}
	}

	/**
	 * Updates the display after the value of a row was changed in its cell, see
	 * {@link #updateCells()}.
	 */
	private void rowValueChanged(TLObject row, TLStructuredTypePart part) {
		rowChanged(row, List.of(part));
	}

	/**
	 * Updates the display after values of a row were changed, see {@link #updateCells()}.
	 */
	private void rowChanged(TLObject row, Collection<TLStructuredTypePart> parts) {
		_changedRows.add(row);
		_changedParts.addAll(parts);
		scheduleUpdate();
	}

	/**
	 * Follows a value written in the form the rows are edited in: in a field, in another row set, in
	 * an object edited with the rows.
	 */
	private void valueChanged(TLStructuredTypePart part) {
		_changedParts.add(part);
		scheduleUpdate();
	}

	private void allValuesChanged() {
		_allChanged = true;
		scheduleUpdate();
	}

	/**
	 * A value written into a row of a table editing its rows itself, or into an object edited with
	 * the row, is an input in that row, see {@link RowByRowEdit#onRowValueChanged(TLObject)} and
	 * {@link RowSetEditSession#rowEditing(TLObject)}. What is written to put a new row into its parent
	 * is none, see
	 * {@link RowSetEditSession#placesNewRow(TLObject, TLStructuredTypePart)}.
	 */
	private void valueWritten(TLObject buffer, TLStructuredTypePart part) {
		RowSetEditSession session = session();
		if (session != null && session.findRowModel(buffer) == null) {
			// The change of a row is announced separately.
			valueChanged(part);
		}
		if (_rowEdit == null || (session != null && session.placesNewRow(buffer, part))) {
			return;
		}
		TLObject row = session == null ? null : session.rowEditing(buffer);
		if (row != null) {
			_rowEdit.onRowValueChanged(row);
		}
	}

	/**
	 * An input rejected in a row of a table editing its rows itself is an input in that row like a
	 * value written: the row is locked and has to be corrected or discarded. So is one dropped with
	 * the deleted object of the row, which {@link RowByRowEdit} reports as lost.
	 */
	private void inputRejected(TLObject row) {
		if (_rowEdit != null) {
			_rowEdit.onRowValueChanged(row);
		}
	}

	/**
	 * Takes the decisions about the edit of the displayed rows again after a commit and builds those
	 * cells again for which one turns out differently: a cell is edited or displayed, and a row can
	 * be removed or not, as the rights of the user allow now. A read-only cell is built again where
	 * the user lost or got the right to see its value, so a value the user may not see does not stay
	 * in the display, and where the commit changed a value it shows.
	 *
	 * <p>
	 * What was recorded for a row without cells is dropped, it is recorded when its cells are built.
	 * </p>
	 */
	private void rightsChecked() {
		if (_rowEdit != null) {
			_rowEdit.modelChanged();
		}
		if (_tableControl == null || !isEditing()) {
			return;
		}
		Set<Object> displayed = _tableControl.rowsWithCells();
		_rowRecords.keySet().removeIf(row -> _arrangement.keys(row).stream().noneMatch(displayed::contains));
		_groupRecords.keySet().retainAll(displayed);
		for (TLObject row : new ArrayList<>(_rowRecords.keySet())) {
			if (!DeletedObjects.isDeleted(row)) {
				session().updateCellRights(row);
			}
		}
		allValuesChanged();
		if (_rowEdit != null) {
			_rowEdit.rightsChecked();
		}
		_addRowCommand.fireStateChanged();
		_removeSelectedRowsCommand.fireStateChanged();
	}

	/**
	 * Schedules {@link #updateCells()} for the completion of the interaction
	 * ({@link DeliveryScope#afterInteraction(Runnable)}).
	 *
	 * <p>
	 * A change is reported while the value entered is still being applied, and the input it was
	 * entered in takes it into its state only afterwards. Pushing the rows earlier would send that
	 * input with the value it had before. A cell control replaced earlier could be among the
	 * listeners still to be notified of the change.
	 * </p>
	 */
	private void scheduleUpdate() {
		if (_updateScheduled) {
			return;
		}
		_updateScheduled = true;
		DeliveryScope.afterInteraction(this::updateCells);
	}

	/**
	 * Builds the read-only cells again that were built from a value that has changed, so they show
	 * it, and those cells that are edited now and were not before, or the other way round.
	 *
	 * <p>
	 * All other cells of a row being edited are kept, so its inputs stay as they are. The CSS
	 * classes and the color roles of the row and its cells are computed again if a value of the row,
	 * a value they were computed from, or the right of the user to read it has changed. A row that
	 * is not edited is built again as a whole. In the header row of a group, the subtotals and the
	 * value of the group follow like read-only cells.
	 * </p>
	 *
	 * <p>
	 * Which rows {@link #setSelectable(Predicate) can be selected} is asked again.
	 * </p>
	 */
	private void updateCells() {
		_updateScheduled = false;
		Set<TLObject> changedRows = Collections.newSetFromMap(new IdentityHashMap<>());
		changedRows.addAll(_changedRows);
		List<TLStructuredTypePart> changedParts = new ArrayList<>(_changedParts);
		boolean all = _allChanged;
		_changedRows.clear();
		_changedParts.clear();
		_allChanged = false;
		if (_tableControl == null || !isEditing()) {
			return;
		}

		Predicate<Reads> changed = all ? Reads::changed : reads -> reads.changed(changedParts);
		Set<TLObject> rows = Collections.newSetFromMap(new IdentityHashMap<>());
		rows.addAll(changedRows);
		rows.addAll(_rowRecords.keySet());

		List<Object> staleRows = new ArrayList<>();
		Map<Object, Set<String>> staleCells = new HashMap<>();
		List<Object> restyled = new ArrayList<>();
		for (TLObject row : rows) {
			if (DeletedObjects.isDeleted(row)) {
				continue;
			}
			Collection<Object> keys = _arrangement.keys(row);
			RowRecord record = _rowRecords.get(row);
			Set<String> columns = record == null ? Set.of() : record.staleColumns(changed, all);
			if (!isRowEditable(row)) {
				if (!columns.isEmpty() || changedRows.contains(row)) {
					// Recorded anew when the cells are built again.
					_rowRecords.remove(row);
					staleRows.addAll(keys);
					continue;
				}
			} else if (!columns.isEmpty()) {
				record._cells.keySet().removeAll(columns);
				keys.forEach(key -> staleCells.put(key, columns));
				continue;
			}
			if (changedRows.contains(row) || (record != null && record.isStylingStale(changed, all))) {
				restyled.addAll(keys);
			}
		}
		addStaleHeaderCells(staleCells, changed, all);
		if (!restyled.isEmpty()) {
			_tableControl.refreshCellStyling(restyled);
		}
		if (!staleCells.isEmpty()) {
			_tableControl.rebuildCells(staleCells);
		}
		if (!staleRows.isEmpty()) {
			_tableControl.invalidateRowCells(staleRows);
		}
		updateSelectability();
	}

	/**
	 * Adds the cells of the header rows of the groups that would be built differently now.
	 *
	 * @param staleCells
	 *        Receives the names of the columns by the key of the group.
	 * @param changed
	 *        See {@link RowRecord#staleColumns(Predicate, boolean)}.
	 * @param decideAgain
	 *        See {@link RowRecord#staleColumns(Predicate, boolean)}.
	 */
	private void addStaleHeaderCells(Map<Object, Set<String>> staleCells, Predicate<Reads> changed,
			boolean decideAgain) {
		for (Map.Entry<GroupKey, GroupRecord> entry : _groupRecords.entrySet()) {
			GroupRecord record = entry.getValue();
			Set<String> columns = record.isOutdated() ? Set.of() : record.staleColumns(changed, decideAgain);
			if (!columns.isEmpty()) {
				record._cells.keySet().removeAll(columns);
				staleCells.put(entry.getKey(), columns);
			}
		}

		List<GroupValue> staleValues = new ArrayList<>();
		for (Map.Entry<GroupValue, CellRecord> entry : _groupValues.entrySet()) {
			if (!DeletedObjects.isDeleted(entry.getKey().value()) && entry.getValue().isStale(changed, decideAgain)) {
				staleValues.add(entry.getKey());
			}
		}
		if (staleValues.isEmpty()) {
			return;
		}
		_groupValues.keySet().removeAll(staleValues);
		// The header row shows the value of its group in the first column, whichever that is.
		String firstColumn = _tableControl.getView().columns().get(0).name();
		for (Object key : _tableControl.rowsWithCells()) {
			if (key instanceof GroupKey group && staleValues.stream().anyMatch(value -> value.isValueOf(group))) {
				staleCells.computeIfAbsent(group, x -> new HashSet<>()).add(firstColumn);
			}
		}
	}

	/**
	 * Names the {@link #getRemoveSelectedRowsCommand() removal of the selected rows} after what the
	 * save does with the removed rows: "Delete selected" where it deletes their objects, "Remove
	 * selected" where it only unlinks them, see {@link RowSetBinding#getRemoveMode()}.
	 */
	private void updateRemoveCommand() {
		Resources resources = Resources.getInstance();
		if (binding().getRemoveMode() == RowSetBinding.RemoveMode.DELETE) {
			_removeSelectedRowsCommand.setDisplay(resources.getString(I18NConstants.TABLE_REMOVE_SELECTED_ROWS),
				null, Icons.ATTRIBUTE_TABLE_DELETE);
		} else {
			_removeSelectedRowsCommand.setDisplay(resources.getString(I18NConstants.TABLE_UNLINK_SELECTED_ROWS),
				resources.getString(I18NConstants.TABLE_UNLINK_SELECTED_ROWS.tooltip()), Icons.ATTRIBUTE_TABLE_UNLINK);
		}
	}

	/**
	 * The button adding a copy of the given row, see {@link #copyRow(TLObject, Object)}.
	 */
	private ReactButtonControl createCopyButton(ReactContext ctx, TLObject row, Object rowKey) {
		Resources resources = Resources.getInstance();
		ReactButtonControl button = new ReactButtonControl(ctx, resources.getString(I18NConstants.ATTRIBUTE_TABLE_COPY),
			context -> copyRow(row, rowKey));
		button.setTooltip(resources.getString(I18NConstants.ATTRIBUTE_TABLE_COPY.tooltip()));
		button.setImage(Icons.ATTRIBUTE_TABLE_COPY);
		button.setDisplayMode(ButtonDisplayMode.ICON_ONLY);
		button.setAppearance(ButtonAppearance.GHOST);
		button.setSize(ButtonSize.SMALL);
		return button;
	}

	/**
	 * The button removing the given row: "Delete" where the save deletes the object of a removed
	 * row, "Remove" where it only unlinks it, see {@link RowSetBinding#getRemoveMode()}.
	 *
	 * @param refusal
	 *        Why the row cannot be removed: the button is disabled and gives the reason. {@code null}
	 *        if it can be removed.
	 */
	private ReactButtonControl createDeleteButton(ReactContext ctx, Object rowObject, ResKey refusal) {
		boolean deletes = binding().getRemoveMode() == RowSetBinding.RemoveMode.DELETE;
		Resources resources = Resources.getInstance();
		String label = resources.getString(deletes ? I18NConstants.ATTRIBUTE_TABLE_DELETE : I18NConstants.ATTRIBUTE_TABLE_UNLINK);
		ReactButtonControl button = new ReactButtonControl(ctx, label, context -> {
			if (rowObject instanceof TLObject row) {
				removeRow(row);
			}
		});
		if (!deletes) {
			button.setTooltip(resources.getString(I18NConstants.ATTRIBUTE_TABLE_UNLINK.tooltip()));
		}
		if (refusal != null) {
			button.setDisabled(true);
			button.setTooltip(resources.getString(refusal));
		}
		button.setImage(deletes ? Icons.ATTRIBUTE_TABLE_DELETE : Icons.ATTRIBUTE_TABLE_UNLINK);
		button.setDisplayMode(ButtonDisplayMode.ICON_ONLY);
		button.setAppearance(ButtonAppearance.GHOST);
		button.setSize(ButtonSize.SMALL);
		return button;
	}

	@Override
	protected void onCleanup() {
		_arrangement.release();
		stopObservingRowInputs();
		stopObservingCreationInputs();
		disposeExistence();
		disposeHeaders();
		disposeFilterBinding();
		disposeDisplayedRowsBinding();
		disposeRowChoice();
		// The table is part of the state and is disposed with it; only the reference is dropped
		// here, so a trailing event cannot reach a torn-down control.
		_tableControl = null;
		clearRecords();
		_changedRows.clear();
		_changedParts.clear();
		if (_rowEdit != null) {
			_rowEdit.dispose();
		}
		_editor.dispose();
		super.onCleanup();
	}

	/**
	 * Adapts a type-derived {@link Column} (rows typed {@code Object}) to the {@link TLObject} row
	 * type of this table, rendering cells editable when the enclosing form edits and the
	 * {@link RowEditPolicy} covers the row, and read-only cells exactly as the column built from its
	 * {@link ColumnSetup} renders them - with the display, the tooltip, the CSS class and the color
	 * role it declares, and the view-mode field display of the values' type otherwise (so value
	 * types keep their interactive display, e.g. a download link).
	 */
	private final class EditAwareColumn<V> implements Column<TLObject, V> {

		private final Column<Object, V> _inner;

		private final ColumnSetup _setup;

		/** Whether the rows may be changed, so that an editable cell renders its input. */
		private final boolean _editable;

		/**
		 * Whether the rows are edited, so that a read-only cell shows the pending changes, also
		 * while the rows may not be changed.
		 */
		private final boolean _edited;

		EditAwareColumn(Column<Object, V> inner, ColumnSetup setup, boolean editable, boolean edited) {
			_inner = inner;
			_setup = setup;
			_editable = editable;
			_edited = edited;
		}

		@Override
		public String name() {
			return _inner.name();
		}

		@Override
		public ResKey label() {
			return _inner.label();
		}

		@Override
		public ColumnAlignment alignment() {
			return _inner.alignment();
		}

		@Override
		public boolean pinnedEnd() {
			return _inner.pinnedEnd();
		}

		@Override
		public boolean required() {
			// No row of a table choosing its rows is edited, so none asks for a value.
			return _editable && ownsRows() && _setup != null && _setup.editing() != null
				&& _setup.editing().required();
		}

		@Override
		public String cssClass() {
			return _inner.cssClass();
		}

		@Override
		public V value(TLObject row) {
			return _inner.value(row);
		}

		@Override
		public CellRenderer<V> renderer() {
			// A cell of a row is rendered by renderCell(), so this is the value of a group.
			CellRenderer<V> renderer = _inner.renderer();
			return _edited ? value -> renderGroupValue(name(), value, () -> renderer.render(value)) : renderer;
		}

		@Override
		public CellContent renderCell(TLObject row) {
			if (DeletedObjects.isDeleted(row)) {
				// Deleted elsewhere, displayed only until the rows are replaced.
				return CellContent.empty();
			}
			if (_editable && row != null && decide(row, name(), () -> isRowEditable(row) && offersEdit(row))) {
				return new CellContent.Raw((CellControlFactory) context -> {
					ReactControl editControl = buildEditCellControl(context, row, _setup);
					return editControl != null
						? editControl
						: CellContentReactAdapter.toControl(context, renderReadOnly(row));
				});
			}
			return renderReadOnly(row);
		}

		private CellContent renderReadOnly(TLObject row) {
			if (_edited && row != null) {
				observeVisible(row, name(), () -> _inner.value(row));
				return renderAsEdited(row, name(), () -> _inner.renderCell(row));
			}
			return _inner.renderCell(row);
		}

		@Override
		public String searchText(TLObject row) {
			return _inner.searchText(row);
		}

		/**
		 * Whether the column offers an edit of the given row's cell.
		 */
		private boolean offersEdit(TLObject row) {
			CellEditing editing = _setup.editing();
			return editing != null && editing.canEdit(row);
		}

		@Override
		public Optional<Sort<V>> sort() {
			return _inner.sort();
		}

		@Override
		public List<ColumnFilter<V>> filters() {
			return _inner.filters();
		}

		@Override
		public Optional<ColumnFilter<V>> filter() {
			return _inner.filter();
		}

		@Override
		public Optional<Aggregator<TLObject, V>> aggregate() {
			return _inner.aggregate().map(aggregator -> new Aggregator<>() {
				@Override
				public CellContent over(Group<TLObject> group) {
					Supplier<CellContent> render = () -> aggregator.over(asObjectGroup(group));
					return _edited ? renderSubtotal(group, name(), subtotal(group), render) : render.get();
				}

				@Override
				public Object exportValue(Group<TLObject> group) {
					return aggregator.exportValue(asObjectGroup(group));
				}
			});
		}

		/**
		 * Computes the subtotal of the column over the given group, {@code null} for a column that is
		 * not built from a {@link ColumnSetup}.
		 */
		private Supplier<?> subtotal(Group<TLObject> group) {
			Function<List<Object>, Object> aggregate = _setup == null ? null : _setup.aggregate();
			return aggregate == null ? null : () -> aggregate.apply(List.copyOf(group.members()));
		}

		@Override
		public int defaultWidth() {
			return _inner.defaultWidth();
		}

		@Override
		public boolean exportable() {
			return _inner.exportable();
		}

		@Override
		public Object exportValue(TLObject row) {
			return _inner.exportValue(row);
		}

		@Override
		public boolean frozenEligible() {
			return _inner.frozenEligible();
		}

		@Override
		public String cssClass(TLObject row) {
			return _edited && row != null
				? styleAsEdited(row, record -> record._cssClasses, name(), () -> _inner.cssClass(row))
				: _inner.cssClass(row);
		}

		@Override
		public ValueColor color(TLObject row) {
			return _edited && row != null
				? styleAsEdited(row, record -> record._colors, name(), () -> _inner.color(row))
				: _inner.color(row);
		}

		@Override
		public String headerClass() {
			return _inner.headerClass();
		}

		@Override
		public ValueColor headerRole() {
			return _inner.headerRole();
		}

		@Override
		public Optional<CellExistence<TLObject>> existence() {
			return _inner.existence().map(existence -> existence::cellExists);
		}

	}

	private static Group<Object> asObjectGroup(Group<TLObject> group) {
		return new Group<>() {

			@Override
			public GroupKey key() {
				return group.key();
			}

			@Override
			public int size() {
				return group.size();
			}

			@Override
			public List<Object> members() {
				return List.copyOf(group.members());
			}
		};
	}

	/**
	 * The table as the presentation of the rows the {@link RowSetEditor} edits.
	 */
	private final class Presentation implements RowSetEditor.Presentation {

		@Override
		public void buildContent(List<? extends TLObject> rows, boolean editMode) {
			RowSetTableControl.this.buildContent(rows, editMode);
		}

		@Override
		public void refreshRows() {
			RowSetTableControl.this.refreshRows();
		}

		@Override
		public void formStateChanged(FormModel source) {
			RowSetTableControl.this.formStateChanged();
		}

		@Override
		public void rightsChecked() {
			RowSetTableControl.this.rightsChecked();
		}

		@Override
		public Display display(TLObject row, TLStructuredTypePart part) {
			return RowSetTableControl.this.display(row, part);
		}

		@Override
		public void rowValueChanged(TLObject row, TLStructuredTypePart part) {
			RowSetTableControl.this.rowValueChanged(row, part);
		}

		@Override
		public void rowChanged(TLObject row, Collection<TLStructuredTypePart> parts) {
			RowSetTableControl.this.rowChanged(row, parts);
		}

		@Override
		public void valueWritten(TLObject buffer, TLStructuredTypePart part) {
			RowSetTableControl.this.valueWritten(buffer, part);
		}

		@Override
		public boolean changedWithRow(TLObject row) {
			return _rowEdit == null || _rowEdit.lockFurtherChangedWith(row);
		}

		@Override
		public void inputRejected(TLObject row) {
			RowSetTableControl.this.inputRejected(row);
		}

		@Override
		public void updateErrorDisplay() {
			updateCompositionErrorDisplay();
		}
	}
}
