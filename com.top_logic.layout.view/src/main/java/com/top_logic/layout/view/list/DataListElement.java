/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.annotation.defaults.NullDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.Inputs;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.layout.view.command.ActionScopeDefinition;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.dnd.DeclaredDrop;
import com.top_logic.layout.view.dnd.DropArguments;
import com.top_logic.layout.view.element.ContextMenuElement;
import com.top_logic.layout.view.table.RowAsConfig;
import com.top_logic.layout.view.table.RowFunction;
import com.top_logic.layout.view.table.RowKeyConfig;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.util.TLModelPartRef;

/**
 * Declarative {@code <data-list>} element: a selectable, groupable, searchable list of objects in
 * the style of a contact or message list.
 *
 * <p>
 * The rows come from a TL-Script {@link Config#getRows() rows} expression, exactly as
 * {@code <table>} binds its rows: model objects, stored or transient, and values such as
 * dictionaries. An {@link LineConfig#getAttribute() attribute} line resolves against the row
 * object's own type, so it needs a model object. Each row shows an ordered list of {@link LineConfig lines} (the
 * vertical counterpart of a table's columns); its group label is a further expression. The functions
 * of an entry see the {@link Config#getInputs() inputs} of the list beside the row. A row click
 * writes the row object to the two-way {@link Config#getSelection() selection} channel. Search and
 * collapse are client-side. Unlike {@code <table>} this renders a list (design system:
 * {@code tl-list}), not a data grid; unlike {@code <object-list>} it is a selectable picker, not an
 * in-place editor of composite items. For very large sets of objects the table is the element of
 * choice: the list renders all of its rows.
 * </p>
 *
 * <p>
 * In front of the lines a row shows an avatar or an icon ({@link Config#getLeading() leading}),
 * after them metadata text, a badge, or view content instantiated for the row from a template
 * ({@link Config#getTrailing() trailing}).
 * </p>
 *
 * <p>
 * Placed in a {@code <context-menu>}, the list tells the menu the row it is opened on - by a right
 * click, or by the context menu key on the focused row. The commands of the menu read the row from
 * the {@link ContextMenuElement.Config#getTargetChannel() target channel} of the menu; the
 * {@link Config#getSelection() selection} stays as it is.
 * </p>
 *
 * <p>
 * A list that collapses to a strip - and opens as a drawer in a narrow window - stands in a
 * {@code <side-rail>} with one section.
 * </p>
 */
public class DataListElement implements UIElement {

	/** How prominently a {@link LineConfig line} is shown. */
	public enum Emphasis implements ExternallyNamed {

		/** The prominent line (title style). */
		PRIMARY("primary"),

		/** A muted secondary line. */
		SECONDARY("secondary");

		private final String _externalName;

		Emphasis(String externalName) {
			_externalName = externalName;
		}

		@Override
		public String getExternalName() {
			return _externalName;
		}
	}

	/**
	 * When a row's action trigger is shown.
	 *
	 * <p>
	 * The same three answers - and the same touch caveat - as a {@code <panel hover-actions="...">}:
	 * a trigger on every row of a long list is visual noise, so it waits for the pointer or for
	 * keyboard focus. On a touch device there is no pointer, so {@link #HOVER} shows the trigger
	 * there anyway.
	 * </p>
	 */
	public enum RowActions implements ExternallyNamed {

		/** Revealed when the pointer is over the row or something in it has focus. */
		HOVER("hover"),

		/** Always visible. */
		ALWAYS("always"),

		/** Never rendered, whatever is configured. */
		NONE("none");

		private final String _externalName;

		RowActions(String externalName) {
			_externalName = externalName;
		}

		@Override
		public String getExternalName() {
			return _externalName;
		}
	}

	/** Configuration for {@link DataListElement}. */
	@TagName("data-list")
	public interface Config extends UIElement.Config, ActionScopeDefinition, Inputs, RowAsConfig, RowKeyConfig {

		/** Access to the default methods of this interface for the configuration proxy. */
		Lookup LOOKUP = MethodHandles.lookup();

		/** Configuration property name for {@link #getRows()}. */
		String ROWS = "rows";

		/** Configuration property name for {@link #getLines()}. */
		String LINES = "lines";

		/** Configuration property name for {@link #getGroupBy()}. */
		String GROUP_BY = "group-by";

		/** Configuration property name for {@link #getSelection()}. */
		String SELECTION = "selection";

