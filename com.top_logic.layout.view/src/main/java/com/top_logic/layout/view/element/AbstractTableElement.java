/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.top_logic.base.locking.handler.LockHandler;
import com.top_logic.basic.Log;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ComplexDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.layout.component.WithCommitMessage;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.InputFunction;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.Inputs;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.layout.view.command.ActionScopeDefinition;
import com.top_logic.layout.view.command.CommandScope;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.command.ViewCommands;
import com.top_logic.layout.view.dnd.DeclaredDrop;
import com.top_logic.layout.view.dnd.DragSourceBinding;
import com.top_logic.layout.view.dnd.DropConfig;
import com.top_logic.layout.view.dnd.DropSignature;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.RowEditPolicy;
import com.top_logic.layout.view.form.RowSetBinding;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.form.ViewOnlyFormModel;
import com.top_logic.layout.view.model.DisplayedRowsBinding;
import com.top_logic.layout.view.model.TableFilterBinding;
import com.top_logic.layout.view.model.TableSelectionBinding;
import com.top_logic.layout.view.table.CellRejections;
import com.top_logic.layout.view.table.ColumnDeclaration;
import com.top_logic.layout.view.table.ColumnDeclarations;
import com.top_logic.layout.view.table.ColumnExistence;
import com.top_logic.layout.view.table.ColumnFilterFieldFactory;
import com.top_logic.layout.view.table.ColumnHeader;
import com.top_logic.layout.view.table.ColumnResolution;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.layout.view.table.ColumnsConfig;
import com.top_logic.layout.view.table.DeclaredFilters;
import com.top_logic.layout.view.table.FilterStateConfig;
import com.top_logic.layout.view.table.FilterStateTemplate;
import com.top_logic.layout.view.table.OfferColumnsConfig;
import com.top_logic.layout.view.table.RowAsConfig;
import com.top_logic.layout.view.table.RowCommandColumn;
import com.top_logic.layout.view.table.RowFunction;
import com.top_logic.layout.view.table.TableDragConfig;
import com.top_logic.layout.view.table.TableExportCommand;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SecurityFilterReport;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.Column;
import com.top_logic.table.GroupSpec;
import com.top_logic.table.NamedFilter;
import com.top_logic.table.NamedFilterStore;
import com.top_logic.table.RowSource;
import com.top_logic.table.Selection;
import com.top_logic.table.SelectionMode;
import com.top_logic.table.SortSpec;
import com.top_logic.table.TableId;
import com.top_logic.table.TableView;
import com.top_logic.table.TableViewState;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.PersonalConfigNamedFilterStore;
import com.top_logic.table.impl.PersonalConfigViewStateStore;
import com.top_logic.tool.export.ExcelCellRenderer;
import com.top_logic.util.TLContext;

/**
 * Base class of the elements displaying their rows through a {@link TableViewControl}: the columns,
 * the selection, the filter bar with its presets, the row activation and the dragging of rows - all
 * that does not depend on how the rows are computed.
 *
 * <p>
 * What the user personalizes about a table - the column order, the column widths, which columns are
 * displayed, the sort order - and the filters the user saves under a name are stored under the
 * element's personalization key. Without a configured one, that key is the table's structural
 * signature: its row types plus the names of its declared columns. That signature changes whenever
 * a column is added or removed, and everything the users of the table personalized - their saved
 * filters included - is then left behind. Setting {@code personalization-key} gives the table an
 * identity of its own that survives such an edit of the view, so set it on every table whose
 * personalization is meant to last.
 * </p>
 *
 * @param <C>
 *        The type of the configuration.
 *
 * @implNote {@link #tableId(RowTypes)} derives the {@link TableId} from
 *           {@link com.top_logic.layout.view.UIElement.Config#getPersonalizationKey()} when one is
 *           configured, and from the structural signature otherwise.
 */
public abstract class AbstractTableElement<C extends AbstractTableElement.Config> implements UIElement {

