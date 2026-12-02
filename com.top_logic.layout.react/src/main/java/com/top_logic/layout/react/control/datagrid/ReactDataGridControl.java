/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.datagrid;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ScriptingItem;
import com.top_logic.layout.react.control.ScriptingModelKey;
import com.top_logic.layout.react.control.dnd.AcceptedKinds;
import com.top_logic.layout.react.control.dnd.DragSourceControl;
import com.top_logic.layout.react.control.dnd.DropArguments;
import com.top_logic.layout.react.control.dnd.DropCell;
import com.top_logic.layout.react.control.dnd.DropEvent;
import com.top_logic.layout.react.control.dnd.DropLocation;
import com.top_logic.layout.react.control.dnd.DropMode;
import com.top_logic.layout.react.control.dnd.DropProbeArguments;
import com.top_logic.layout.react.control.dnd.DropRequest;
import com.top_logic.layout.react.control.dnd.DropSupport;
import com.top_logic.layout.react.control.dnd.DropTarget;
import com.top_logic.layout.react.control.dnd.DropVerdict;
import com.top_logic.layout.react.control.dnd.DropZone;
import com.top_logic.layout.react.control.identity.CombinedIdentities;
import com.top_logic.layout.react.control.identity.DisplayedObjectId;
import com.top_logic.layout.react.control.identity.ObjectIdIndex;
import com.top_logic.layout.react.control.identity.ObjectIdentities;
import com.top_logic.layout.react.control.identity.ProjectionMode;
import com.top_logic.layout.react.control.selection.ItemSelection;
import com.top_logic.layout.react.control.selection.ItemSelector;
import com.top_logic.table.SelectionMode;

/**
 * A grid of columns, each holding a vertical list of cards (the client component
 * {@link #REACT_MODULE}).
 *
 * <p>
 * The grid is model-agnostic: what it displays is handed to it as a list of {@link Column columns},
 * each standing for a column value and holding the {@link Card cards} of the objects in that column,
 * in display order. A card is an arbitrary control built by the caller around one object. The grid
 * keeps the client keys stable: a column value and an object keep their key across
 * {@link #setColumns(List) updates} for as long as they are displayed, so the client reuses what it
 * renders for them, even for a card that changes its column.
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
 * last up to the clicked one, in display order: the columns from first to last, the cards of each
 * from top to bottom.
 * </p>
 *
 * <p>
 * State:
 * </p>
 * <ul>
 * <li>{@link #COLUMNS}: the columns, each a map of {@link #COLUMN_KEY}, {@link #COLUMN_LABEL},
 * {@link #COLUMN_COUNT} and {@link #COLUMN_CARDS}, the latter a list of maps of {@link #CARD_KEY}
 * and {@link #CARD_CONTENT} (the card's child control).</li>
 * <li>{@link #SELECTED}: the keys of the displayed selected cards.</li>
 * <li>{@link #MULTI_SELECT}: whether several cards may be selected.</li>
 * <li>{@link #DRAG_ENABLED}, {@link #DRAG_KIND}: whether cards are dragged, and the kind of such a
 * drag; while they are, each card descriptor tells by {@link #CARD_DRAGGABLE} whether that card
 * may be dragged.</li>
 * <li>{@link #DROP_ACCEPTS_ANY}, {@link #DROP_ACCEPTS}: whether a drop on the grid is accepted of
 * any drag, and otherwise the kinds a drop is accepted of;
 * {@link #REORDER}: whether a drop within a column reorders it; {@link #DROP_VERDICTS}: the
 * answers to the probes of the running drag.</li>
 * </ul>
 *
 * <p>
 * Cards are dragged like the rows of a table (the grid is a {@link DragSourceControl}), and a
 * column is a drop target: a drop names either the column (the {@link DropZone#NONE zone beside the
 * cards}, appending to it) or a card of it and its {@link DropZone#UPPER upper} or
 * {@link DropZone#LOWER lower} part (inserting before or after that card). A drop of objects coming
 * from another column, or from elsewhere, is applied by the {@link #setDropTarget(DropTarget) drop
 * target}: an operation {@link DropMode#ONTO onto an item} receives the cell of the column as its
 * {@link DropLocation.Onto target}, a {@link DropCell} of the column value and no row value, an
 * {@link DropMode#ORDERED insertion} the column value as
 * {@link DropLocation.Insert#parent() parent} and the card the objects are inserted before, an
 * operation on the {@link DropMode#CONTROL grid as a whole} no reference object. Where the grid
 * has a {@link #setReorder(Reorder) reorder function}, it then receives the column's objects in
 * their new order, the dropped objects placed where they were dropped; a drop within the column the
 * objects are already in is applied by the reorder function alone, and is not accepted without one.
 * </p>
 */
