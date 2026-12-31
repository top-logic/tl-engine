/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.layout;

import java.util.Map;
import java.util.function.Consumer;

import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.ReactImages;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ReactParam;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.control.ToolbarControl;

/**
 * A {@link ReactControl} that wraps a single child with a titled toolbar header.
 *
 * <p>
 * The toolbar hosts action buttons: minimize, maximize, pop-out, and any custom buttons.
 * </p>
 *
 * <p>
 * The React component {@code TLPanel} receives the following state:
 * </p>
 * <ul>
 * <li>{@code title} - the panel title</li>
 * <li>{@code explanation} - the explanation of the title (optional): the tooltip of the title, or
 * of an info icon beside the content of a panel without title</li>
 * <li>{@code explanationHelp} - whether the explanation is offered as help text, which an icon
 * shows and hides (edit mode)</li>
 * <li>{@code titleContent} - child control descriptor rendered in the title area (optional)</li>
 * <li>{@link #HEADER_CONTENT} - child control descriptor rendered at the end of the header, before the
 * toolbar (optional)</li>
 * <li>{@link #APPEARANCE} - the {@link PanelAppearance#getExternalName() external name} of the
 * {@link PanelAppearance}</li>
 * <li>{@code expansionState} - one of "NORMALIZED", "MINIMIZED", "MAXIMIZED", "HIDDEN"</li>
 * <li>{@code showMinimize} - whether the minimize button is shown</li>
 * <li>{@code showMaximize} - whether the maximize button is shown</li>
 * <li>{@code showPopOut} - whether the button opening the panel in a browser window of its own is
 * shown, see {@link #setPopOutHandler(PopOutHandler)}</li>
 * <li>{@code showDock} - whether the button bringing the panel back from a browser window of its own
 * is shown, see {@link #setDockHandler(Runnable)}</li>
 * <li>{@code errorMessage}, {@code errorIcon} - an error of the content as a whole and the icon
 * shown in front of it, see {@link #setErrorMessage(String)}</li>
 * <li>{@code fullLine} - whether the panel spans all columns of the surrounding form grid</li>
 * <li>{@code fill} - whether the panel fills its container's bounded height instead of growing
 * with its content</li>
 * <li>{@code width} - a width of the panel's own (optional), instead of the width its container
 * offers</li>
 * <li>{@link #TOOLBAR} - child control descriptor for the toolbar, while it holds a command
 * (optional)</li>
 * <li>{@link #BUTTON_BAR} - child control descriptor for the button bar, while it holds a command
 * (optional)</li>
 * <li>{@code child} - the content child control descriptor</li>
 * </ul>
 */
public class ReactPanelControl extends ToolbarControl implements CollapsibleChild {

	private static final String REACT_MODULE = "TLPanel";

	/** @see #setTitle(String) */
	private static final String TITLE = "title";

	/**
	 * State of the explanation of what the panel shows, e.g. the description of the attribute whose
	 * values a table lists; absent for none.
	 *
	 * <p>
	 * A panel with a {@link #setTitle(String) title} offers the explanation as tooltip of its
	 * title, a panel without title through an info icon beside its content, whose tooltip it is.
	 * </p>
	 */
	public static final String EXPLANATION = "explanation";

	/**
	 * State whether the {@link #EXPLANATION} is offered as help text as well, e.g. while the
	 * content is edited: an icon beside the title - or the info icon - shows and hides it below the
	 * head of the panel.
	 */
	public static final String EXPLANATION_HELP = "explanationHelp";

	/** @see #setErrorMessage(String) */
	private static final String ERROR_MESSAGE = "errorMessage";

	/** @see #setErrorMessage(String) */
	private static final String ERROR_ICON = "errorIcon";

	/** @see #setFullLine(boolean) */
	private static final String FULL_LINE = "fullLine";

	/** @see #setExpansionState(ExpansionState) */
	private static final String EXPANSION_STATE = "expansionState";