	/**
	 * Configuration of an {@link AbstractTableElement}: what a table displays of its rows, how they are
	 * selected, filtered, activated and dragged - whatever computes the rows.
	 */
	@TypeIcon("css:bi bi-table")
	public interface Config extends UIElement.Config, Inputs, ActionScopeDefinition, RowAsConfig, OfferColumnsConfig,
			LockHandlerOptions, WithCommitMessage {

	/** Access to the default methods of this interface for the configuration proxy. */
	Lookup LOOKUP = MethodHandles.lookup();

		/** Configuration name for {@link #getOnActivateAs()}. */
		String ACTIVATE_AS = "activate-as";

		/** Name of the value the activated row when no other name is given. */
		String DEFAULT_ACTIVATE_AS = "row";


		/** Configuration name for {@link #getTypes()}. */
		String TYPES = "types";

		/** Configuration name for {@link #getTypesExpr()}. */
		String TYPES_EXPR = "types-expr";

		/** Configuration name for {@link #getColumns()}. */
		String COLUMNS = "columns";

		/** Configuration name for {@link #getFixedColumns()}. */
		String FIXED_COLUMNS = "fixed-columns";

		/** Configuration name for {@link #getEditInPlace()}. */
		String EDIT_IN_PLACE = "edit-in-place";

		/** Configuration name for {@link #getRowEdit()}. */
		String ROW_EDIT = "row-edit";

		/** Configuration name for {@link #getOnRemove()}. */
		String ON_REMOVE = "on-remove";

		/** Configuration name for {@link #getRowEditable()}. */
		String ROW_EDITABLE = "row-editable";

		/** Configuration name for {@link #getSelectable()}. */
		String SELECTABLE = "selectable";

		/** Configuration name for {@link #getSelection()}. */
		String SELECTION = "selection";

		/** Configuration name for {@link #getSelectionMode()}. */
		String SELECTION_MODE = "selection-mode";

		/** Configuration name for {@link #getOnActivate()}. */
		String ON_ACTIVATE = "on-activate";

		/** Configuration name for {@link #getActivationButton()}. */
		String ACTIVATION_BUTTON = "activation-button";

		/** Configuration name for {@link #getRowCommands()}. */
		String ROW_COMMANDS = "row-commands";

		/** Configuration name for {@link #getFilterBar()}. */
		String FILTER_BAR = "filter-bar";

		/** Configuration name for {@link #getPresets()}. */
		String PRESETS = "presets";

		/** Configuration name for {@link #getActivePreset()}. */
		String ACTIVE_PRESET = "active-preset";

		/** Configuration name for {@link #getSearchTerm()}. */
		String SEARCH_TERM = "search-term";

		/** Configuration name for {@link #getDisplayedRows()}. */
		String DISPLAYED_ROWS = "displayed-rows";

		/** Configuration name for {@link #getDrag()}. */
		String DRAG = "drag";

		/** Configuration name for {@link #getExport()}. */
		String EXPORT = "export";

		/**
		 * Optional qualified TL type name(s) of the row objects, used to resolve column
		 * labels from the model attributes. When unset, the type is derived from the first
		 * row.
		 *
		 * <p>
		 * The first type is the row type: the columns are resolved against it, and a table
		 * declaring no columns shows its main properties. The attributes of all types that no
		 * displayed column covers are offered in the column selection, unless
		 * {@link #getOfferColumns()} switches the offer off; without types, nothing is offered. The
		 * types are part of the table's identity, under which its personalization is stored.
		 * </p>
		 *
		 * <p>
		 * Where the rows can be of more than one concrete type - the types listed here and their
		 * specializations taken together -, the column selection offers the type of the row as well.
		 * A column of the attribute <code>tType</code> shows it from the start.
		 * </p>
		 *
		 * <p>
		 * Where the types are only known at runtime, {@link #getTypesExpr()} computes them
		 * instead; a table declares at most one of the two.
		 * </p>
		 */
		@Name(TYPES)
		@Format(TLModelPartRef.CommaSeparatedTLModelPartRefs.class)
		List<TLModelPartRef> getTypes();

		/**
		 * TL-Script expression computing the {@link #getTypes() types} of the row objects from the
		 * {@link #getInputs() inputs}: a model type, a collection of model types, or nothing.
		 *
		 * <p>
		 * The computed types mean exactly what the same types configured in {@link #getTypes()}
		 * mean: the first is the row type, the attributes of all of them are offered in the column
		 * selection, as is the type of the row where it can be one of several, and the table's
		 * identity, under which its personalization is stored, is built from their names - with a
		 * {@link #getPersonalizationKey() personalization key}, too - so the column choices of the
		 * user are kept per type. A result of nothing means no types, as an unset
		 * {@link #getTypes()} does.
		 * </p>
		 *
		 * <p>
		 * The expression sees the values of the inputs as variables named after their channels, or
		 * by their {@code as} names, e.g. {@code inputs="selectedType as type"} with
		 * {@code types-expr="$type"}. It is evaluated once, when the table is built: a change of an
		 * input changes the rows, but not the types of a table built before. To follow a changing
		 * type, place the table in a {@code <switch rebuild="true">} over the input, which builds
		 * it again for every value.
		 * </p>
		 *
		 * <p>
		 * A table declares at most one of {@link #getTypes()} and this expression.
		 * </p>
		 */
		@Name(TYPES_EXPR)
		PolymorphicConfiguration<? extends InputFunction> getTypesExpr();

		/**
		 * The columns to display, in display order.
		 *
		 * <p>
		 * Unset, the table shows the main properties of its row type, and all of its non-hidden
		 * attributes when the type names none.
		 * </p>
		 */
		@Name(COLUMNS)
		@TreeProperty
		ColumnsConfig getColumns();

		/**
		 * How many of the leading columns stay in place while the table is scrolled horizontally.
		 *
		 * <p>
		 * With a table wider than its viewport, the columns beyond these disappear behind them. The
		 * user can move the boundary (by dragging it, or through the column header's context menu);
		 * the value configured here is what a table starts with, until a personalization of its own
		 * exists. Zero (default) keeps no column in place.
		 * </p>
		 */
		@Name(FIXED_COLUMNS)
		int getFixedColumns();

		/**
		 * Whether the cells of the columns declaring an <code>update</code> are edited right in the
		 * displayed table, without a form.
		 *
		 * <p>
		 * A cell of such a column shows the control its value is entered with in every row its
		 * <code>can-update</code> offers the edit on. An entered value is written by the
		 * <code>update</code> script in a transaction of its own - a typed one when the user presses
		 * Enter or leaves the field, any other at once -, and the cells of the table are
		 * updated, so that values following the written one are shown. This suits a matrix of
		 * settings - a checkbox per row and column - whose every click is a change of its own. A
		 * column over an attribute is not edited in place: an object is edited in a form, where
		 * the edits are saved together.
		 * </p>
		 *
		 * <p>
		 * While a value is written, the object of its row is locked through the
		 * {@link #getLockHandler() lock handler}. When someone else holds the lock, e.g. a form
		 * editing the object, nothing is written, the cell shows the stored value again, and the
		 * user is told who holds the lock.
		 * </p>
		 */
		@Name(EDIT_IN_PLACE)
		boolean getEditInPlace();

		/**
		 * Which rows are editable.
		 *
		 * <p>
		 * Within a form, the rows are editable while the form is in edit mode: cell edits buffer on
		 * row overlays and are committed together with the form's save, and the form locks as its
		 * {@link #getLockHandler() lock handler} says. Without a form, the table edits its rows
		 * itself, each row as an edit of its own: the object of a row is locked through the
		 * {@link #getLockHandler() lock handler} of the table with the first input in the row, and
		 * the row is saved in a transaction of its own when it is left or Enter is pressed, see
		 * {@link com.top_logic.layout.view.form.RowByRowEdit}. By default the table is read-only.
		 * </p>
		 *
		 * <p>
		 * The rows of a {@link TreeTableElement tree table} join the edit of the form when they are
		 * displayed: opening a row in edit mode makes its children editable.
		 * </p>
		 */
		@Name(ROW_EDIT)
		RowEditPolicy getRowEdit();

		/**
		 * The message to annotate to the change when an edited row is stored.
		 *
		 * <p>
		 * If not set, the message names the stored row.
		 * </p>
		 *
		 * <p>
		 * A message may contain the placeholder '{0}' that is replaced with the label of the stored
		 * row.
		 * </p>
		 *
		 * <p>
		 * The message applies to the values of a changed or new row the table saves on its own, and
		 * to a value entered in a cell that is edited in place. The rows edited in a form are stored
		 * together with the form under the message of the form.
		 * </p>
		 */
		@Override
		ResKey1 getCommitMessage();

		/**
		 * What removing a row means when the form is saved.
		 *
		 * <p>
		 * When unset, the table offers no row removal. Applies to a table with
		 * {@link #getRowEdit() row-edit} only. A {@link TreeTableElement tree table} removes its
		 * rows by deleting them ({@link RowSetBinding.RemoveMode#DELETE}).
		 * </p>
		 */
		@Name(ON_REMOVE)
		RowSetBinding.RemoveMode getOnRemove();

		/**
		 * Whether a row can be edited at all: an expression over the row yielding whether its cells
		 * offer the edit.
		 *
		 * <p>
		 * The expression sees the row object as the variable {@value RowAsConfig#DEFAULT_ROW_AS},
		 * or by the name the table gives it with {@value RowAsConfig#ROW_AS}, and the values of the
		 * table's inputs. A row the expression refuses shows all of its cells read-only, whatever
		 * the {@link #getRowEdit() row-edit} policy, the <code>can-update</code> of a column or the
		 * {@link #getEditInPlace() edit in place} would offer, and it cannot be removed: it has no
		 * delete button, and the removal of the selected rows is disabled while it is selected.
		 * Rows can still be added below it.
		 * </p>
		 *
		 * <p>
		 * The condition only restricts: a cell of an accepted row is edited as its column offers.
		 * Unset (the default), every row is edited as the columns offer.
		 * </p>
		 *
		 * <p>
		 * Example editing the milestones of a tree table only, not the scopes grouping them:
		 * </p>
		 *
		 * <pre>
		 * &lt;row-editable&gt;$row.instanceOf(`my:Milestone`)&lt;/row-editable&gt;
		 * </pre>
		 */
		@Name(ROW_EDITABLE)
		@Nullable
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		PolymorphicConfiguration<? extends ItemFunction> getRowEditable();

		/**
		 * Optional {@link ViewChannel} to write the selected row object(s) to.
		 *
		 * <p>
		 * A table editing its rows (see {@link #getRowEdit()}) writes the stored objects of the
		 * selected rows, also while they hold unsaved changes. A new row is not on the channel
		 * until it is saved.
		 * </p>
		 *
		 * <p>
		 * An object another writer puts there is taken off the channel again, if its row is not
		 * {@link #getSelectable() selectable}. An object the table has no row for stays there.
		 * </p>
		 */
		@Name(SELECTION)
		@Format(ChannelRefFormat.class)
		ChannelRef getSelection();

		/**
		 * Whether a row can be selected: an expression over the row.
		 *
		 * <p>
		 * The expression sees the row object as the variable {@value RowAsConfig#DEFAULT_ROW_AS},
		 * or by the name the table gives it with {@value RowAsConfig#ROW_AS}, and the values of the
		 * table's inputs. A row for which it does not yield <code>true</code> is locked, whether the
		 * user {@link #getSelectionMode() selects} one row or several: it has no checkbox, it is
		 * selected neither by the mouse nor by the keyboard, and selecting all rows, a range or the
		 * rows below another one skips it, while the selectable rows below it are reached.
		 * </p>
		 *
		 * <p>
		 * A locked row cannot be activated either: a double-click and {@code Enter} do nothing, and
		 * its row shows no button of the {@link #getOnActivate() activation command}. The
		 * {@link #getRowCommands() row commands} stay available, since they leave the selection as it
		 * is and have executability rules of their own.
		 * </p>
		 *
		 * <p>
		 * A selected row that becomes locked when the data or an input changes leaves the selection
		 * and the {@link #getSelection() selection channel}, and so does the object of a locked row
		 * another writer puts on that channel. A new row of a table {@link #getRowEdit() editing its
		 * rows} can be selected until it is saved, whatever the expression yields; so can a row with
		 * unsaved changes, where only the selected row is edited or the table saves each row on its
		 * own.
		 * </p>
		 *
		 * <p>
		 * Unset (the default), every row can be selected.
		 * </p>
		 *
		 * <p>
		 * Example selecting tickets that are not closed yet only:
		 * </p>
		 *
		 * <pre>
		 * &lt;selectable&gt;$row.get(`demo.tickets:Ticket#status`) != `demo.tickets:TicketStatus#closed`&lt;/selectable&gt;
		 * </pre>
		 */
		@Name(SELECTABLE)
		@Nullable
		@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
		PolymorphicConfiguration<? extends ItemFunction> getSelectable();

		/**
		 * Whether the user may select one row at a time, or any number of them.
		 *
		 * <p>
		 * {@link SelectionMode#SINGLE} (the default) replaces the selection with every click, and
		 * a click on the selected row with {@code Ctrl} gives it up again.
		 * </p>
		 *
		 * <p>
		 * {@link SelectionMode#MULTI} puts a checkbox in front of every row and one in the header
		 * selecting and deselecting all of them; a click with {@code Ctrl} adds a row to the
		 * selection or takes it out again, a click with {@code Shift} selects the range from the
		 * row selected last, and {@code Ctrl+A} selects every row.
		 * </p>
		 *
		 * <p>
		 * The {@link #getSelection() selection channel} holds the selected row object while exactly
		 * one row is selected, the set of the selected row objects while there are several, and
		 * nothing while there is none - so a display bound to the channel works with either mode,
		 * and only one that is to show several rows at once has to expect a set.
		 * </p>
		 */
		@Name(SELECTION_MODE)
		@ComplexDefault(SelectionMode.SingleDefault.class)
		SelectionMode getSelectionMode();

		/**
		 * The command a row activation runs - a double-click on the row, or {@code Enter} while the
		 * row carries the keyboard cursor.
		 *
		 * <p>
		 * The activated row becomes the table's selection first, then the command runs with that row
		 * as its main argument, named by {@link #getOnActivateAs() activate-as}. The command's own
		 * executability rules decide over the row: activating a row the rules hide or disable the
		 * command for only selects it, without a message. Without a command, activating a row only
		 * selects it. A row that is not {@link #getSelectable() selectable} cannot be activated.
		 * </p>
		 *
		 * <p>
		 * Configured as {@code <on-activate class="..." .../>} inside the table element.
		 * </p>
		 */
		@Name(ON_ACTIVATE)
		@Nullable
		@Options(fun = AllInAppImplementations.class)
		@TreeProperty
		PolymorphicConfiguration<? extends ViewCommand> getOnActivate();

		/**
		 * The name of the argument holding the activated row, the main argument of the
		 * {@link #getOnActivate() command}.
		 *
		 * <p>
		 * The command sees it in addition to its own inputs; its scripts refer to it by this name.
		 * </p>
		 */
		@Name(ACTIVATE_AS)
		@StringDefault(DEFAULT_ACTIVATE_AS)
		String getOnActivateAs();

		/**
		 * The {@link #getOnActivate() command} and the {@link #getRowCommands() row commands} run
		 * with their row as argument named by {@link #getOnActivateAs()}.
		 */
		@Override
		default ActionScope actionScope(ConfigurationItem part, ActionScope outer) {
			if (part != null && (part == getOnActivate()
				|| getRowCommands().stream().anyMatch(command -> command == part))) {
				return ActionScope.single(getOnActivateAs());
			}
			return outer;
		}

		/**
		 * Whether every row shows a button running the {@link #getOnActivate() activation command}
		 * for it.
		 *
		 * <p>
		 * The button sits in a column of its own at the right edge of the table, which stays there
		 * while the table is scrolled. It offers the row activation where the gestures running it -
		 * a double-click, {@code Enter} on the cursor row - are neither visible nor available: a
		 * touch device has neither. Pressing it activates its row as the gestures do: the row
		 * becomes the selection, then the command runs. Each button follows the command's
		 * executability for its own row, so a row the rules reject shows a disabled button and a
		 * row they hide shows none. Neither does a row that is not {@link #getSelectable()
		 * selectable}.
		 * </p>
		 *
		 * <p>
		 * Switch it off for a table whose rows are opened another way - a link in a cell, a command
		 * of the surrounding toolbar. A table without an activation command shows no button in any
		 * case.
		 * </p>
		 */
		@Name(ACTIVATION_BUTTON)
		@BooleanDefault(true)
		boolean getActivationButton();

		/**
		 * Commands offered on every row, each as a button in a column of its own at the right edge
		 * of the table.
		 *
		 * <p>
		 * Each is an ordinary command, configured like the {@link #getOnActivate() activation
		 * command} - a rename behind an {@code <open-dialog>}, a delete behind a {@code <confirm>}.
		 * It runs with the row of the pressed button as its main argument, named by
		 * {@link #getOnActivateAs() activate-as}; the values of its own inputs are available beside
		 * it. Pressing the button leaves the selection of the table as it is.
		 * </p>
		 *
		 * <p>
		 * The command's executability rules decide for each row: a row the rules reject shows a
		 * disabled button with the reason as tooltip, a row they hide shows an empty cell. The
		 * button shows the command's image, or a neutral one for a command without image, and the
		 * command's label as tooltip.
		 * </p>
		 *
		 * <p>
		 * The columns stand in the order of the configuration, before the button of the
		 * {@link #getActivationButton() activation command}, which is always the last column. They
		 * are not part of an export of the table.
		 * </p>
		 */
		@Name(ROW_COMMANDS)
		@EntryTag("command")
		@TreeProperty
		List<PolymorphicConfiguration<? extends ViewCommand>> getRowCommands();

		/**
		 * Whether the table shows its filter bar: the named filters it offers as chips, a search
		 * field examining the displayed columns, and the option to save the current filter under a
		 * name of the user's own.
		 *
		 * <p>
		 * A table that declares {@link #getPresets() presets} shows the bar in any case - that is
		 * where the presets are offered.
		 * </p>
		 */
		@Name(FILTER_BAR)
		boolean getFilterBar();

		/**
		 * Filter criteria this table offers under a name, displayed as chips in the filter bar.
		 *
		 * <p>
		 * A preset is applied - and dropped again - in one click, and the bar marks the preset whose
		 * criteria the table currently filters by. The user's own saved filters are offered next to
		 * them; they are kept under the table's personalization key, so a table offering presets
		 * should configure {@code personalization-key} as well.
		 * </p>
		 */
		@Name(PRESETS)
		PresetsConfig getPresets();

		/**
		 * Optional {@link ViewChannel} holding the name of the named filter this table is filtered
		 * by, and nothing while it matches none of them.
		 *
		 * <p>
		 * It carries the name of a {@link PresetConfig preset} as well as the generated name of a
		 * filter the user saved, and it works in both directions: a name written to it filters the
		 * table by that filter, and a name nothing carries - a link that has outlived the preset it
		 * names - leaves the table unfiltered and is corrected to what the table shows.
		 * </p>
		 *
		 * <p>
		 * A preset says which rows are selected, not what is searched for, so the name stays on the
		 * channel while the user searches within the preset.
		 * </p>
		 *
		 * <p>
		 * Bound to a query parameter, this is what makes a filtered table linkable, together with
		 * the searched text.
		 * </p>
		 */
		@Name(ACTIVE_PRESET)
		@Format(ChannelRefFormat.class)
		@Nullable
		ChannelRef getActivePreset();

		/**
		 * Optional {@link ViewChannel} holding the text this table searches its displayed columns
		 * for, and nothing while it searches for none.
		 *
		 * <p>
		 * It works in both directions: what the user types into the search field of the filter bar
		 * reaches the channel, and a text written to the channel is searched for - so a table
		 * without a bar of its own can be searched from an input elsewhere.
		 * </p>
		 *
		 * <p>
		 * The search narrows the rows within whatever the table is filtered by, so a preset the
		 * table matches goes on being the {@link #getActivePreset() active preset} while the text is
		 * searched for. Bound to query parameters, the two together are one address: the preset and
		 * the text the user sees the table under. A filter the user saved while searching is the
		 * exception - it carries the text it was saved with, and matches only while exactly that
		 * text is searched for.
		 * </p>
		 */
		@Name(SEARCH_TERM)
		@Format(ChannelRefFormat.class)
		@Nullable
		ChannelRef getSearchTerm();

		/**
		 * Optional {@link ViewChannel} receiving the row objects this table displays, in the order
		 * it displays them.
		 *
		 * <p>
		 * The channel holds a list of exactly the rows the user sees: the ones the column filters,
		 * the search and the active preset let pass, in the current sort order. Of a tree or a
		 * grouped table it holds the rows below an expanded node or group and none below a
		 * collapsed one; a group header is no row object and is left out. The list follows every
		 * change of the table - filtering, searching, sorting, expanding, collapsing and a refresh
		 * of the rows - and is written only when the displayed objects or their order changed.
		 * </p>
		 *
		 * <p>
		 * While the table edits its rows, the list holds their stored objects, as the
		 * {@link #getSelection() selection} does. A row being added is left out until it is saved.
		 * </p>
		 *
		 * <p>
		 * A command reads it to act on what the user sees, for example on the
		 * {@link #getSelection() selection} in display order. The table never reads it. The rows
		 * of an export are different: it includes the members of collapsed nodes and groups.
		 * </p>
		 */
		@Name(DISPLAYED_ROWS)
		@Format(ChannelRefFormat.class)
		@Nullable
		ChannelRef getDisplayedRows();

		/**
		 * Makes the rows of this table draggable, so they can be dropped on a display that accepts
		 * the drag's kind.
		 *
		 * <p>
		 * Dragging a selected row drags the whole selection, an unselected row drags itself. Unset
		 * (default) leaves the rows undraggable.
		 * </p>
		 */
		@Name(DRAG)
		TableDragConfig getDrag();

		/**
		 * The export of this table to Excel, offered as a command in the toolbar of the element the
		 * table is displayed in, as the first command of its group.
		 *
		 * <p>
		 * The export holds what the user sees: the displayed columns in their order and the
		 * displayed rows - filtered, searched, sorted and grouped as the table is. A column is left
		 * out by {@code export="false"} on its declaration, and its cells are written by the
		 * declaration's {@code export-renderer}. Unset (default), the table offers no export.
		 * </p>
		 *
		 * <p>
		 * The groups of a grouped table and the levels of a {@link TreeTableElement tree table} are
		 * written as an outline of the sheet. A tree table whose rows can all be expanded
		 * ({@link TreeStructureConfig#getCanExpandAll()}, the default) exports its whole tree, the
		 * rows below a closed row collapsed in the outline. A tree that cannot be expanded
		 * completely exports only the rows it displays.
		 * </p>
		 */
		@Name(EXPORT)
		TableExportCommand.Config getExport();
	}

