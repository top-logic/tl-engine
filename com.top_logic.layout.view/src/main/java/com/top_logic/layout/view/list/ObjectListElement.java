/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import java.util.function.Function;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.layout.view.channel.InputFunction;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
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
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.layout.ReactGridControl;
import com.top_logic.layout.react.control.layout.ReactLayoutControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.layout.ReactStackControl.StackAlign;
import com.top_logic.layout.react.control.layout.ReactStackControl.StackDirection;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.Inputs;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.layout.view.command.ActionScopeDefinition;
import com.top_logic.layout.view.command.ActionScopes;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.command.ViewCommands;
import com.top_logic.layout.view.element.GridOptions;
import com.top_logic.layout.view.model.DisplayedInputs;
import com.top_logic.layout.view.model.ObservedTypes;
import com.top_logic.layout.view.model.RowSourceObserver;
import com.top_logic.layout.view.security.AccessCheck;
import com.top_logic.layout.view.security.CommandAccess;
import com.top_logic.layout.view.table.RowFunction;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.table.SelectionMode;

/**
 * Declarative {@link UIElement} repeating a content template over a computed list of model objects
 * (the {@code <object-list>} tag) - e.g. the comments of a ticket rendered as a conversation, or
 * the products of a catalogue rendered as a card grid.
 *
 * <p>
 * The element is model-agnostic: it is bound to any number of {@link Config#getInputs() inputs} plus
 * three functions over their values - the {@link Config#getItems() element lookup}, the
 * {@link Config#getLink() link function} that attaches a newly created element, and the
 * {@link Config#getRemove() remove function} that detaches an element. Any containment style works:
 * a composite reference, a back-reference on the element, an association, or a plain query - the
 * functions decide.
 * </p>
 *
 * <p>
 * For each element, the {@link Config#getItem() item content} is instantiated with the element
 * published on a local channel ({@link Config#getElementChannel()}), so the content typically binds
 * a {@code <form input="...">} over the element. Behind the items, the
 * {@link Config#getNewElement() new-element content} is instantiated once, bound to a channel
 * ({@link Config#getNewElementChannel()}) holding a fresh transient element of
 * {@link Config#getElementType()}; a command chain with {@code <store-form-state/>} and
 * {@link LinkElementAction &lt;link-element&gt;} persists it. Inside the item content,
 * {@link RemoveElementAction &lt;remove-element&gt;} detaches the item.
 * </p>
 *
 * <p>
 * Both slots hold ordinary view content, so the per-element layout is not a bespoke template but a
 * regular {@link UIElement}: typically a {@link com.top_logic.layout.view.ReferenceElement
 * &lt;view-ref&gt;} to an external {@code .view.xml} that binds the element channel and declares its
 * own display channels (e.g. author, date), or any element inline.
 * </p>
 *
 * <p>
 * The elements are arranged as the {@link Config#getLayout() layout} says, a column by default and
 * a responsive grid where a card per element is wanted. The arrangement covers the elements alone:
 * the {@link Config#getEmptyText() empty text} and the new-element content follow it as a whole,
 * rather than taking a place among the elements.
 * </p>
 *
 * <pre>
 * &lt;object-list
 *   inputs="catalogue"
 *   items="$catalogue.get(`demo:Catalogue#products`)"
 *   layout="grid"
 *   max-columns="4"
 *   min-column-width="18rem"
 * &gt;
 *   &lt;item&gt;
 *     &lt;view-ref view="catalogue/product-card.view.xml"&gt;
 *       &lt;bind channel="product" to="element"/&gt;
 *     &lt;/view-ref&gt;
 *   &lt;/item&gt;
 * &lt;/object-list&gt;
 * </pre>
 *
 * <p>
 * With a {@link Config#getSelection() selection channel}, the elements are selectable like the
 * entries of a list box: clicking an element writes its object to the channel, and the element of
 * the object the channel holds is displayed as selected. Without one, the list only displays its
 * elements.
 * </p>
 *
 * <pre>
 * &lt;object-list
 *   inputs="catalogue"
 *   items="$catalogue.get(`demo:Catalogue#products`)"
 *   selection="product"
 * &gt;
 *   &lt;item&gt;
 *     &lt;text input="element"/&gt;
 *   &lt;/item&gt;
 * &lt;/object-list&gt;
 * </pre>
 *
 * <p>
 * With an {@link Config#getOnActivate() activation command}, an element is opened by the user and the
 * command runs with it - an entry page listing the projects to choose from, say. Without a selection
 * channel, a click on the element opens it; with one, a click selects it, and a double-click,
 * {@code Enter} or the element's open button opens it.
 * </p>
 *
 * <pre>
 * &lt;object-list
 *   inputs="catalogue"
 *   items="$catalogue.get(`demo:Catalogue#products`)"
 *   layout="grid"
 * &gt;
 *   &lt;item&gt;
 *     &lt;view-ref view="catalogue/product-card.view.xml"&gt;
 *       &lt;bind channel="product" to="element"/&gt;
 *     &lt;/view-ref&gt;
 *   &lt;/item&gt;
 *   &lt;on-activate class="com.top_logic.layout.view.command.GenericViewCommand"&gt;
 *     &lt;show-object/&gt;
 *   &lt;/on-activate&gt;
 * &lt;/object-list&gt;
 * </pre>
 *
 * <p>
 * The displayed list follows the model: changes to an input, to displayed elements, or to objects of
 * the {@link Config#getObservedTypes() observed types} re-run the element lookup; unchanged elements
 * keep their controls (including edit state).
 * </p>
 */
