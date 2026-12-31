/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import jakarta.servlet.http.Part;

import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.react.ReactImages;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ReactParam;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.dnd.DropPlace;
import com.top_logic.layout.react.control.dnd.DropSupport;
import com.top_logic.layout.react.control.dnd.DropUploadArguments;
import com.top_logic.layout.react.control.dnd.DropZone;
import com.top_logic.layout.react.control.dnd.FileDropProbeArguments;
import com.top_logic.layout.react.control.dnd.FileDropSurface;
import com.top_logic.layout.react.control.dnd.ItemDropPlace;
import com.top_logic.layout.react.control.dnd.UploadDropTarget;
import com.top_logic.layout.react.control.identity.ObjectIdIndex;
import com.top_logic.layout.react.control.overlay.ContextMenuContribution;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.ContextMenuSupport;
import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.react.control.selection.ItemSelector;
import com.top_logic.layout.react.control.upload.UploadArguments;
import com.top_logic.layout.react.state.DataListState;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.command.ViewCommands;
import com.top_logic.layout.view.dnd.DeclaredDrop;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.list.DataListElement.Config;
import com.top_logic.layout.view.list.DataListElement.LineConfig;
import com.top_logic.layout.view.list.DataListElement.LinesConfig;
import com.top_logic.layout.view.list.DataListElement.RowActions;
import com.top_logic.layout.view.list.DataListElement.RowFunctions;
import com.top_logic.layout.view.list.DataListElement.TrailingConfig;
import com.top_logic.layout.view.list.DataListElement.TrailingDisplay;
import com.top_logic.layout.view.model.ChannelObjects;
import com.top_logic.layout.view.model.DisplayedInputs;
import com.top_logic.layout.view.model.ItemSelectionBinding;
import com.top_logic.layout.view.model.ObservedTypes;
import com.top_logic.layout.view.model.RowSourceObserver;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.RowFunction;
import com.top_logic.layout.view.table.RowKeys;
import com.top_logic.mig.html.HTMLFormatter;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.table.SelectionMode;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

import de.haumacher.msgbuf.data.DataObject;

/**
 * React control for {@code <data-list>}.
 *
 * <p>
 * Runs the {@code rows} TL-Script expression, serialises each row as a {@link DataListState.Row}
 * and publishes them to the {@link #REACT_MODULE} component (state {@link DataListState}); re-runs
 * and re-publishes when observed model objects change. A row click arrives as the
 * {@link #CMD_SELECT} command carrying the row id; the control resolves it to the row object, which
 * the {@link ItemSelectionBinding} writes to the two-way {@code selection} channel (and reflects an
 * incoming channel value as the selected id). The channel holds the row itself, so a detail view
 * reads the object directly. A {@link #isLocked(Object) locked} row is displayed, but cannot be
 * selected.
 * The optional {@code count} channel receives the number of rows with every serialisation, so a
 * section around the list can show it without asking the browser.
 * </p>
 *
 * <p>
 * A row may be any value: a stored object, a transient one, a dictionary, a text. A stored object is
 * one entry, however often the expression yields it, and its id is its name. Any other value is an
 * entry each time it is yielded, with an id of its own that it keeps across a refresh: the rows are
 * recognized by their {@link Config#getRowKey() key}, without one by being equal. Equal rows are
 * selected together, since the channel cannot tell them apart. <code>null</code> is no entry.
 * </p>
 *
 * <p>
 * Configured header {@code commands} are the engine's command buttons ({@link ReactButtonControl}),
 * rendered as children of the list: each follows its {@link ViewCommandModel}, so it is hidden while
 * the command's rules hide it, disabled with their reason as tooltip while they disable it, and
 * updated whenever the command's state changes - an input channel taking another value, say.
 * </p>
 *
 * <p>
 * Configured {@code row-commands} are offered per row. The row a menu was opened on reaches its
 * commands through a local {@code row-channel} this control registers, so an
 * {@code <executability>} rule sees the row and re-evaluates before the menu is composed. The menu
 * itself is the application's: the {@link #CMD_ROW_MENU}
 * command hands a {@link ContextMenuContribution} to the enclosing frame's {@link ContextMenuOpener},
 * which renders, positions and keyboard-operates it. Where there is no opener - a list outside an
 * {@code <app-shell>} - no trigger is rendered.
 * </p>
 *
 * <p>
 * A context menu enclosing the list learns the row it is opened on through the command
 * {@link #CMD_CONTEXT_MENU}. The selection stays as it is.
 * </p>
 */
public class DataListControl extends ReactControl implements ItemSelector, UploadHandler {

	/** The client component rendering the list. */
	public static final String REACT_MODULE = "TLDataList";

	/** The command selecting a row, see {@link #select(Map)}. */
	public static final String CMD_SELECT = "select";

	/** The command opening the commands of a row, see {@link #rowMenu(Map)}. */
	public static final String CMD_ROW_MENU = "rowMenu";

	/**
	 * The command telling the enclosing context menu the row it is about to be opened on, see
	 * {@link #contextMenu(Map)}.
	 */
	public static final String CMD_CONTEXT_MENU = "contextMenu";