	/**
	 * Container for the list of {@link PresetConfig}s of a table.
	 */
	public interface PresetsConfig extends ConfigPart {

		/** Configuration name for {@link #getInitial()}. */
		String INITIAL = "initial";

		/**
		 * The named filters the table offers, in the order they are displayed in.
		 */
		@DefaultContainer
		@Key(PresetConfig.NAME)
		List<PresetConfig> getPresets();

		/**
		 * The {@link PresetConfig#getName() name} of the preset the table is filtered by until the
		 * user decides about its filtering themselves.
		 *
		 * <p>
		 * This is what a user sees who opens the table for the first time - the open items, their
		 * own rows - instead of everything the table holds. It is part of the table's initial state,
		 * like its sort order and its grouping, so it takes effect only as long as no
		 * personalization of this table exists: a user who applied other criteria keeps them, and
		 * one who cleared the filter keeps the table unfiltered.
		 * </p>
		 *
		 * <p>
		 * Unset (default), the table starts out unfiltered. A name none of the declared presets
		 * carries is a configuration error.
		 * </p>
		 */
		@Name(INITIAL)
		@Nullable
		String getInitial();
	}

	/**
	 * A filter criterion a table offers under a name.
	 */
	@TagName("preset")
	public interface PresetConfig extends ConfigPart {

		/** Configuration name for {@link #getName()}. */
		String NAME = "name";

		/** Configuration name for {@link #getLabel()}. */
		String LABEL = "label";

		/** Configuration name for {@link #getCriteria()}. */
		String CRITERIA = "criteria";

		/** Configuration name for {@link #getCount()}. */
		String COUNT = "count";

		/** Configuration name for {@link #getCssClass()}. */
		String CSS_CLASS = "css-class";

		/**
		 * Technical name identifying this preset among the table's named filters.
		 *
		 * <p>
		 * It is what the user's choice of preset is remembered under, so it must not be changed
		 * once the table is in use.
		 * </p>
		 */
		@Name(NAME)
		@Mandatory
		String getName();

		/**
		 * The name displayed on this preset's chip. Without it, the technical
		 * {@link #getName() name} is displayed.
		 */
		@Name(LABEL)
		ResKey getLabel();

		/**
		 * What this preset filters by: one criterion per column.
		 *
		 * <p>
		 * A column not mentioned here is not filtered by this preset.
		 * </p>
		 */
		@Name(CRITERIA)
		@DefaultContainer
		List<CriterionConfig> getCriteria();

		/**
		 * Whether this preset's chip shows the number of rows the preset selects after its label.
		 *
		 * <p>
		 * The number counts the rows matching this preset's criteria alone - exactly the rows a
		 * click on the chip shows. The column filters and the search the user currently applies to
		 * the table do not change it, so every chip tells what it would show, whichever is active.
		 * The number follows the rows of the table: it is computed again whenever they change, e.g.
		 * after a commit touching objects of the table's observed types, without the page being
		 * reloaded.
		 * </p>
		 *
		 * <p>
		 * A table whose rows cannot be counted without loading them all shows no number, even
		 * if this is set.
		 * </p>
		 */
		@Name(COUNT)
		@Label("Show row count")
		boolean getCount();

		/**
		 * A CSS class put on this preset's chip, whether the preset is active or not.
		 *
		 * <p>
		 * It lets an application mark a preset of particular meaning - one selecting the items
		 * waiting for someone, the overdue ones - with a style of its own. Without it, the chip looks
		 * like every other preset's.
		 * </p>
		 */
		@Name(CSS_CLASS)
		@Nullable
		String getCssClass();
	}

	/**
	 * What a {@link PresetConfig} selects in one column.
	 *
	 * <p>
	 * A criterion says what it selects in one of two ways: as a value the column's own filter
	 * translates, or in the form of that filter itself. Exactly one of the two is declared.
	 * </p>
	 */
	@TagName("criterion")
	public interface CriterionConfig extends ConfigPart {

		/** Configuration name for {@link #getColumn()}. */
		String COLUMN = "column";

		/** Configuration name for {@link #getExpr()}. */
		String EXPR = "expr";

		/** Configuration name for {@link #getInverted()}. */
		String INVERTED = "inverted";

		/** Configuration name for {@link #getStates()}. */
		String STATES = "states";

		/**
		 * The attribute of the column this criterion filters.
		 *
		 * <p>
		 * The table must have a column for that attribute, and that column must be filterable.
		 * </p>
		 */
		@Name(COLUMN)
		@Mandatory
		String getColumn();

		/**
		 * TL-Script expression computing the value the column is filtered by.
		 *
		 * <p>
		 * It is evaluated when the table is built and whenever one of its
		 * {@link Config#getInputs() inputs} changes, and it sees the values of the inputs as
		 * variables named after their channels, or by their {@code as} names - so an expression like
		 * {@code currentUser()} yields a preset that means something different to every user, and
		 * one over an input yields a preset that follows what is displayed elsewhere. Which value the expression may yield depends on the filter of the column: a
		 * text filter accepts any single value and matches its text, a selection filter accepts one
		 * of the values to select or a list of them, a boolean filter accepts {@code true} or
		 * {@code false}, and a range filter accepts a single value to match exactly or a list of two
		 * values as the inclusive bounds of a range. A value the column's filter cannot express is
		 * reported as a configuration error, and the preset is then not offered.
		 * </p>
		 *
		 * <p>
		 * Alternatively the criterion is written in the form of the column's filter, see
		 * {@link #getStates()}; a criterion declares one of the two, not both.
		 * </p>
		 */
		@Name(EXPR)
		PolymorphicConfiguration<? extends InputFunction> getExpr();

		/**
		 * The criterion written in the form of the column's filter, as an alternative to the value
		 * of {@link #getExpr()}: a text pattern with its matching options, a comparison, a
		 * selection, or the accepted truth values.
		 *
		 * <p>
		 * This is the form for everything a single value cannot say - a case-sensitive pattern, a
		 * one-sided comparison, several accepted truth values at once. At most one criterion form is
		 * declared, and a criterion declaring none is a configuration error, just as one declaring
		 * both a form and a value is.
		 * </p>
		 */
		@Name(STATES)
		@Label("Criterion form")
		@DefaultContainer
		List<FilterStateConfig> getStates();

		/**
		 * Whether the column accepts exactly the rows this criterion does <em>not</em> select.
		 *
		 * <p>
		 * Only a filter that offers the user to invert it can be inverted here, too; inverting one
		 * that does not is a configuration error.
		 * </p>
		 */
		@Name(INVERTED)
		boolean getInverted();
	}

	/**
	 * Prefix distinguishing a {@link TableId} built from a configured
	 * {@link com.top_logic.layout.view.UIElement.Config#getPersonalizationKey() personalization
	 * key}.
	 */
	private static final String KEY_PREFIX = "key:";

	/**
	 * Name of the {@link ReactControl#putDiagnostic(String, Object) diagnostic} reporting the rows
	 * the current user's read rights removed from the table.
	 *
	 * <p>
	 * Its value is a map of {@link #HIDDEN_COUNT} and {@link #HIDDEN_BY_TYPE}; a table from which
	 * nothing was removed carries no such entry.
	 * </p>
	 *
	 * @see #applyRowDiagnostics(ReactControl, SecurityFilterReport)
	 */
	public static final String DIAGNOSTIC_HIDDEN_BY_ACCESS = "hiddenByAccess";

	/**
	 * Entry of {@link #DIAGNOSTIC_HIDDEN_BY_ACCESS} holding the number of removed rows.
	 */
	public static final String HIDDEN_COUNT = "count";

	/**
	 * Entry of {@link #DIAGNOSTIC_HIDDEN_BY_ACCESS} holding the number of removed rows per type,
	 * keyed by the qualified name of the type.
	 */
	public static final String HIDDEN_BY_TYPE = "byType";

	/** The configuration of this element. */
	protected final C _config;

	/** The declared {@link Config#getColumns() columns}, in display order. */
	protected final List<ColumnDeclaration> _declarations;

	/**
	 * The names of the declared columns, in declaration order.
	 *
	 * <p>
	 * Known without rows, so that the table has an identity and knows which further columns to
	 * offer before it is displayed for the first time.
	 * </p>
	 */
	private final List<String> _declaredNames;

	/** The compiled {@link Config#getPresets() presets}, in the order they are offered. */
	private final List<CompiledPreset> _presets;

	/** @see #initialFilter() */
	private final String _initialFilter;