@InApp
public class ObjectListElement implements UIElement {

	/**
	 * CSS class of the element the client places around each item, carrying its 0-based position as
	 * the CSS custom property {@code --item-index}.
	 *
	 * <p>
	 * An application styles the items of every list through this class, a staggered entrance
	 * animation composed from the position being the case it is meant for.
	 * </p>
	 */
	public static final String ITEM_CSS_CLASS = "tlObjectList__item";

	/**
	 * How an {@link ObjectListElement} arranges its elements.
	 */
	public enum Layout implements ExternallyNamed {

		/** One element below the other, each of them as wide as the list. */
		LIST("list"),

		/** As many elements next to each other as fit, reflowing with the available width. */
		GRID("grid");

		private final String _externalName;

		Layout(String externalName) {
			_externalName = externalName;
		}

		@Override
		public String getExternalName() {
			return _externalName;
		}

		/**
		 * Creates the control arranging the elements of a list this way, with each element wrapped
		 * in an item of the class {@link ObjectListElement#ITEM_CSS_CLASS}.
		 *
		 * <p>
		 * The container holds the repeated elements and nothing else, so that only they take a
		 * place in the arrangement. It starts out empty: what it displays is built while the list
		 * follows its model.
		 * </p>
		 *
		 * @param context
		 *        The context the control is created in.
		 * @param options
		 *        The options of the arrangement; of those, a list takes the space between the
		 *        elements and the width they are bounded to, the column options being a grid's.
		 */
		public ReactLayoutControl createContainer(ReactContext context, GridOptions options) {
			ReactLayoutControl result = switch (this) {
				case GRID -> new ReactGridControl(context, options.getMinColumnWidth(), options.getMaxColumns(),
					options.getGap(), List.of());
				case LIST -> new ReactStackControl(context, StackDirection.COLUMN, options.getGap(),
					StackAlign.STRETCH, false, List.of());
			};
			result.setItemClass(ITEM_CSS_CLASS);
			result.setMaxWidth(options.getMaxWidth());
			return result;
		}
	}

	/**
	 * Configuration for {@link ObjectListElement}.
	 */
	@TagName("object-list")
	@TypeIcon("css:bi bi-list-ul")
	public interface Config extends UIElement.Config, Inputs, GridOptions, ElementAsConfig, ActionScopeDefinition {

		/** Access to the default methods of this interface for the configuration proxy. */
		Lookup LOOKUP = MethodHandles.lookup();

		/** Configuration name for {@link #getLayout()}. */
		String LAYOUT = "layout";

