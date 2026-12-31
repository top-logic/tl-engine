/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.command.ActionScopeDefinition;
import com.top_logic.layout.view.dnd.DropArguments;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.annotation.defaults.ComplexDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.datagrid.ColumnSizing;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.channel.InputEnvironment;
import com.top_logic.layout.view.channel.InputFunction;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.Inputs;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.dnd.DeclaredDrop;
import com.top_logic.layout.view.dnd.DropConfig;
import com.top_logic.layout.view.dnd.DropSignature;
import com.top_logic.layout.view.dnd.DragSourceBinding;
import com.top_logic.layout.view.element.ValueLabel;
import com.top_logic.layout.view.model.DisplayedInputs;
import com.top_logic.layout.view.model.ObservedTypes;
import com.top_logic.layout.view.model.RowSourceObserver;
import com.top_logic.layout.view.table.RowFunction;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.script.ScriptEnvironment;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.table.SelectionMode;
import com.top_logic.util.error.TopLogicException;

/**
 * Declarative {@link UIElement} displaying objects as cards in the cells of a grid of columns and,
 * optionally, rows (the {@code <data-grid>} tag) - e.g. tickets in the columns of their status and
 * the rows of their category. A grid without rows is a Kanban board.
 *
 * <p>
 * The grid is model-agnostic: it is bound to any number of {@link Config#getInputs() inputs} and
 * computes from their values the {@link Config#getColumns() column values} - enumeration
 * classifiers, or arbitrary objects -, optionally the {@link Config#getRows() row values}, and the
 * {@link Config#getItems() displayed objects}. Each object is placed in the cell of the column its
 * {@link Config#getColumn() column function} computes and of the row its {@link Config#getRow() row
 * function} computes, in the order the objects are computed; an object whose column value or row
 * value is none of the columns or rows is not displayed. A column's header shows its
 * {@link Config#getColumnLabel() label} and the number of cards in it, a row's header its
 * {@link Config#getRowLabel() label} and the number of cards in it. Without rows, the grid has a
 * single row without a header. Columns and rows without cards are left out with
 * {@link Config#getHideEmptyColumns()} and {@link Config#getHideEmptyRows()}.
 * </p>
 *
 * <p>
 * For a plain grid of inputs, e.g. a table of parameters with one field per cell, the headers are
 * displayed without the {@link Config#getShowCounts() number of cards} or left out
 * ({@link Config#getShowColumnHeaders()}, {@link Config#getShowRowHeaders()}), and the columns get a
 * {@link Config#getColumnWidth() width} computed from the data or are as wide as
 * {@link Config#getColumnSizing() their content}.
 * </p>
 *
 * <p>
 * For each object, the {@link Config#getCard() card content} is instantiated with the object
 * published on a local channel ({@link Config#getElementChannel()}), exactly like the item content of
 * an {@link ObjectListElement &lt;object-list&gt;}.
 * </p>
 *
 * <pre>
 * &lt;data-grid
 *   columns="all(`demo.tickets:TicketStatus`)"
 *   items="all(`demo.tickets:Ticket`).sort(comparator(t -&gt; $t.get(`demo.tickets:Ticket#name`)))"
 *   column="$element.get(`demo.tickets:Ticket#status`)"
 *   observed-types="demo.tickets:Ticket"
 *   selection="ticket"
 * &gt;
 *   &lt;card&gt;
 *     &lt;text input="element"/&gt;
 *   &lt;/card&gt;
 * &lt;/data-grid&gt;
 * </pre>
 *
 * <p>
 * With rows, e.g. one per category of the tickets, the usual categories also while no ticket has
 * them, so that a ticket can be dropped into their cells:
 * </p>
 *
 * <pre>
 * &lt;data-grid ...
 *   rows="concat(['Bug', 'Feature', 'Question'], all(`demo.tickets:Ticket`).map(t -&gt; $t.get(`demo.tickets:Ticket#category`))).filter(c -&gt; $c != null).toSet().sort()"
 *   row="$element.get(`demo.tickets:Ticket#category`)"
 * &gt;
 * </pre>
 *
 * <p>
 * Clicking a card writes its object to the {@link Config#getSelection() selection channel}; the card
 * of the object that channel holds is highlighted, whoever wrote it. In the
 * {@link Config#getSelectionMode() selection mode} {@link SelectionMode#MULTI}, several cards are
 * selected at once.
 * </p>
 *
 * <p>
 * The grid follows the model: changes to an input, to displayed objects (e.g. the attribute their
 * column or row is computed from), or to objects of the {@link Config#getObservedTypes() observed
 * types} re-distribute the objects; a card of an object that stays on the grid keeps its controls,
 * also when it moves to another cell.
 * </p>
 *
 * <p>
 * With a {@link Config#getDrag() drag}, cards are dragged like the rows of a table - onto another
 * cell, or onto any display accepting the drag's kind. Each cell is a drop target for the
 * {@link Config#getDrops() drops}: a drop onto a cell refers to its column value and its row value
 * - arguments of its actions, published on its {@value DropConfig#COLUMN_CHANNEL} and
 * {@value DropConfig#ROW_CHANNEL}. A {@link Config#getOnReorder() reorder function} keeps the
 * order within the cells: a drop within a cell runs it alone, and after a drop on another cell has
 * run its action chain, it runs with the new order of that cell.
 * </p>
 *
 * <pre>
 * &lt;data-grid ...
 *   on-reorder="count($objects.size()).foreach(i -&gt; $objects[$i].set(`demo.tickets:Ticket#order`, $i))"
 * &gt;
 *   &lt;drag kind="ticket"/&gt;
 *   &lt;drop accept="ticket" column-channel="dropColumn"&gt;
 *     ...
 *   &lt;/drop&gt;
 * &lt;/data-grid&gt;
 * </pre>
 */