	/**
	 * Where a preset that cannot be applied to this table's columns is reported.
	 *
	 * @implNote The criterion values are evaluated per session (see {@link CriterionConfig#getExpr()}),
	 *           so whether a preset can be applied is only known when a session builds the table,
	 *           after the configuration has been instantiated.
	 */
	protected final Log _log;

	/** The instantiated {@link Config#getOnActivate()} command, {@code null} without one. */
	private final ViewCommand _onActivate;

	/** The configuration {@link #_onActivate} was instantiated from, {@code null} without one. */
	private final ViewCommand.Config _onActivateConfig;

	/** The instantiated {@link Config#getRowCommands() row commands}, in configuration order. */
	private final List<ViewCommand> _rowCommands = new ArrayList<>();

	/** The configurations of the {@link #_rowCommands}, in the same order. */
	private final List<ViewCommand.Config> _rowCommandConfigs = new ArrayList<>();

	/** The instantiated {@link Config#getExport()} command, {@code null} for a table not exported. */
	private final TableExportCommand _export;

	/** The compiled {@link Config#getTypesExpr()}, {@code null} for a table with fixed types. */
	private final InputFunction _typesExpr;

	/** The names of the {@link Config#getInputs() inputs}, which name the values the functions of the table see. */
	private final List<String> _inputNames;

	/** The compiled {@link Config#getRowEditable() row condition of the edit}. */
	private final RowFunction<Boolean> _rowEditable;

	/** The compiled {@link Config#getSelectable() row condition of the selection}. */
	private final RowFunction<Boolean> _selectable;

	/**
	 * A {@link PresetConfig} with its criterion expressions compiled.
	 *
	 * @param id
	 *        The {@link PresetConfig#getName() name} identifying the preset.
	 * @param label
	 *        The name to display.
	 * @param criteria
	 *        The compiled criteria, in declaration order.
	 * @param cssClass
	 *        The {@link PresetConfig#getCssClass() CSS class} of the preset's chip, or {@code null}.
	 * @param counted
	 *        Whether the preset's chip shows the {@link PresetConfig#getCount() number of rows} it
	 *        selects.
	 */
	private record CompiledPreset(String id, ResKey label, List<CompiledCriterion> criteria, String cssClass,
			boolean counted) {
		// Pure data carrier.
	}

	/**
	 * A {@link CriterionConfig} with its expressions compiled.
	 *
	 * @param column
	 *        The attribute of the column to filter.
	 * @param value
	 *        Computes the value the column is filtered by, or {@code null} if the criterion is
	 *        declared as a {@link #state()}.
	 * @param state
	 *        Computes the criterion in the form of the column's filter, or {@code null} if the
	 *        criterion is declared as a {@link #value()}.
	 * @param inverted
	 *        Whether the column accepts exactly the rows the criterion does not select.
	 */
	private record CompiledCriterion(String column, InputFunction value, FilterStateTemplate state,
			boolean inverted) {

		/**
		 * The criterion selected by the given input values.
		 */
		DeclaredFilters.Criterion evaluate(InputValues inputs) {
			if (state != null) {
				return new DeclaredFilters.Criterion.State(column, state.evaluate(inputs), inverted);
			}
			return new DeclaredFilters.Criterion.Value(column, value.compute(inputs), inverted);
		}
	}

	/**
	 * Creates an {@link AbstractTableElement} from configuration.
	 */
	protected AbstractTableElement(InstantiationContext context, C config) {
		_config = config;
		_log = context;

		// Each displayed table edited in place creates its own handler.
		LockHandlerOptions.checkLockHandler(context, config);

		_declarations = ColumnDeclarations.instantiate(context, config.getColumns());
		_declaredNames = ColumnDeclarations.declaredNames(_declarations);

		_presets = compilePresets(context, config.getPresets());
		_initialFilter = initialFilter(context, config.getPresets());

		PolymorphicConfiguration<? extends ViewCommand> onActivate = config.getOnActivate();
		_onActivateConfig = onActivate instanceof ViewCommand.Config activateConfig ? activateConfig : null;
		_onActivate = ViewCommands.instantiate(context, onActivate, config.getOnActivateAs());
		for (PolymorphicConfiguration<? extends ViewCommand> rowCommand : config.getRowCommands()) {
			ViewCommand command = ViewCommands.instantiate(context, rowCommand, config.getOnActivateAs());
			if (command != null && rowCommand instanceof ViewCommand.Config commandConfig) {
				_rowCommands.add(command);
				_rowCommandConfigs.add(commandConfig);
			}
		}

		TableExportCommand.Config export = config.getExport();
		_export = export == null ? null : TableExportCommand.forTable(context, export);

		_rowEditable = RowFunction.compile(context, config, Config.ROW_EDITABLE, SearchExpression::isTrue);
		_selectable = RowFunction.compile(context, config, Config.SELECTABLE, SearchExpression::isTrue);

		_inputNames = InputRef.names(config.getInputs());
		_typesExpr = context.getInstance(config.getTypesExpr());
		if (_typesExpr != null && !config.getTypes().isEmpty()) {
			context.error("A <" + tagName() + "> states its types either as fixed types ('" + Config.TYPES
				+ "') or by an expression ('" + Config.TYPES_EXPR + "'), not both.");
		}
	}

	/**
	 * Instantiates the action chains of the given drops, so that applying one only has to run them.
	 *
	 * @param signature
	 *        The {@link DropSignature} the element applies a drop of the given configuration with.
	 */
	protected static <D extends DropConfig> List<DeclaredDrop> compileDrops(InstantiationContext context,
			List<D> dropConfigs, Function<? super D, DropSignature> signature) {
		if (dropConfigs.isEmpty()) {
			return List.of();
		}
		List<DeclaredDrop> result = new ArrayList<>(dropConfigs.size());
		for (D dropConfig : dropConfigs) {
			result.add(DeclaredDrop.compile(context, dropConfig, signature.apply(dropConfig)));
		}
		return result;
	}

	/**
	 * Reports the options a table with {@link Config#getRowEdit() row-edit} cannot have.
	 *
	 * <p>
	 * A row-editing table buffers its edits in the form, so its cells are not edited in place,
	 * which writes at once. It is a control of its own, which carries no drag-and-drop seam, so a
	 * {@link Config#getDrag() drag} or a drop declared there would apply to nothing.
	 * </p>
	 *
	 * @param drops
	 *        The compiled drops of the table.
	 */
	protected final void checkRowEdit(InstantiationContext context, List<DeclaredDrop> drops) {
		if (_config.getRowEdit() == RowEditPolicy.NONE) {
			return;
		}
		if (_config.getDrag() != null || !drops.isEmpty()) {
			context.error("A <" + tagName() + "> with '" + Config.ROW_EDIT + "' offers neither <" + Config.DRAG
				+ "> nor <" + DropConfig.TAG_NAME + ">.");
		}
		if (_config.getEditInPlace()) {
			context.error("A <" + tagName() + "> with '" + Config.ROW_EDIT + "' is not edited in place ('"
				+ Config.EDIT_IN_PLACE + "').");
		}
	}

	/**
	 * The form a table with {@link Config#getRowEdit() row-edit} is edited in.
	 *
	 * @return The enclosing form - a {@link FormControl}, or a {@link ViewOnlyFormModel} displaying
	 *         the rows without editing them -, {@code null} for a table that is not nested in a form
	 *         and edits its rows itself.
	 * @throws IllegalStateException
	 *         If the table is nested in something editing that is no form.
	 */
	protected final FormModel rowEditForm(ViewContext context) {
		FormModel formModel = context.getFormModel();
		if (formModel == null) {
			return null;
		}
		if (!(formModel instanceof FormControl) && !(formModel instanceof ViewOnlyFormModel)) {
			throw new IllegalStateException(
				"A <" + tagName() + "> with '" + Config.ROW_EDIT + "' is edited in a <form> or on its own.");
		}
		return formModel;
	}

	/**
	 * Creates the control of a table with {@link Config#getRowEdit() row-edit}, configured with all
	 * that this element declares for every table: the columns of the given types, the
	 * personalization, the filters and presets, the filter, search and displayed-rows channels, the
	 * selection, the activation and the row class.
	 *
	 * <p>
	 * The caller adds how the rows are arranged and what is particular to its table, and
	 * {@link RowSetTableControl#init() initializes} the control.
	 * </p>
	 *
	 * @param formModel
	 *        The form the rows are edited in, see {@link #rowEditForm(ViewContext)}; {@code null} for
	 *        a table editing its rows itself.
	 * @param binding
	 *        The semantics of the row set.
	 * @param types
	 *        The {@link #types(Object[]) types} of the rows for this build of the table.
	 * @param rowTypes
	 *        The model types of the rows, see {@link #resolveRowTypes(RowTypes, Collection)}.
	 * @param inputChannels
	 *        The input channels of the table.
	 * @param rowCssClass
	 *        The CSS class of a row computed from its object, {@code null} for none.
	 * @param rowColor
	 *        The color role of a row computed from its object, {@code null} for none.
	 * @param grouping
	 *        The grouping the table starts with.
	 */
	protected final RowSetTableControl createRowEditControl(ViewContext context, FormModel formModel,
			RowSetBinding binding, RowTypes types, List<TLStructuredType> rowTypes, List<ViewChannel> inputChannels,
			Function<? super TLObject, String> rowCssClass, Function<? super TLObject, ValueColor> rowColor,
			GroupSpec grouping) {
		TLStructuredType rowType = rowTypes.isEmpty() ? null : rowTypes.get(0);
		ChannelRef selectionRef = _config.getSelection();
		ViewChannel selectionChannel = selectionRef != null ? context.resolveChannel(selectionRef) : null;

		ViewCommandModel activation = activationModel(context);

		List<ColumnDeclaration> declarations = columns(types, rowType);
		List<String> declaredNames = ColumnDeclarations.declaredNames(declarations);
		TableId tableId = tableId(types);
		RowSetTableControl control;
		if (formModel != null) {
			control = new RowSetTableControl(context, formModel, binding, declarations, _config.getRowEdit());
		} else {
			control = RowSetTableControl.forTable(context, LockHandlerOptions.createLockHandler(_config), binding,
				declarations, _config.getRowEdit());
			control.getRowEdit().setDirtyChannel(context.getDirtyChannel());
			control.getRowEdit().setCommitMessage(_config);
		}
		if (!types.isEmpty()) {
			// Without configured types, the columns follow the type of the rows the binding creates.
			control.setRowTypes(rowTypes);
		}
		control.setCssClass(_config.getCssClass());
		control.setFramed(false);
		control.setPersonalization(PersonalConfigViewStateStore.INSTANCE, tableId);
		control.setNamedFilters(
			(columns, withheld) -> declaredFilters(tableId, columns, declaredNames, withheld,
				ChannelInputs.arguments(inputChannels)),
			filterStore(), initialFilter());
		control.setFilterChannels(channel(context, _config.getActivePreset()),
			channel(context, _config.getSearchTerm()));
		control.setDisplayedRowsChannel(channel(context, _config.getDisplayedRows()));
		control.setFilterBar(filterBar());
		control.setDefaultSort(defaultSort());
		control.setGrouping(
			columns -> ColumnDeclarations.grouping(_log, tableId.value(), grouping, declaredNames, columns));
		control.setFixedColumns(_config.getFixedColumns());
		control.setSelectionChannel(selectionChannel);
		control.setSelectionMode(_config.getSelectionMode());
		control.setActivationHandler(activationHandler(activation));
		List<Column<TLObject, TLObject>> rowCommands = rowCommandColumns(context, activation, control::activate);
		control.setTrailingColumns(rowCommands);
		control.setActivationColumns(activationColumns(activation, rowCommands));
		control.setRowCssClass(rowCssClass);
		control.setRowColor(rowColor);
		control.setRowEditable(rowEditable(inputChannels));
		control.setSelectable(selectable(inputChannels));
		control.setRowInputs(inputChannels);
		return control;
	}