		/** Configuration name for {@link #getItems()}. */
		String ITEMS = "items";

		/** Configuration name for {@link #getLink()}. */
		String LINK = "link";

		/** Configuration name for {@link #getRemove()}. */
		String REMOVE = "remove";

		/** Configuration name for {@link #getLinkAccess()}. */
		String LINK_ACCESS = "link-access";

		/** Configuration name for {@link #getRemoveAccess()}. */
		String REMOVE_ACCESS = "remove-access";

		/** Configuration name for {@link #getElementType()}. */
		String ELEMENT_TYPE = "element-type";

		/** Configuration name for {@link #getObservedTypes()}. */
		String OBSERVED_TYPES = "observed-types";

		/** Configuration name for {@link #getElementChannel()}. */
		String ELEMENT_CHANNEL = "element-channel";

		/** Configuration name for {@link #getNewElementChannel()}. */
		String NEW_ELEMENT_CHANNEL = "new-element-channel";

		/** Configuration name for {@link #getItem()}. */
		String ITEM = "item";

		/** Configuration name for {@link #getNewElement()}. */
		String NEW_ELEMENT = "new-element";

		/** Configuration name for {@link #getEmptyText()}. */
		String EMPTY_TEXT = "empty-text";

		/** Configuration name for {@link #getSelection()}. */
		String SELECTION = "selection";

		/** Configuration name for {@link #getSelectionMode()}. */
		String SELECTION_MODE = "selection-mode";

		/** Configuration name for {@link #getSelectable()}. */
		String SELECTABLE = "selectable";

		/** Configuration name for {@link #getOnActivate()}. */
		String ON_ACTIVATE = "on-activate";

		/** Configuration name for {@link #getActivationButton()}. */
		String ACTIVATION_BUTTON = "activation-button";

