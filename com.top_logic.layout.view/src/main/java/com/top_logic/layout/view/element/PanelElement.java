/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ToolbarControl;
import com.top_logic.layout.react.control.layout.ReactMaximizeRootControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl.PanelAppearance;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.layout.ReactStackControl.StackAlign;
import com.top_logic.layout.react.control.layout.ReactStackControl.StackDirection;
import com.top_logic.layout.react.control.layout.ReactStackControl.StackGap;
import com.top_logic.layout.react.control.layout.ReactToolbarControl;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.layout.view.command.ActionScopeDefinition;
import com.top_logic.layout.view.dnd.DeclaredDrop;
import com.top_logic.layout.view.dnd.DropArguments;
import com.top_logic.layout.view.dnd.DropSignature;
import com.top_logic.util.Resources;

/**
 * UIElement that wraps {@link ReactPanelControl}.
 *
 * <p>
 * Renders a titled panel with a toolbar header. Commands configured in the {@code <commands>}
 * section are available to child elements via the command scope and toolbar-placed commands are
 * automatically rendered as clique-grouped toolbar buttons.
 * </p>
 *
 * <p>
 * With {@link Config#getMaximizable()}, the panel maximizes into the
 * {@link ReactMaximizeRootControl} an enclosing element puts into the {@link ViewContext#getScope(Class)
 * scope} of its content: the {@code <app-shell>} around its content, a {@code <sidebar>} around the
 * content of its items. The nearest root wins.
 * </p>
 *
 * <p>
 * With {@link Config#getDetachable()}, the panel opens in a browser window of its own, see
 * {@link ViewDetachment}. Only a panel within an {@code <app-shell>} offers it, whose app bar lists
 * the {@link DetachedPanels detached panels}, or within a page that allows it without such a list,
 * like a React view in a tab of the classic layout.
 * </p>
 *
 * <p>
 * The panel body is flush: its content reaches up to the panel border. Where the content flows -
 * texts, stacks, grids, alerts, buttons, a form that does not span the panel - the panel sets
 * {@link Config#getInset()}. Where the content fills the panel - a table, a diagram, a split - or
 * brings its own inset, the option stays unset.
 * </p>
 */
@InApp
public class PanelElement extends CommandScopeElement {

	/**
	 * Configuration for {@link PanelElement}.
	 */
	@TagName("panel")
	public interface Config extends CommandScopeElement.Config, InsetOptions, ActionScopeDefinition {

		/** Access to the default methods of this interface for the configuration proxy. */
		Lookup LOOKUP = MethodHandles.lookup();

		@Override
		@ClassDefault(PanelElement.class)
		Class<? extends UIElement> getImplementationClass();

		/** Configuration name for {@link #getTitle()}. */
		String TITLE = "title";

		/** Configuration name for {@link #getTitleContent()}. */
		String TITLE_CONTENT = "title-content";

		/** Configuration name for {@link #getHeaderContent()}. */
		String HEADER_CONTENT = "header-content";

		/** Configuration name for {@link #getFill()}. */
		String FILL = "fill";

		/** Configuration name for {@link #getHoverActions()}. */
		String HOVER_ACTIONS = "hover-actions";

		/** Configuration name for {@link #getAppearance()}. */
		String APPEARANCE = "appearance";

		/** Configuration name for {@link #getWidth()}. */
		String WIDTH = "width";

		/** Configuration name for {@link #getMinimizable()}. */
		String MINIMIZABLE = "minimizable";

		/** Configuration name for {@link #getMaximizable()}. */
		String MAXIMIZABLE = "maximizable";

		/** Configuration name for {@link #getDetachable()}. */
		String DETACHABLE = "detachable";

		/** Configuration name for {@link #getDrops()}. */
		String DROPS = "drops";

		/**
		 * The panel title displayed in the toolbar header.
		 */
		@Name(TITLE)
		@Nullable
		ResKey getTitle();

		/**
		 * Elements rendered in the header's title area, e.g. an avatar with a name and a
		 * timestamp.
		 *
		 * <p>
		 * Rendered after the {@link #getTitle()} text; multiple elements are laid out in a
		 * horizontal row.
		 * </p>
		 *
		 * @implNote Keyed by {@link UIElement.Config#ID} so that a same-path overlay can address
		 *           an element.
		 */
		@Key(UIElement.Config.ID)
		@Name(TITLE_CONTENT)
		@Options(fun = AllInAppImplementations.class)
		@TreeProperty
		List<UIElement.Config> getTitleContent();