		/** Configuration property name for {@link #getSelectable()}. */
		String SELECTABLE = "selectable";

		/** Configuration property name for {@link #getCount()}. */
		String COUNT = "count";

		/** Configuration property name for {@link #getRowCssClass()}. */
		String ROW_CSS_CLASS = "row-css-class";

		/** Configuration property name for {@link #getCommands()}. */
		String COMMANDS = "commands";

		/** Configuration property name for {@link #getRowCommands()}. */
		String ROW_COMMANDS = "row-commands";

		/** Configuration property name for {@link #getRowChannel()}. */
		String ROW_CHANNEL = "row-channel";

		/** Configuration property name for {@link #getRowActions()}. */
		String ROW_ACTIONS = "row-actions";

		/** Configuration property name for {@link #getObservedTypes()}. */
		String OBSERVED_TYPES = "observed-types";

		/** Configuration property name for {@link #getSearch()}. */
		String SEARCH = "search";

		/** Configuration property name for {@link #getTitle()}. */
		String TITLE = "title";

		/** Configuration property name for {@link #getEmptyText()}. */
		String EMPTY_TEXT = "empty-text";

		/** Configuration property name for {@link #getLeading()}. */
		String LEADING = "leading";

		/** Configuration property name for {@link #getTrailing()}. */
		String TRAILING = "trailing";

		/** Configuration property name for {@link #getDrops()}. */
		String DROPS = "drops";