@InApp
public class DataGridElement implements UIElement {

	/** The tag a {@link DataGridElement} is written with. */
	public static final String TAG_NAME = "data-grid";

	/**
	 * Configuration for {@link DataGridElement}.
	 */
	@TagName(TAG_NAME)
	@TypeIcon("css:bi bi-grid-3x3-gap")
	public interface Config extends UIElement.Config, Inputs, ActionScopeDefinition, ElementAsConfig {

		/** Access to the default methods of this interface for the configuration proxy. */
		Lookup LOOKUP = MethodHandles.lookup();

		/** Configuration name for {@link #getColumns()}. */
		String COLUMNS = "columns";

		/** Configuration name for {@link #getItems()}. */
		String ITEMS = "items";

		/** Configuration name for {@link #getColumn()}. */
		String COLUMN = "column";

		/** Configuration name for {@link #getColumnLabel()}. */
		String COLUMN_LABEL = "column-label";

		/** Configuration name for {@link #getColumnWidth()}. */
		String COLUMN_WIDTH = "column-width";

		/** Configuration name for {@link #getColumnSizing()}. */
		String COLUMN_SIZING = "column-sizing";

		/** Configuration name for {@link #getShowCounts()}. */
		String SHOW_COUNTS = "show-counts";

		/** Configuration name for {@link #getShowColumnHeaders()}. */
		String SHOW_COLUMN_HEADERS = "show-column-headers";

		/** Configuration name for {@link #getShowRowHeaders()}. */
		String SHOW_ROW_HEADERS = "show-row-headers";

		/** Configuration name for {@link #getRows()}. */
		String ROWS = "rows";

		/** Configuration name for {@link #getRow()}. */
		String ROW = "row";

		/** Configuration name for {@link #getRowLabel()}. */
		String ROW_LABEL = "row-label";

		/** Configuration name for {@link #getRowAs()}. */
		String ROW_AS = "row-as";

		/** Name of the variable holding the row value when no other name is given. */
		String DEFAULT_ROW_AS = "row";

		/** Configuration name for {@link #getHideEmptyRows()}. */
		String HIDE_EMPTY_ROWS = "hide-empty-rows";

		/** Configuration name for {@link #getHideEmptyColumns()}. */
		String HIDE_EMPTY_COLUMNS = "hide-empty-columns";

		/** Configuration name for {@link #getObservedTypes()}. */
		String OBSERVED_TYPES = "observed-types";

		/** Configuration name for {@link #getSelection()}. */
		String SELECTION = "selection";

		/** Configuration name for {@link #getSelectionMode()}. */
		String SELECTION_MODE = "selection-mode";

		/** Configuration name for {@link #getSelectable()}. */
		String SELECTABLE = "selectable";

		/** Configuration name for {@link #getElementChannel()}. */
		String ELEMENT_CHANNEL = "element-channel";

		/** Configuration name for {@link #getCard()}. */
		String CARD = "card";

		/** Configuration name for {@link #getDrag()}. */
		String DRAG = "drag";

		/** Configuration name for {@link #getDrops()}. */
		String DROPS = "drops";

		/** Configuration name for {@link #getOnReorder()}. */
		String ON_REORDER = "on-reorder";

		/** Configuration name for {@link #getColumnAs()}. */
		String COLUMN_AS = "column-as";