	/** @see #ReactPanelControl(ReactContext, String, ReactControl, ReactToolbarControl, ReactToolbarControl, boolean, boolean, boolean) */
	private static final String SHOW_MINIMIZE = "showMinimize";

	/** @see #ReactPanelControl(ReactContext, String, ReactControl, ReactToolbarControl, ReactToolbarControl, boolean, boolean, boolean) */
	private static final String SHOW_MAXIMIZE = "showMaximize";

	/** @see #setPopOutHandler(PopOutHandler) */
	private static final String SHOW_POP_OUT = "showPopOut";

	/** @see #setDockHandler(Runnable) */
	private static final String SHOW_DOCK = "showDock";

	/**
	 * State of the {@link #getToolbar() toolbar}, present only while the toolbar is not
	 * {@link ReactToolbarControl#isEmpty() empty}.
	 */
	public static final String TOOLBAR = "toolbar";

	/**
	 * State of the {@link #getButtonBar() button bar}, present only while the button bar is not
	 * {@link ReactToolbarControl#isEmpty() empty}.
	 */
	public static final String BUTTON_BAR = "buttonBar";

	/** @see #ReactPanelControl(ReactContext, String, ReactControl, ReactToolbarControl, ReactToolbarControl, boolean, boolean, boolean) */
	private static final String CHILD = "child";

	/** @see #setFill(Boolean) */
	public static final String FILL = "fill";

	/**
	 * Command the client sends when the minimize button is clicked.
	 *
	 * @see #handleToggleMinimize()
	 */
	public static final String TOGGLE_MINIMIZE_COMMAND = "toggleMinimize";

	/**
	 * Command the client sends when the maximize button is clicked.
	 *
	 * @see #handleToggleMaximize()
	 */
	public static final String TOGGLE_MAXIMIZE_COMMAND = "toggleMaximize";

	/**
	 * Command the client sends when the button opening the panel in a browser window of its own is
	 * clicked.
	 *
	 * @see #handlePopOut(Map)
	 */
	public static final String POP_OUT_COMMAND = "popOut";

	/**
	 * Argument of {@link #POP_OUT_COMMAND}: the width of the panel in pixels, as it is displayed.
	 */
	public static final String POP_OUT_WIDTH_ARG = "width";

	/**
	 * Argument of {@link #POP_OUT_COMMAND}: the height of the panel in pixels, as it is displayed.
	 */
	public static final String POP_OUT_HEIGHT_ARG = "height";

	/**
	 * Command the client sends when the button bringing the panel back from a browser window of its
	 * own is clicked.
	 *
	 * @see #handleDock()
	 */
	public static final String DOCK_COMMAND = "dock";

	/** @see #setWidth(String) */
	private static final String WIDTH = "width";

	/** @see #setTitleContent(ReactControl) */
	private static final String TITLE_CONTENT = "titleContent";

	/** @see #setHeaderContent(ReactControl) */
	public static final String HEADER_CONTENT = "headerContent";

	/** @see #setHoverActions(boolean) */
	private static final String HOVER_ACTIONS = "hoverActions";

	/** @see #setAppearance(PanelAppearance) */
	public static final String APPEARANCE = "appearance";

	/**
	 * Visual variants of a panel.
	 */
	public enum PanelAppearance implements ExternallyNamed {

		/** Flush panel filling its container. */
		DEFAULT("default"),

		/** Bordered, rounded card, e.g. one entry of an item list. */
		CARD("card"),

		/**
		 * A {@link #CARD} that stands out from the page by a shadow, where the design system draws
		 * cards with one.
		 */
		ELEVATED_CARD("elevated-card");

		private final String _externalName;

		PanelAppearance(String externalName) {
			_externalName = externalName;
		}

		@Override
		public String getExternalName() {
			return _externalName;
		}
	}

	/** Default collapsed size in pixels (toolbar header height). */
	private static final float COLLAPSED_SIZE = 36f;