		/**
		 * The element implementation.
		 *
		 * Hidden in the layout editor: the tag already fixes it, and changing it gives an element
		 * that no longer matches the options shown beside it.
		 */
		@Override
		@Hidden
		@ClassDefault(DataListElement.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * Optional override for the auto-derived personalization key.
		 *
		 * Hidden in the layout editor: the key derived from the view context is the right one, and a
		 * hand-written value silently moves what a user has personalized somewhere else.
		 */
		@Override
		@Hidden
		String getPersonalizationKey();

		/**
		 * TL-Script function computing the row objects (a {@link java.util.Collection}), same as
		 * {@code <table>}'s {@code rows}.
		 */
		@Name(ROWS)
		@Mandatory
		@NonNullable
		Expr getRows();

		/**
		 * References to channels whose values become positional arguments to {@link #getRows()}.
		 *
		 * <p>
		 * The functions of an entry - {@link LineConfig#getValue() text of a line},
		 * {@link #getLeading() leading}, {@link #getTrailing() trailing}, {@link #getGroupBy()
		 * group}, {@link #getRowCssClass() CSS class} and {@link #getSelectable() selectable} - take the
		 * same values after the row, in the same order: <code>row -&gt; ...</code> computes from the
		 * row alone, <code>row -&gt; mode -&gt; ...</code> also from the first input. A new value of an
		 * input computes the entries again, also where the rows stay the same. A deleted object on an
		 * input is passed as <code>null</code>.
		 * </p>
		 */
		@Override
		List<InputRef> getInputs();

		/**
		 * The name of the variable holding the row in the {@link #getRowKey() row key}.
		 *
		 * <p>
		 * Unset, the variable is named {@value RowAsConfig#DEFAULT_ROW_AS}. The other functions of an
		 * entry take the row as their first argument and name it themselves.
		 * </p>
		 */
		@Override
		String getRowAs();

		/**
		 * The lines shown per row, top to bottom - the vertical counterpart of a table's columns.
		 */
		@Name(LINES)
		LinesConfig getLines();

		/**
		 * Optional function of the row and the {@link #getInputs() inputs} computing the group label of
		 * the row. Rows sharing a label sit under one header, in first-appearance order. Empty means no
		 * grouping (a flat list).
		 */
		@Name(GROUP_BY)
		@Nullable
		PolymorphicConfiguration<? extends RowValue> getGroupBy();

		/**
		 * Optional two-way channel holding the selected row object.
		 *
		 * <p>
		 * A row that cannot be {@link #getSelectable() selected} is taken off it again.
		 * </p>
		 */
		@Name(SELECTION)
		@Label("Selection")
		@Format(ChannelRefFormat.class)
		@Nullable
		ChannelRef getSelection();

		/**
		 * Whether a row can be selected: a function of the row.
		 *
		 * <p>
		 * The values of the {@link #getInputs() inputs} follow the row as further arguments, in the
		 * order {@link #getRows()} takes them: <code>row -&gt; ...</code> decides on the row alone,
		 * <code>row -&gt; project -&gt; ...</code> also on the first input. A row the function does
		 * not yield <code>true</code> for is displayed, but a click on it leaves the selection as it
		 * is. The commands of the row and the content of its {@link #getTrailing() template} stay
		 * available.
		 * </p>
		 *
		 * <p>
		 * Evaluated again whenever an input, the row object or an object of the
		 * {@link #getObservedTypes() observed types} changes. A selected row that cannot be selected
		 * any more is taken out of the selection and off the {@link #getSelection() selection}
		 * channel, as is one another element writes to the channel. No other row is selected in its
		 * place.
		 * </p>
		 *
		 * <p>
		 * Example: <code>row -&gt; $row.get(`demo.tickets:Ticket#status`) !=
		 * `demo.tickets:TicketStatus#closed`</code> leaves closed tickets out of the selection.
		 * </p>
		 *
		 * <p>
		 * Unset (the default), every row can be selected.
		 * </p>
		 */
		@Name(SELECTABLE)
		@Nullable
		PolymorphicConfiguration<? extends RowCondition> getSelectable();

		/**
		 * Optional channel receiving how many rows the list shows, written whenever the rows change.
		 *
		 * <p>
		 * What a section around the list reads to put a number beside its title. The list counts
		 * what it already has on the server, so the number is right before the first paint.
		 * </p>
		 */
		@Name(COUNT)
		@Label("Count")
		@Format(ChannelRefFormat.class)
		@Nullable
		ChannelRef getCount();

		/**
		 * Optional function of the row and the {@link #getInputs() inputs} computing extra CSS classes
		 * for the row element.
		 *
		 * <p>
		 * The hook a view needs to show a row's <em>state</em> rather than only its text - a done
		 * step, a failed import, an overdue item. The result is written onto the row as it comes,
		 * so several classes are a space-separated string; what they look like is the application
		 * theme's business.
		 * </p>
		 *
		 * <p>
		 * Not {@link #getCssClass() css-class}, which every view element has and which is the one
		 * class of the list's root element.
		 * </p>
		 */
		@Name(ROW_CSS_CLASS)
		@Label("Row CSS class")
		@Nullable
		PolymorphicConfiguration<? extends RowCssClass> getRowCssClass();

		/**
		 * Header buttons, rendered above the list. Each is a standard view command - a
		 * {@code <generic-command>} composing any actions (execute-script, open-dialog, write-channel,
		 * with-transaction, ...), with the usual label, image, tooltip, executability and input. A list of
		 * documents, for example, configures one command that clears the {@link #getSelection()
		 * selection} channel to start a new document.
		 */
		@Name(COMMANDS)
		@EntryTag("command")
		@TreeProperty
		List<PolymorphicConfiguration<? extends ViewCommand>> getCommands();

		/**
		 * Commands offered on a single row, in a menu opened from the row itself.
		 *
		 * <p>
		 * Each is the same {@code <generic-command>} a header {@link #getCommands() command} is,
		 * with the same label, image, clique, tooltip, executability and action chain - a rename
		 * behind an {@code <open-dialog>}, a delete behind a {@code <confirm>}. The row it was
		 * opened on reaches the command through the {@link #getRowChannel() row channel}, which is
		 * what a command names in its {@code inputs}: the scripts of its chain and its
		 * {@code <executability>} rules see the row as a variable named after the channel, and the
		 * rules re-evaluate before the menu opens.
		 * </p>
		 *
		 * <p>
		 * Rendered by the application's own context menu, so the entries look like every other menu
		 * in it and answer the same keys. A list placed where there is no menu to open - outside an
		 * {@code <app-shell>} - renders no trigger rather than a broken one.
		 * </p>
		 */
		@Name(ROW_COMMANDS)
		@EntryTag("command")
		@TreeProperty
		List<PolymorphicConfiguration<? extends ViewCommand>> getRowCommands();

		/**
		 * Name of the local channel a {@link #getRowCommands() row command} reads its row from.
		 *
		 * <p>
		 * Registered by this list and visible only inside it. Rename it only to avoid a clash with a
		 * channel of the enclosing view.
		 * </p>
		 */
		@Name(ROW_CHANNEL)
		@Label("Row channel")
		@StringDefault("row")
		String getRowChannel();

		/**
		 * When a row shows the trigger that opens its {@link #getRowCommands() commands}.
		 */
		@Name(ROW_ACTIONS)
		@Label("Row actions")
		RowActions getRowActions();


		/**
		 * Types whose object changes (create / update / delete) re-run {@link #getRows()}, so the
		 * list refreshes automatically.
		 */
		@Name(OBSERVED_TYPES)
		@Format(TLModelPartRef.CommaSeparatedTLModelPartRefs.class)
		List<TLModelPartRef> getObservedTypes();

		/**
		 * Whether the list shows a search field (client-side filter on the row text).
		 */
		@Name(SEARCH)
		@Label("Search")
		@BooleanDefault(true)
		boolean getSearch();

		/**
		 * The header title shown above the list.
		 */
		@Name(TITLE)
		@Label("Title")
		@Nullable
		ResKey getTitle();

		/**
		 * The text shown when the list is empty.
		 */
		@Name(EMPTY_TEXT)
		@Label("Empty text")
		@Nullable
		ResKey getEmptyText();

		/**
		 * What stands in front of the lines of a row: an avatar or an icon.
		 */
		@Name(LEADING)
		@Label("Leading")
		LeadingConfig getLeading();

		/**
		 * What stands after the lines of a row: metadata text, a badge, or view content instantiated
		 * for the row from a template.
		 */
		@Name(TRAILING)
		@Label("Trailing")
		@TreeProperty
		TrailingConfig getTrailing();

		/**
		 * What this list does with files dragged from outside the browser and dropped on it as a
		 * whole or on one of its rows.
		 *
		 * <p>
		 * A file is processed by the first entry that accepts it at the place of the drop, and after
		 * all entries by the {@link #getCommands() commands} of the list that take dropped files.
		 * Empty (default) leaves the files to those commands.
		 * </p>
		 */
		@Name(DROPS)
		@DefaultContainer
		@TreeProperty
		List<DataListDropOperationConfig> getDrops();

		/**
		 * A {@link #getDrops() drop} runs its actions with the {@link DropArguments arguments} of
		 * its signature.
		 */
		@Override
		default ActionScope actionScope(ConfigurationItem part, ActionScope outer) {
			ActionScope drop = DropArguments.scopeOf(part, getDrops(), config -> config.getTarget().signature());
			return drop != null ? drop : outer;
		}

		/**
		 * Computation of a value shown for a row of a {@link DataListElement}: its group label, the
		 * name its avatar stands for, the text of a line or of what stands after the lines.
		 */
		interface RowValue {

			/**
			 * The value shown for the given row.
			 *
			 * @param row
			 *        The row object.
			 * @param inputs
			 *        The values of the {@link Config#getInputs() inputs} of the list, in their order.
			 * @return The value, shown by its label: a number in the number format of the user,
			 *         any other value by its label. <code>null</code> for an empty text.
			 */
			Object getValue(Object row, Object... inputs);

		}

		/**
		 * Computation of the extra CSS classes of a row of a {@link DataListElement}.
		 *
		 * @see Config#getRowCssClass()
		 */
		interface RowCssClass {

			/**
			 * The extra CSS classes of the given row.
			 *
			 * @param row
			 *        The row object.
			 * @param inputs
			 *        The values of the {@link Config#getInputs() inputs} of the list, in their order.
			 * @return The CSS classes, several separated by space, <code>null</code> for none.
			 */
			String getCssClass(Object row, Object... inputs);

		}

		/**
		 * A condition on a row of a {@link DataListElement}.
		 *
		 * @see Config#getSelectable()
		 */
		interface RowCondition {

			/**
			 * Whether the given row fulfills the condition.
			 *
			 * @param row
			 *        The row object.
			 * @param inputs
			 *        The values of the {@link Config#getInputs() inputs} of the list, in their order.
			 */
			boolean test(Object row, Object... inputs);

		}

		/**
		 * Computation of the picture or icon in front of a row of a {@link DataListElement}.
		 *
		 * @see LeadingConfig#getImage()
		 */
		interface RowImage {

			/**
			 * The picture or icon of the given row.
			 *
			 * @param row
			 *        The row object.
			 * @param inputs
			 *        The values of the {@link Config#getInputs() inputs} of the list, in their order.
			 * @return The icon or picture, <code>null</code> for none. A TL-Script may return the
			 *         encoded form of an icon, e.g. <code>css:fas fa-user</code>, image data, or
			 *         an object whose icon is shown.
			 */
			ThemeImage getImage(Object row, Object... inputs);

		}
	}