		@Override
		@ClassDefault(ObjectListElement.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * How the elements are arranged.
		 *
		 * <p>
		 * A list places one element below the other, a grid places as many next to each other as
		 * fit. The grid options apply to a grid only, except for the space between the elements,
		 * which separates them in either arrangement.
		 * </p>
		 */
		@Name(LAYOUT)
		Layout getLayout();

		/**
		 * TL-Script expression computing the displayed elements from the values of the inputs.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by their {@code as} names. It is evaluated again whenever an input
		 * changes, so the displayed elements follow what the inputs hold. An input whose object was
		 * deleted meanwhile has no value.
		 * </p>
		 */
		@Name(ITEMS)
		@Mandatory
		PolymorphicConfiguration<? extends InputFunction> getItems();

		/**
		 * TL-Script expression attaching a newly composed element.
		 *
		 * <p>
		 * Run by {@link LinkElementAction &lt;link-element&gt;} in a transaction. The expression
		 * sees the values of the {@link #getInputs() inputs} as variables named after their
		 * channels, or by their {@code as} names, and the element as the variable
		 * {@value ElementAsConfig#DEFAULT_ELEMENT_AS}, or by the name given with
		 * {@value ElementAsConfig#ELEMENT_AS}. The element is the new-element template's transient
		 * object; the expression is responsible for making it persistent (e.g. via a non-transient
		 * copy) and attaching it where it belongs:
		 * </p>
		 *
		 * <pre>
		 * $ticket.add(`my:Ticket#comments`, $element.copy(transient: false))
		 * </pre>
		 */
		@Name(LINK)
		@Supplies(value = ElementAsConfig.DEFAULT_ELEMENT_AS, renamedBy = ElementAsConfig.ELEMENT_AS)
		PolymorphicConfiguration<? extends ItemFunction> getLink();

		/**
		 * TL-Script expression detaching an element.
		 *
		 * <p>
		 * Run by {@link RemoveElementAction &lt;remove-element&gt;} in a transaction. The expression
		 * sees the values of the {@link #getInputs() inputs} and the element, as the
		 * {@link #getLink() link expression} does.
		 * </p>
		 */
		@Name(REMOVE)
		@Supplies(value = ElementAsConfig.DEFAULT_ELEMENT_AS, renamedBy = ElementAsConfig.ELEMENT_AS)
		PolymorphicConfiguration<? extends ItemFunction> getRemove();

		/**
		 * What {@link #getLink() linking} an element does in the model, checked in the model access
		 * rights of the current user before a {@link LinkElementAction &lt;link-element&gt;} runs.
		 *
		 * <p>
		 * The same checks a command declares in its {@link ViewCommand.Config#getAccess() access}:
		 * {@code <operation>} and {@code <create>}. Their scripts see the values of the
		 * {@link #getInputs() inputs} and the element, like the {@link #getLink() link expression}.
		 * A command running {@code <link-element/>} brings these checks as its own rule, so it is
		 * hidden or disabled where the link would be refused. Without a check, linking is not
		 * checked here.
		 * </p>
		 *
		 * <pre>
		 * &lt;link-access&gt;
		 *   &lt;create in="$ticket" reference="my:Ticket#comments"/&gt;
		 * &lt;/link-access&gt;
		 * </pre>
		 */
		@Name(LINK_ACCESS)
		@Supplies(value = ElementAsConfig.DEFAULT_ELEMENT_AS, renamedBy = ElementAsConfig.ELEMENT_AS)
		List<PolymorphicConfiguration<? extends AccessCheck>> getLinkAccess();

		/**
		 * What {@link #getRemove() removing} an element does in the model, checked like the
		 * {@link #getLinkAccess() link access} before a
		 * {@link RemoveElementAction &lt;remove-element&gt;} runs.
		 *
		 * <pre>
		 * &lt;remove-access&gt;
		 *   &lt;operation name="Delete" object="$comment" type="my:Comment"/&gt;
		 * &lt;/remove-access&gt;
		 * </pre>
		 */
		@Name(REMOVE_ACCESS)
		@Supplies(value = ElementAsConfig.DEFAULT_ELEMENT_AS, renamedBy = ElementAsConfig.ELEMENT_AS)
		List<PolymorphicConfiguration<? extends AccessCheck>> getRemoveAccess();

		/**
		 * The checks of the {@link #getLinkAccess() link access} and the
		 * {@link #getRemoveAccess() remove access} see the values of the inputs and the element.
		 * The {@link #getOnActivate() activation command} runs with the activated element as its
		 * main argument, named like the element.
		 */
		@Override
		default ActionScope actionScope(ConfigurationItem part, ActionScope outer) {
			if (ActionScopes.contains(getLinkAccess(), part) || ActionScopes.contains(getRemoveAccess(), part)) {
				return accessScope(this);
			}
			if (part != null && part == getOnActivate()) {
				return ActionScope.single(elementName(this));
			}
			return outer;
		}

		/**
		 * The type of the transient element created for the new-element template.
		 */
		@Name(ELEMENT_TYPE)
		TLModelPartRef getElementType();

		/**
		 * Types whose object changes (create / update / delete) trigger a re-evaluation of the
		 * {@link #getItems() element lookup}, so the list refreshes automatically.
		 *
		 * <p>
		 * When empty, the {@link #getElementType() element type} is observed.
		 * </p>
		 */
		@Name(OBSERVED_TYPES)
		@Format(TLModelPartRef.CommaSeparatedTLModelPartRefs.class)
		List<TLModelPartRef> getObservedTypes();

		/**
		 * Name of the channel publishing the current element to the item template.
		 */
		@Name(ELEMENT_CHANNEL)
		@StringDefault("element")
		String getElementChannel();

		/**
		 * Name of the channel publishing the transient element to the new-element template.
		 */
		@Name(NEW_ELEMENT_CHANNEL)
		@StringDefault("new-element")
		String getNewElementChannel();

		/**
		 * The content instantiated once per list element, with the element published on the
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
		@Name(ITEM)
		@Mandatory
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<UIElement.Config> getItem();

		/**
		 * The content instantiated once behind the items for entering a new element, with the fresh
		 * transient element published on the {@link #getNewElementChannel() new-element channel};
		 * omitted for a read-only list.
		 *
		 * <p>
		 * Displayed while every input holds a value, because an element is composed to be attached
		 * somewhere. Ordinary view content, like {@link #getItem()}.
		 * </p>
		 *
		 * @implNote Keyed by {@link UIElement.Config#ID} so that a same-path overlay can address
		 *           an element.
		 */
		@Key(UIElement.Config.ID)
		@Name(NEW_ELEMENT)
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<UIElement.Config> getNewElement();

		/**
		 * Text displayed instead of items when the list is empty.
		 */
		@Name(EMPTY_TEXT)
		ResKey getEmptyText();

		/**
		 * Optional {@link ViewChannel} the object of the selected element is written to.
		 *
		 * <p>
		 * The element of the object the channel holds is displayed as selected. The object of an
		 * element that is not {@link #getSelectable() selectable} is taken off the channel again.
		 * Without a selection channel, the elements are not selectable.
		 * </p>
		 */
		@Name(SELECTION)
		@Format(ChannelRefFormat.class)
		ChannelRef getSelection();

		/**
		 * Whether the user may select one element at a time, or any number of them.
		 *
		 * <p>
		 * {@link SelectionMode#SINGLE} (the default) replaces the selection with every click, and a
		 * click on the selected element with {@code Ctrl} gives it up again.
		 * </p>
		 *
		 * <p>
		 * {@link SelectionMode#MULTI} adds an element to the selection, or takes it out again, by a
		 * click with {@code Ctrl} or a long press on a touch screen; a click with {@code Shift} adds the elements from the one clicked
		 * last up to the clicked one.
		 * </p>
		 *
		 * <p>
		 * The {@link #getSelection() selection channel} holds the object of the selected element
		 * while exactly one is selected, the set of the selected objects while there are several,
		 * and nothing while there is none.
		 * </p>
		 */
		@Name(SELECTION_MODE)
		@ComplexDefault(SelectionMode.SingleDefault.class)
		SelectionMode getSelectionMode();

		/**
		 * Whether an element can be selected and activated: an expression over the object of the
		 * element.
		 *
		 * <p>
		 * The expression sees the object as the variable {@value ElementAsConfig#DEFAULT_ELEMENT_AS},
		 * or by the name given with {@value ElementAsConfig#ELEMENT_AS}, and the values of the
		 * {@link #getInputs() inputs}. An element for which it does not yield <code>true</code> is
		 * locked, whether the user {@link #getSelectionMode() selects} one element or several: a
		 * click on it leaves the selection as it is, and selecting a range skips it. It cannot be
		 * {@link #getOnActivate() activated} either, and shows no
		 * {@link #getActivationButton() open button}.
		 * </p>
		 *
		 * <p>
		 * In a list without a {@link #getSelection() selection channel}, whose elements are not
		 * selectable anyway, the expression decides which elements can be activated. The buttons,
		 * links and fields within a locked element stay available.
		 * </p>
		 *
		 * <p>
		 * A selected element that becomes locked when the data or an input changes leaves the
		 * selection and the {@link #getSelection() selection channel}, and so does the object of a
		 * locked element another writer puts on that channel. No other element is selected in its
		 * place.
		 * </p>
		 *
		 * <p>
		 * Unset (the default), every element can be selected.
		 * </p>
		 *
		 * <p>
		 * Example of a list whose closed tickets are only displayed:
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
		 * The command opening an element: it runs with the activated element as its main argument,
		 * named by {@link #getElementAs() element-as}.
		 *
		 * <p>
		 * How the user activates an element depends on whether the list is selectable. Without a
		 * {@link #getSelection() selection channel}, a click on the element activates it, and so do
		 * {@code Enter} and {@code Space} on the focused element - like a tile of a dashboard with
		 * an action. A click on interactive content of the element - a button, a link, a field -
		 * is that content's, and a click that ends a text selection activates nothing. With a
		 * selection channel, a click selects the element, and a double-click, {@code Enter} or the
		 * element's {@link #getActivationButton() open button} activate it - like a row of a table:
		 * the element becomes the selection first, then the command runs.
		 * </p>
		 *
		 * <p>
		 * The command's own executability rules decide over each element: an element the rules
		 * hide the command for cannot be activated, one they disable it for shows that, and
		 * activating it has no effect. An element that is not {@link #getSelectable() selectable}
		 * cannot be activated either. Without a command, the elements are not activated.
		 * </p>
		 *
		 * <p>
		 * Configured as {@code <on-activate class="..." .../>} inside the list element.
		 * </p>
		 */
		@Name(ON_ACTIVATE)
		@Nullable
		@Options(fun = AllInAppImplementations.class)
		@TreeProperty
		PolymorphicConfiguration<? extends ViewCommand> getOnActivate();

		/**
		 * Whether every element of a selectable list shows a button running the
		 * {@link #getOnActivate() activation command} for it.
		 *
		 * <p>
		 * The button sits in the top right corner of the element. It offers the activation where
		 * the gestures running it - a double-click, {@code Enter} on the focused element - are
		 * neither visible nor available: a touch device has neither. Pressing it activates its
		 * element as the gestures do. An element the command's rules hide the command for and one
		 * that is not {@link #getSelectable() selectable} show no button, one they disable the
		 * command for a disabled one.
		 * </p>
		 *
		 * <p>
		 * A list without a {@link #getSelection() selection channel} activates an element by a
		 * click on it and shows no button; nor does a list without an activation command.
		 * </p>
		 */
		@Name(ACTIVATION_BUTTON)
		@BooleanDefault(true)
		boolean getActivationButton();
	}