public class ReactDataGridControl extends ReactControl implements DragSourceControl, ItemSelector {

	/** Name of the client component rendering the grid. */
	public static final String REACT_MODULE = "TLDataGrid";

	/** State key of the list of column descriptors. */
	public static final String COLUMNS = "columns";

	/** State key of the list of the keys of the selected cards. */
	public static final String SELECTED = "selected";

	/** State key telling the client whether several cards may be selected. */
	public static final String MULTI_SELECT = "multiSelect";

	/** Key of a column descriptor holding the column's stable key. */
	public static final String COLUMN_KEY = "key";

	/** Key of a column descriptor holding the column's label. */
	public static final String COLUMN_LABEL = "label";

	/** Key of a column descriptor holding the number of cards in the column. */
	public static final String COLUMN_COUNT = "count";

	/** Key of a column descriptor holding the list of card descriptors. */
	public static final String COLUMN_CARDS = "cards";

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

	/** State key telling the client whether a drop within a column reorders it. */
	public static final String REORDER = "reorder";

	/** @see DropSupport#CMD_DROP */
	public static final String CMD_DROP = DropSupport.CMD_DROP;

	/** @see DropSupport#CMD_DROP_PROBE */
	public static final String CMD_DROP_PROBE = DropSupport.CMD_DROP_PROBE;

	/** Command selecting a card by its key, see {@link SelectCardArguments}. */
	public static final String CMD_SELECT_CARD = "selectCard";

	/**
	 * A column of the grid.
	 *
	 * @param value
	 *        The value the column stands for; its key on the client stays the same as long as the
	 *        value is displayed.
	 * @param label
	 *        The label displayed in the column's header.
	 * @param cards
	 *        The cards of the column, in display order.
	 */
	public record Column(Object value, String label, List<Card> cards) {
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
	 * Puts the objects of a column into a new order.
	 */
	@FunctionalInterface
	public interface Reorder {

		/**
		 * Gives the objects of a column the given order.
		 *
		 * @param column
		 *        The column value.
		 * @param objects
		 *        The objects of the column in their new order: the objects it displayed when the drop
		 *        was made, with the dropped objects at the position they were dropped at.
		 */
		void reorder(Object column, List<?> objects);

	}

	/**
	 * A drop resolved to what it does on the grid: either the request to put to the drop target
	 * together with the target column and its new order, or the reason it cannot be made.
	 *
	 * @param request
	 *        The drop as put to the drop target, {@code null} if it is refused.
	 * @param place
	 *        Where on the grid the drop is made: the target column as parent and the card the
	 *        objects are inserted before, {@code null} if it is refused.
	 * @param order
	 *        The objects of the target column in the order the drop gives them, {@code null} if it is
	 *        refused.
	 * @param refusal
	 *        Why the drop cannot be made, {@code null} if it can.
	 */
	private record GridDrop(DropRequest request, DropLocation.Insert place, List<Object> order, ResKey refusal) {

		static GridDrop refused(ResKey reason) {
			return new GridDrop(null, null, null, reason);
		}

		/** The value of the column the drop is made in. */
		Object column() {
			return place.parent();
		}

	}

	/** Client keys of the displayed column values. */
	private final ObjectIdIndex _columnKeys;

	/** The identities of the displayed cards and columns, see {@link #objectIdentities()}. */
	private final ObjectIdentities _identities;