	private ReactControl _child;

	private ReactControl _titleContent;

	private ReactControl _headerContent;

	private final ReactToolbarControl _toolbar;

	private final ReactToolbarControl _buttonBar;

	/**
	 * Whether the panel can be {@link ExpansionState#MINIMIZED minimized} where it is not
	 * {@link #setShownAlone(boolean) shown alone}.
	 *
	 * @see #canMinimize()
	 */
	private boolean _minimizable;

	/** @see #setShownAlone(boolean) */
	private boolean _shownAlone;

	/** @see #setMinimizeInContainer(boolean) */
	private boolean _minimizeInContainer;

	private ExpansionState _expansionState = ExpansionState.NORMALIZED;

	private CollapseContainer _container;

	private ReactMaximizeRootControl _maximizeRoot;

	private PopOutHandler _popOutHandler;

	private Runnable _dockHandler;

	private Consumer<String> _titleListener;

	/**
	 * Creates a new {@link ReactPanelControl}.
	 *
	 * @param title
	 *        The panel title.
	 * @param child
	 *        The content child control.
	 * @param toolbar
	 *        The toolbar control, or {@code null}. It is sent to the client only while it holds a
	 *        command, but belongs to the panel either way.
	 * @param buttonBar
	 *        The button-bar control, or {@code null}. It is sent to the client only while it holds
	 *        a command, but belongs to the panel either way.
	 * @param showMinimize
	 *        Whether the minimize button is shown, unless the panel is
	 *        {@link #setShownAlone(boolean) shown alone}.
	 * @param showMaximize
	 *        Whether the maximize button is shown.
	 * @param showPopOut
	 *        Whether the pop-out button is shown. The button does something only with a
	 *        {@link #setPopOutHandler(PopOutHandler) handler}, which shows it as well.
	 */
	public ReactPanelControl(ReactContext context, String title, ReactControl child,
			ReactToolbarControl toolbar, ReactToolbarControl buttonBar,
			boolean showMinimize, boolean showMaximize, boolean showPopOut) {
		super(context, null, REACT_MODULE);
		_child = child;
		_toolbar = toolbar;
		_buttonBar = buttonBar;
		_minimizable = showMinimize;

		setTitle(title);
		setExpansionState(_expansionState);
		updateShowMinimize();
		putState(SHOW_MAXIMIZE, Boolean.valueOf(showMaximize));
		putState(SHOW_POP_OUT, Boolean.valueOf(showPopOut));
		putState(SHOW_DOCK, Boolean.FALSE);
		if (toolbar != null) {
			toolbar.displayWhileFilled(this, bar -> putState(TOOLBAR, bar));
		}
		if (buttonBar != null) {
			buttonBar.displayWhileFilled(this, bar -> putState(BUTTON_BAR, bar));
		}
		putState(CHILD, child);
	}

	/**
	 * Restores the {@link #setMaximizeRoot(ReactMaximizeRootControl) maximize root} as well while
	 * this panel is maximized in it, since the root would otherwise keep showing a panel that is
	 * gone.
	 */
	@Override
	protected void onCleanup() {
		super.onCleanup();
		if (_maximizeRoot != null && _maximizeRoot.getMaximizedPanel() == this) {
			_maximizeRoot.normalize();
		}
	}

	/**
	 * Sets the expansion state.
	 */
	public void setExpansionState(ExpansionState state) {
		_expansionState = state;
		putState(EXPANSION_STATE, state.name());
	}

	/**
	 * The content child control, {@code null} for none.
	 */
	public ReactControl getChild() {
		return _child;
	}

	/**
	 * Exchanges the content child control.
	 *
	 * <p>
	 * The previous content is not disposed: the caller decides what becomes of it.
	 * </p>
	 *
	 * @param child
	 *        The new content, {@code null} for none.
	 */
	public void setChild(ReactControl child) {
		_child = child;
		putState(CHILD, child);
		if (child != null && isAttached()) {
			child.attach();
		}
	}