		/** Name of the variable holding the column value when no other name is given. */
		String DEFAULT_COLUMN_AS = "column";

		/** Name of the variable holding the objects of a cell in their new order. */
		String OBJECTS_VARIABLE = "objects";

		@Override
		@ClassDefault(DataGridElement.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * TL-Script expression computing the column values from the values of the inputs.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by their {@code as} names. One column is displayed per value, in the order computed: the classifiers of an
		 * enumeration, or arbitrary objects.
		 * </p>
		 */
		@Name(COLUMNS)
		@Mandatory
		PolymorphicConfiguration<? extends InputFunction> getColumns();

		/**
		 * TL-Script expression computing the displayed objects from the values of the inputs.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by their {@code as} names. Within a column, the objects are displayed in
		 * the order computed here. An input whose object was deleted meanwhile has no value.
		 * </p>
		 */
		@Name(ITEMS)
		@Mandatory
		PolymorphicConfiguration<? extends InputFunction> getItems();

		/**
		 * TL-Script expression computing the column value of a displayed object.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by their {@code as} names, and the object as the variable
		 * {@value ElementAsConfig#DEFAULT_ELEMENT_AS}, or by the name given with
		 * {@value ElementAsConfig#ELEMENT_AS}:
		 * </p>
		 *
		 * <pre>
		 * $element.get(`my:Ticket#status`)
		 * </pre>
		 *
		 * <p>
		 * An object whose column value is none of the {@link #getColumns() columns} is not
		 * displayed.
		 * </p>
		 */
		@Name(COLUMN)
		@Mandatory
		@Supplies(value = ElementAsConfig.DEFAULT_ELEMENT_AS, renamedBy = ElementAsConfig.ELEMENT_AS)
		PolymorphicConfiguration<? extends ItemFunction> getColumn();

		/**
		 * TL-Script expression computing the label of a column's header.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by their {@code as} names, and the column value as the variable
		 * {@value #DEFAULT_COLUMN_AS}, or by the name given with {@value #COLUMN_AS}. Without it, a
		 * column is labeled with the label of its column value.
		 * </p>
		 */
		@Name(COLUMN_LABEL)
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		PolymorphicConfiguration<? extends ItemFunction> getColumnLabel();

		/**
		 * TL-Script expression computing the width of a column in pixels.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels (or by their {@code as} names) and the column value as the variable
		 * {@value #DEFAULT_COLUMN_AS} (or by the name given with {@value #COLUMN_AS}):
		 * </p>
		 *
		 * <pre>
		 * if($column == "unit", 80, null)
		 * </pre>
		 *
		 * <p>
		 * A column has exactly the computed width; columns that do not fit scroll horizontally. A
		 * column the expression computes nothing for is as wide as the {@link #getColumnSizing()
		 * column sizing} says. Any other result than a positive number is an error.
		 * </p>
		 */
		@Name(COLUMN_WIDTH)
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		PolymorphicConfiguration<? extends ItemFunction> getColumnWidth();

		/**
		 * How wide the columns are for which no {@link #getColumnWidth() width} is computed.
		 *
		 * <p>
		 * {@link ColumnSizing#FILL} (the default) shares the available width among them,
		 * {@link ColumnSizing#CONTENT} makes each as wide as its content.
		 * </p>
		 */
		@Name(COLUMN_SIZING)
		ColumnSizing getColumnSizing();

		/**
		 * Whether the headers of the columns and rows show the number of their cards.
		 */
		@Name(SHOW_COUNTS)
		@BooleanDefault(true)
		boolean getShowCounts();

		/**
		 * Whether the headers of the columns are displayed.
		 *
		 * <p>
		 * Without them, a screen reader still names the cells by the {@link #getColumnLabel() labels}
		 * of their columns.
		 * </p>
		 */
		@Name(SHOW_COLUMN_HEADERS)
		@BooleanDefault(true)
		boolean getShowColumnHeaders();

		/**
		 * Whether the headers of the rows are displayed, in a grid with {@link #getRows() rows}.
		 *
		 * <p>
		 * Without them, a screen reader still names the rows and cells by the {@link #getRowLabel()
		 * labels} of the rows.
		 * </p>
		 */
		@Name(SHOW_ROW_HEADERS)
		@BooleanDefault(true)
		boolean getShowRowHeaders();

		/**
		 * The name of the variable holding the column value in the scripts evaluated for a column or
		 * a cell: the {@link #getColumnLabel() column label}, the {@link #getColumnWidth() column
		 * width} and the {@link #getOnReorder() reorder function}.
		 *
		 * <p>
		 * Unset, the variable is named {@value #DEFAULT_COLUMN_AS}. An input of the same name is a
		 * configuration error and is renamed with <code>as</code>.
		 * </p>
		 */
		@Name(COLUMN_AS)
		@Nullable
		String getColumnAs();

		/**
		 * TL-Script expression computing the row values from the values of the inputs.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by their {@code as} names. One row is displayed per value, in the order
		 * computed, with a header above its cells. Unset, the grid has a single row without a
		 * header - a Kanban board. With rows, the {@link #getRow() row function} is mandatory.
		 * </p>
		 */
		@Name(ROWS)
		PolymorphicConfiguration<? extends InputFunction> getRows();

		/**
		 * TL-Script expression computing the row value of a displayed object, in a grid with
		 * {@link #getRows() rows}.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by their {@code as} names, and the object as the variable
		 * {@value ElementAsConfig#DEFAULT_ELEMENT_AS}, or by the name given with
		 * {@value ElementAsConfig#ELEMENT_AS}:
		 * </p>
		 *
		 * <pre>
		 * $element.get(`my:Ticket#category`)
		 * </pre>
		 *
		 * <p>
		 * An object whose row value is none of the {@link #getRows() rows} is not displayed.
		 * </p>
		 */
		@Name(ROW)
		@Supplies(value = ElementAsConfig.DEFAULT_ELEMENT_AS, renamedBy = ElementAsConfig.ELEMENT_AS)
		PolymorphicConfiguration<? extends ItemFunction> getRow();

		/**
		 * TL-Script expression computing the label of a row's header.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by their {@code as} names, and the row value as the variable
		 * {@value #DEFAULT_ROW_AS}, or by the name given with {@value #ROW_AS}. Without it, a row is
		 * labeled with the label of its row value.
		 * </p>
		 */
		@Name(ROW_LABEL)
		@Supplies(value = DEFAULT_ROW_AS, renamedBy = ROW_AS)
		PolymorphicConfiguration<? extends ItemFunction> getRowLabel();

		/**
		 * The name of the variable holding the row value in the scripts evaluated for a row or a
		 * cell: the {@link #getRowLabel() row label} and the {@link #getOnReorder() reorder
		 * function}.
		 *
		 * <p>
		 * Unset, the variable is named {@value #DEFAULT_ROW_AS}. An input of the same name is a
		 * configuration error and is renamed with <code>as</code>.
		 * </p>
		 */
		@Name(ROW_AS)
		@Nullable
		String getRowAs();

		/**
		 * Whether a row without any card is left out.
		 *
		 * <p>
		 * A left-out row has no cell to drop into, so no object can be dropped into a row as long
		 * as it is empty.
		 * </p>
		 */
		@Name(HIDE_EMPTY_ROWS)
		boolean getHideEmptyRows();

		/**
		 * Whether a column without any card is left out.
		 *
		 * <p>
		 * A left-out column has no cell to drop into, so no object can be dropped into a column as long
		 * as it is empty.
		 * </p>
		 */
		@Name(HIDE_EMPTY_COLUMNS)
		boolean getHideEmptyColumns();

		/**
		 * Types whose object changes (create / update / delete) re-distribute the objects of the
		 * grid, so it refreshes automatically.
		 *
		 * <p>
		 * Changes of the displayed objects are followed in any case; the types are needed for
		 * objects that are created and then belong on the grid.
		 * </p>
		 */
		@Name(OBSERVED_TYPES)
		@Format(TLModelPartRef.CommaSeparatedTLModelPartRefs.class)
		List<TLModelPartRef> getObservedTypes();

		/**
		 * Optional {@link ViewChannel} the object of the selected card is written to.
		 *
		 * <p>
		 * The card of the object the channel holds is displayed as selected. The object of a card
		 * that is not {@link #getSelectable() selectable} is taken off the channel again.
		 * </p>
		 */
		@Name(SELECTION)
		@Format(ChannelRefFormat.class)
		ChannelRef getSelection();

		/**
		 * Whether the user may select one card at a time, or any number of them.
		 *
		 * <p>
		 * {@link SelectionMode#SINGLE} (the default) replaces the selection with every click, and a
		 * click on the selected card with {@code Ctrl} gives it up again.
		 * </p>
		 *
		 * <p>
		 * {@link SelectionMode#MULTI} adds a card to the selection, or takes it out again, by a click
		 * with {@code Ctrl} or a long press on a touch screen; a click with {@code Shift} adds the
		 * cards from the one clicked last up to the clicked one, the columns read from left to
		 * right. Dragging a selected card drags all selected cards.
		 * </p>
		 *
		 * <p>
		 * The {@link #getSelection() selection channel} holds the object of the selected card while
		 * exactly one is selected, the set of the selected objects while there are several, and
		 * nothing while there is none.
		 * </p>
		 */
		@Name(SELECTION_MODE)
		@ComplexDefault(SelectionMode.SingleDefault.class)
		SelectionMode getSelectionMode();

		/**
		 * Whether a card can be selected: an expression over the object of the card.
		 *
		 * <p>
		 * The expression sees the object as the variable {@value ElementAsConfig#DEFAULT_ELEMENT_AS},
		 * or by the name given with {@value ElementAsConfig#ELEMENT_AS}, and the values of the
		 * {@link #getInputs() inputs}. A card for which it does not yield <code>true</code> is locked,
		 * whether the user {@link #getSelectionMode() selects} one card or several: a click on it
		 * leaves the selection as it is, and selecting a range skips it.
		 * </p>
		 *
		 * <p>
		 * The buttons, links and fields within a locked card stay available, and it can be
		 * {@link #getDrag() dragged} like any other.
		 * </p>
		 *
		 * <p>
		 * A selected card that becomes locked when the data or an input changes leaves the selection
		 * and the {@link #getSelection() selection channel}, and so does the object of a locked card
		 * another writer puts on that channel. No other card is selected in its place.
		 * </p>
		 *
		 * <p>
		 * Unset (the default), every card can be selected.
		 * </p>
		 *
		 * <p>
		 * Example of a board whose closed tickets are only displayed:
		 * </p>
		 *
		 * <pre>
		 * &lt;selectable&gt;$element.get(`demo.tickets:Ticket#status`) != `demo.tickets:TicketStatus#closed`&lt;/selectable&gt;
		 * </pre>
		 */
		@Name(SELECTABLE)
		@Nullable
		@Supplies(value = ElementAsConfig.DEFAULT_ELEMENT_AS, renamedBy = ElementAsConfig.ELEMENT_AS)
		PolymorphicConfiguration<? extends ItemFunction> getSelectable();

		/**
		 * Name of the channel publishing a card's object to the card content.
		 */
		@Name(ELEMENT_CHANNEL)
		@StringDefault("element")
		String getElementChannel();

		/**
		 * The content instantiated once per displayed object, with the object published on the
		 * {@link #getElementChannel() element channel}.
		 *
		 * <p>
		 * Ordinary view content: typically a single {@link com.top_logic.layout.view.ReferenceElement
		 * &lt;view-ref&gt;} binding the element channel, or elements written inline. Multiple entries
		 * are stacked vertically.
		 * </p>
		 *
		 * @implNote Keyed by {@link UIElement.Config#ID} so that a same-path overlay can address
		 *           an element.
		 */
		@Key(UIElement.Config.ID)
		@Name(CARD)
		@Mandatory
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<UIElement.Config> getCard();

		/**
		 * Makes the cards of this grid draggable, so they can be dropped on another cell or on a
		 * display that accepts the drag's kind.
		 *
		 * <p>
		 * Alt and an arrow key move the focused card in the same way: left and right into the
		 * neighbouring cell of its row; up and down among the cards of its cell, if the grid
		 * {@link #getOnReorder() reorders} them, and from there into the cell of the previous or next
		 * row.
		 * </p>
		 *
		 * <p>
		 * Unset (default) leaves the cards undraggable.
		 * </p>
		 */
		@Name(DRAG)
		DataGridDragConfig getDrag();

		/**
		 * What the cells of this grid accept a drop of, and what is done with what is dropped.
		 *
		 * <p>
		 * A drop is made onto a cell. It refers to the cell's column value - the argument
		 * {@value DropArguments#COLUMN} of its actions, or the one named by
		 * {@value DropConfig#COLUMN_AS}, written to the channel {@value DropConfig#COLUMN_CHANNEL}
		 * before its actions run - and to its row value ({@value DropArguments#ROW},
		 * {@value DropConfig#ROW_AS}, {@value DropConfig#ROW_CHANNEL}), which is {@code null} in a
		 * grid without {@link #getRows() rows}. A drop onto a cell has no target item: declaring
		 * {@value DropConfig#TARGET_CHANNEL}, {@value DropConfig#TARGET_AS} or
		 * {@value DropConfig#TARGET_EXECUTABILITY} is a configuration error. A drop of objects that
		 * the cell already displays is no drop of this kind; it is applied by the
		 * {@link #getOnReorder() reorder function} alone.
		 * </p>
		 *
		 * <p>
		 * Beside a {@code <drop>} taking objects dragged out of another cell or element, the entries
		 * may be a {@code <file-drop>} taking files dragged from outside the browser. Empty (default)
		 * leaves the cells accepting no drop from elsewhere.
		 * </p>
		 */
		@Name(DROPS)
		@DefaultContainer
		@TreeProperty
		List<DataGridDropOperationConfig> getDrops();

		/**
		 * A {@link #getDrops() drop} runs its actions with the {@link DropArguments arguments} of
		 * its signature.
		 */
		@Override
		default ActionScope actionScope(ConfigurationItem part, ActionScope outer) {
			ActionScope drop = DropArguments.scopeOf(part, getDrops(), config -> DropSignature.CELL);
			if (drop != null) {
				return drop;
			}
			return outer;
		}

		/**
		 * TL-Script expression giving a cell a new order on a drop, run in a transaction.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by their {@code as} names, the column value of the cell as the variable
		 * {@value #DEFAULT_COLUMN_AS} (or by the name given with {@value #COLUMN_AS}), its row value
		 * as the variable {@value #DEFAULT_ROW_AS} (or by the name given with {@value #ROW_AS};
		 * {@code null} in a grid without {@link #getRows() rows}), and the objects of that cell in
		 * their new order as the variable {@value #OBJECTS_VARIABLE} - those the cell displayed when
		 * the drop was made, with the dropped objects placed where they were dropped. It typically numbers the objects in an attribute that the
		 * {@link #getItems() items} are sorted by:
		 * </p>
		 *
		 * <pre>
		 * count($objects.size()).foreach(i -&gt; $objects[$i].set(`my:Ticket#order`, $i))
		 * </pre>
		 *
		 * <p>
		 * A drop within a cell runs this function alone. A drop of objects on another cell runs the action
		 * chain of the matching {@link #getDrops() drop} first, and this function - for the cell the
		 * objects were dropped on - once the chain has run to its end, not after a chain that was
		 * aborted. Without the function, a drop within a cell is not accepted.
		 * </p>
		 */
		@Name(ON_REORDER)
		@Supplies(value = DEFAULT_COLUMN_AS, renamedBy = COLUMN_AS)
		@Supplies(value = DEFAULT_ROW_AS, renamedBy = ROW_AS)
		@Supplies(OBJECTS_VARIABLE)
		PolymorphicConfiguration<? extends ReorderHandler> getOnReorder();

		/**
		 * The function giving the objects of a cell of a grid a new order.
		 *
		 * <p>
		 * Implemented by a TL-Script, the function is an expression using the column, the row, the
		 * objects of the cell and the inputs as variables, see {@link InputEnvironment}.
		 * </p>
		 */
		@FunctionalInterface
		interface ReorderHandler {

			/**
			 * Stores the given order of the objects of the given cell.
			 *
			 * @param inputs
			 *        The current values of the inputs.
			 * @param column
			 *        The column value of the cell.
			 * @param row
			 *        The row value of the cell, {@code null} in a grid without
			 *        {@link Config#getRows() rows}.
			 * @param objects
			 *        The objects of the cell in their new order.
			 * @return The result of the function, which the grid does not use.
			 */
			Object reorder(@ScriptEnvironment(InputEnvironment.class) InputValues inputs, Object column, Object row,
					List<?> objects);

		}
	}