	/** Column value of each displayed object. */
	private final Map<Object, Object> _columnOfItem = new HashMap<>();

	/** The displayed objects of each column, in display order. */
	private final Map<Object, List<Object>> _itemsOfColumn = new HashMap<>();

	/** The displayed columns, see {@link #setColumns(List)}. */
	private List<Column> _columns = List.of();

	/** Whether cards may be dragged at all. */
	private boolean _dragEnabled;

	/** The kind of a drag of cards, {@code null} for a drag without a kind. */
	private String _dragKind;

	/** Which objects may be dragged while {@link #_dragEnabled} is set, {@code null} for all. */
	private Predicate<Object> _draggable;

	/** What a drop of objects from another column is done with, {@code null} for nothing. */
	private DropTarget _dropTarget;

	/** What a drop gives a column a new order with, {@code null} while columns are not reordered. */
	private Reorder _reorder;

	/** The drop protocol shared with every control accepting drops. */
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
		_identities = new CombinedIdentities(_cards.identities(), _columnKeys);
		putState(COLUMNS, List.of());
		putState(SELECTED, List.of());
		putState(MULTI_SELECT, Boolean.FALSE);
		putState(DRAG_ENABLED, Boolean.FALSE);
		putState(DROP_ACCEPTS_ANY, Boolean.FALSE);
		putState(DROP_ACCEPTS, List.of());
		putState(REORDER, Boolean.FALSE);
	}

	/**
	 * Replaces the displayed columns and cards.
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
		_columns = List.copyOf(columns);
		pushColumns();
	}

	/**
	 * Publishes the {@link #_columns displayed columns} to the client.
	 */
	private void pushColumns() {
		List<Column> columns = _columns;
		_columnOfItem.clear();
		_itemsOfColumn.clear();

		List<Object> items = new ArrayList<>();
		for (Column column : columns) {
			for (Card card : column.cards()) {
				items.add(card.item());
			}
		}
		_cards.setItems(items);
		List<Object> columnValues = new ArrayList<>(columns.size());
		for (Column column : columns) {
			columnValues.add(column.value());
		}
		_columnKeys.setObjects(columnValues);

		List<Map<String, Object>> columnDescriptors = new ArrayList<>(columns.size());
		for (Column column : columns) {
			String columnKey = _columnKeys.idOf(column.value());
			List<Object> columnItems = new ArrayList<>(column.cards().size());
			_itemsOfColumn.put(column.value(), columnItems);

			List<Map<String, Object>> cardDescriptors = new ArrayList<>(column.cards().size());
			for (Card card : column.cards()) {
				String cardKey = _cards.keyOf(card.item());
				_columnOfItem.put(card.item(), column.value());
				columnItems.add(card.item());

				Map<String, Object> cardDescriptor = new LinkedHashMap<>();
				cardDescriptor.put(CARD_KEY, cardKey);
				cardDescriptor.put(CARD_CONTENT, card.content());
				if (_dragEnabled) {
					cardDescriptor.put(CARD_DRAGGABLE, Boolean.valueOf(isDraggable(card.item())));
				}
				cardDescriptors.add(cardDescriptor);
			}

			Map<String, Object> columnDescriptor = new LinkedHashMap<>();
			columnDescriptor.put(COLUMN_KEY, columnKey);
			columnDescriptor.put(COLUMN_LABEL, column.label());
			columnDescriptor.put(COLUMN_COUNT, Integer.valueOf(cardDescriptors.size()));
			columnDescriptor.put(COLUMN_CARDS, cardDescriptors);
			columnDescriptors.add(columnDescriptor);
		}
		putState(COLUMNS, columnDescriptors);
		putState(SELECTED, _cards.selectedKeys());
	}

	/**
	 * The column value displayed under the given client key, {@code null} if none is.
	 */
	public Object columnValue(String columnKey) {
		return _columnKeys.objectOf(columnKey);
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
		return _columnOfItem.containsKey(item);
	}