	private final Config _config;

	private final Function<Object[], Object> _itemsExecutor;

	private final ItemFunction _linkExecutor;

	private final ItemFunction _removeExecutor;

	/** Which elements can be selected and activated, see {@link Config#getSelectable()}. */
	private final RowFunction<Boolean> _selectable;

	private final List<UIElement> _itemContent;

	private final List<UIElement> _newElementContent;

	/** The instantiated {@link Config#getOnActivate() activation command}, {@code null} without one. */
	private final ViewCommand _onActivate;

	/** The configuration {@link #_onActivate} was instantiated from, {@code null} without one. */
	private final ViewCommand.Config _onActivateConfig;

	/**
	 * Creates an {@link ObjectListElement} from configuration.
	 */
	@CalledByReflection
	public ObjectListElement(InstantiationContext context, Config config) {
		_config = config;
		_itemsExecutor = ChannelInputs.evaluator(config.getInputs(), context.getInstance(config.getItems()));
		_linkExecutor = context.getInstance(config.getLink());
		_removeExecutor = context.getInstance(config.getRemove());
		_selectable = RowFunction.selectable(context, config, Config.SELECTABLE);
		_itemContent = instantiate(context, config.getItem());
		_newElementContent = instantiate(context, config.getNewElement());
		PolymorphicConfiguration<? extends ViewCommand> onActivate = config.getOnActivate();
		_onActivateConfig = onActivate instanceof ViewCommand.Config activateConfig ? activateConfig : null;
		_onActivate = ViewCommands.instantiate(context, onActivate, elementName(config));
	}

