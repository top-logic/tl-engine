/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.util.ResKey;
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
 * The panel body is flush: its content reaches up to the panel border. Where the content flows -
 * texts, stacks, grids, alerts, buttons, a form that does not span the panel - the panel sets
 * {@link Config#getInset()}. Where the content fills the panel - a table, a diagram, a split - or
 * brings its own inset, the option stays unset.
 * </p>
 */
@InApp
public class PanelElement extends CommandScopeElement implements TitledElement {

	/**
	 * Configuration for {@link PanelElement}.
	 */
	@TagName("panel")
	public interface Config extends CommandScopeElement.Config, InsetOptions {

		@Override
		@ClassDefault(PanelElement.class)
		Class<? extends UIElement> getImplementationClass();

		/** Configuration name for {@link #getTitle()}. */
		String TITLE = "title";

		/** Configuration name for {@link #getTitleContent()}. */
		String TITLE_CONTENT = "title-content";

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
		 * The panel's visual variant: {@code card} renders a bordered, rounded panel with compact
		 * content insets, e.g. for one entry of an item list.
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
		 */
		@Name(MINIMIZABLE)
		boolean getMinimizable();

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
	}

	private final ResKey _title;

	private final List<UIElement> _titleContent;

	private final Boolean _fill;

	private final boolean _hoverActions;

	private final PanelAppearance _appearance;

	private final String _width;

	private final InsetOptions _insetOptions;

	private final boolean _minimizable;

	private final boolean _maximizable;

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
		_fill = config.getFill();
		_hoverActions = config.getHoverActions();
		_appearance = config.getAppearance();
		_width = config.getWidth();
		_insetOptions = config;
		_minimizable = config.getMinimizable();
		_maximizable = config.getMaximizable();
	}

	@Override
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
		return result;
	}

	@Override
	protected ToolbarControl createChromeControl(ViewContext context, ReactControl content,
			ReactToolbarControl toolbar, ReactToolbarControl buttonBar) {
		String title = _title != null ? Resources.getInstance().getString(_title) : "";
		ReactControl body = InsetOptions.insetIfRequested(context, _insetOptions, content);
		ReactMaximizeRootControl maximizeRoot = _maximizable ? context.getScope(ReactMaximizeRootControl.class) : null;
		ReactPanelControl panel = new ReactPanelControl(context, title, body, toolbar, buttonBar,
			_minimizable, maximizeRoot != null, false);
		panel.setMaximizeRoot(maximizeRoot);
		panel.setFill(_fill);
		panel.setHoverActions(_hoverActions);
		panel.setAppearance(_appearance);
		panel.setWidth(_width);
		panel.setTitleContent(createTitleContentControl(context));
		return panel;
	}

	/**
	 * The control rendered in the header's title area: {@code null} without configured content, a
	 * single element's control directly, several elements wrapped in a horizontal row.
	 */
	private ReactControl createTitleContentControl(ViewContext context) {
		if (_titleContent.isEmpty()) {
			return null;
		}
		List<ReactControl> controls = _titleContent.stream()
			.map(element -> (ReactControl) context.createControl(element))
			.collect(Collectors.toList());
		if (controls.size() == 1) {
			return controls.get(0);
		}
		return new ReactStackControl(context, StackDirection.ROW, StackGap.COMPACT, StackAlign.CENTER, false,
			controls);
	}
}