	/** Container for the {@link LineConfig lines} of a {@link DataListElement}. */
	public interface LinesConfig extends ConfigurationItem {

		/** The lines to display, top to bottom. */
		@DefaultContainer
		List<LineConfig> getLines();
	}

	/**
	 * How the {@link TrailingConfig trailing} value of a row is shown.
	 */
	public enum TrailingDisplay implements ExternallyNamed {

		/** As metadata text, e.g. a date. */
		TEXT("text"),

		/**
		 * As a badge, a count or a short status. An empty value or {@code 0} shows no badge.
		 */
		BADGE("badge");

		private final String _externalName;

		TrailingDisplay(String externalName) {
			_externalName = externalName;
		}

		@Override
		public String getExternalName() {
			return _externalName;
		}
	}

	/**
	 * Configuration of what stands in front of the lines of a row: an avatar showing a picture or
	 * the initials of a name, or an icon.
	 *
	 * <p>
	 * Without {@link #getName() name} and {@link #getImage() image}, or where both yield nothing
	 * for a row, nothing stands there.
	 * </p>
	 */
	public interface LeadingConfig extends ConfigurationItem {

		/** Configuration property name for {@link #getName()}. */
		String NAME = "name";

		/** Configuration property name for {@link #getImage()}. */
		String IMAGE = "image";