	/**
	 * The arguments the {@link Config#getLinkAccess() link access} and the
	 * {@link Config#getRemoveAccess() remove access} of the given list decide over: the values of
	 * its inputs and the element, which is the default argument.
	 */
	static ActionScope accessScope(Config config) {
		List<String> names = InputRef.names(config.getInputs());
		String element = elementName(config);
		names.add(element);
		return ActionScope.of(names, element);
	}

	/**
	 * The name the scripts and the activation command of the given list see the element under.
	 */
	static String elementName(Config config) {
		return config.getElementAs() == null || config.getElementAs().isBlank()
			? ElementAsConfig.DEFAULT_ELEMENT_AS
			: config.getElementAs().trim();
	}

	private static List<UIElement> instantiate(InstantiationContext context,
			List<UIElement.Config> content) {
		if (content == null) {
			return Collections.emptyList();
		}
		return content.stream()
			.map(context::getInstance)
			.collect(Collectors.toList());
	}

	@Override
	public List<ChildGroup> getChildGroups() {
		return List.of(
			ChildGroup.elements(_itemContent),
			ChildGroup.elements(_newElementContent));
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		List<ViewChannel> inputs = ChannelInputs.resolve(context, _config.getInputs());

		ObjectListScope scope = new ObjectListScope(_config.getInputs(), inputs, _linkExecutor, _removeExecutor);
		ActionScope accessScope = accessScope(_config);
		scope.initAccess(accessScope,
			CommandAccess.create(_config.getLinkAccess(), accessScope, context,
				"the link access of the object list at " + _config.location()),
			CommandAccess.create(_config.getRemoveAccess(), accessScope, context,
				"the remove access of the object list at " + _config.location()));
		ViewContext templateContext = context.withScope(ObjectListScope.class, scope);

		ObjectListItems items = new ObjectListItems(templateContext, scope, _config.getLayout(), _config, inputs,
			_itemContent, _newElementContent,
			_config.getElementChannel(), _config.getNewElementChannel(),
			resolveElementType(), _config.getEmptyText());

		DisplayedInputs displayedInputs = DisplayedInputs.of(inputs);
		List<String> inputNames = InputRef.names(_config.getInputs());
		items.setSelectable(RowFunction.selectable(_selectable.bind(
			() -> InputValues.of(inputNames, AliveValues.alive(ChannelInputs.arguments(inputs))))));
		ChannelRef selection = _config.getSelection();
		if (selection != null) {
			items.bindSelection(_config.getSelectionMode(), context.resolveChannel(selection));
		}
		if (_onActivate != null && _onActivateConfig != null) {
			items.bindActivation(
				ViewCommandModel.forCommand(context, _onActivate, _onActivateConfig, elementName(_config)),
				_config.getActivationButton());
		}

		Function<Object[], Object> itemsExecutor = _itemsExecutor;
		List<Object> initialElements = computeElements(itemsExecutor, ChannelInputs.arguments(inputs));
		items.showElements(initialElements);

		RowSourceObserver<Object> observer = new RowSourceObserver<>(
			initialElements,
			args -> computeElements(itemsExecutor, args),
			resolveObservedTypes(),
			inputs,
			items::showElements)
				.withDisplayedInputs(displayedInputs);

		ReactLayoutControl display = items.display();
		display.setCssClass(_config.getCssClass());
		display.addAttachListener(() -> observer.attach(context.getModelScope()));
		display.addDetachListener(observer::detach);

		return display;
	}