	private final Config _config;

	/** The names of the {@link Config#getInputs() inputs}, as the configured functions see them. */
	private final List<String> _inputNames;

	private final InputFunction _columnsExecutor;

	private final InputFunction _itemsExecutor;

	private final ItemFunction _columnExecutor;

	private final ItemFunction _columnLabelExecutor;

	private final ItemFunction _columnWidthExecutor;

	private final InputFunction _rowsExecutor;

	private final ItemFunction _rowExecutor;

	private final ItemFunction _rowLabelExecutor;

	/** Which cards can be selected, see {@link Config#getSelectable()}. */
	private final RowFunction<Boolean> _selectable;

	private final List<UIElement> _cardContent;

	/** The declared {@link Config#getDrops() drops} with their actions, in declaration order. */
	private final List<DeclaredDrop> _drops;

	private final Config.ReorderHandler _onReorder;

	/**
	 * Creates a {@link DataGridElement} from configuration.
	 */
	@CalledByReflection
	public DataGridElement(InstantiationContext context, Config config) {
		_config = config;
		_inputNames = InputRef.names(config.getInputs());
		_columnsExecutor = context.getInstance(config.getColumns());
		_itemsExecutor = context.getInstance(config.getItems());
		_columnExecutor = context.getInstance(config.getColumn());
		_columnLabelExecutor = context.getInstance(config.getColumnLabel());
		_columnWidthExecutor = context.getInstance(config.getColumnWidth());
		_rowsExecutor = context.getInstance(config.getRows());
		_rowExecutor = context.getInstance(config.getRow());
		_rowLabelExecutor = context.getInstance(config.getRowLabel());
		_selectable = RowFunction.selectable(context, config, Config.SELECTABLE);
		if ((_rowsExecutor == null) != (_rowExecutor == null)) {
			context.error("A <" + TAG_NAME + "> with '" + Config.ROWS + "' needs '" + Config.ROW
				+ "' and vice versa: '" + Config.ROWS + "' computes the rows, '" + Config.ROW
				+ "' the row of an object.");
		}
		_cardContent = config.getCard().stream()
			.map(context::getInstance)
			.collect(Collectors.toList());
		DragSourceBinding.check(context, config.getDrag(), DataGridDragConfig.CARD_EXECUTABILITY);
		_drops = config.getDrops().stream()
			.map(drop -> DeclaredDrop.compile(context, drop, DropSignature.CELL))
			.toList();
		_onReorder = context.getInstance(config.getOnReorder());
	}