	/**
	 * Sets the panel title.
	 *
	 * @see #setTitleListener(Consumer)
	 */
	public void setTitle(String title) {
		putState(TITLE, title);
		if (_titleListener != null) {
			_titleListener.accept(title);
		}
	}

	/**
	 * Sets what learns of a new {@link #setTitle(String) title} of the panel, e.g. the browser
	 * window the panel is shown in.
	 *
	 * @param listener
	 *        Called with the new title; {@code null} for none.
	 */
	public void setTitleListener(Consumer<String> listener) {
		_titleListener = listener;
	}

	/**
	 * When enabled, the header's toolbar buttons stay hidden until the pointer hovers over the
	 * panel or a button receives keyboard focus.
	 */
	public void setHoverActions(boolean hoverActions) {
		putState(HOVER_ACTIONS, Boolean.valueOf(hoverActions));
	}

	/**
	 * Sets the panel's visual variant.
	 */
	public void setAppearance(PanelAppearance appearance) {
		putState(APPEARANCE, appearance.getExternalName());
	}

	/**
	 * Sets a control rendered in the header's title area (after an optional {@link #setTitle(String)
	 * title text}), e.g. an avatar byline.
	 *
	 * @param titleContent
	 *        The title content control, or {@code null} for none.
	 */
	public void setTitleContent(ReactControl titleContent) {
		TeardownScope.run(() -> {
			if (_titleContent != null) {
				_titleContent.cleanupTree();
			}
			_titleContent = titleContent;
			putState(TITLE_CONTENT, titleContent);
		});
	}

	/**
	 * Sets a control rendered at the end of the header, before the {@link #getToolbar() toolbar},
	 * e.g. the state of the object the panel shows.
	 *
	 * <p>
	 * The content is information: it stays visible with {@link #setHoverActions(boolean)}. A click
	 * on it is its own and neither minimizes nor maximizes the panel.
	 * </p>
	 *
	 * @param headerContent
	 *        The header content control, or {@code null} for none.
	 */
	public void setHeaderContent(ReactControl headerContent) {
		TeardownScope.run(() -> {
			if (_headerContent != null) {
				_headerContent.cleanupTree();
			}
			_headerContent = headerContent;
			putState(HEADER_CONTENT, headerContent);
		});
	}

	/**
	 * Whether the panel fills the bounded height of its container instead of growing with its
	 * content.
	 *
	 * <p>
	 * {@code null} (the default) lets the panel follow its content: it fills while its content
	 * fills - in particular a virtualized
	 * {@link com.top_logic.layout.react.control.table.TableViewControl}, which only bounds its
	 * scroll viewport when its container has a definite height. {@link Boolean#TRUE} fills even
	 * around content of its own size, {@link Boolean#FALSE} does not pass the fill request of its
	 * content on to its container.
	 * </p>
	 */
	public void setFill(Boolean fill) {
		putState(FILL, fill);
	}

	/**
	 * Sets the explanation of what the panel shows, see {@link #EXPLANATION}.
	 *
	 * @param explanation
	 *        The explanation, {@code null} for none.
	 * @param help
	 *        Whether the explanation is offered as help text as well, see
	 *        {@link #EXPLANATION_HELP}, e.g. while the content is edited. Without an explanation,
	 *        there is no help text either.
	 */
	public void setExplanation(String explanation, boolean help) {
		putState(EXPLANATION, explanation);
		putState(EXPLANATION_HELP, Boolean.valueOf(explanation != null && help));
	}

	/**
	 * Shows the given error message below the content, behind the icon of a validation error.
	 *
	 * <p>
	 * Use for an error of the content as a whole, e.g. a table whose rows violate a constraint of
	 * the attribute they are the values of.
	 * </p>
	 *
	 * @param message
	 *        The message, {@code null} for no error.
	 */
	public void setErrorMessage(String message) {
		if (message != null && getState(ERROR_ICON) == null) {
			putState(ERROR_ICON, ReactImages.encode(getReactContext(), Icons.VALIDATION_ERROR));
		}
		putState(ERROR_MESSAGE, message);
	}