		/**
		 * A function of the row and the {@link Config#getInputs() inputs} of the list computing the
		 * name the avatar stands for: the source of its initials and of its color category, and its
		 * name for assistive technology. The result is shown by its label.
		 */
		@Name(NAME)
		@Nullable
		PolymorphicConfiguration<? extends Config.RowValue> getName();

		/**
		 * A function of the row and the {@link Config#getInputs() inputs} of the list computing the
		 * picture or icon of the row.
		 *
		 * <p>
		 * The result is an icon - e.g. the value of an attribute of type {@code tl.core:Icon} -, the
		 * text of an icon resource, e.g. {@code "css:fas fa-user"}, image data: a value of type
		 * {@code tl.core:Binary} with an image content type ({@code image/...}) of at most 32 KB, or
		 * an object, standing for its icon. An icon of an icon font is shown as icon; a picture is
		 * shown in the avatar. Without a result, the avatar shows the initials of the
		 * {@link #getName() name}.
		 * </p>
		 */
		@Name(IMAGE)
		@Nullable
		PolymorphicConfiguration<? extends Config.RowImage> getImage();
	}

	/**
	 * Configuration of what stands after the lines of a row: metadata text, a badge, or view
	 * content instantiated for the row from a template.
	 *
	 * <p>
	 * The short form shows a value: an {@link #getAttribute() attribute} of the row object or a
	 * {@link #getValue() computed value}, like the one of a {@link LineConfig line}, as text or as a
	 * badge ({@link #getDisplay() display}).
	 * </p>
	 *
	 * <p>
	 * Where the application needs more - a status in its color, with a tooltip explaining it - the
	 * {@link #getContent() template} gives view content of its own, instantiated for each row with
	 * the row object on the {@link #getElementChannel() element channel}:
	 * </p>
	 *
	 * <pre>
	 * &lt;trailing element-channel="item"&gt;
	 *   &lt;view-ref view="item-state.view.xml"&gt;
	 *     &lt;bind channel="item" to="item"/&gt;
	 *   &lt;/view-ref&gt;
	 * &lt;/trailing&gt;
	 * </pre>
	 *
	 * <p>
	 * With a template, the short form is ignored. A click on interactive content of the template (a
	 * button, say) does not select the row; the search of the list matches the lines of a row, not
	 * the content of its template.
	 * </p>
	 */
	public interface TrailingConfig extends ConfigurationItem {

		/** Configuration property name for {@link #getAttribute()}. */
		String ATTRIBUTE = "attribute";

		/** Configuration property name for {@link #getValue()}. */
		String VALUE = "value";

		/** Configuration property name for {@link #getDisplay()}. */
		String DISPLAY = "display";

		/** Configuration property name for {@link #getElementChannel()}. */
		String ELEMENT_CHANNEL = "element-channel";

		/** Configuration property name for {@link #getContent()}. */
		String CONTENT = "content";