	@Override
	public List<ChildGroup> getChildGroups() {
		return List.of(ChildGroup.elements(_cardContent));
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		List<ViewChannel> inputs = ChannelInputs.resolve(context, _config.getInputs());

		DisplayedInputs displayedInputs = DisplayedInputs.of(inputs);

		ItemFunction columnExecutor = _columnExecutor;
		ItemFunction rowExecutor = _rowExecutor;
		boolean hasRows = _rowsExecutor != null && rowExecutor != null;
		DataGridCards cards = new DataGridCards(context, _cardContent, _config.getElementChannel(),
			// A card whose column or row a denied read decides is in no cell and not shown.
			item -> InputScript.valueOrNone(
				() -> columnExecutor.apply(inputValues(inputs), AliveValues.aliveOrNull(item))),
			column -> label(_columnLabelExecutor, inputs, column),
			hasRows ? item -> InputScript.valueOrNone(
				() -> rowExecutor.apply(inputValues(inputs), AliveValues.aliveOrNull(item))) : null,
			hasRows ? row -> label(_rowLabelExecutor, inputs, row) : null);
		cards.setHideEmpty(_config.getHideEmptyRows(), _config.getHideEmptyColumns());

		if (_columnWidthExecutor != null) {
			cards.setColumnWidth(column -> columnWidth(inputs, column));
		}

		cards.setSelectable(RowFunction.selectable(_selectable.bind(() -> inputValues(inputs))));

		List<Object> initialItems = toList(_itemsExecutor, ChannelInputs.arguments(inputs));
		show(cards, inputs, initialItems);

		cards.grid().setSelectionMode(_config.getSelectionMode());
		ChannelRef selection = _config.getSelection();
		if (selection != null) {
			cards.bindSelection(context.resolveChannel(selection));
		}

		InputFunction itemsExecutor = _itemsExecutor;
		RowSourceObserver<Object> observer = new RowSourceObserver<>(
			initialItems,
			args -> toList(itemsExecutor, args),
			ObservedTypes.resolve(_config.getObservedTypes()),
			inputs,
			items -> show(cards, inputs, items))
				.withDisplayedInputs(displayedInputs);

		ReactDataGridControl grid = cards.grid();
		grid.setCssClass(_config.getCssClass());
		grid.setShowCounts(_config.getShowCounts());
		grid.setShowColumnHeaders(_config.getShowColumnHeaders());
		grid.setShowRowHeaders(_config.getShowRowHeaders());
		grid.setColumnSizing(_config.getColumnSizing());
		if (_config.getDrag() != null) {
			installDragSource(context, grid, observer);
		}
		if (!_drops.isEmpty()) {
			grid.setDropTarget(DeclaredDrop.bind(context, grid, grid::refreshDropTarget, _drops));
		}
		Config.ReorderHandler onReorder = _onReorder;
		if (onReorder != null) {
			grid.setReorder((column, row, objects) -> inTransaction(
				() -> onReorder.reorder(inputValues(inputs), AliveValues.aliveOrNull(column),
					AliveValues.aliveOrNull(row), objects)));
		}
		// Observe the model only while the grid is displayed.
		grid.addAttachListener(() -> observer.attach(context.getModelScope()));
		grid.addDetachListener(observer::detach);
		return grid;
	}