	/**
	 * Argument of {@link #CMD_SELECT}, {@link #CMD_ROW_MENU} and {@link #CMD_CONTEXT_MENU}: the
	 * {@link DataListState.Row#getId() row ID}.
	 */
	public static final String ARG_ID = "id";

	/** Argument of {@link #CMD_ROW_MENU}: the client x coordinate to open the menu at. */
	public static final String ARG_X = "x";

	/** Argument of {@link #CMD_ROW_MENU}: the client y coordinate to open the menu at. */
	public static final String ARG_Y = "y";

	/** The encoded form of the invisible image, which the client renders as nothing. */
	private static final String NO_IMAGE = "none";

	/** The prefix of an image embedded as data URI. */
	private static final String DATA_URI_PREFIX = "data:";

	/** The count a badge shows no badge for. */
	private static final String NO_COUNT = "0";

	/** The {@link Config#getRowChannel() row channel} name used when none is configured. */
	private static final String DEFAULT_ROW_CHANNEL = "row";

	/** The {@link TrailingConfig#getElementChannel() element channel} name used when none is configured. */
	private static final String DEFAULT_ELEMENT_CHANNEL = "element";

	/** Prefix of the slot path of a {@link TrailingConfig#getContent() trailing template} instance. */
	private static final String TRAILING_SLOT = "trailing";

	private final QueryExecutor _rowsExecutor;

	private final List<LineSpec> _lineSpecs = new ArrayList<>();

	/** The group label of a row, or {@code null} for no grouping. */
	private final Config.RowValue _groupBy;

	/** The extra CSS classes of a row, or {@code null} for none. */
	private final Config.RowCssClass _cssClass;

	/** The name an avatar in front of a row stands for, or {@code null} for none. */
	private final Config.RowValue _leadingName;

	/** The picture or icon in front of a row, or {@code null} for none. */
	private final Config.RowImage _leadingImage;

	/**
	 * The value after the lines of a row, or {@code null} for none, also where a
	 * {@link #_trailingTemplate template} stands there.
	 */
	private final LineSpec _trailing;

	/**
	 * The instances of the template after the lines of a row, one per row, or {@code null} without
	 * a template.
	 */
	private final TemplateInstances _trailingTemplate;

	/** The context the {@link #_trailingTemplate template} instances are created in. */
	private final ViewContext _context;

	/** Whether {@link #_trailing} is shown as a badge. */
	private final boolean _trailingBadge;

	private final List<ViewChannel> _inputChannels = new ArrayList<>();

	/** The names the {@link #_rowKey} sees the values of the {@link #_inputChannels} by. */
	private final List<String> _inputNames;

	/** Computes what identifies a row that is no stored object, see {@link Config#getRowKey()}. */
	private final RowFunction<Object> _rowKey;

	/** Where the list is configured, for log messages. */
	private final String _location;

	private final Set<TLStructuredType> _observedTypes;

	private final ViewChannel _selectionChannel;

	/** The binding to the {@link #_selectionChannel}, {@code null} without one. */
	private final ItemSelectionBinding _selectionBinding;

	/** The condition a row that can be selected fulfills, {@code null} for none. */
	private final Config.RowCondition _selectable;

	private final ViewChannel _countChannel;

	/** The commands of the header buttons, in config order. */
	private final List<ViewCommandModel> _commandModels = new ArrayList<>();

	/** Row commands, in config order; they read their input from {@link #_rowChannel}. */
	private final List<ViewCommandModel> _rowCommandModels = new ArrayList<>();

	/** The local channel holding the row a menu was opened on, or {@code null} without row commands. */
	private final ViewChannel _rowChannel;

	/** What the row commands contribute to the frame's menu, or {@code null} when there are none. */
	private final ContextMenuContribution _rowMenu;

	/** The frame's menu opener, or {@code null} outside an {@code <app-shell>}. */
	private final ContextMenuOpener _menuOpener;

	private final ContextMenuSupport _contextMenuSupport;

	/** The selected object, {@code null} for none. */
	private Object _selected;

	/**
	 * The id of the entry displayed as the selected one, empty for none: of several entries showing the
	 * {@link #_selected selected object} the one the user clicked.
	 */
	private String _selectedId = "";

	/** The listener informed when the user selects a row, {@code null} for none. */
	private Consumer<Set<Object>> _selectionListener;

	/** The rows of the last serialisation, by their id, for the {@code select} lookup. */
	private Map<String, Object> _rowsById = Collections.emptyMap();

	/** The ids of the entries of the last serialisation by the row they show, in display order. */
	private Map<Object, List<String>> _idsByRow = Collections.emptyMap();

	/** The ids of the rows that are no stored objects. */
	private final ObjectIdIndex _generatedIds = new ObjectIdIndex(() -> getReactContext().allocateId());

	/** The number of <code>null</code> rows left out of the last serialisation. */
	private int _emptyRows;

	/** Takes files dropped on the list, for its declared drops and its header commands. */
	private final FileDropSurface _fileDrops;