		/**
		 * The model attribute shown. Use {@link #getValue()} instead for a computed value, and for a
		 * row that is no model object, e.g. a dictionary.
		 *
		 * <p>
		 * Ignored with a {@link #getContent() template}.
		 * </p>
		 */
		@Name(ATTRIBUTE)
		@Nullable
		String getAttribute();

		/**
		 * A function of the row and the {@link Config#getInputs() inputs} of the list computing the
		 * value shown - a formatted date, a count.
		 *
		 * <p>
		 * Ignored with a {@link #getContent() template}, which shows more than a value: a status in
		 * its color with a tooltip, say.
		 * </p>
		 */
		@Name(VALUE)
		@Nullable
		PolymorphicConfiguration<? extends Config.RowValue> getValue();

		/**
		 * How the {@link #getAttribute() attribute} or {@link #getValue() value} is shown.
		 *
		 * <p>
		 * Ignored with a {@link #getContent() template}.
		 * </p>
		 */
		@Name(DISPLAY)
		TrailingDisplay getDisplay();

		/**
		 * Name of the channel publishing the row object to the {@link #getContent() template}.
		 */
		@Name(ELEMENT_CHANNEL)
		@StringDefault("element")
		String getElementChannel();

		/**
		 * The view content instantiated once per row, with the row object published on the
		 * {@link #getElementChannel() element channel}, and shown after the lines of the row.
		 *
		 * <p>
		 * Ordinary view content: typically a {@code <view-ref>} binding the element channel, or
		 * elements written inline. Multiple entries are stacked vertically. Given, it takes the
		 * place of the short form {@link #getAttribute() attribute} / {@link #getValue() value}.
		 * </p>
		 *
		 * @implNote Keyed by {@link UIElement.Config#ID} so that a same-path overlay can address
		 *           an element.
		 */
		@Key(UIElement.Config.ID)
		@Name(CONTENT)
		@DefaultContainer
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<UIElement.Config> getContent();
	}

	/** Configuration for a single line of a row - like a table {@code <column>}, but stacked. */
	@TagName("line")
	public interface LineConfig extends ConfigurationItem {

		/** Configuration property name for {@link #getAttribute()}. */
		String ATTRIBUTE = "attribute";

		/** Configuration property name for {@link #getValue()}. */
		String VALUE = "value";

		/** Configuration property name for {@link #getEmphasis()}. */
		String EMPHASIS = "emphasis";

		/** Configuration property name for {@link #getMarkInvisible()}. */
		String MARK_INVISIBLE = "mark-invisible";

		/**
		 * The model attribute shown on this line (the normal case). Use {@link #getValue()} instead
		 * for a computed line, and for a row that is no model object, e.g. a dictionary.
		 */
		@Name(ATTRIBUTE)
		@Nullable
		String getAttribute();

		/**
		 * A function of the row and the {@link Config#getInputs() inputs} of the list computing this
		 * line's text - a computed line (a formatted value, a count) that a plain
		 * {@link #getAttribute() attribute} cannot express.
		 */
		@Name(VALUE)
		@Nullable
		PolymorphicConfiguration<? extends Config.RowValue> getValue();

		/**
		 * How prominently the line is shown. Unset means the first line is {@link Emphasis#PRIMARY}
		 * and the rest {@link Emphasis#SECONDARY}.
		 */
		@Name(EMPHASIS)
		@Nullable
		@NullDefault
		Emphasis getEmphasis();

		/**
		 * Whether the line names every invisible character by its code where it stands.
		 *
		 * <p>
		 * For a text from outside the application: a character that turns the writing direction would
		 * otherwise change how the line reads.
		 * </p>
		 */
		@Name(MARK_INVISIBLE)
		@Label("Mark invisible characters")
		boolean getMarkInvisible();
	}

	private final Config _config;

	private final List<ViewCommand> _commands = new ArrayList<>();

	private final List<ViewCommand.Config> _commandConfigs = new ArrayList<>();

	private final List<ViewCommand> _rowCommands = new ArrayList<>();

	private final List<ViewCommand.Config> _rowCommandConfigs = new ArrayList<>();

	/** The {@link TrailingConfig#getContent() template} after the lines of a row, empty for none. */
	private final List<UIElement> _trailingContent;

	/** The functions computing what a row shows. */
	private final RowFunctions _rowFunctions;