		/**
		 * Elements rendered at the right edge of the header, before the toolbar - the state of the
		 * displayed object, an icon marking the panel as an entry point, a badge, a button.
		 *
		 * <p>
		 * Multiple elements are laid out in a horizontal row. The content stays visible with
		 * {@link #getHoverActions()}. A click on it neither minimizes nor maximizes the panel.
		 * </p>
		 *
		 * @implNote Keyed by {@link UIElement.Config#ID} so that a same-path overlay can address
		 *           an element.
		 */
		@Key(UIElement.Config.ID)
		@Name(HEADER_CONTENT)
		@Options(fun = AllInAppImplementations.class)
		@TreeProperty
		List<UIElement.Config> getHeaderContent();

		/**
		 * Whether the header's toolbar buttons stay hidden until the pointer hovers over the panel
		 * or a button receives keyboard focus.
		 *
		 * <p>
		 * Reduces visual noise in repeated panels such as comment lists. Note that on touch
		 * devices there is no hover; the buttons appear there once a control inside the panel is
		 * focused.
		 * </p>
		 */
		@Name(HOVER_ACTIONS)
		boolean getHoverActions();

		/**
		 * The panel's visual variant: {@code card} renders a bordered, rounded panel, e.g. for
		 * one entry of an item list. {@code elevated-card} is a card that stands out by a shadow,
		 * where the design system draws cards with one.
		 *
		 * <p>
		 * The content of a card reaches up to its border like that of every panel, unless
		 * {@link #getInset()} is set.
		 * </p>
		 */
		@Name(APPEARANCE)
		PanelAppearance getAppearance();

		/**
		 * Whether the panel fills the bounded height of its container instead of growing with its
		 * content.
		 *
		 * <p>
		 * Unset, the panel follows its content: it fills while its content fills - a table
		 * ({@link com.top_logic.layout.react.control.table.TableViewControl}), a split, a nested
		 * filling panel - and grows with its content otherwise. A table only bounds its scroll
		 * viewport (and virtualizes) when its container has a definite height, so a panel around a
		 * table spans the available height and the table scrolls its rows itself, wherever the panel
		 * sits.
		 * </p>
		 *
		 * <p>
		 * {@code true} fills even around content of its own size. {@code false} does not pass the
		 * fill request of its content on: where nothing else gives the panel a height - one of
		 * several panels listed one below the other in a scrolling panel body - it stays as high as
		 * its content, and a table inside shows all of its rows.
		 * </p>
		 *
		 * <p>
		 * The containers between a filling panel and the next bounded box grow with it, so the panel
		 * fills the available height wherever it sits - nested in stacks, in a tab or in the frame of
		 * a drill-down stack.
		 * </p>
		 */
		@Name(FILL)
		@Nullable
		Boolean getFill();

		/**
		 * A width of the panel's own, as a CSS length, e.g. {@code 380px}.
		 *
		 * <p>
		 * A panel of its own width does not stretch across its container, so the container's
		 * alignment places it: inside a {@code <stack align="center">} it is centered, which is how
		 * a form of fixed width is placed on an otherwise empty page. The width is a preference, not
		 * a minimum - the panel never grows beyond the space there is.
		 * </p>
		 *
		 * <p>
		 * Unset, the panel takes the width its container offers.
		 * </p>
		 */
		@Name(WIDTH)
		@Nullable
		String getWidth();

		/**
		 * Whether the panel offers to minimize it to its title bar.
		 *
		 * <p>
		 * In a pane of a split panel, the pane shrinks with the minimized panel and the other panes
		 * get the room. A split panel remembers its collapsed panes per user, so a panel minimized
		 * there is minimized again when the view is shown the next time. Elsewhere, a panel starts
		 * open.
		 * </p>
		 *
		 * <p>
		 * Not set, a panel with a title can be minimized where its place shrinks with it: as the
		 * content of a pane of a split panel, or of a side of a master-detail displayed as split.
		 * </p>
		 *
		 * <p>
		 * A panel that is shown alone in its place is never minimized, whatever is set here, because
		 * nothing would take its room: as a side of a master-detail that does not show both sides next
		 * to each other, as a page of a tile stack, or as the content of a wizard step.
		 * </p>
		 */
		@Name(MINIMIZABLE)
		@Nullable
		Boolean getMinimizable();