	/**
	 * Which rows can be selected, as the {@link Config#getSelectable() row condition of the
	 * selection} says.
	 *
	 * <p>
	 * The condition is not asked about the row of a deleted object: it leaves the selection when the
	 * rows are refreshed.
	 * </p>
	 *
	 * @param inputChannels
	 *        The table's input channels, whose current values the condition sees.
	 * @return The rows that can be selected, {@code null} for every row.
	 */
	private Predicate<Object> selectable(List<ViewChannel> inputChannels) {
		Function<Object, Boolean> condition = _selectable.bind(inputChannels);
		return condition == null ? null : row -> DeletedObjects.isDeleted(row) || condition.apply(row).booleanValue();
	}

	/**
	 * Pushes the rows of a read-only table again after a change of its inputs that leaves its rows and
	 * cells as they are, where something computed for the rows may read the inputs.
	 *
	 * <p>
	 * A caller whose table {@link #restrictsSelection() restricts the selection} lets the selection
	 * channel follow afterwards, since a selected row may be locked now.
	 * </p>
	 *
	 * @param control
	 *        The control displaying the table.
	 * @param filtersReplaced
	 *        See {@link #refreshColumnsAndPresets(ReadOnlyTable, Object[])}.
	 * @param rowsReadInputs
	 *        Whether something else computed with every push of the rows may read the inputs, e.g.
	 *        the class of a row.
	 */
	protected final void repaintForInputs(TableViewControl<?> control, boolean filtersReplaced,
			boolean rowsReadInputs) {
		if (filtersReplaced) {
			// Pushes the rows as well, but does not ask again which of them can be selected.
			control.refreshFilters();
		}
		if (restrictsSelection() || (rowsReadInputs && !filtersReplaced)) {
			control.repaintRows();
		}
	}

	/**
	 * Whether the table has a {@link Config#getSelectable() condition} which rows can be selected.
	 */
	protected final boolean restrictsSelection() {
		return _selectable.isDefined();
	}

	/**
	 * Which rows can be edited at all, as the {@link Config#getRowEditable() row condition} says.
	 *
	 * @param inputChannels
	 *        The table's input channels, whose current values the condition sees.
	 * @return The rows that can be edited, {@code null} for a table editing every row as its columns
	 *         offer.
	 */
	protected final Predicate<Object> rowEditable(List<ViewChannel> inputChannels) {
		Function<Object, Boolean> condition = _rowEditable.bind(inputChannels);
		return condition == null ? null : condition::apply;
	}

	/**
	 * The given column descriptors with their edit restricted to the rows the
	 * {@link Config#getRowEditable() row condition} accepts.
	 *
	 * @param rowEditable
	 *        See {@link #rowEditable(List)}, {@code null} for no restriction.
	 */
	private static List<ColumnSetup> restrictedTo(List<ColumnSetup> setups, Predicate<Object> rowEditable) {
		if (rowEditable == null) {
			return setups;
		}
		List<ColumnSetup> result = new ArrayList<>(setups.size());
		for (ColumnSetup setup : setups) {
			result.add(setup.restrictedTo(rowEditable));
		}
		return result;
	}

	/**
	 * Contributes the commands changing the rows of a table with {@link Config#getRowEdit()
	 * row-edit} to the enclosing command scope (next to the form's save and cancel commands): the
	 * {@link RowSetTableControl#getAddRowCommand() add-row command}, when the table creates rows,
	 * and the {@link RowSetTableControl#getRemoveSelectedRowsCommand() removal of the selected
	 * rows}, when it removes rows and lets the user select several. A table edited in a form
	 * contributes the {@link RowSetTableControl#getTransferValuesCommand() transfer of values},
	 * which it offers while all its rows are edited. A table editing its rows itself contributes the
	 * commands {@link RowSetTableControl#getSaveRowCommand() saving} and
	 * {@link RowSetTableControl#getDiscardRowCommand() discarding} its edited row instead. The
	 * table itself renders frameless, so it has no own toolbar to host them.
	 *
	 * @param formModel
	 *        The form the rows are edited in, {@code null} for a table editing its rows itself.
	 * @param createsRows
	 *        Whether the table creates rows, see {@link RowSetTableControl#setRowCreation}.
	 */
	protected final void contributeRowCommands(ViewContext context, FormModel formModel,
			RowSetBinding binding, RowSetTableControl control, boolean createsRows) {
		CommandScope scope = context.getScope(CommandScope.class);
		if (scope == null) {
			return;
		}
		ReactControl lifetime = formModel instanceof FormControl formControl ? formControl : control;
		if (createsRows) {
			contribute(scope, lifetime, control.getAddRowCommand());
		}
		if (binding.offersRemoval()
			&& _config.getSelectionMode() == SelectionMode.MULTI) {
			contribute(scope, lifetime, control.getRemoveSelectedRowsCommand());
		}
		if (formModel == null) {
			contribute(scope, lifetime, control.getSaveRowCommand());
			contribute(scope, lifetime, control.getDiscardRowCommand());
		} else if (_config.getRowEdit() == RowEditPolicy.ALL) {
			contribute(scope, lifetime, control.getTransferValuesCommand());
		}
	}

	/**
	 * Adds the given command to the given scope for as long as the given control lives.
	 */
	private static void contribute(CommandScope scope, ReactControl lifetime, CommandModel command) {
		scope.addCommand(command);
		lifetime.addCleanupAction(() -> scope.removeCommand(command));
	}

	/**
	 * Binds the selection of a table built by
	 * {@link AbstractTableElement#createTable(ViewContext, RowTypes, List, Object[], Function, boolean, GroupSpec, List, Function, Function, Function, SelectionBinder)}
	 * to its {@link Config#getSelection() selection channel}.
	 *
	 * @param <B>
	 *        The type of the binding.
	 */
	@FunctionalInterface
	protected interface SelectionBinder<B> {

		/**
		 * Binds the selection of the given control to the given channel, for as long as the control
		 * lives.
		 *
		 * @param control
		 *        The control displaying the table.
		 * @param channel
		 *        The selection channel.
		 * @return The binding.
		 */
		B bind(TableViewControl<Object> control, ViewChannel channel);
	}

	/**
	 * {@link SelectionBinder} of a table selecting its rows by a {@link TableSelectionBinding}.
	 */
	protected static final SelectionBinder<TableSelectionBinding> ROW_SELECTION = (control, channel) -> {
		TableSelectionBinding binding = new TableSelectionBinding(control, channel);
		control.addCleanupAction(binding::dispose);
		return binding;
	};

	/**
	 * A read-only table built by
	 * {@link AbstractTableElement#createTable(ViewContext, RowTypes, List, Object[], Function, boolean, GroupSpec, List, Function, Function, Function, SelectionBinder)}.
	 *
	 * @param <S>
	 *        The type of the row source.
	 * @param <B>
	 *        The type of the binding of the selection channel.
	 * @param control
	 *        The control displaying the table.
	 * @param view
	 *        The table view the control displays.
	 * @param source
	 *        The row source of the view.
	 * @param tableId
	 *        The {@link #tableId(RowTypes) identity} of the table.
	 * @param columns
	 *        All columns of the table.
	 * @param declaredNames
	 *        The names of the columns the table declares.
	 * @param selectionBinding
	 *        The binding of the selection channel, {@code null} without one.
	 * @param setups
	 *        The descriptors of the declared columns.
	 * @param existence
	 *        Which of the columns exist, followed by the control; to be
	 *        {@link ColumnExistence#recheck() checked again} whenever the table is updated.
	 * @param rejections
	 *        The inputs rejected in the cells edited in place; those of rows that are gone are to be
	 *        {@link CellRejections#retainRows(Function) forgotten} whenever the rows change.
	 */
	protected record ReadOnlyTable<S extends RowSource<Object>, B>(TableViewControl<Object> control,
			DefaultTableView<Object> view, S source, TableId tableId, List<Column<Object, ?>> columns,
			List<String> declaredNames,
			B selectionBinding, List<ColumnSetup> setups, ColumnExistence existence, CellRejections rejections) {
		// Pure data.
	}

	/**
	 * Builds the read-only table over rows of the given type: its columns, its view with the
	 * personalization and the presets, and the control displaying it, with the selection, the filter
	 * channels, the displayed rows, the activation and the dragging and dropping of rows wired. The
	 * control follows the conditions deciding which columns {@link ColumnSetup#exists() exist} until
	 * it is disposed.
	 *
	 * @param types
	 *        The {@link #types(Object[]) types} of the rows for this build of the table.
	 * @param rowTypes
	 *        The model types of the rows, see {@link #resolveRowTypes(RowTypes, Collection)}.
	 * @param inputValues
	 *        The values of the input channels, the arguments the criteria of the presets are
	 *        evaluated with.
	 * @param sourceFactory
	 *        Creates the row source over the given columns.
	 * @param treeMode
	 *        Whether the rows are displayed with the indent and the expansion toggles of a tree.
	 * @param grouping
	 *        The grouping the table starts with.
	 * @param drops
	 *        The compiled drops the table accepts, in declaration order.
	 * @param rowCssClass
	 *        The CSS class of a row computed from its object, {@code null} for a table whose rows
	 *        carry none.
	 * @param rowColor
	 *        The color role of a row computed from its object, {@code null} for a table whose rows
	 *        carry none.
	 * @param rowKey
	 *        What identifies a row whose object is replaced when the rows change, {@code null} for
	 *        rows identified by their objects.
	 * @param selectionBinder
	 *        Binds the selection of the table to the {@link Config#getSelection() selection
	 *        channel}, if one is configured.
	 */
	protected final <S extends RowSource<Object>, B> ReadOnlyTable<S, B> createTable(ViewContext context,
			RowTypes types, List<TLStructuredType> rowTypes, Object[] inputValues, Function<List<Column<Object, ?>>, S> sourceFactory,
			boolean treeMode, GroupSpec grouping, List<DeclaredDrop> drops, Function<Object, String> rowCssClass,
			Function<Object, ValueColor> rowColor, Function<Object, Object> rowKey,
			SelectionBinder<B> selectionBinder) {
		List<ViewChannel> inputChannels = ChannelInputs.resolve(context, _config.getInputs());
		ViewCommandModel activation = activationModel(context);

		ColumnResolution resolution = new ColumnResolution(rowTypes, context);
		List<ColumnDeclaration> declarations = columns(types, resolution.rowType());
		List<String> declaredNames = ColumnDeclarations.declaredNames(declarations);
		TableId tableId = tableId(types);
		List<ColumnSetup> setups = restrictedTo(ColumnDeclarations.resolve(declarations, resolution),
			rowEditable(inputChannels));
		// The activation button and the cells edited in place reach the table control through
		// this holder, since the control is built from the view over these very columns.
		ControlActivation activate = new ControlActivation();
		// One handler for the control: it holds a lock only while a cell value is written.
		LockHandler lockHandler = _config.getEditInPlace() ? LockHandlerOptions.createLockHandler(_config) : null;
		CellRejections rejections = new CellRejections(rowKey);
		List<Column<Object, ?>> columns = new ArrayList<>(setups.size());
		for (ColumnSetup setup : setups) {
			columns.add(lockHandler != null ? setup.buildInPlaceColumn(activate::rowWritten, lockHandler, _config, rejections)
				: setup.buildColumn());
		}
		List<Column<Object, Object>> rowCommands = rowCommandColumns(context, activation, activate);
		columns.addAll(rowCommands);
		S source = sourceFactory.apply(columns);
		Set<String> hiddenByDefault = ColumnDeclarations.hiddenByDefault(setups);
		TableViewState initialState = DefaultTableView.initialState(columns, defaultSort(), hiddenByDefault);
		initialState.setFrozenCount(_config.getFixedColumns());
		initialState.setGrouping(ColumnDeclarations.grouping(_log, tableId.value(), grouping, declaredNames, columns));
		initialState.setSelection(Selection.none(_config.getSelectionMode()));
		// The columns that do not exist must not be displayed from the first state on, and no
		// declared filter may refer to a column withheld from the user.
		ColumnExistence existence = ColumnExistence.of(setups);
		DefaultTableView<Object> view = new DefaultTableView<>(columns, source, initialState,
			PersonalConfigViewStateStore.INSTANCE, tableId, hiddenByDefault,
			declaredFilters(tableId, columns, declaredNames, existence.withheldColumns(), inputValues),
			filterStore(), _initialFilter);
		if (rowCssClass != null) {
			view.setRowCssClass(rowCssClass);
		}
		if (rowColor != null) {
			view.setRowColor(rowColor);
		}
		view.setAbsentColumns(existence.absentColumns());

		TableViewControl<Object> control = new TableViewControl<>(context, view, treeMode);
		control.addCleanupAction(existence.observe(control::setAbsentColumns)::dispose);
		control.addCleanupAction(ColumnHeader.observe(setups, control::refreshColumnHeaders)::dispose);
		activate.bind(control);
		control.setCssClass(_config.getCssClass());
		control.setFilterBar(filterBar());
		control.setFilterFieldFactory(ColumnFilterFieldFactory.of(setups));
		control.setHiddenWhenCompact(ColumnDeclarations.hiddenWhenCompact(declarations));
		if (_config.getDrag() != null) {
			installDragSource(context, control);
		}
		if (!drops.isEmpty()) {
			control.setDropTarget(DeclaredDrop.bind(context, control, control::refreshDropTarget, drops));
		}

		// Let each column contribute any per-session UI (e.g. a custom filter dialog).
		for (ColumnSetup setup : setups) {
			setup.binding().installUI(setup, control);
		}

		// Before the selection is bound, which applies the value of the channel.
		control.setActivationColumns(activationColumns(activation, rowCommands));
		control.setSelectable(selectable(inputChannels));

		ChannelRef selectionRef = _config.getSelection();
		B selectionBinding =
			selectionRef != null ? selectionBinder.bind(control, context.resolveChannel(selectionRef)) : null;

		TableFilterBinding filterBinding = filterBinding(context, control);
		if (filterBinding != null) {
			control.addCleanupAction(filterBinding::dispose);
		}

		DisplayedRowsBinding displayedRows = displayedRowsBinding(context, view);
		if (displayedRows != null) {
			control.addCleanupAction(displayedRows::dispose);
		}

		control.setActivationHandler(activationHandler(activation));

		return new ReadOnlyTable<>(control, view, source, tableId, columns, declaredNames, selectionBinding, setups,
			existence, rejections);
	}