	/** The declared {@link Config#getDrops() drops} with their actions, in declaration order. */
	private final List<DeclaredDrop> _drops;

	/**
	 * The functions of a {@link DataListElement} computing what a row shows and whether it can be
	 * selected.
	 *
	 * @param groupBy
	 *        See {@link Config#getGroupBy()}, <code>null</code> for none.
	 * @param cssClass
	 *        See {@link Config#getRowCssClass()}, <code>null</code> for none.
	 * @param leadingName
	 *        See {@link LeadingConfig#getName()}, <code>null</code> for none.
	 * @param leadingImage
	 *        See {@link LeadingConfig#getImage()}, <code>null</code> for none.
	 * @param trailingValue
	 *        See {@link TrailingConfig#getValue()}, <code>null</code> for none.
	 * @param lineValues
	 *        The {@link LineConfig#getValue() values} of the configured lines, in the order of the
	 *        lines, <code>null</code> for a line without value.
	 * @param selectable
	 *        See {@link Config#getSelectable()}, <code>null</code> for none.
	 * @param rowKey
	 *        See {@link Config#getRowKey()}, never <code>null</code>.
	 */
	record RowFunctions(Config.RowValue groupBy, Config.RowCssClass cssClass, Config.RowValue leadingName,
			Config.RowImage leadingImage, Config.RowValue trailingValue, List<Config.RowValue> lineValues,
			Config.RowCondition selectable, RowFunction<Object> rowKey) {

		/**
		 * Instantiates the functions of the given configuration.
		 */
		static RowFunctions create(InstantiationContext context, Config config) {
			LeadingConfig leading = config.getLeading();
			TrailingConfig trailing = config.getTrailing();
			List<Config.RowValue> lineValues = new ArrayList<>();
			LinesConfig lines = config.getLines();
			if (lines != null) {
				for (LineConfig line : lines.getLines()) {
					lineValues.add(context.getInstance(line.getValue()));
				}
			}
			return new RowFunctions(
				context.getInstance(config.getGroupBy()),
				context.getInstance(config.getRowCssClass()),
				leading == null ? null : context.getInstance(leading.getName()),
				leading == null ? null : context.getInstance(leading.getImage()),
				trailing == null ? null : context.getInstance(trailing.getValue()),
				lineValues,
				context.getInstance(config.getSelectable()),
				RowFunction.rowKey(context, config));
		}

	}

	/** Creates a {@link DataListElement}. */
	@CalledByReflection
	public DataListElement(InstantiationContext context, Config config) {
		_config = config;
		String cssClass = config.getCssClass();
		if (cssClass != null && cssClass.contains("->")) {
			// The css-class of an element is the class of its root; a function of a row there would put
			// the script text on the list and give no row a class.
			context.error("The css-class of a <data-list> is the class of the list itself, but '"
				+ cssClass + "' is a function of a row. Rename the property to "
				+ Config.ROW_CSS_CLASS + ".");
		}
		// Instantiate the commands here, where an InstantiationContext is available.
		instantiate(context, config.getCommands(), _commands, _commandConfigs);
		instantiate(context, config.getRowCommands(), _rowCommands, _rowCommandConfigs);
		TrailingConfig trailing = config.getTrailing();
		_trailingContent = trailing == null ? Collections.emptyList()
			: trailing.getContent().stream().map(context::getInstance).collect(Collectors.toList());
		_rowFunctions = RowFunctions.create(context, config);
		_drops = DeclaredDrop.compileAll(context, config.getDrops(), drop -> drop.getTarget().signature());
	}

	private static void instantiate(InstantiationContext context,
			List<PolymorphicConfiguration<? extends ViewCommand>> configs,
			List<ViewCommand> commands, List<ViewCommand.Config> commandConfigs) {
		for (PolymorphicConfiguration<? extends ViewCommand> commandConfig : configs) {
			ViewCommand command = context.getInstance(commandConfig);
			if (command != null && commandConfig instanceof ViewCommand.Config cmdConfig) {
				commands.add(command);
				commandConfigs.add(cmdConfig);
			}
		}
	}

	@Override
	public List<ChildGroup> getChildGroups() {
		return List.of(ChildGroup.elements(_trailingContent));
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		return new DataListControl(context, _config, _rowFunctions, _commands, _commandConfigs, _rowCommands,
			_rowCommandConfigs, _trailingContent, _drops);
	}
}