		/**
		 * Whether the panel offers to maximize it over the content area of the application.
		 *
		 * <p>
		 * Maximized, the panel covers the area next to the sidebar, below the app bar, until it is
		 * restored; the arrangement around it - the sizes of split panels included - stays as it
		 * was. A panel outside such an area, e.g. in a dialog, does not offer to maximize, nor does
		 * a panel on a small screen, where it fills the screen anyway.
		 * </p>
		 *
		 * <p>
		 * A maximized panel is never stored; a newly built view (new tab, new login) starts with
		 * all panels in place, while reloading the same browser tab shows the window as it was.
		 * </p>
		 */
		@Name(MAXIMIZABLE)
		boolean getMaximizable();

		/**
		 * Whether the panel offers to open in a browser window of its own.
		 *
		 * <p>
		 * Detached, the panel shows its content in a window of its own, e.g. on a second screen, and
		 * leaves its place in the main window, so that the content around it gets its room: in a
		 * pane of a split panel the pane disappears and the other panes share the room, a split
		 * panel whose panels are all detached disappears as a whole, and elsewhere the content after
		 * the panel moves up. The window brings the panel back with a button of its own, and so does
		 * closing it; the app bar lists the detached panels while there are any.
		 * </p>
		 *
		 * <p>
		 * The panel in the window reads and writes the channels of the view it was taken from, so a
		 * selection made in the main window shows in the window, and the other way around. Its
		 * content is built anew when it moves: what lives in channels stays, what lives only in the
		 * content - its scroll position, the edit mode of a form not bound to a channel - starts
		 * over. A panel holding unsaved changes asks to save or discard them before it moves;
		 * closing its window discards them.
		 * </p>
		 *
		 * <p>
		 * Only a panel within an {@code <app-shell>} or in a tab of the classic layout offers it, and
		 * not on a small screen. A detached
		 * panel is never stored; a newly built view (new tab, new login) shows all panels in place.
		 * </p>
		 */
		@Name(DETACHABLE)
		boolean getDetachable();

		/**
		 * Whether the panel body is inset from the panel border.
		 *
		 * <p>
		 * Set it where the body content flows - texts, stacks, grids, alerts, buttons, a form that
		 * does not span the panel. Leave it unset where the content fills the panel - a table, a
		 * diagram, a split - or brings its own inset. The title and the toolbar are not affected.
		 * </p>
		 */
		@Override
		boolean getInset();

		/**
		 * What this panel does with files dragged from outside the browser and dropped anywhere on
		 * it: on its header or its content, also where it is empty.
		 *
		 * <p>
		 * A file is processed by the first entry that accepts it, and after all entries by the
		 * upload commands of the panel that take dropped files. An element within the panel that
		 * takes the files at the pointer, or refuses them with a reason, comes before the panel.
		 * Empty (default) leaves the files to those commands.
		 * </p>
		 */
		@Name(DROPS)
		@TreeProperty
		List<PanelDropOperationConfig> getDrops();

		/**
		 * A {@link #getDrops() drop} runs its actions with the {@link DropArguments arguments} of
		 * its signature.
		 */
		@Override
		default ActionScope actionScope(ConfigurationItem part, ActionScope outer) {
			ActionScope drop = DropArguments.scopeOf(part, getDrops(), config -> DropSignature.CONTROL);
			return drop != null ? drop : outer;
		}
	}

	private final ResKey _title;

	private final List<UIElement> _titleContent;

	private final List<UIElement> _headerContent;

	private final Boolean _fill;

	private final boolean _hoverActions;

	private final PanelAppearance _appearance;

	private final String _width;

	private final InsetOptions _insetOptions;

	/** Whether the panel can be minimized, {@code null} if its place decides. */
	private final Boolean _minimizable;

	private final boolean _maximizable;

	private final boolean _detachable;

	/** The declared {@link Config#getDrops() drops} with their actions, in declaration order. */
	private final List<DeclaredDrop> _drops;

	/**
	 * Creates a new {@link PanelElement} from configuration.
	 */
	@CalledByReflection
	public PanelElement(InstantiationContext context, Config config) {
		super(context, config);
		_title = config.getTitle();
		_titleContent = config.getTitleContent().stream()
			.map(context::getInstance)
			.collect(Collectors.toList());
		_headerContent = config.getHeaderContent().stream()
			.map(context::getInstance)
			.collect(Collectors.toList());
		_fill = config.getFill();
		_hoverActions = config.getHoverActions();
		_appearance = config.getAppearance();
		_width = config.getWidth();
		_insetOptions = config;
		_minimizable = config.getMinimizable();
		_maximizable = config.getMaximizable();
		_detachable = config.getDetachable();
		_drops = DeclaredDrop.compileAll(context, config.getDrops(), drop -> DropSignature.CONTROL);
	}