	/**
	 * Takes up an update of the given table - a change of its rows, of the model or of its inputs:
	 * whether its columns exist is asked again, since it may depend on the access rights of the
	 * user, see {@link ColumnExistence#recheck()}; and the criteria of the presets are resolved
	 * again, since they are computed from the inputs and must not refer to a column withheld from
	 * the user. A chip the user has applied goes on filtering by what it now means.
	 *
	 * <p>
	 * Only the {@link ReadOnlyTable#view() view} takes up the resolved presets. A caller that does
	 * not push the table again anyway - by {@link TableViewControl#refreshData()} after the rows
	 * changed - pushes it by {@link TableViewControl#refreshFilters()} when this returns
	 * {@code true}.
	 * </p>
	 *
	 * @param inputValues
	 *        The values of the input channels now.
	 * @return Whether the table declares presets, so that its named filters were replaced.
	 */
	protected final boolean refreshColumnsAndPresets(ReadOnlyTable<?, ?> table, Object[] inputValues) {
		table.existence().recheck();
		if (_presets.isEmpty()) {
			return false;
		}
		table.view().setDeclaredFilters(declaredFilters(table.tableId(), table.columns(), table.declaredNames(),
			table.existence().withheldColumns(), inputValues));
		return true;
	}

	/**
	 * Contributes the {@link Config#getExport() export} command to the enclosing command scope - the
	 * toolbar of the element the table is displayed in - for as long as the table is displayed.
	 *
	 * @param control
	 *        The control displaying the table.
	 * @param view
	 *        The table as it is displayed when the export runs.
	 * @param renderers
	 *        The export renderers of the columns displayed when the export runs; asked for only
	 *        then, since the columns of a row-edit table change with the edit mode.
	 * @param inputChannels
	 *        The table's input channels, whose values the download name is computed from.
	 */
	protected final void contributeExportCommand(ViewContext context, ReactControl control,
			Supplier<? extends TableView<?>> view, Supplier<Map<String, ExcelCellRenderer>> renderers,
			List<ViewChannel> inputChannels) {
		if (_export == null) {
			return;
		}
		InputValues inputValues = ChannelInputs.values(_config.getInputs(), inputChannels);
		if (!_export.contribute(context, control, view, renderers, () -> inputValues)) {
			_log.info("The <" + Config.EXPORT + "> of a <" + tagName() + "> needs an enclosing element with a "
				+ "toolbar, e.g. a <panel>, to be offered.");
		}
	}

	/**
	 * The tag this element is configured with, for messages about its configuration.
	 */
	protected final String tagName() {
		Class<?> configInterface = _config.descriptor().getConfigurationInterface();
		TagName tag = configInterface.getAnnotation(TagName.class);
		return tag != null ? tag.value() : configInterface.getSimpleName();
	}

	/**
	 * What a change of each of the table's input channels has to refresh, see
	 * {@link #inputRoles(ViewContext, List)}.
	 *
	 * @param rowIndependent
	 *        The inputs whose changes cannot change the rows, nor what the columns show or filter: a
	 *        change of one of them neither queries the rows again nor builds the cells again.
	 * @param cellIndependent
	 *        The inputs whose changes cannot change what the columns show or filter, the
	 *        row-independent ones included: a change of one of them that leaves the rows equal
	 *        builds no cell again.
	 * @param columnOnly
	 *        The channels the columns read that are no inputs of the table: a change of one of
	 *        them leaves the rows as they are, and builds the cells again and filters the rows
	 *        anew.
	 */
	protected record InputRoles(List<ViewChannel> rowIndependent, List<ViewChannel> cellIndependent,
			List<ViewChannel> columnOnly) {
		// Pure data.
	}

	/**
	 * Which of the given input channels of the table can be followed without building the cells
	 * again, and which further channels the columns read.
	 *
	 * <p>
	 * What a column shows or filters follows the channels its declaration reads - the
	 * {@link ColumnDeclaration#inputs() inputs} of its functions, of its filter, and of the scripts
	 * computing its aggregate, its order, its tooltips and its cell classes, which for a column
	 * without inputs of its own are the inputs of the table - only by the table being refreshed, which
	 * builds the cells again and filters the rows anew. A change of such a "cell input" therefore
	 * refreshes the table in any case. Every other input is cell-independent: where its change
	 * leaves the rows equal, the cells stay, and only what is computed from the inputs apart from
	 * the rows - the criteria of the presets, the row class - is computed again.
	 * </p>
	 *
	 * <p>
	 * The inputs of a table with a {@link Config#getRowEditable() row condition} are cell inputs as
	 * well, since the condition decides which cells are edited - except the table's own
	 * {@link Config#getSelection() selection channel}, see below. The {@link Config#getSelectable()
	 * condition which rows can be selected} makes no input a cell input: the only cells depending on
	 * it are the ones of the activation button, which the control builds again itself, see
	 * {@link TableViewControl#setActivationColumns(Collection)}.
	 * </p>
	 *
	 * <p>
	 * A channel a column reads that is no input of the table is followed as well: its change
	 * cannot change the rows, so they are not queried again, but the cells are built again and the
	 * rows filtered anew, as for a cell input of the table.
	 * </p>
	 *
	 * <p>
	 * The table's own {@link Config#getSelection() selection channel} among the inputs is in
	 * addition row-independent, unless a column reads it: the rows the user selects from cannot
	 * depend on what is selected among them, so its change does not query the rows again.
	 * </p>
	 *
	 * @param inputChannels
	 *        The table's resolved input channels.
	 */
	protected final InputRoles inputRoles(ViewContext context, List<ViewChannel> inputChannels) {
		List<ViewChannel> columnInputs = ChannelInputs.resolve(context, ColumnDeclarations.inputs(_declarations));
		Set<ViewChannel> cellInputs = new HashSet<>(columnInputs);
		ChannelRef selectionRef = _config.getSelection();
		ViewChannel ownSelection = selectionRef != null ? context.resolveChannel(selectionRef) : null;
		if (_rowEditable.isDefined()) {
			// Which cells are edited follows the inputs the row condition sees.
			for (ViewChannel input : inputChannels) {
				if (input != ownSelection) {
					cellInputs.add(input);
				}
			}
		}

		List<ViewChannel> columnOnly = new ArrayList<>();
		for (ViewChannel input : columnInputs) {
			if (!inputChannels.contains(input) && !columnOnly.contains(input)) {
				columnOnly.add(input);
			}
		}

		List<ViewChannel> cellIndependent = new ArrayList<>();
		for (ViewChannel input : inputChannels) {
			if (!cellInputs.contains(input)) {
				cellIndependent.add(input);
			}
		}

		List<ViewChannel> rowIndependent = List.of();
		if (ownSelection != null && cellIndependent.contains(ownSelection)) {
			rowIndependent = List.of(ownSelection);
		}
		return new InputRoles(rowIndependent, cellIndependent, columnOnly);
	}

	/**
	 * The order the table is displayed in before the user sorts it, as its declarations say.
	 */
	protected final SortSpec defaultSort() {
		return ColumnDeclarations.defaultSort(_declarations);
	}

	/**
	 * Whether the table displays its filter bar.
	 *
	 * <p>
	 * Switched on explicitly, or implied by declaring presets - which are offered in that very bar.
	 * </p>
	 */
	protected final boolean filterBar() {
		return _config.getFilterBar() || !_presets.isEmpty();
	}

	/**
	 * Where the filters the user saves under a name are persisted, or {@code null} for a table
	 * that offers no way to save one.
	 *
	 * <p>
	 * A table without a filter bar offers no saving, and neither does a table in an anonymous
	 * session: all anonymous visitors share one account, so a filter saved there would belong to
	 * nobody in particular. Such a session keeps the filter bar and the declared filters.
	 * </p>
	 */
	protected final NamedFilterStore filterStore() {
		return filterBar() && !TLContext.isAnonymous() ? PersonalConfigNamedFilterStore.INSTANCE : null;
	}

	/**
	 * The named filters this table declares, materialized over the given columns for the given
	 * input values.
	 *
	 * <p>
	 * The criterion expressions are evaluated here - when the table is built, and again whenever one
	 * of its inputs changes - so a preset over {@code currentUser()} means something different to
	 * every user, a preset over an input follows what is displayed elsewhere, and the criteria of a
	 * chip the user clicks are already computed.
	 * </p>
	 *
	 * @param tableId
	 *        The {@link #tableId(RowTypes) identity} of the table, naming it in the reports of
	 *        presets that cannot be applied.
	 * @param columns
	 *        All columns of the table, whose filters translate the criteria.
	 * @param declaredNames
	 *        The names of the columns the table declares; one of them missing from the given
	 *        columns is withheld from the current user, see
	 *        {@link ColumnDeclarations#withheld(Collection, List)}.
	 * @param withheld
	 *        The names of the given columns the access rights of the current user withhold now,
	 *        see {@link ColumnExistence#withheldColumns()}.
	 * @param arguments
	 *        The values of the {@link Config#getInputs() input channels}, in declaration order -
	 *        the arguments of every criterion expression, as they are the arguments of the
	 *        functions computing the rows.
	 */
	protected final List<NamedFilter> declaredFilters(TableId tableId, List<? extends Column<?, ?>> columns,
			Collection<String> declaredNames, Set<String> withheld, Object[] arguments) {
		if (_presets.isEmpty()) {
			return List.of();
		}
		InputValues inputs = inputValues(arguments);
		List<DeclaredFilters.Declaration> declarations = new ArrayList<>(_presets.size());
		for (CompiledPreset preset : _presets) {
			List<DeclaredFilters.Criterion> criteria = new ArrayList<>(preset.criteria().size());
			for (CompiledCriterion criterion : preset.criteria()) {
				criteria.add(criterion.evaluate(inputs));
			}
			declarations.add(new DeclaredFilters.Declaration(preset.id(), preset.label(), criteria,
				preset.cssClass(), preset.counted()));
		}
		Set<String> withheldColumns = new LinkedHashSet<>(ColumnDeclarations.withheld(declaredNames, columns));
		withheldColumns.addAll(withheld);
		return DeclaredFilters.resolve(_log, tableId.value(), declarations, columns, withheldColumns);
	}