	/**
	 * Lets the panel span all columns of the surrounding form grid, instead of taking one cell of
	 * it.
	 *
	 * <p>
	 * Use for a panel standing among the fields of a form whose content needs the whole width, e.g.
	 * a table.
	 * </p>
	 */
	public void setFullLine(boolean fullLine) {
		putState(FULL_LINE, Boolean.valueOf(fullLine));
	}

	/**
	 * Gives the panel a width of its own, instead of the width its container offers.
	 *
	 * <p>
	 * A panel of its own width no longer stretches across its container, so the alignment of the
	 * container places it - a stack aligning its children to the center, for instance, centers it.
	 * The width is a preference, not a minimum: the panel never grows beyond the space there is.
	 * </p>
	 *
	 * @param width
	 *        The width as a CSS length, e.g. {@code 380px}, or {@code null} to take the width the
	 *        container offers.
	 */
	public void setWidth(String width) {
		putState(WIDTH, width);
	}

	/**
	 * Returns the toolbar control, or {@code null}.
	 */
	public ReactToolbarControl getToolbar() {
		return _toolbar;
	}

	/**
	 * Returns the button-bar control, or {@code null}.
	 */
	public ReactToolbarControl getButtonBar() {
		return _buttonBar;
	}

	/**
	 * Sets the container of this panel.
	 *
	 * <p>
	 * A panel the container lays out as collapsed is {@link ExpansionState#MINIMIZED minimized} to
	 * its header. A panel without minimize button cannot be restored from that state, so it stays
	 * open and reports itself {@link CollapseContainer#expanded() expanded} to the container
	 * instead.
	 * </p>
	 *
	 * <p>
	 * A minimized panel taken out of its container opens: nothing shrinks with it any more.
	 * </p>
	 *
	 * @see #setMinimizeInContainer(boolean)
	 */
	@Override
	public void setCollapseContainer(CollapseContainer container) {
		if (container == null && _container != null && _expansionState == ExpansionState.MINIMIZED) {
			setExpansionState(ExpansionState.NORMALIZED);
		}
		_container = container;
		updateMinimizeInContainer();
		if (container != null && _expansionState == ExpansionState.HIDDEN) {
			container.hidden(true);
			return;
		}
		if (container != null && container.isCollapsed()) {
			if (canMinimize()) {
				setExpansionState(ExpansionState.MINIMIZED);
				container.collapsed(COLLAPSED_SIZE);
			} else {
				container.expanded();
			}
		}
	}

	/**
	 * Makes the panel offer the minimize button exactly while it stands in a
	 * {@link #setCollapseContainer(CollapsibleChild.CollapseContainer) container} that gives the
	 * room of a minimized panel to its other children, e.g. in a pane of a split panel.
	 *
	 * @param minimizeInContainer
	 *        Whether the container decides about the minimize button; {@code false} leaves the
	 *        button as given to the constructor.
	 */
	public void setMinimizeInContainer(boolean minimizeInContainer) {
		_minimizeInContainer = minimizeInContainer;
		updateMinimizeInContainer();
	}

	private void updateMinimizeInContainer() {
		if (_minimizeInContainer) {
			_minimizable = _container != null;
			updateShowMinimize();
		}
	}

	/**
	 * Sets whether this panel is shown alone in its place.
	 *
	 * <p>
	 * Nothing would take the room of the panel there, so it does not offer the minimize button. A
	 * panel that is {@link ExpansionState#MINIMIZED minimized} opens, since its content could not be
	 * reached any longer.
	 * </p>
	 */
	@Override
	public void setShownAlone(boolean shownAlone) {
		_shownAlone = shownAlone;
		updateShowMinimize();
		if (shownAlone && _expansionState == ExpansionState.MINIMIZED) {
			setExpansionState(ExpansionState.NORMALIZED);
			if (_container != null) {
				_container.expanded();
			}
		}
	}