	/**
	 * Creates a {@link DataListControl}.
	 *
	 * @param rowFunctions
	 *        The functions computing what a row shows, instantiated from the given configuration.
	 * @param trailingContent
	 *        The {@link TrailingConfig#getContent() template} instantiated after the lines of each
	 *        row, empty for none.
	 * @param drops
	 *        The declared drops, in declaration order.
	 */
	DataListControl(ViewContext context, Config config, RowFunctions rowFunctions, List<ViewCommand> commands,
			List<ViewCommand.Config> commandConfigs, List<ViewCommand> rowCommands,
			List<ViewCommand.Config> rowCommandConfigs, List<UIElement> trailingContent,
			List<DeclaredDrop> drops) {
		super(context, null, REACT_MODULE);
		_context = context;

		_rowsExecutor = QueryExecutor.compile(config.getRows());
		_groupBy = rowFunctions.groupBy();
		_cssClass = rowFunctions.cssClass();
		_leadingName = rowFunctions.leadingName();
		_leadingImage = rowFunctions.leadingImage();

		TrailingConfig trailing = config.getTrailing();
		if (!trailingContent.isEmpty()) {
			// The template takes the place of the short form.
			_trailingTemplate = new TemplateInstances(trailingContent,
				blankToDefault(trailing.getElementChannel(), DEFAULT_ELEMENT_CHANNEL), TRAILING_SLOT);
			_trailing = null;
			_trailingBadge = false;
		} else if (trailing == null || (trailing.getValue() == null && blank(trailing.getAttribute()))) {
			_trailingTemplate = null;
			_trailing = null;
			_trailingBadge = false;
		} else {
			_trailingTemplate = null;
			_trailing = new LineSpec(trailing.getAttribute(), rowFunctions.trailingValue(), null);
			_trailingBadge = trailing.getDisplay() == TrailingDisplay.BADGE;
		}

		LinesConfig linesConfig = config.getLines();
		if (linesConfig != null) {
			List<LineConfig> lines = linesConfig.getLines();
			for (int n = 0; n < lines.size(); n++) {
				LineConfig line = lines.get(n);
				Config.RowValue value = rowFunctions.lineValues().get(n);
				String emphasis = line.getEmphasis() == null ? null : line.getEmphasis().getExternalName();
				_lineSpecs.add(new LineSpec(line.getAttribute(), value, emphasis));
			}
		}
		_observedTypes = ObservedTypes.resolve(config.getObservedTypes());

		_inputChannels.addAll(ChannelInputs.resolve(context, config.getInputs()));
		_inputNames = InputRef.names(config.getInputs());
		_selectable = rowFunctions.selectable();
		_rowKey = rowFunctions.rowKey();
		_location = String.valueOf(config.location());

		setCssClass(config.getCssClass());
		putState(DataListState.SEARCH__PROP, Boolean.valueOf(config.getSearch()));
		putState(DataListState.TITLE__PROP, labelOf(config.getTitle()));
		putState(DataListState.EMPTY_TEXT__PROP, labelOf(config.getEmptyText()));

		// Header buttons are standard view commands (instantiated by the element), each rendered as
		// the engine's command button: it shows and follows the state of its model (label, image,
		// visibility, executability with its reason) and runs the command on a click it is offered for.
		List<ReactButtonControl> buttons = new ArrayList<>();
		for (int i = 0; i < commands.size() && i < commandConfigs.size(); i++) {
			ViewCommandModel model = ViewCommandModel.forCommand(context, commands.get(i), commandConfigs.get(i));
			_commandModels.add(model);

			buttons.add(model.createButton(context));
		}
		putState(DataListState.BUTTONS__PROP, buttons);
		if (!_commandModels.isEmpty()) {
			addAttachListener(() -> _commandModels.forEach(model -> model.attach(context.getModelScope())));
			addDetachListener(() -> _commandModels.forEach(ViewCommandModel::detach));
		}

		_fileDrops = new FileDropSurface(this, context, this::putState, this::dropPlace, UploadDropTarget::offeredState);
		_fileDrops.setCommands(() -> _commandModels);
		addCleanupAction(_fileDrops::cleanup);
		if (!drops.isEmpty()) {
			_fileDrops.setDeclared(DeclaredDrop.bind(context, this, _fileDrops::refresh, drops));
		}

		// Row commands. The row reaches them through a channel visible only to them: a
		// ViewCommandModel reads its input from a channel and takes none from the caller, so the row
		// is written there just before the menu is composed.
		RowActions rowActions = config.getRowActions() == null ? RowActions.HOVER : config.getRowActions();
		_menuOpener = context.getContextMenuOpener();
		boolean wanted = !rowCommands.isEmpty() && rowActions != RowActions.NONE;
		if (!wanted) {
			_rowChannel = null;
			_rowMenu = null;
		} else if (_menuOpener == null) {
			// No frame to open a menu in. Rendering a trigger that cannot do anything is worse than
			// rendering none, and throwing would take the whole list down over an optional feature.
			Logger.debug("No context-menu opener in this context; <data-list> renders no row actions."
				+ " Place the list inside an <app-shell> to use <row-commands>.", DataListControl.class);
			_rowChannel = null;
			_rowMenu = null;
		} else {
			String rowChannelName = blankToDefault(config.getRowChannel(), DEFAULT_ROW_CHANNEL);
			_rowChannel = new DefaultViewChannel(rowChannelName);
			ViewContext rowContext = context.withLocalChannel(rowChannelName, _rowChannel);
			// A row command names the row channel in its inputs, like a command of a <context-menu>
			// names the target channel of the menu.
			_rowCommandModels.addAll(ViewCommands.buildCommandModels(rowContext, rowCommands, rowCommandConfigs));
			// Each command runs in the context holding the row channel, although the opener
			// dispatches it with the frame's own context.
			_rowMenu = new ContextMenuContribution(row -> _rowChannel.set(row), _rowCommandModels);
			addAttachListener(() -> _rowCommandModels.forEach(model -> model.attach(rowContext.getModelScope())));
			addDetachListener(() -> _rowCommandModels.forEach(ViewCommandModel::detach));
		}
		putState(DataListState.HAS_ROW_MENU__PROP, Boolean.valueOf(_rowMenu != null));
		putState(DataListState.ROW_ACTIONS__PROP, rowActions.getExternalName());

		_contextMenuSupport = new ContextMenuSupport(context);
		_contextMenuSupport.setTargets(this::contextMenuTarget);
		putState(ContextMenuSupport.REPORTS_CONTEXT_MENU, Boolean.valueOf(_contextMenuSupport.isEnclosed()));

		ChannelRef countRef = config.getCount();
		// Resolved before the first serialisation below, which is what writes the initial count.
		_countChannel = countRef == null ? null : context.resolveChannel(countRef);

		ChannelRef selectionRef = config.getSelection();
		_selectionChannel = selectionRef == null ? null : context.resolveChannel(selectionRef);
		showSelection();

		DisplayedInputs displayedInputs = DisplayedInputs.of(_inputChannels);
		List<Object> initial = new ArrayList<>(executeRowsQuery(_rowsExecutor, inputValues()));
		serialize(initial);
		if (_selectionChannel == null) {
			_selectionBinding = null;
		} else {
			_selectionBinding = new ItemSelectionBinding(this, _selectionChannel);
			addCleanupAction(_selectionBinding::dispose);
		}

		RowSourceObserver<Object> observer = new RowSourceObserver<>(
			initial,
			args -> new ArrayList<>(executeRowsQuery(_rowsExecutor, AliveValues.alive(args))),
			_observedTypes,
			_inputChannels,
			this::refresh)
				.withDisplayedInputs(displayedInputs);
		addAttachListener(() -> observer.attach(context.getModelScope()));
		addDetachListener(observer::detach);
	}