	/**
	 * The column value the given object is displayed in, {@code null} if it is not displayed.
	 */
	public Object columnOf(Object item) {
		return _columnOfItem.get(item);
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
	 * changes nothing. A report the {@link #setSelectionListener(Consumer) selection listener}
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
	 * The identities of the displayed cards and columns: the key {@link #CMD_SELECT_CARD} takes a
	 * card by and the key of a column, both of which a {@link #CMD_DROP} names its target by.
	 *
	 * <p>
	 * The business keys are those of the objects of the cards and of the values of the columns. A
	 * key resolves only to a displayed card or column; an object that is both a card and a column
	 * value resolves to its card.
	 * </p>
	 *
	 * @see DisplayedObjectId
	 */
	@Override
	public ObjectIdentities objectIdentities() {
		return _identities;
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
		pushColumns();
		refreshDropTarget();
	}

	/**
	 * Asks the {@link #setDragSource(String, Predicate) draggable predicate} again for the displayed
	 * cards, after its answer may have changed.
	 */
	public void refreshDragSource() {
		pushColumns();
	}

	/**
	 * Makes the columns accept a drop of the objects the given target accepts, and applies a drop
	 * of objects coming from another column, or from elsewhere, through it.
	 *
	 * @param dropTarget
	 *        What dropped objects are done with, {@code null} to accept no drop from outside a
	 *        column again.
	 */
	public void setDropTarget(DropTarget dropTarget) {
		_dropTarget = dropTarget;
		refreshDropTarget();
	}

	/**
	 * Sets the function giving a column a new order on a drop.
	 *
	 * @param reorder
	 *        Receives the new order of the column a drop was made on; {@code null} for none, so that
	 *        a drop within a column is not accepted and a drop from elsewhere leaves the order to the
	 *        {@link #setDropTarget(DropTarget) drop target}.
	 */
	public void setReorder(Reorder reorder) {
		_reorder = reorder;
		putState(REORDER, Boolean.valueOf(reorder != null));
		refreshDropTarget();
	}

	/**
	 * Announces the {@link #acceptedKinds() accepted kinds} to the client again, after the
	 * {@link #setDropTarget(DropTarget) drop target's} answers changed.
	 */
	public void refreshDropTarget() {
		AcceptedKinds accepted = acceptedKinds();
		putState(DROP_ACCEPTS_ANY, Boolean.valueOf(accepted.any()));
		putState(DROP_ACCEPTS, List.copyOf(accepted.kinds()));
	}

	/**
	 * The kinds a drop on the grid is accepted of: those of the {@link #setDropTarget(DropTarget)
	 * drop target}, and the kind of the grid's own drags where a drop reorders a column.
	 *
	 * <p>
	 * The grid's own drags have no kind to be named by where the grid drags without one; a grid
	 * reordering its columns then accepts any drag, and the drop target decides over a drag from
	 * elsewhere.
	 * </p>
	 */
	private AcceptedKinds acceptedKinds() {
		AcceptedKinds result = _dropTarget == null ? AcceptedKinds.NONE : _dropTarget.acceptedKinds();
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
	public List<?> dragObjects(List<String> keys) {
		if (keys == null) {
			return List.of();
		}
		List<Object> result = new ArrayList<>(keys.size());
		for (String key : keys) {
			Object item = _cards.item(key);
			if (item != null) {
				result.add(item);
			}
		}
		return result;
	}

	@Override
	public List<?> dragSelection() {
		return _cards.displayedSelection();
	}

	/**
	 * Applies a drop the client made on a column of the grid.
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
	 * Resolves the client-side identities a drop names: the dragged objects through the source
	 * control, the place through this grid.
	 */
	private GridDrop resolveDrop(DropArguments args) {
		DropSupport.Dragged dragged = _dropSupport.dragged(acceptedKinds(), args);
		if (dragged.refusal() != null) {
			return GridDrop.refused(dragged.refusal());
		}
		DropLocation.Insert place = placeOf(args);
		if (place == null) {
			return GridDrop.refused(I18NConstants.ERROR_DROP_UNRESOLVED__OBJECTS.fill(args.getTargetKey()));
		}
		return gridDrop(dragged.source(), dragged.kind(), dragged.objects(), place);
	}

	/**
	 * The place on the grid a client drop names: the column it is made in and the card the dropped
	 * objects are inserted before.
	 *
	 * <p>
	 * The upper part of a card inserts before the card, its lower part before the card following it
	 * (at the end below the last one); a drop on the column beside its cards appends to it.
	 * </p>
	 *
	 * @return The place, {@code null} if the target key designates neither a card nor a column, or
	 *         the zone is none the grid splits a card into.
	 */
	private DropLocation.Insert placeOf(DropArguments args) {
		String targetKey = args.getTargetKey();
		DropZone zone = DropZone.fromWire(args.getZone());
		if (targetKey == null || zone == null) {
			return null;
		}
		Object item = _cards.item(targetKey);
		if (item != null) {
			Object column = columnOf(item);
			switch (zone) {
				case UPPER:
					return new DropLocation.Insert(column, item);
				case LOWER:
					return new DropLocation.Insert(column, cardAfter(column, item));
				default:
					return null;
			}
		}
		Object column = _columnKeys.objectOf(targetKey);
		if (column == null || zone != DropZone.NONE) {
			return null;
		}
		return new DropLocation.Insert(column, null);
	}

	/**
	 * The object of the card displayed right after the card of the given object in the given column,
	 * {@code null} for the last card.
	 */
	private Object cardAfter(Object column, Object item) {
		List<Object> items = _itemsOfColumn.getOrDefault(column, List.of());
		int index = items.indexOf(item);
		return index >= 0 && index + 1 < items.size() ? items.get(index + 1) : null;
	}

	/**
	 * The drop of the given objects at the given place.
	 *
	 * @param kind
	 *        The {@link DragSourceControl#dragKind() kind} of the drag.
	 * @param place
	 *        The column the drop is made in, and the card the objects are inserted before.
	 */
	private GridDrop gridDrop(ReactControl source, String kind, List<?> objects, DropLocation.Insert place) {
		Object column = place.parent();
		DropLocation onto = new DropLocation.Onto(new DropCell(column, null));
		DropLocation control = new DropLocation.Control();
		DropRequest request = new DropRequest(source, kind, objects, mode -> switch (mode) {
			case CONTROL -> control;
			case ONTO -> onto;
			case ORDERED -> place;
		});
		return new GridDrop(request, place, newOrder(column, objects, place.before()), null);
	}

	/**
	 * The objects of the given column in the order a drop gives them: the displayed objects without
	 * the dropped ones, with the dropped ones inserted before the first object that is not dropped,
	 * starting at the given one, or appended where there is none.
	 *
	 * @param before
	 *        The object of the card the drop inserts before, {@code null} for appending.
	 */
	private List<Object> newOrder(Object column, List<?> objects, Object before) {
		Set<Object> dropped = new HashSet<>(objects);
		List<Object> result = new ArrayList<>();
		int index = -1;
		boolean reached = false;
		for (Object item : _itemsOfColumn.getOrDefault(column, List.of())) {
			reached |= before != null && before.equals(item);
			if (dropped.contains(item)) {
				continue;
			}
			if (reached && index < 0) {
				index = result.size();
			}
			result.add(item);
		}
		result.addAll(index < 0 ? result.size() : index, objects);
		return result;
	}

	/**
	 * Whether the given drop moves only objects that are displayed in its target column already.
	 */
	private boolean withinColumn(GridDrop drop) {
		Object column = drop.column();
		for (Object object : drop.request().objects()) {
			if (!displays(object) || !Objects.equals(columnOf(object), column)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The verdict on the given resolved drop.
	 *
	 * <p>
	 * A drop within a column is accepted exactly when the grid reorders its columns, at the place
	 * it was made at; any other drop is decided by the {@link #setDropTarget(DropTarget) drop
	 * target}.
	 * </p>
	 */
	private DropVerdict verdict(GridDrop drop) {
		if (withinColumn(drop)) {
			return _reorder != null ? DropVerdict.accepted(drop.place())
				: DropVerdict.refused(I18NConstants.ERROR_DROP_NOT_ACCEPTED);
		}
		if (_dropTarget == null) {
			return DropVerdict.refused(I18NConstants.ERROR_DROP_NOT_ACCEPTED);
		}
		return _dropTarget.check(drop.request());
	}

	/**
	 * Applies the given resolved drop, unless it is refused.
	 *
	 * <p>
	 * Order of application: a drop within a column runs the {@link #setReorder(Reorder) reorder
	 * function} alone. Any other drop is applied by the {@link #setDropTarget(DropTarget) drop
	 * target} first, at the location its check accepts the drop at; once that is applied, the
	 * reorder function - where there is one - receives the target column in its new order.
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
		Object column = drop.column();
		Reorder reorder = _reorder;
		if (withinColumn(drop)) {
			if (!drop.order().equals(_itemsOfColumn.get(column))) {
				reorder.reorder(column, drop.order());
			}
			return;
		}
		DropEvent event = drop.request().event(verdict.location());
		if (reorder == null) {
			_dropTarget.onDrop(event);
		} else {
			List<Object> order = drop.order();
			_dropTarget.onDrop(event, () -> reorder.reorder(column, order));
		}
	}

	/**
	 * Projects the columns with their cards, and the selection.
	 *
	 * <p>
	 * The {@link #COLUMNS} hold the controls of the cards, which are projected as nodes of their
	 * own; the projection lists the columns with their {@link #COLUMN_LABEL label} and
	 * {@link #COLUMN_COUNT count}, and the {@link #COLUMN_CARDS cards} of each column as entries
	 * identifying the card. In the {@link ProjectionMode#AGENT agent projection}, a card is
	 * identified by the key {@link #CMD_SELECT_CARD} takes and a column by its client key, both under
	 * {@link ScriptingModelKey#ID}, a card together with the label of its object under
	 * {@link ScriptingModelKey#LABEL}; in the {@link ProjectionMode#KEY key projection}, both are
	 * identified by the business keys of their objects under {@link ScriptingModelKey#KEY}. The
	 * {@link #SELECTED} keys are the card keys in the agent projection and the business keys in the
	 * key projection.
	 * </p>
	 */
	@Override
	public Map<String, Object> scriptingScalarState(ProjectionMode mode) {
		Map<String, Object> result = super.scriptingScalarState(mode);
		ObjectIdentities identities = objectIdentities();
		List<Map<String, Object>> columns = new ArrayList<>(_columns.size());
		for (Column column : _columns) {
			String columnKey = _columnKeys.idOf(column.value());
			List<Map<String, Object>> cards = new ArrayList<>(column.cards().size());
			for (Card card : column.cards()) {
				String cardKey = _cards.keyOf(card.item());
				if (cardKey != null) {
					cards.add(_cards.identifyItem(cardKey, mode, identities));
				}
			}
			Map<String, Object> columnState = new LinkedHashMap<>();
			columnState.put(COLUMN_LABEL, column.label());
			ScriptingModelKey.putIdentity(columnState, mode, identities, null, column.value(), COLUMN_KEY,
				columnKey);
			columnState.put(COLUMN_COUNT, Integer.valueOf(cards.size()));
			columnState.put(COLUMN_CARDS, cards);
			columns.add(columnState);
		}
		result.put(COLUMNS, columns);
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
		for (Column column : _columns) {
			for (Card card : column.cards()) {
				contents.add(card.content());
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
		for (Column column : _columns) {
			for (Card card : column.cards()) {
				String cardKey = _cards.keyOf(card.item());
				if (cardKey != null && card.content() != null) {
					result.add(new ScriptingItem(ITEM_CARD, cardKey, card.item(), List.of(card.content())));
				}
			}
		}
		return result;
	}

	/**
	 * The answer to a drop probe names a card by its client key and is only of use to the client
	 * rendering the drag, so it is left out of the headless projection.
	 */
	@Override
	protected Set<String> scriptingPresentationKeys() {
		return presentationKeys(super.scriptingPresentationKeys(), DROP_VERDICTS);
	}

}