	/**
	 * Whether the panel offers the minimize button.
	 */
	private boolean canMinimize() {
		return _minimizable && !_shownAlone;
	}

	private void updateShowMinimize() {
		putState(SHOW_MINIMIZE, Boolean.valueOf(canMinimize()));
	}

	/**
	 * Sets the maximize root, the area a maximized panel covers.
	 *
	 * <p>
	 * A panel without maximize root is not maximized.
	 * </p>
	 *
	 * @param root
	 *        The root the panel maximizes into, {@code null} for none.
	 */
	public void setMaximizeRoot(ReactMaximizeRootControl root) {
		_maximizeRoot = root;
	}

	/**
	 * Sets what happens when the user asks to open the panel in a browser window of its own.
	 *
	 * <p>
	 * With a handler, the panel offers the button for it; without one, it does not.
	 * </p>
	 *
	 * @param handler
	 *        The handler, {@code null} for none.
	 */
	public void setPopOutHandler(PopOutHandler handler) {
		_popOutHandler = handler;
		putState(SHOW_POP_OUT, Boolean.valueOf(handler != null));
	}

	/**
	 * Sets what happens when the user asks to bring the panel back from the browser window of its
	 * own it is shown in.
	 *
	 * <p>
	 * With a handler, the panel offers the button for it; without one, it does not.
	 * </p>
	 *
	 * @param handler
	 *        The handler, {@code null} for none.
	 */
	public void setDockHandler(Runnable handler) {
		_dockHandler = handler;
		putState(SHOW_DOCK, Boolean.valueOf(handler != null));
	}

	/**
	 * Whether the panel is shown elsewhere, see {@link #setDetached(boolean)}.
	 */
	public boolean isDetached() {
		return _expansionState == ExpansionState.HIDDEN;
	}

	/**
	 * Sets whether the panel is shown elsewhere, e.g. in a browser window of its own.
	 *
	 * <p>
	 * A panel shown elsewhere is {@link ExpansionState#HIDDEN hidden} and leaves the layout of its
	 * container, so that the content around it gets its room. A maximized panel is restored first.
	 * When the panel comes back, it is shown as it was before, open.
	 * </p>
	 */
	public void setDetached(boolean detached) {
		if (detached == isDetached()) {
			return;
		}
		if (detached) {
			if (_expansionState == ExpansionState.MAXIMIZED && _maximizeRoot != null) {
				_maximizeRoot.normalize();
			}
			setExpansionState(ExpansionState.HIDDEN);
		} else {
			setExpansionState(ExpansionState.NORMALIZED);
		}
		if (_container != null) {
			_container.hidden(detached);
		}
	}

	/**
	 * Handler of the button opening a panel in a browser window of its own.
	 *
	 * @see ReactPanelControl#setPopOutHandler(PopOutHandler)
	 */
	public interface PopOutHandler {

		/**
		 * Opens the panel in a browser window of its own.
		 *
		 * @param width
		 *        The width of the panel in pixels as it is displayed, {@code 0} if unknown.
		 * @param height
		 *        The height of the panel in pixels as it is displayed, {@code 0} if unknown.
		 */
		void popOut(int width, int height);

	}

	/**
	 * Expansion states for a panel.
	 */
	public enum ExpansionState {

		/** Normal display. */
		NORMALIZED,

		/** Collapsed to just the toolbar header. */
		MINIMIZED,

		/** Filling the maximize root area. */
		MAXIMIZED,

		/** Shown elsewhere, e.g. in a browser window of its own. */
		HIDDEN
	}