	/**
	 * The title in the header of the panel, {@code null} for none.
	 */
	public ResKey getTitle() {
		return _title;
	}

	@Override
	public ResKey getContentTitle() {
		return _title;
	}

	@Override
	public List<ChildGroup> getChildGroups() {
		List<ChildGroup> result = new ArrayList<>(super.getChildGroups());
		result.add(ChildGroup.elements(_titleContent));
		result.add(ChildGroup.elements(_headerContent));
		return result;
	}

	/**
	 * Gives a {@link Config#getDetachable() detachable} panel a scope telling its chrome where it
	 * is built - in its place, or in a window of its own - and a dirty-tracked scope of its own,
	 * so that it knows whether it holds unsaved changes before it moves.
	 */
	@Override
	public IReactControl createControl(ViewContext context) {
		if (!_detachable) {
			return super.createControl(context);
		}
		ViewContext panelContext = ViewDetachment.context(this, context);
		return super.createControl(panelContext);
	}

	@Override
	protected ToolbarControl createChromeControl(ViewContext context, ReactControl content,
			ReactToolbarControl toolbar, ReactToolbarControl buttonBar) {
		String title = _title != null ? Resources.getInstance().getString(_title) : "";
		ReactControl body = InsetOptions.insetIfRequested(context, _insetOptions, content);
		ReactMaximizeRootControl maximizeRoot = _maximizable ? context.getScope(ReactMaximizeRootControl.class) : null;
		ReactPanelControl panel = new ReactPanelControl(context, title, body, toolbar, buttonBar,
			Boolean.TRUE.equals(_minimizable), maximizeRoot != null, false);
		// Without a title, the strip of a minimized panel would not tell what it stands for.
		panel.setMinimizeInContainer(_minimizable == null && _title != null);
		panel.setMaximizeRoot(maximizeRoot);
		panel.setFill(_fill);
		ViewDetachment shownIn = ViewDetachment.shownIn(this, context);
		if (shownIn != null) {
			// In a window of its own, the panel fills it and offers to go back.
			panel.setFill(Boolean.TRUE);
			panel.setDockHandler(shownIn::dock);
			panel.setTitleListener(shownIn::titleChanged);
		} else {
			ViewDetachment detachment = ViewDetachment.inPlace(this, context, () -> title,
				new PanelPlace(panel,
					() -> InsetOptions.insetIfRequested(context, _insetOptions, createContent(context))));
			if (detachment != null) {
				panel.setPopOutHandler(detachment::detach);
				panel.addCleanupAction(detachment::dispose);
			}
		}
		panel.setHoverActions(_hoverActions);
		panel.setAppearance(_appearance);
		panel.setWidth(_width);
		panel.setTitleContent(createHeaderPart(context, _titleContent));
		panel.setHeaderContent(createHeaderPart(context, _headerContent));
		if (!_drops.isEmpty()) {
			panel.setDropTarget(DeclaredDrop.bind(context, panel, panel::refreshDropTarget, _drops));
		}
		return panel;
	}

	/**
	 * The control displaying the given elements in the header: {@code null} without elements, a
	 * single element's control directly, several elements wrapped in a horizontal row.
	 */
	private static ReactControl createHeaderPart(ViewContext context, List<UIElement> elements) {
		if (elements.isEmpty()) {
			return null;
		}
		List<ReactControl> controls = elements.stream()
			.map(element -> (ReactControl) context.createControl(element))
			.collect(Collectors.toList());
		if (controls.size() == 1) {
			return controls.get(0);
		}
		return new ReactStackControl(context, StackDirection.ROW, StackGap.COMPACT, StackAlign.CENTER, false,
			controls);
	}

	/**
	 * The place of a {@link Config#getDetachable() detachable} panel: detached, the panel keeps its
	 * control, hidden and without its body, so that the layout around it frees its room.
	 *
	 * @param panel
	 *        The panel control in the main window.
	 * @param body
	 *        Builds the body of the panel anew.
	 */
	private record PanelPlace(ReactPanelControl panel, Supplier<ReactControl> body) implements ViewDetachment.Place {

		@Override
		public void leave() {
			// Hidden first, so that the client never shows the panel without its content.
			panel.setDetached(true);
			ReactControl content = panel.getChild();
			panel.setChild(null);
			if (content != null) {
				ContentControls.retire(content);
			}
		}

		@Override
		public void comeBack() {
			if (!panel.isDetached()) {
				return;
			}
			panel.setChild(body.get());
			panel.setDetached(false);
		}
	}
}