	/**
	 * Makes the rows of the given control draggable as the {@link Config#getDrag() drag} declares,
	 * the {@link TableDragConfig#getRowExecutability() row rules} deciding per row.
	 */
	protected final void installDragSource(ViewContext context, TableViewControl<Object> control) {
		TableDragConfig drag = _config.getDrag();
		DragSourceBinding.Source source = new DragSourceBinding.Source() {
			@Override
			public boolean isDragEnabled() {
				return control.isDragEnabled();
			}

			@Override
			public void setDragSource(String dragKind, Predicate<Object> draggable) {
				control.setDragSource(dragKind, draggable);
			}

			@Override
			public void setDragEnabled(boolean enabled) {
				control.setDragEnabled(enabled);
			}

			@Override
			public void refreshDragSource() {
				control.refreshDragSource();
			}
		};
		DragSourceBinding.install(context, control, source, drag, drag.getKind(), TableDragConfig.ROW_EXECUTABILITY);
	}

	/**
	 * Compiles the criterion expressions of the configured presets, so that building the table only
	 * has to evaluate them.
	 */
	private static List<CompiledPreset> compilePresets(InstantiationContext log, PresetsConfig presetsConfig) {
		if (presetsConfig == null) {
			return List.of();
		}
		List<CompiledPreset> result = new ArrayList<>(presetsConfig.getPresets().size());
		for (PresetConfig presetConfig : presetsConfig.getPresets()) {
			List<CompiledCriterion> criteria = new ArrayList<>(presetConfig.getCriteria().size());
			boolean complete = true;
			for (CriterionConfig criterionConfig : presetConfig.getCriteria()) {
				CompiledCriterion criterion = compileCriterion(log, presetConfig, criterionConfig);
				if (criterion == null) {
					complete = false;
					break;
				}
				criteria.add(criterion);
			}
			if (!complete) {
				// A preset is offered with all of its criteria or not at all: one filtering by less
				// than it declares would show other rows than its name says.
				continue;
			}
			ResKey label = presetConfig.getLabel();
			result.add(new CompiledPreset(presetConfig.getName(),
				label != null ? label : ResKey.text(presetConfig.getName()), criteria,
				presetConfig.getCssClass(), presetConfig.getCount()));
		}
		return result;
	}

	/**
	 * Compiles one criterion: either the value expression, or the declared form of the column's
	 * filter - exactly one of the two, so a criterion declaring both or neither is reported and
	 * dropped.
	 */
	private static CompiledCriterion compileCriterion(InstantiationContext log, PresetConfig presetConfig,
			CriterionConfig criterionConfig) {
		PolymorphicConfiguration<? extends InputFunction> expr = criterionConfig.getExpr();
		List<FilterStateConfig> states = criterionConfig.getStates();
		if (states.size() > 1) {
			log.error(criterion(presetConfig, criterionConfig) + " declares " + states.size()
				+ " criterion forms, but a column is filtered by one.");
			return null;
		}
		FilterStateConfig state = states.isEmpty() ? null : states.get(0);
		if ((expr == null) == (state == null)) {
			log.error(criterion(presetConfig, criterionConfig) + " must declare either a '"
				+ CriterionConfig.EXPR + "' or the form of the column's filter, but "
				+ (expr == null ? "declares neither" : "declares both") + ".");
			return null;
		}
		return new CompiledCriterion(criterionConfig.getColumn(),
			log.getInstance(expr),
			state == null ? null : FilterStateTemplate.compile(log, state),
			criterionConfig.getInverted());
	}

	/**
	 * The name of the preset the table starts out filtered by, {@code null} for a table that starts
	 * out unfiltered.
	 *
	 * <p>
	 * A name none of the declared presets carries is reported: it would leave the table unfiltered
	 * without anything saying why.
	 * </p>
	 */
	private static String initialFilter(Log log, PresetsConfig presetsConfig) {
		if (presetsConfig == null) {
			return null;
		}
		String initial = presetsConfig.getInitial();
		if (StringServices.isEmpty(initial)) {
			return null;
		}
		for (PresetConfig presetConfig : presetsConfig.getPresets()) {
			if (initial.equals(presetConfig.getName())) {
				return initial;
			}
		}
		log.error("The '" + PresetsConfig.INITIAL + "' of the <" + Config.PRESETS
			+ "> of a table names no declared preset: '" + initial + "'.");
		return null;
	}

	/**
	 * The preset the table is filtered by until a personalization of its own exists, {@code null}
	 * for a table that starts out unfiltered.
	 *
	 * <p>
	 * This is what the table's initial state carries, so criteria the user applied - which are
	 * persisted under the table's identity - win over it, and so does a filter the user cleared.
	 * </p>
	 */
	public String initialFilter() {
		return _initialFilter;
	}

	/** How a criterion of a preset is named in a configuration error. */
	private static String criterion(PresetConfig presetConfig, CriterionConfig criterionConfig) {
		return "The criterion for the column '" + criterionConfig.getColumn() + "' of the preset '"
			+ presetConfig.getName() + "'";
	}

	/**
	 * Publishes the table's filtering on the configured channels, {@code null} when the table
	 * configures neither of them.
	 *
	 * @param control
	 *        The control displaying the table.
	 */
	protected final TableFilterBinding filterBinding(ViewContext context, TableViewControl<?> control) {
		ViewChannel activePreset = channel(context, _config.getActivePreset());
		ViewChannel searchTerm = channel(context, _config.getSearchTerm());
		if (activePreset == null && searchTerm == null) {
			return null;
		}
		return new TableFilterBinding(control, activePreset, searchTerm);
	}

	/**
	 * Publishes the rows the table displays on the {@link Config#getDisplayedRows() configured
	 * channel}, {@code null} when the table configures none.
	 *
	 * @param view
	 *        The table whose displayed rows are published.
	 */
	protected final DisplayedRowsBinding displayedRowsBinding(ViewContext context, TableView<?> view) {
		ViewChannel displayedRows = channel(context, _config.getDisplayedRows());
		if (displayedRows == null) {
			return null;
		}
		return new DisplayedRowsBinding(view, displayedRows);
	}

	/**
	 * The channel the given reference names, {@code null} when the table declares none.
	 */
	protected static ViewChannel channel(ViewContext context, ChannelRef ref) {
		return ref == null ? null : context.resolveChannel(ref);
	}

	/**
	 * The model of the {@link Config#getOnActivate() configured activation command}, {@code null}
	 * when the table configures none.
	 *
	 * <p>
	 * One model serves both ways of running the command - the activation gesture and the button the
	 * rows carry - so both decide by the same rules. Both also run it the same way: the row
	 * becomes the table's selection first, then the command runs with it, so that whatever the
	 * command reads from the selection channel is that row.
	 * </p>
	 */
	protected final ViewCommandModel activationModel(ViewContext context) {
		if (_onActivate == null || _onActivateConfig == null) {
			return null;
		}
		return ViewCommandModel.forCommand(context, _onActivate, _onActivateConfig, _config.getOnActivateAs());
	}

	/**
	 * The handler running the activation command with the activated row, {@code null} when the
	 * table configures none.
	 *
	 * <p>
	 * A row the command's executability rules reject is only selected, see
	 * {@link ViewCommandModel#activate(Object)}.
	 * </p>
	 */
	protected static <R> TableViewControl.ActivationHandler<R> activationHandler(ViewCommandModel activation) {
		if (activation == null) {
			return null;
		}
		return row -> activation.activate(row);
	}

	/**
	 * The trailing columns holding a button per row, empty when the table offers no command per
	 * row.
	 *
	 * <p>
	 * The {@link Config#getRowCommands() row commands} come first, in the order of the
	 * configuration; each runs with the row of its button and leaves the selection as it is. The
	 * activation button comes last. It activates its row like the activation gesture does: the
	 * row becomes the table's selection, then the activation command runs with it.
	 * </p>
	 *
	 * @param context
	 *        The context the row commands run in, resolving their inputs and executability rules.
	 * @param activation
	 *        The model of the activation command, {@code null} when the table configures none. It
	 *        decides the button's state for each row.
	 * @param activate
	 *        Activates a row in the table control displaying it - the selection, then the
	 *        {@link #activationHandler(ViewCommandModel) activation handler}.
	 */
	protected final <R> List<Column<R, R>> rowCommandColumns(ViewContext context, ViewCommandModel activation,
			Consumer<? super R> activate) {
		List<RowCommandColumn.RowCommand<R>> commands = new ArrayList<>(_rowCommands.size() + 1);
		for (int n = 0, cnt = _rowCommands.size(); n < cnt; n++) {
			ViewCommandModel model = ViewCommandModel.forCommand(context, _rowCommands.get(n),
				_rowCommandConfigs.get(n), _config.getOnActivateAs());
			commands.add(RowCommandColumn.RowCommand.of(model, Icons.TABLE_ROW_COMMAND,
				I18NConstants.TABLE_ROW_COMMAND));
		}
		if (activation != null && _config.getActivationButton()) {
			commands.add(new RowCommandColumn.RowCommand<>(activation, activate, Icons.TABLE_ACTIVATE_ROW,
				I18NConstants.TABLE_ACTIVATE_ROW));
		}
		return RowCommandColumn.columns(commands);
	}

	/**
	 * The names of those of the given {@link #rowCommandColumns(ViewContext, ViewCommandModel, Consumer)
	 * row command columns} that hold the activation button, which a row that cannot be selected does
	 * not show.
	 */
	private Set<String> activationColumns(ViewCommandModel activation, List<? extends Column<?, ?>> rowCommands) {
		if (activation == null || !_config.getActivationButton()) {
			return Set.of();
		}
		return Set.of(rowCommands.get(rowCommands.size() - 1).name());
	}

	/**
	 * Activates a row in a {@link TableViewControl} bound after this activation was handed out.
	 *
	 * <p>
	 * A table's columns exist before its control: the control is built from the view over them.
	 * The activation button sits in one of these columns and needs the control; it gets this
	 * activation, which reaches the control once {@link #bind(TableViewControl) bound}. A button
	 * is pressed only in a rendered table, so the control is bound by then. A cell edited in place
	 * reaches the control the same way to have the cells of the table updated.
	 * </p>
	 */
	private static final class ControlActivation implements Consumer<Object> {

		private TableViewControl<Object> _control;

		/**
		 * Binds the control the rows are activated in.
		 */
		void bind(TableViewControl<Object> control) {
			_control = control;
		}

		/**
		 * Updates the cells of the table, after a value of a cell of the given row was written
		 * in place: a cell of this or of another row may show a value following the written one.
		 */
		void rowWritten(Object row) {
			_control.refreshData();
		}

		@Override
		public void accept(Object row) {
			_control.activate(row);
		}
	}