	/**
	 * Handles the {@link #TOGGLE_MINIMIZE_COMMAND} sent by the React client when the minimize
	 * button is clicked.
	 *
	 * <p>
	 * A panel without minimize button is not minimized, neither is a
	 * {@link ExpansionState#MAXIMIZED maximized} one.
	 * </p>
	 */
	@ReactCommandHandler(value = TOGGLE_MINIMIZE_COMMAND, technical = true)
	void handleToggleMinimize() {
		if (_expansionState == ExpansionState.MAXIMIZED || _expansionState == ExpansionState.HIDDEN) {
			return;
		}
		boolean wasMinimized = _expansionState == ExpansionState.MINIMIZED;
		boolean collapsed = !wasMinimized;

		if (collapsed && (!canMinimize() || (_container != null && !_container.canCollapse()))) {
			return;
		}

		setExpansionState(collapsed ? ExpansionState.MINIMIZED : ExpansionState.NORMALIZED);

		if (_container != null) {
			if (collapsed) {
				_container.collapsed(COLLAPSED_SIZE);
			} else {
				_container.expanded();
			}
		}
	}

	/**
	 * Handles the {@link #TOGGLE_MAXIMIZE_COMMAND} sent by the React client when the maximize
	 * button is clicked.
	 *
	 * <p>
	 * A panel without {@link #setMaximizeRoot(ReactMaximizeRootControl) maximize root} is not
	 * maximized, neither is a {@link ExpansionState#MINIMIZED minimized} one.
	 * </p>
	 */
	@ReactCommandHandler(value = TOGGLE_MAXIMIZE_COMMAND, technical = true)
	void handleToggleMaximize() {
		if (_expansionState == ExpansionState.HIDDEN) {
			return;
		}
		if (_expansionState == ExpansionState.MAXIMIZED) {
			restore();
		} else if (_maximizeRoot != null && _expansionState != ExpansionState.MINIMIZED) {
			setExpansionState(ExpansionState.MAXIMIZED);
			_maximizeRoot.maximize(this);
		}
	}

	/**
	 * Gives a {@link ExpansionState#MAXIMIZED maximized} panel its normal size again, and leaves any
	 * other one as it is.
	 */
	public void restore() {
		if (_expansionState != ExpansionState.MAXIMIZED) {
			return;
		}
		setExpansionState(ExpansionState.NORMALIZED);
		if (_maximizeRoot != null) {
			_maximizeRoot.normalize();
		}
	}

	/**
	 * Handles the {@link #POP_OUT_COMMAND} sent by the React client when the pop-out button is
	 * clicked.
	 *
	 * <p>
	 * A panel without {@link #setPopOutHandler(PopOutHandler) handler} is not popped out, neither
	 * is a {@link ExpansionState#MINIMIZED minimized} one or one shown elsewhere already.
	 * </p>
	 */
	@ReactCommandHandler(value = POP_OUT_COMMAND, technical = true, params = {
		@ReactParam(name = POP_OUT_WIDTH_ARG, type = "number",
			description = "The width of the panel in pixels, as it is displayed."),
		@ReactParam(name = POP_OUT_HEIGHT_ARG, type = "number",
			description = "The height of the panel in pixels, as it is displayed.") })
	void handlePopOut(Map<String, Object> arguments) {
		if (_popOutHandler == null || _expansionState == ExpansionState.MINIMIZED
			|| _expansionState == ExpansionState.HIDDEN) {
			return;
		}
		_popOutHandler.popOut(pixels(arguments.get(POP_OUT_WIDTH_ARG)), pixels(arguments.get(POP_OUT_HEIGHT_ARG)));
	}

	private static int pixels(Object value) {
		return value instanceof Number number ? Math.max(0, Math.round(number.floatValue())) : 0;
	}

	/**
	 * Handles the {@link #DOCK_COMMAND} sent by the React client when the button bringing the panel
	 * back is clicked.
	 */
	@ReactCommandHandler(value = DOCK_COMMAND, technical = true)
	void handleDock() {
		if (_dockHandler != null) {
			_dockHandler.run();
		}
	}
}