	/**
	 * Makes the cards of the given grid draggable as the {@link Config#getDrag() drag} declares,
	 * the {@link DataGridDragConfig#getCardExecutability() card rules} deciding per card.
	 * The cards of deleted objects are dropped before the rules draw the cards again.
	 */
	private void installDragSource(ViewContext context, ReactDataGridControl grid,
			RowSourceObserver<?> observer) {
		DataGridDragConfig drag = _config.getDrag();
		DragSourceBinding.Source source = new DragSourceBinding.Source() {
			@Override
			public boolean isDragEnabled() {
				return grid.isDragEnabled();
			}

			@Override
			public void setDragSource(String dragKind, Predicate<Object> draggable) {
				grid.setDragSource(dragKind, draggable);
			}

			@Override
			public void setDragEnabled(boolean enabled) {
				observer.dropDeletedElements();
				grid.setDragEnabled(enabled);
			}

			@Override
			public void refreshDragSource() {
				observer.dropDeletedElements();
				grid.refreshDragSource();
			}
		};
		DragSourceBinding.install(context, grid, source, drag, drag.getKind(), DataGridDragConfig.CARD_EXECUTABILITY);
	}

	private static void inTransaction(Runnable action) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			action.run();
			tx.commit();
		}
	}

	/**
	 * The values of the inputs a function of the grid is evaluated with: the current values of the
	 * given channels, an object that was deleted passed on as nothing.
	 */
	private InputValues inputValues(List<ViewChannel> inputs) {
		return InputValues.of(_inputNames, AliveValues.alive(ChannelInputs.arguments(inputs)));
	}

	/**
	 * Distributes the given objects into the columns and rows the current values of the inputs
	 * compute.
	 */
	private void show(DataGridCards cards, List<ViewChannel> inputs, List<Object> items) {
		Object[] inputValues = ChannelInputs.arguments(inputs);
		List<Object> rows = _rowsExecutor == null ? null : toList(_rowsExecutor, inputValues);
		cards.show(toList(_columnsExecutor, inputValues), rows, items);
	}

	/**
	 * The label of the header of a column or a row.
	 *
	 * @param labelExecutor
	 *        The label function of the header, {@code null} for the label of the value.
	 * @param value
	 *        The column or row value.
	 * @return The label; the {@link MaskedValues#placeholder()} if the label script reads a value
	 *         the user must not read ({@link ReadDenied}).
	 */
	private String label(ItemFunction labelExecutor, List<ViewChannel> inputs, Object value) {
		Object label = ReadDenied.orElseGet(() -> labelExecutor == null ? value
			: labelExecutor.apply(inputValues(inputs), AliveValues.aliveOrNull(value)),
			MaskedValues::placeholder);
		if (label instanceof String text) {
			return text;
		}
		return ValueLabel.labelOrNone(label);
	}

	/**
	 * The width of a column in pixels, as the {@link Config#getColumnWidth() width function} computes
	 * it.
	 *
	 * @param column
	 *        The column value.
	 * @return The width, {@code null} if the function computes none, or reads a value the user must
	 *         not read.
	 */
	private Double columnWidth(List<ViewChannel> inputs, Object column) {
		Object result = InputScript.valueOrNone(
			() -> _columnWidthExecutor.apply(inputValues(inputs), AliveValues.aliveOrNull(column)));
		if (result == null) {
			return null;
		}
		if (result instanceof Number number) {
			double width = number.doubleValue();
			if (width > 0 && Double.isFinite(width)) {
				return Double.valueOf(width);
			}
		}
		throw new TopLogicException(I18NConstants.ERROR_INVALID_COLUMN_WIDTH__COLUMN_WIDTH
			.fill(label(_columnLabelExecutor, inputs, column), result));
	}

	/**
	 * The objects the given function yields for the given input values, as a list.
	 *
	 * @param inputValues
	 *        The values of the input channels, in declaration order; an object that was deleted is
	 *        passed on as nothing.
	 */
	private List<Object> toList(InputFunction executor, Object[] inputValues) {
		// A denied read shows no items (no columns), see InputScript.valueOrNone(...).
		Object result = InputScript.valueOrNone(executor, InputValues.of(_inputNames, AliveValues.alive(inputValues)));
		if (result instanceof Collection<?> collection) {
			return new ArrayList<>(collection);
		}
		return result == null ? Collections.emptyList() : Collections.singletonList(result);
	}

}