	/**
	 * The elements the element function yields for the given input values.
	 *
	 * @param inputValues
	 *        The values of the input channels, in declaration order; an object that was deleted is
	 *        passed on as nothing.
	 */
	private static List<Object> computeElements(Function<Object[], Object> itemsExecutor, Object[] inputValues) {
		// A denied read shows no elements, see InputScript.valueOrNone(...).
		Object result = InputScript.valueOrNone(() -> itemsExecutor.apply(AliveValues.alive(inputValues)));
		if (result instanceof Collection<?> collection) {
			return new ArrayList<>(collection);
		}
		return result == null ? Collections.emptyList() : Collections.singletonList(result);
	}

	private TLClass resolveElementType() {
		TLModelPartRef ref = _config.getElementType();
		if (ref == null) {
			return null;
		}
		return (TLClass) ref.resolveType();
	}

	/**
	 * The types whose object changes refresh the list: the configured
	 * {@link Config#getObservedTypes() observed types}, or the
	 * {@link Config#getElementType() element type} where none is configured, so that a created
	 * element of that type reaches the list.
	 */
	private Set<TLStructuredType> resolveObservedTypes() {
		List<TLModelPartRef> refs = _config.getObservedTypes();
		if (refs != null && !refs.isEmpty()) {
			return ObservedTypes.resolve(refs);
		}
		TLClass elementType = resolveElementType();
		return elementType == null ? Set.of() : Set.of(elementType);
	}

}