	/**
	 * The types of the rows for a build of this table: the configured {@link Config#getTypes()
	 * types}, or the result of {@link Config#getTypesExpr()} for the given input values.
	 *
	 * <p>
	 * A build of the table's control asks for its types once, and everything depending on them -
	 * the {@link #tableId(RowTypes) identity}, the {@link #columns(RowTypes, TLStructuredType)
	 * columns}, the {@link #resolveRowTypes(RowTypes, Collection) row types} - is derived from that
	 * answer.
	 * </p>
	 *
	 * @param inputValues
	 *        The values of the {@link Config#getInputs() input channels}, in declaration order;
	 *        not consulted by a table with fixed types.
	 * @throws IllegalStateException
	 *         If {@link Config#getTypesExpr()} computes something else than model types.
	 */
	public final RowTypes types(Object[] inputValues) {
		if (_typesExpr == null) {
			return RowTypes.configured(_config.getTypes());
		}
		// A denied read yields no types, see InputScript.valueOrNone(...).
		Object result = InputScript.valueOrNone(_typesExpr, inputValues(inputValues));
		Collection<?> values = result instanceof Collection<?> collection ? collection
			: (result == null ? List.of() : List.of(result));
		List<TLStructuredType> types = new ArrayList<>(values.size());
		for (Object value : values) {
			if (!(value instanceof TLStructuredType type)) {
				throw new IllegalStateException("The '" + Config.TYPES_EXPR + "' of a <" + tagName()
					+ "> must compute model types, got: " + value);
			}
			types.add(type);
		}
		return RowTypes.computed(types);
	}

	/**
	 * The given values of the {@link Config#getInputs() input channels} as the values the functions
	 * of the table see.
	 *
	 * @param values
	 *        The value of each input, in declaration order.
	 */
	protected final InputValues inputValues(Object[] values) {
		return InputValues.of(_inputNames, values);
	}

	/**
	 * The stable identity of this table, under which its personalization and the user's saved
	 * filters are stored.
	 *
	 * <p>
	 * The configured {@link com.top_logic.layout.view.UIElement.Config#getPersonalizationKey()
	 * personalization key} when there is one. Without it, the identity is the table's structural
	 * signature - the names of its row types plus the names of its declared columns - which
	 * changes whenever a column is added or removed, so that a configured key is what keeps a
	 * personalization across an edit of the view.
	 * </p>
	 *
	 * <p>
	 * Row types computed by {@link Config#getTypesExpr()} are part of the identity in either case,
	 * so that the table keeps a personalization of its own per type it is built for.
	 * </p>
	 *
	 * @param types
	 *        The {@link #types(Object[]) types} of the rows for this build of the table.
	 */
	public TableId tableId(RowTypes types) {
		return tableId(_config.getPersonalizationKey(), types.qualifiedNames(), types.isComputed(), _declaredNames);
	}

	/**
	 * The stable identity of a table, under which its personalization and the user's saved filters
	 * are stored: the given personalization key when there is one, else the structural signature
	 * built from the given row sources and declared columns.
	 *
	 * @param personalizationKey
	 *        The {@link com.top_logic.layout.view.UIElement.Config#getPersonalizationKey()
	 *        configured personalization key}, {@code null} or empty for none.
	 * @param sources
	 *        The qualified names of what the rows come from - the row types of a table, the
	 *        reference holding the rows of the table of an attribute.
	 * @param computedSources
	 *        Whether the sources are only known at runtime, so that they are part of the identity
	 *        even with a personalization key: the table keeps a personalization of its own per
	 *        source it is built for.
	 * @param declaredNames
	 *        The names of the columns the table declares.
	 * @see #tableId(RowTypes)
	 */
	public static TableId tableId(String personalizationKey, Collection<String> sources, boolean computedSources,
			Collection<String> declaredNames) {
		if (!StringServices.isEmpty(personalizationKey)) {
			// Namespaced, so that a short key cannot collide with the structural signature of some
			// other table.
			if (!computedSources) {
				return new TableId(KEY_PREFIX + personalizationKey);
			}
			return new TableId(KEY_PREFIX + personalizationKey + '|' + String.join(",", sources));
		}
		StringBuilder key = new StringBuilder();
		for (String source : sources) {
			key.append(source).append(',');
		}
		key.append('|');
		for (String column : declaredNames) {
			key.append(column).append(',');
		}
		return new TableId(key.toString());
	}

	/**
	 * The columns of this table for rows of the given type: the ones it shows, followed by the ones
	 * it only offers in its column selection.
	 *
	 * <p>
	 * A table showing what it declares offers the rest of what its rows hold in addition. A table
	 * declaring nothing shows the main properties of its row type - the columns the model says
	 * instances of that type are presented by - and everything else the type holds is offered, so
	 * that a table without a column configuration of its own still starts with a set of columns
	 * someone chose. A row type declaring no main properties shows all of its non-hidden attributes.
	 * What is offered is described at {@link ColumnDeclarations#offeredColumns(Collection, List)}.
	 * </p>
	 *
	 * <p>
	 * A table that would show no column at all - one declaring nothing over rows of a type without
	 * attributes - shows the rows themselves in the {@link ColumnDeclarations#objectColumn(TLStructuredType)
	 * object column}.
	 * </p>
	 *
	 * @param types
	 *        The {@link #types(Object[]) types} of the rows for this build of the table.
	 * @param rowType
	 *        The model type of the rows, or {@code null} when it is unknown.
	 */
	public List<ColumnDeclaration> columns(RowTypes types, TLStructuredType rowType) {
		List<ColumnDeclaration> displayed =
			_declarations.isEmpty() ? ColumnDeclarations.defaultColumns(rowType) : _declarations;
		if (displayed.isEmpty()) {
			throw new IllegalStateException(
				"A table requires either explicit <column>s or a resolvable row type to derive them from.");
		}
		List<String> displayedNames =
			_declarations.isEmpty() ? ColumnDeclarations.declaredNames(displayed) : _declaredNames;
		List<ColumnDeclaration> result = new ArrayList<>(displayed);
		result.addAll(offeredColumns(displayedNames, types, rowType));
		return result;
	}

	/**
	 * The columns this table <em>offers</em> in addition to the ones it shows: those of its
	 * {@link #types(Object[]) types} that no displayed column covers and that a form would
	 * display, too, and the type of the row where it can be one of several - so a user can add any
	 * attribute of the row type to the table through the column selection, without the table having
	 * to enumerate them all. Nothing is offered when the table switches the offer off with
	 * {@link Config#getOfferColumns()}.
	 *
	 * @param covered
	 *        The names of the displayed columns, which are not offered a second time.
	 * @param types
	 *        The types of the rows.
	 * @param rowType
	 *        The model type of the rows, which configured types are resolved in.
	 */
	private List<ColumnDeclaration> offeredColumns(Collection<String> covered, RowTypes types,
			TLStructuredType rowType) {
		// Only explicitly stated types give a stable set of columns; a type guessed from the first
		// row would offer different columns depending on the data at hand.
		if (!_config.getOfferColumns() || types.isEmpty()) {
			return List.of();
		}
		return ColumnDeclarations.offeredColumns(covered, types.resolve(ColumnResolution.model(rowType)));
	}

	/**
	 * The model types of the rows the columns are resolved against: the given types, or the type
	 * of the first row that has a model type when there are none, or nothing.
	 *
	 * @param types
	 *        The {@link #types(Object[]) types} of the rows for this build of the table.
	 * @param rows
	 *        The rows the type is taken from, when there are no types. A row without a model type,
	 *        e.g. a persistent object of a technical table, is skipped.
	 * @see ColumnResolution#rowTypes()
	 */
	protected final List<TLStructuredType> resolveRowTypes(RowTypes types, Collection<?> rows) {
		if (!types.isEmpty()) {
			return types.resolve(ColumnResolution.model(types.first()));
		}
		for (Object row : rows) {
			if (row instanceof TLObject object && object.tType() != null) {
				return List.of(object.tType());
			}
		}
		return List.of();
	}

	/**
	 * The types of the rows of a table, as one build of its control sees them: the configured
	 * {@link Config#getTypes() types} or those computed by {@link Config#getTypesExpr()}.
	 *
	 * @see AbstractTableElement#types(Object[])
	 */
	public static final class RowTypes {

		private final List<TLModelPartRef> _configured;

		private final List<TLStructuredType> _computed;

		private RowTypes(List<TLModelPartRef> configured, List<TLStructuredType> computed) {
			_configured = configured;
			_computed = computed;
		}

		/**
		 * The {@link RowTypes} of the given configured type references.
		 */
		static RowTypes configured(List<TLModelPartRef> types) {
			return new RowTypes(types == null ? List.of() : List.copyOf(types), null);
		}

		/**
		 * The {@link RowTypes} of the given computed types.
		 */
		static RowTypes computed(List<TLStructuredType> types) {
			return new RowTypes(null, List.copyOf(types));
		}

		/**
		 * Whether the types are computed by {@link Config#getTypesExpr()}, so that they may differ
		 * from one build of the table to the next.
		 */
		public boolean isComputed() {
			return _computed != null;
		}

		/**
		 * Whether there are no types, so that the row type is derived from the first row.
		 */
		public boolean isEmpty() {
			return _computed != null ? _computed.isEmpty() : _configured.isEmpty();
		}

		/**
		 * The qualified names of the types, in their order.
		 */
		public List<String> qualifiedNames() {
			if (_computed != null) {
				return _computed.stream().map(TLModelUtil::qualifiedName).toList();
			}
			return _configured.stream().map(TLModelPartRef::qualifiedName).toList();
		}

		/**
		 * The types, configured ones resolved in the given model.
		 */
		public List<TLStructuredType> resolve(TLModel model) {
			if (_computed != null) {
				return _computed;
			}
			List<TLStructuredType> result = new ArrayList<>(_configured.size());
			for (TLModelPartRef ref : _configured) {
				result.add(resolveClass(ref, model));
			}
			return result;
		}

		/**
		 * The first type, a configured one resolved in the application model.
		 *
		 * @throws IllegalStateException
		 *         If there are no types.
		 */
		public TLStructuredType first() {
			if (isEmpty()) {
				throw new IllegalStateException("No row types.");
			}
			if (_computed != null) {
				return _computed.get(0);
			}
			return resolveClass(_configured.get(0), null);
		}

		private static TLStructuredType resolveClass(TLModelPartRef ref, TLModel model) {
			try {
				return model == null ? ref.resolveClass() : ref.resolveClass(model);
			} catch (ConfigurationException ex) {
				throw new RuntimeException("Failed to resolve type: " + ref.qualifiedName(), ex);
			}
		}
	}

	/**
	 * Records on the given control how many rows the current user's read rights removed, so that the
	 * UI inspector can explain a table that shows fewer rows than its query found.
	 *
	 * <p>
	 * The count is not information the user is entitled to, therefore it is kept as a
	 * {@link ReactControl#putDiagnostic(String, Object) diagnostic}, which reaches the headless
	 * projection but never the browser. A table from which nothing was removed carries no
	 * {@link #DIAGNOSTIC_HIDDEN_BY_ACCESS} entry at all.
	 * </p>
	 *
	 * @param control
	 *        The control displaying the rows.
	 * @param securityReport
	 *        What the security filter removed from the rows query result.
	 */
	protected static void applyRowDiagnostics(ReactControl control, SecurityFilterReport securityReport) {
		if (securityReport.isEmpty()) {
			control.putDiagnostic(DIAGNOSTIC_HIDDEN_BY_ACCESS, null);
			return;
		}
		Map<String, Object> byType = new LinkedHashMap<>();
		for (Map.Entry<TLStructuredType, Integer> entry : securityReport.droppedByType().entrySet()) {
			byType.put(TLModelUtil.qualifiedName(entry.getKey()), entry.getValue());
		}
		Map<String, Object> hidden = new LinkedHashMap<>();
		hidden.put(HIDDEN_COUNT, Integer.valueOf(securityReport.droppedCount()));
		hidden.put(HIDDEN_BY_TYPE, byType);
		control.putDiagnostic(DIAGNOSTIC_HIDDEN_BY_ACCESS, hidden);
	}

}