	/**
	 * Accepts the rows that can be selected with the given values of the inputs, {@code null} when
	 * every row can be.
	 */
	private Predicate<Object> selectable(Object[] inputs) {
		return RowFunction.selectable(_selectable == null ? null
			: row -> ReadDenied.orElse(() -> Boolean.valueOf(_selectable.test(row, inputs)),
				Boolean.FALSE));
	}

	/**
	 * Computes the key identifying a row with the given values of the inputs, {@code null} where the
	 * list configures none.
	 */
	private Function<Object, Object> rowKey(Object[] inputs) {
		InputValues values = InputValues.of(_inputNames, inputs);
		return _rowKey.bind(() -> values);
	}

	/**
	 * The current values of the inputs, as the rows expression takes them, and the functions of an
	 * entry after the row: a deleted object is no value.
	 */
	private Object[] inputValues() {
		return AliveValues.alive(readChannelValues(_inputChannels));
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Runs before the attach listeners, so the channels are emptied of a deleted object before the
	 * commands begin to follow them again: a command rule evaluated over a deleted object fails, and
	 * the deletion may have happened while this list was not displayed, with nobody to see it.
	 * </p>
	 */
	@Override
	protected void onAttach() {
		super.onAttach();
		releaseDeleted(_rowChannel);
		releaseDeleted(_selectionChannel);
		followSelection();
		if (_selectionBinding != null) {
			_selectionBinding.refreshed();
		}
	}

	/**
	 * Selects the row with the given id: resolves it to its object and reports it to the
	 * {@link #setSelectionListener(Consumer) selection listener}.
	 *
	 * <p>
	 * A {@link #isLocked(Object) locked} row, and an id that names no row - the row went away while
	 * the click was on its way - change nothing.
	 * </p>
	 *
	 * @param args
	 *        {@code id} is the row id previously pushed in the {@code rows} state; empty clears the
	 *        selection.
	 */
	@ReactCommandHandler(value = CMD_SELECT, params = {
		@ReactParam(name = ARG_ID, type = "string", description = "Row id, or empty to clear.")
	})
	public void select(Map<String, Object> args) {
		String id = stringArg(args, ARG_ID);
		Object row = _rowsById.get(id);
		if (!id.isEmpty() && (row == null || isLocked(row))) {
			return;
		}
		Set<Object> before = getSelection();
		String idBefore = _selectedId;
		_selectedId = id;
		setSelection(selection(row));
		if (_selectionListener != null) {
			try {
				_selectionListener.accept(getSelection());
			} catch (RuntimeException ex) {
				_selectedId = idBefore;
				setSelection(before);
				throw ex;
			}
		}
	}

	/**
	 * The place of a drop made on the row of the given id, or beside the rows.
	 *
	 * @see DropPlace.Resolver#place(String, DropZone)
	 */
	private DropPlace dropPlace(String rowId, DropZone zone) {
		if (rowId == null || zone == DropZone.NONE) {
			return ItemDropPlace.CONTROL;
		}
		Object row = _rowsById.get(rowId);
		return row == null ? null : new ItemDropPlace(rowId, row);
	}

	/**
	 * Answers whether files hovering this list from outside the browser would be accepted.
	 */
	@ReactCommandHandler(value = DropSupport.CMD_FILE_DROP_PROBE, technical = true)
	void handleFileDropProbe(FileDropProbeArguments args) {
		_fileDrops.probe(args);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Applies a drop of files made on this list.
	 * </p>
	 */
	@Override
	public DataObject handleUpload(DisplayContext context, Collection<Part> parts) {
		_fileDrops.upload(parts);
		return null;
	}

	@Override
	public Class<? extends UploadArguments> uploadArgumentsType() {
		return DropUploadArguments.class;
	}

	@Override
	public SelectionMode getSelectionMode() {
		return SelectionMode.SINGLE;
	}

	@Override
	public boolean displays(Object item) {
		return !DeletedObjects.isDeleted(item) && _idsByRow.containsKey(item);
	}

	/**
	 * {@inheritDoc}
	 *
	 * @see Config#getSelectable()
	 */
	@Override
	public boolean isLocked(Object item) {
		return _selectable != null && displays(item) && !selectable(inputValues()).test(item);
	}

	@Override
	public Set<Object> getSelection() {
		return selection(_selected);
	}

	private static Set<Object> selection(Object item) {
		return item == null ? Collections.emptySet() : Collections.singleton(item);
	}

	@Override
	public void setSelection(Collection<?> items) {
		_selected = items.isEmpty() ? null : items.iterator().next();
		showSelection();
	}

	/**
	 * Displays every entry showing the {@link #_selected selected object} as selected, one of them -
	 * the one displayed as the selected one before, otherwise the first - as the
	 * {@link DataListState#getSelectedId() selected entry}.
	 */
	private void showSelection() {
		List<String> ids = displays(_selected) ? _idsByRow.get(_selected) : List.of();
		if (!ids.contains(_selectedId)) {
			_selectedId = ids.isEmpty() ? "" : ids.get(0);
		}
		putStateIfChanged(DataListState.SELECTED_ID__PROP, _selectedId);
		putStateIfChanged(DataListState.ALSO_SELECTED_IDS__PROP,
			ids.stream().filter(id -> !id.equals(_selectedId)).toList());
	}

	@Override
	public void setSelectionListener(Consumer<Set<Object>> listener) {
		_selectionListener = listener;
	}

	/**
	 * Opens the row menu for one row, at the point the browser reports.
	 *
	 * <p>
	 * The opener publishes the row into the contribution's channel before it reads which commands
	 * are visible, so an {@code <executability>} rule decides on the row the user clicked. A menu
	 * with nothing visible in it does not open.
	 * </p>
	 *
	 * @param args
	 *        {@code id} is the row id previously pushed in the {@code rows} state; {@code x} and
	 *        {@code y} are the client coordinates to open at.
	 */
	@ReactCommandHandler(value = CMD_ROW_MENU, params = {
		@ReactParam(name = ARG_ID, type = "string", description = "Row id the menu belongs to."),
		@ReactParam(name = ARG_X, type = "number", description = "Client x coordinate to open at."),
		@ReactParam(name = ARG_Y, type = "number", description = "Client y coordinate to open at.")
	})
	public void rowMenu(Map<String, Object> args) {
		if (_rowMenu == null || _menuOpener == null) {
			return;
		}
		Object row = _rowsById.get(stringArg(args, ARG_ID));
		if (row == null) {
			return;
		}
		// Publish the row and re-evaluate before the opener composes the menu. The opener publishes
		// it too, but a channel that already holds this row notifies nobody - so opening the same
		// row's menu twice would show what its rules decided the first time, however much the row
		// has changed since (a run of it has finished, say).
		_rowChannel.set(row);
		_rowCommandModels.forEach(ViewCommandModel::revalidate);
		_menuOpener.open(intArg(args, ARG_X), intArg(args, ARG_Y),
			List.of(new ContextMenuOpener.Targeted(_rowMenu, row)));
	}

	/**
	 * Tells the enclosing context menu the row it is about to be opened on.
	 *
	 * <p>
	 * An id of no displayed row names nothing: the menu then opens on no object.
	 * </p>
	 *
	 * @param args
	 *        {@code id} is the row id previously pushed in the {@code rows} state.
	 */
	@ReactCommandHandler(value = CMD_CONTEXT_MENU, params = {
		@ReactParam(name = ARG_ID, type = "string", description = "Row id the menu is opened on.")
	})
	public void contextMenu(Map<String, Object> args) {
		Object row = _rowsById.get(stringArg(args, ARG_ID));
		if (row != null) {
			_contextMenuSupport.report(row, row);
		}
	}

	/**
	 * What a context menu opened on the given row acts on: the whole value of the selection channel
	 * when it names the row, also among others written by another selector, the row alone otherwise.
	 */
	private ContextMenuTarget contextMenuTarget(Object row) {
		ChannelObjects channelObjects = ChannelObjects.IDENTITY;
		if (_selectionChannel == null) {
			return channelObjects.contextMenuTarget(row);
		}
		Object value = _selectionChannel.get();
		return channelObjects.contextMenuTarget(row, channelObjects.toKeys(value), value);
	}

	/**
	 * A context menu is requested on a row only where an element around the list offers one.
	 */
	@Override
	public ExecutableState scriptingCommandState(String command) {
		if (UploadArguments.COMMAND_NAME.equals(command)) {
			return _fileDrops.uploadState();
		}
		if (CMD_CONTEXT_MENU.equals(command) && !_contextMenuSupport.isEnclosed()) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		return super.scriptingCommandState(command);
	}

	/**
	 * Whether the list reports to a context menu only wires the client, so it is left out of the
	 * headless projection.
	 */
	@Override
	protected Set<String> scriptingPresentationKeys() {
		return presentationKeys(super.scriptingPresentationKeys(), ContextMenuSupport.REPORTS_CONTEXT_MENU,
			DropSupport.FILE_DROP_VERDICTS);
	}

	/** Displays the given rows, and adjusts the selection to them. */
	private void refresh(Collection<?> rows) {
		serialize(rows);
		followSelection();
		showSelection();
		if (_selectionBinding != null) {
			_selectionBinding.refreshed();
		} else {
			setSelection(selection(isLocked(_selected) ? null : _selected));
		}
	}

	/**
	 * Replaces a selected row that is not displayed any more by the displayed row of the same
	 * {@link Config#getRowKey() key}.
	 */
	private void followSelection() {
		Function<Object, Object> rowKey = rowKey(inputValues());
		if (rowKey == null) {
			return;
		}
		if (_selectionChannel != null) {
			RowKeys.follow(_selectionChannel, _rowsById.values(), rowKey);
		} else {
			RowKeys.follow(this, _rowsById.values(), rowKey);
		}
	}

	/**
	 * The entries showing the given rows: the rows by their ids, in display order.
	 *
	 * @param rowKey
	 *        Computes the key identifying a row that is no stored object, {@code null} for rows
	 *        identified by being equal.
	 */
	private Map<String, Object> entries(Collection<?> rows, Function<Object, Object> rowKey) {
		Set<String> names = new HashSet<>();
		Set<Object> stored = new HashSet<>();
		Map<Object, Integer> occurrences = new HashMap<>();
		// The name of a stored object, the occurrence of any other row.
		List<Object> identities = new ArrayList<>();
		List<Object> displayed = new ArrayList<>();
		int emptyRows = 0;
		for (Object row : rows) {
			if (row == null) {
				emptyRows++;
				continue;
			}
			String name = nameOf(row);
			if (name != null && !stored.add(row)) {
				continue;
			}
			displayed.add(row);
			// Several versions of an object have the same name.
			if (name != null && names.add(name)) {
				identities.add(name);
			} else {
				Object computed = rowKey == null ? null : rowKey.apply(row);
				Object key = computed == null ? row : computed;
				identities.add(new Occurrence(key, occurrences.merge(key, Integer.valueOf(1), Integer::sum)));
			}
		}
		if (emptyRows != _emptyRows) {
			_emptyRows = emptyRows;
			if (emptyRows > 0) {
				Logger.warn("The rows of the <data-list> at " + _location + " contain null " + emptyRows
					+ " time(s), which is no entry.", DataListControl.class);
			}
		}

		_generatedIds.setObjects(identities.stream().filter(Occurrence.class::isInstance).toList());
		Map<String, Object> result = new LinkedHashMap<>();
		for (int n = 0; n < displayed.size(); n++) {
			Object identity = identities.get(n);
			result.put(identity instanceof String name ? name : _generatedIds.idOf(identity), displayed.get(n));
		}
		return result;
	}

	/**
	 * Serialises the rows to browser state and re-indexes them by id. The functions of all entries
	 * see the same values of the inputs.
	 *
	 * <p>
	 * Where a row cannot be displayed, the list keeps displaying the rows it has.
	 * </p>
	 */
	private void serialize(Collection<?> rows) {
		Object[] inputs = inputValues();
		Function<Object, Object> rowKey = rowKey(inputs);
		Map<String, Object> byId = entries(rows, rowKey);

		Predicate<Object> selectable = selectable(inputs);
		List<Map<String, Object>> out = new ArrayList<>();
		for (Map.Entry<String, Object> displayed : byId.entrySet()) {
			String id = displayed.getKey();
			Object object = displayed.getValue();
			Map<String, Object> entry = new LinkedHashMap<>();
			entry.put(DataListState.Row.ID__PROP, id);
			entry.put(DataListState.Row.LINES__PROP, lines(object, inputs));
			if (_groupBy != null) {
				entry.put(DataListState.Row.GROUP__PROP,
					label(ReadDenied.orElseGet(() -> _groupBy.getValue(object, inputs), MaskedValues::placeholder)));
			}
			if (_cssClass != null) {
				entry.put(DataListState.Row.CSS_CLASS__PROP,
					text(ReadDenied.orElse(() -> _cssClass.getCssClass(object, inputs), null)));
			}
			Map<String, Object> leading = leading(object, inputs);
			if (leading != null) {
				entry.put(DataListState.Row.LEADING__PROP, leading);
			}
			Map<String, Object> trailing = trailing(object, inputs);
			if (trailing != null) {
				entry.put(DataListState.Row.TRAILING__PROP, trailing);
			}
			if (selectable != null && !selectable.test(object)) {
				entry.put(DataListState.Row.LOCKED__PROP, Boolean.TRUE);
			}
			out.add(entry);
		}
		if (_trailingTemplate != null) {
			List<ReactControl> controls = _trailingTemplate.update(_context, new ArrayList<>(byId.values()));
			for (int n = 0; n < out.size(); n++) {
				out.get(n).put(DataListState.Row.TRAILING__PROP, trailingControl(controls.get(n)));
			}
		}

		Map<Object, List<String>> idsByRow = new HashMap<>();
		byId.forEach((id, row) -> idsByRow.computeIfAbsent(row, x -> new ArrayList<>()).add(id));
		_rowsById = byId;
		_idsByRow = idsByRow;
		if (_rowChannel != null && rowKey != null) {
			RowKeys.follow(_rowChannel, byId.values(), rowKey);
		}
		releaseVanishedRow();
		putState(DataListState.ROWS__PROP, out);
		if (_countChannel != null) {
			_countChannel.set(Integer.valueOf(out.size()));
		}
	}

	/**
	 * Empties the {@link #_rowChannel row channel} when the row it holds is no longer one of this
	 * list's rows.
	 *
	 * <p>
	 * The channel holds the row a menu was last opened on, and nothing else writes it. A row that
	 * left the list - deleted by its own "Delete" command, say - would otherwise stay on it, and the
	 * row commands' rules would go on deciding over an object the list no longer shows.
	 * </p>
	 */
	private void releaseVanishedRow() {
		if (_rowChannel == null) {
			return;
		}
		Object row = _rowChannel.get();
		if (row != null && !displays(row)) {
			_rowChannel.set(null);
		}
	}

	/**
	 * Takes the deleted objects off the given channel, unless it cannot be written.
	 *
	 * <p>
	 * A deleted object cannot be asked anything - not even who refers to it - so every expression
	 * over it fails. Only a command that writes the channel after its deletion empties it; a
	 * deletion from elsewhere - another window, another view - leaves the object on the channel.
	 * </p>
	 *
	 * @param channel
	 *        The channel to check; {@code null} where this list has no such channel.
	 */
	private static void releaseDeleted(ViewChannel channel) {
		if (channel == null || !channel.isWritable()) {
			return;
		}
		channel.set(DeletedObjects.withoutDeleted(channel.get()));
	}

	/** The CSS classes of a row as a plain token - a CSS class is not a value to format for display. */
	private static String text(String value) {
		return value == null ? "" : value.trim();
	}

	/**
	 * The stable name of a stored object, which is its id in the browser; {@code null} for any other
	 * row.
	 */
	private static String nameOf(Object row) {
		if (!(row instanceof TLObject object) || object.tTransient() || object.tHandle() == null) {
			return null;
		}
		return object.tHandle().getObjectName().toExternalForm();
	}

	/**
	 * What stands in front of the lines of the given row, see {@link DataListState.Leading}, or
	 * {@code null} for nothing.
	 *
	 * <p>
	 * An image of an icon font is an icon, any other image - image data, an image file - the
	 * picture of the avatar, see {@link ReactImages#encode(com.top_logic.layout.react.ReactContext, ThemeImage)}.
	 * </p>
	 */
	private Map<String, Object> leading(Object object, Object[] inputs) {
		String name = _leadingName == null ? ""
			: label(ReadDenied.orElseGet(() -> _leadingName.getValue(object, inputs), MaskedValues::placeholder));
		ThemeImage image = _leadingImage == null ? null
			: ReadDenied.orElse(() -> _leadingImage.getImage(object, inputs), null);
		String encoded = image == null ? null : ReactImages.encode(getReactContext(), image);
		if (NO_IMAGE.equals(encoded)) {
			encoded = null;
		}
		if (name.isEmpty() && encoded == null) {
			return null;
		}
		Map<String, Object> result = new LinkedHashMap<>();
		if (!name.isEmpty()) {
			result.put(DataListState.Leading.NAME__PROP, name);
		}
		if (encoded != null) {
			if (isIconFont(encoded)) {
				result.put(DataListState.Leading.ICON__PROP, encoded);
			} else {
				result.put(DataListState.Leading.IMAGE__PROP, encoded);
			}
		}
		return result;
	}

	/**
	 * Whether the given encoded image is drawn by an icon font, not loaded as a picture: the client
	 * loads only an encoded form starting with a slash or {@code data:} as picture, see
	 * {@link ReactImages}.
	 */
	private static boolean isIconFont(String encoded) {
		return !(encoded.startsWith("/") || encoded.startsWith(DATA_URI_PREFIX));
	}

	/**
	 * What stands after the lines of a row with a {@link TrailingConfig#getContent() template}: the
	 * instance of the template for the row, see {@link DataListState.Trailing#getControl()}.
	 */
	private static Map<String, Object> trailingControl(ReactControl control) {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(DataListState.Trailing.CONTROL__PROP, control);
		return result;
	}

	/**
	 * What stands after the lines of the given row, see {@link DataListState.Trailing}, or
	 * {@code null} for nothing: no value, or an empty value or {@code 0} as badge.
	 */
	private Map<String, Object> trailing(Object object, Object[] inputs) {
		if (_trailing == null) {
			return null;
		}
		String text = text(_trailing, object, inputs);
		if (text.isEmpty() || (_trailingBadge && NO_COUNT.equals(text))) {
			return null;
		}
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(DataListState.Trailing.TEXT__PROP, text);
		if (_trailingBadge) {
			result.put(DataListState.Trailing.BADGE__PROP, Boolean.TRUE);
		}
		return result;
	}

	/**
	 * The text the given line or trailing value shows for the given row.
	 *
	 * @throws TopLogicException
	 *         If it shows an attribute, but the row is no model object.
	 */
	private static String text(LineSpec spec, Object row, Object[] inputs) {
		if (spec.value() != null) {
			return label(ReadDenied.orElseGet(() -> spec.value().getValue(row, inputs), MaskedValues::placeholder));
		}
		if (blank(spec.attribute())) {
			return "";
		}
		if (!(row instanceof TLObject object)) {
			throw new TopLogicException(
				I18NConstants.ERROR_ROW_WITHOUT_ATTRIBUTES__ROW_ATTRIBUTE.fill(label(row), spec.attribute()));
		}
		TLStructuredTypePart part = attribute(object, spec.attribute());
		return attributeLabel(part, part == null ? null : ColumnProviderService.attributeValue(object, spec.attribute()));
	}

	private static boolean blank(String value) {
		return value == null || value.isBlank();
	}

	/** The display lines for a row, honouring the configured attributes / values and emphasis. */
	private List<Map<String, Object>> lines(Object object, Object[] inputs) {
		List<Map<String, Object>> lines = new ArrayList<>();
		for (LineSpec spec : _lineSpecs) {
			String text = text(spec, object, inputs);
			Map<String, Object> line = new LinkedHashMap<>();
			line.put(DataListState.Line.TEXT__PROP, text);
			if (spec.emphasis() != null) {
				line.put(DataListState.Line.EMPHASIS__PROP, spec.emphasis());
			}
			lines.add(line);
		}
		if (lines.isEmpty()) {
			Map<String, Object> line = new LinkedHashMap<>();
			line.put(DataListState.Line.TEXT__PROP, label(object));
			lines.add(line);
		}
		return lines;
	}

	private static TLStructuredTypePart attribute(TLObject object, String attribute) {
		TLStructuredType type = object.tType();
		return type == null ? null : type.getPart(attribute);
	}

	/**
	 * The display label of the value of an attribute: a point in time in the format the attribute
	 * is displayed in everywhere else (a date with its time of day for a {@code tl.core:DateTime}),
	 * every other value as {@link #label(Object)}.
	 */
	private static String attributeLabel(TLStructuredTypePart part, Object value) {
		if (value instanceof Date date) {
			DateFormat format = FieldControlService.dateFormat(part);
			if (format != null) {
				return format.format(date);
			}
		}
		return label(value);
	}

	/**
	 * A display label for an expression result: a number in the number format of the user (a count
	 * of TL-Script, a floating point number, without a fraction where it has none), dates, objects
	 * and text by their label, an object the current user may not discover by the
	 * {@link MaskedValues#placeholder()}.
	 */
	private static String label(Object value) {
		if (value instanceof Number number) {
			return HTMLFormatter.getInstance().getNumberFormat().format(number);
		}
		return ColumnProviderService.label(value);
	}

	private static String labelOf(ResKey key) {
		return key == null ? "" : Resources.getInstance().getString(key);
	}

	private static Object[] readChannelValues(List<ViewChannel> channels) {
		Object[] values = new Object[channels.size()];
		for (int n = 0; n < channels.size(); n++) {
			values[n] = channels.get(n).get();
		}
		return values;
	}

	private static Collection<?> executeRowsQuery(QueryExecutor rowsExecutor, Object[] channelValues) {
		// A denied read shows no rows, see InputScript.valueOrNone(...).
		Object result = rowsExecutor.executeWithOr(Args.some(channelValues), null);
		if (result instanceof Collection<?> collection) {
			return collection;
		}
		return result == null ? Collections.emptyList() : Collections.singletonList(result);
	}

	private static String stringArg(Map<String, Object> args, String key) {
		if (args == null) {
			return "";
		}
		Object value = args.get(key);
		return value == null ? "" : String.valueOf(value).trim();
	}

	private static int intArg(Map<String, Object> args, String key) {
		Object value = args == null ? null : args.get(key);
		if (value instanceof Number number) {
			return number.intValue();
		}
		try {
			return value == null ? -1 : Integer.parseInt(String.valueOf(value).trim());
		} catch (NumberFormatException ex) {
			return -1;
		}
	}

	private static String blankToDefault(String value, String fallback) {
		if (value == null) {
			return fallback;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? fallback : trimmed;
	}

	/**
	 * Identifies a row that is no stored object: the n-th one of the rows with the given key, the
	 * first being number one.
	 */
	private record Occurrence(Object key, int number) {
		// A key of the generated ids.
	}

	/** One configured display line: an attribute or a computed value, with an optional emphasis. */
	private record LineSpec(String attribute, Config.RowValue value, String emphasis) {
		// A compact holder for a resolved <line> configuration.
	}
}
