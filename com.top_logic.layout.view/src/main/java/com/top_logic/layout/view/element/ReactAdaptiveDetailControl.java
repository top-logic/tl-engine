/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.control.layout.CollapsibleChild;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.layout.ReactSplitPanelControl;
import com.top_logic.layout.react.control.layout.ReactSplitPanelControl.ChildConstraint;
import com.top_logic.layout.react.control.layout.ReactToolbarControl;
import com.top_logic.layout.react.control.overlay.ReactDrawerControl;
import com.top_logic.layout.react.control.overlay.ReactDrawerControl.Anchor;
import com.top_logic.layout.react.control.overlay.ReactDrawerControl.Position;
import com.top_logic.layout.react.control.overlay.ReactDrawerControl.Size;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.reveal.ChildRevealer;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.layout.responsive.DisplayClassModel.DisplayClassListener;
import com.top_logic.layout.structure.OrientationAware.Orientation;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewBuildObserver;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewUnitControl;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.DirtyChannel;
import com.top_logic.layout.view.channel.VetoForwarder;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandScope;
import com.top_logic.layout.view.command.SelectionCommands;
import com.top_logic.layout.view.element.AdaptiveDetailElement.Config;
import com.top_logic.layout.view.form.StateHandler;
import com.top_logic.layout.view.navigation.RevealPath;
import com.top_logic.layout.view.navigation.RevealRegistry;
import com.top_logic.model.listen.ObservedObjects;
import com.top_logic.util.Resources;
import com.top_logic.layout.view.channel.ViewChannel.ChannelListener;

/**
 * Server-side control of {@link AdaptiveDetailElement}.
 *
 * <p>
 * Renders one of three presentations of the shared {@code <selector>}/{@code <detail>}
 * configuration, chosen from the subsession's {@link DisplayClassModel} and the element's
 * {@link DetailDisplay}:
 * </p>
 * <ul>
 * <li>{@link DisplayClass#REGULAR} with {@link DetailDisplay#SPLIT} - a horizontal
 * {@link ReactSplitPanelControl split} with the selector and the detail side by side.</li>
 * <li>{@link DisplayClass#REGULAR} with {@link DetailDisplay#DRAWER} - the selector at full width,
 * overlaid by a {@link ReactDrawerControl drawer} holding the detail. The drawer is anchored in
 * this control's own area, so the surrounding chrome stays visible; it opens while the selection
 * channel holds a value, carries that value's label as its title, and clears the selection when it
 * is dismissed.</li>
 * <li>{@link DisplayClass#COMPACT} - the selector full-bleed, replaced by the detail while the
 * selection channel holds a value.</li>
 * </ul>
 *
 * <p>
 * The selector and the detail are built once and kept across selection changes: both are bound to
 * the selection channel and follow it themselves. The compact presentation, which exchanges one for
 * the other, keeps its selector as well: while the detail is displayed, the selector stays a (hidden)
 * child of this control, and dropping the selection displays the very same selector again, with its
 * expanded nodes, filters, sorting, search and scroll position. There, the detail is built when the
 * first object is selected and disposed when the selection is dropped.
 * </p>
 *
 * <p>
 * A change of the display class exchanges the presentation only and takes the selector and the
 * detail along. They stay attached on their way, so that a form in the detail keeps its input, its
 * edit mode and its lock. A maximized panel in them gets its normal size again. A detail with unsaved
 * input is never disposed by it: while the compact presentation has no selection to show it for, it
 * is kept without being displayed, until an object is selected or the display is wide again. Its
 * input still counts as unsaved in the page around.
 * </p>
 *
 * <p>
 * Only the split shows the selector and the detail side by side. In the other presentations, both
 * learn that they are {@link CollapsibleChild#setShownAlone(boolean) shown alone}, so that a panel
 * does not offer to minimize it where nothing takes its room.
 * </p>
 *
 * <p>
 * In compact mode the <em>outermost</em> (coordinator) control sends the levels of all nested
 * elements (home + one level per selected object down the chain). The client shows a link back to
 * the previous level; tapping it clears the selections from that level down. Nested controls send
 * no levels of their own.
 * </p>
 *
 * <p>
 * Beside the link, the coordinator offers the {@link #getSelectionCommands() commands of the list}
 * the shown object was selected in: that list is hidden behind the detail. Of several levels it is
 * the list of the deepest one with a selection. The buttons work on the models of the hidden list,
 * which stays attached and therefore keeps following its inputs.
 * </p>
 *
 * <p>
 * An open drawer offers the commands of the list it lies over beside its title in the same way. Each
 * element has a drawer of its own, which stays displayed when an object is selected further down. Its
 * head therefore always offers the commands on the object it is titled with; those on an object
 * selected inside the drawer are in the drawer: at their list, and in the head of its own drawer.
 * </p>
 *
 * <p>
 * The same buttons may work on another object from one moment to the next, for example when a command
 * deletes the shown object and the list selects the one above. The {@link #SUBJECT} tells the client,
 * which then takes the focus off the command.
 * </p>
 *
 * <p>
 * The title of the drawer and the names in the bar follow the objects they name: an object that is
 * edited shows under its present name at once.
 * </p>
 *
 * <p>
 * While this control is not displayed - its page is covered by another one -, neither a change of the
 * display class nor one of the selection builds anything. The control catches up when it is displayed
 * again, after the channels of the view, which follow the model only while the view is displayed, have
 * their current values. A presentation that still fits then - the window has its former width again -
 * stays.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class ReactAdaptiveDetailControl extends ReactControl implements ChildRevealer {

	private static final String REACT_MODULE = "TLAdaptiveDetail";

	private static final String CONTENT = "content";

	private static final String OVERLAY = "overlay";

	/**
	 * State: the selector kept while the detail replaces it in the compact presentation, displayed
	 * hidden by the client so that it keeps its whole state, its scroll positions included.
	 */
	private static final String PARKED = "parked";

	/**
	 * Whether the detail replaces the selector instead of standing beside or above it: the selector
	 * then leaves choosing an entry to Enter, Space and a click, and its arrow keys only move the
	 * cursor.
	 */
	public static final String REPLACING = "replacing";

	private static final String BREADCRUMB = "breadcrumb";

	/**
	 * State: the {@link ReactToolbarControl toolbar} with the commands of the list on the shown
	 * object, beside the link back in the bar of the compact presentation. Present only while the
	 * toolbar holds a command.
	 */
	public static final String TOOLBAR = "toolbar";

	/**
	 * State: a number that changes whenever the commands offered at the detail - in the bar or in the
	 * head of the drawer - begin to work on another object. It stays when the object itself changes,
	 * and when another level is shown, which has commands of its own.
	 */
	public static final String SUBJECT = "subject";

	/**
	 * Segment appended to the personalization key of the context to form the key the
	 * {@link SplitSizePersonalization} of the split presentation is stored under.
	 */
	private static final String KEY_SEGMENT = ".adaptive-detail";

	private final ViewContext _context;

	private final ViewContext _selectorContext;

	private final ViewContext _detailContext;

	/** The commands of the selector that work on the selected object. */
	private final SelectionCommands _selectionCommands;

	private final List<UIElement> _selector;

	private final List<UIElement> _detail;

	/** Builds the {@link #_detail}. */
	private final Supplier<ReactControl> _detailContent;

	private final ViewChannel _selectionChannel;

	private final DisplayClassModel _displayModel;

	private final DisplayClassListener _displayListener;

	/** Whether this is the outermost element (sends the levels for the link back in compact mode). */
	private final boolean _coordinator;

	/** The chain of selection levels (this level first, then nested), only set for a coordinator. */
	private final List<Level> _chain;

	/**
	 * The commands of the lists currently displayed, by the selection channel of their level. Only
	 * filled for a coordinator, by the levels themselves.
	 */
	private final Map<ViewChannel, CommandScope> _levelCommands = new IdentityHashMap<>();

	private final Runnable _levelCommandsListener = this::updateBarCommands;

	/** The commands offered in the bar of the compact presentation, none while there is no bar. */
	private final SelectionToolbar _barCommands;

	/** The text naming the object selected at this level. */
	private final Function<Object, String> _label;

	private final String _homeLabel;

	private final DetailDisplay _detailDisplay;

	private final int _drawerSize;

	private final ChildConstraint _selectorConstraint;

	private final ChildConstraint _detailConstraint;

	/** The selector kept hidden while the compact presentation displays the detail. */
	private ReactControl _parked;

	/** The split holding the selector and the detail, while that presentation is displayed. */
	private ReactSplitPanelControl _split;

	/** The selector, the same in every presentation. */
	private ReactControl _selectorControl;

	/** The detail, the same in every presentation; {@code null} while there is none. */
	private ReactControl _detailControl;

	/** The forms in the detail with unsaved input. */
	private final DirtyChannel _unsaved;

	/** The drawer holding the detail, while the drawer presentation is displayed. */
	private ReactDrawerControl _drawer;

	/** The commands offered in the head of the {@link #_drawer}, none while it is closed. */
	private SelectionToolbar _drawerCommands;

	private boolean _disposed;

	/** The display class the current presentation was built for, {@code null} before the first one. */
	private DisplayClass _shownClass;

	/** The value of {@link #SUBJECT}, sent from the first change on. */
	private int _subject;

	/** The object the commands at the detail worked on last, {@code null} before the first one. */
	private Object _subjectObject;

	/** The level the {@link #_subjectObject} is selected at, counted from one. */
	private int _subjectLevel;

	/** The selected objects named in the head of the drawer or in the bar. */
	private final ObservedObjects _named = new ObservedObjects(event -> updateNames());

	/**
	 * Creates a new {@link ReactAdaptiveDetailControl}.
	 *
	 * @param context
	 *        The {@link ViewContext} used to build the selector and detail child controls.
	 * @param element
	 *        The configured element this control displays, addressed when the selector or the
	 *        detail is to be brought into view.
	 * @param selector
	 *        The master content elements (write the selection channel).
	 * @param detail
	 *        The detail content elements (bound to the selection channel).
	 * @param selectionChannel
	 *        The shared selection channel.
	 * @param resetOn
	 *        Channels whose change resets {@code selectionChannel} to {@code null} (an upstream
	 *        master selection this selection depends on); may be empty.
	 * @param coordinator
	 *        Whether this is the outermost element that sends the levels of all nested elements,
	 *        from which the client draws the link back to the previous level.
	 * @param chain
	 *        The ordered chain of selection levels (this level first, then nested); only relevant
	 *        for a coordinator, otherwise {@code null}.
	 * @param homeLabel
	 *        Label of the first level, or {@code null} for a default.
	 * @param detailDisplay
	 *        How the detail is presented beside the selector on a wide viewport.
	 * @param drawerSize
	 *        The width in pixels of the drawer the detail is displayed in.
	 * @param selectorConstraint
	 *        The size of the selector in the split beside the detail.
	 * @param detailConstraint
	 *        The size of the detail in the split beside the selector.
	 */
	public ReactAdaptiveDetailControl(ViewContext context, AdaptiveDetailElement element,
			List<UIElement> selector, List<UIElement> detail,
			ViewChannel selectionChannel, List<ViewChannel> resetOn, boolean coordinator, List<Level> chain,
			String homeLabel, DetailDisplay detailDisplay, int drawerSize,
			ChildConstraint selectorConstraint, ChildConstraint detailConstraint) {
		super(context, null, REACT_MODULE);
		_context = context;
		RevealPath here = RevealPath.of(context);
		_selectionCommands = new SelectionCommands(selectionChannel, context.getScope(SelectionCommands.class));
		// Descend the personalization path per side, so that an element nested in the detail gets a
		// personalization key of its own.
		_selectorContext =
			context.childContext(Config.SELECTOR).withScope(RevealPath.class, here.append(element, Config.SELECTOR))
				.withScope(SelectionCommands.class, _selectionCommands);
		ViewContext detailContext =
			context.childContext(Config.DETAIL).withScope(RevealPath.class, here.append(element, Config.DETAIL));
		// The levels nested in the detail report their commands to the outermost element.
		_detailContext = coordinator ? detailContext.withScope(ReactAdaptiveDetailControl.class, this) : detailContext;
		_unsaved = new DirtyChannel(context.getDirtyChannel());
		_detailContext.setDirtyChannel(_unsaved);
		_selector = selector;
		_detail = detail;
		// The compact presentation builds the detail only when an object is selected.
		_detailContent = ViewBuildObserver.announce(_detailContext, element.getLocation(), this::buildDetail);
		_selectionChannel = selectionChannel;
		_coordinator = coordinator;
		_chain = chain;
		_label = element::label;
		_homeLabel = homeLabel;
		_detailDisplay = detailDisplay;
		_drawerSize = drawerSize;
		_selectorConstraint = selectorConstraint;
		_detailConstraint = detailConstraint;
		_displayModel = context.getDisplayClassModel();
		_barCommands = new SelectionToolbar(context, this, toolbar -> putState(TOOLBAR, toolbar));
		getSelectionCommands().addListener(this::updateDrawerCommands);

		ReactAdaptiveDetailControl outermost =
			coordinator ? this : context.getScope(ReactAdaptiveDetailControl.class);
		if (outermost != null) {
			outermost.addLevelCommands(selectionChannel, getSelectionCommands());
			addCleanupAction(() -> outermost.removeLevelCommands(selectionChannel, getSelectionCommands()));
		}

		_displayListener = (sender, oldValue, newValue) -> {
			if (isAttached() && !isDisplayPending()) {
				renderPresentation();
			}
		};
		_displayModel.addListener(DisplayClassModel.DISPLAY_CLASS, _displayListener);
		addCleanupAction(() -> _displayModel.removeListener(DisplayClassModel.DISPLAY_CLASS, _displayListener));

		Registration selectionRegistration =
			_selectionChannel.addListener((sender, oldValue, newValue) -> onSelectionChanged());
		addCleanupAction(selectionRegistration::dispose);

		// Reset this selection whenever a master selection it depends on changes, so a stale value
		// cannot resurface under a different master (the selector that would prune it may not be
		// rendered in compact mode).
		ChannelListener resetListener = (sender, oldValue, newValue) -> _selectionChannel.set(null);
		for (ViewChannel master : resetOn) {
			Registration resetRegistration = master.addListener(resetListener);
			addCleanupAction(resetRegistration::dispose);

			// The reset discards the detail's selection, so the unsaved changes blocking it are
			// reported when the master is asked, before the master is written.
			addCleanupAction(VetoForwarder.forward(master, _selectionChannel));
		}

		// Keep the bar in sync when a deeper selection changes (the own selection is handled
		// by the selection listener via renderPresentation). The coordinator control is stable, so
		// these listeners never fire on a torn-down control.
		if (coordinator && chain != null) {
			ChannelListener breadcrumbListener = (sender, oldValue, newValue) -> updateBar();
			for (int i = 1; i < chain.size(); i++) {
				ViewChannel deeper = chain.get(i).selection();
				Registration breadcrumbRegistration = deeper.addListener(breadcrumbListener);
				addCleanupAction(breadcrumbRegistration::dispose);
			}
		}

		RevealRegistry registry = context.getRevealRegistry();
		if (registry != null) {
			addCleanupAction(registry.registerContainer(element, here, this));
		}

		renderPresentation();
	}

	/**
	 * Catches up with what happened while this control was not displayed, before its content is
	 * displayed.
	 */
	@Override
	protected void beforeContentDisplayed() {
		super.beforeContentDisplayed();
		if (isOutdated()) {
			renderPresentation();
		} else {
			if (_drawer != null) {
				updateDrawer();
			}
			updateBar();
		}
		_named.attach(_context.getModelScope());
	}

	@Override
	protected void onDetach() {
		_named.detach();
		super.onDetach();
	}

	/**
	 * Whether the current presentation is not the one for the display class and the selection.
	 */
	private boolean isOutdated() {
		DisplayClass displayClass = _displayModel.getDisplayClass();
		return displayClass != _shownClass
			|| displayClass == DisplayClass.COMPACT && hasSelection() != (_parked != null);
	}

	/**
	 * The value of the given selection channel, {@code null} when nothing is selected: no object, an
	 * empty set of objects, or none that still exists.
	 */
	private static Object selected(ViewChannel selection) {
		Object value = DeletedObjects.withoutDeleted(selection.get());
		return value instanceof Collection<?> objects && objects.isEmpty() ? null : value;
	}

	private boolean hasSelection() {
		return selected(_selectionChannel) != null;
	}

	/**
	 * Names the selected objects as they are called now, and observes them for a change of the name.
	 */
	private void updateNames() {
		if (_disposed) {
			return;
		}
		List<Object> named = new ArrayList<>();
		Object selection = selected(_selectionChannel);
		if (_drawer != null && selection != null) {
			_drawer.setTitle(_label.apply(selection));
			named.addAll(ObservedObjects.objects(selection));
		}
		for (int n = 0, shown = shownLevels(); n < shown; n++) {
			named.addAll(ObservedObjects.objects(selected(_chain.get(n).selection())));
		}
		putStateIfChanged(BREADCRUMB, buildBreadcrumb());
		updateSubject();
		_named.observeValue(named);
	}

	/**
	 * Notes the object the commands at the detail work on, and tells the client when it is another one.
	 */
	private void updateSubject() {
		int level = _drawer != null ? 1 : shownLevels();
		if (level == 0) {
			return;
		}
		Object object = selected(_drawer != null ? _selectionChannel : _chain.get(level - 1).selection());
		if (object == null) {
			return;
		}
		if (level == _subjectLevel && !object.equals(_subjectObject)) {
			_subject++;
			putState(SUBJECT, Integer.valueOf(_subject));
		}
		_subjectLevel = level;
		_subjectObject = object;
	}

	/**
	 * Brings the selector or the detail side into view.
	 *
	 * <p>
	 * On a wide viewport the selector is displayed anyway, beside the detail or underneath its
	 * drawer. On a narrow one the selector returns by dropping the selection, exactly as the link
	 * back to the first level does. The detail, in every presentation, appears as soon as the
	 * selection channel holds the object it displays.
	 * </p>
	 */
	@Override
	public void revealChild(String key) {
		if (Config.SELECTOR.equals(key)) {
			if (_displayModel.getDisplayClass() == DisplayClass.COMPACT) {
				_selectionChannel.set(null);
			}
		} else if (!Config.DETAIL.equals(key)) {
			throw new IllegalArgumentException("A master-detail element has no side '" + key + "'.");
		}
	}

	/**
	 * The unsaved changes standing in the way of dropping the selection, where returning to the
	 * selector does so.
	 */
	@Override
	public List<StateHandler> dirtyHandlers(String key) {
		boolean dropsSelection = Config.SELECTOR.equals(key)
			&& _displayModel.getDisplayClass() == DisplayClass.COMPACT && _selectionChannel.get() != null;
		return dropsSelection ? _selectionChannel.dirtyHandlers() : List.of();
	}

	/**
	 * The commands displayed in the selector that work on the selected object, see
	 * {@link SelectionCommands}.
	 *
	 * <p>
	 * They are available as long as the selector is displayed, also while the compact presentation
	 * keeps it hidden behind the detail.
	 * </p>
	 */
	public CommandScope getSelectionCommands() {
		return _selectionCommands.getCommands();
	}

	private void onSelectionChanged() {
		if (isDisplayPending()) {
			return;
		}
		// A displayed detail reacts to the channel itself. Only COMPACT toggles selector vs. detail,
		// which needs a rebuild. A drawer presentation keeps its detail as well and only follows the
		// selection with the panel it is shown in.
		if (_displayModel.getDisplayClass() == DisplayClass.COMPACT) {
			boolean detailShown = _parked != null;
			if (detailShown && hasSelection()) {
				updateBar();
			} else {
				renderPresentation();
			}
		} else if (_drawer != null) {
			updateDrawer();
		}
	}

	/**
	 * Opens the drawer on the object now selected (titled with its label) and closes it when the
	 * selection is dropped.
	 *
	 * <p>
	 * The title of a closing drawer is left untouched: it stays readable while the panel slides
	 * out, and the next opening replaces it.
	 * </p>
	 */
	private void updateDrawer() {
		updateNames();
		updateDrawerCommands();
		if (hasSelection()) {
			_drawer.open();
		} else {
			_drawer.close();
		}
	}

	/**
	 * Offers the commands of the list this drawer lies over in its head, none while it is closed.
	 */
	private void updateDrawerCommands() {
		if (_drawer != null) {
			_drawerCommands.setCommands(
				hasSelection() ? getSelectionCommands().getAllCommands() : List.of());
		}
	}

	private void renderPresentation() {
		if (_disposed) {
			// A nested control may still receive a display-class event from the stack-copy of
			// listeners after its parent rebuilt and tore it down; ignore it.
			return;
		}
		_shownClass = _displayModel.getDisplayClass();
		boolean compact = _shownClass == DisplayClass.COMPACT;

		ReactSplitPanelControl oldSplit = _split;
		ReactDrawerControl oldDrawer = _drawer;
		// Neither the selector nor the detail is detached on its way: a form does not notice the change.
		if (oldSplit != null) {
			oldSplit.releaseChild(1);
			oldSplit.releaseChild(0);
		}
		restorePanels(_selectorControl);
		restorePanels(_detailControl);

		if (_selectorControl == null) {
			_selectorControl = buildSelector();
		}
		ReactControl retiredDetail = null;
		if (compact && !hasSelection()) {
			if (_detailControl != null && !_unsaved.hasDirtyHandlers()) {
				retiredDetail = _detailControl;
				_detailControl = null;
			}
		} else if (_detailControl == null) {
			_detailControl = _detailContent.get();
		}

		// Before the split takes them: a panel takes the remembered state of a collapsed pane over only
		// where it offers to minimize it.
		boolean shownAlone = compact || _detailDisplay == DetailDisplay.DRAWER;
		reportShownAlone(_selectorControl, shownAlone);
		reportShownAlone(_detailControl, shownAlone);

		ReactControl built;
		ReactControl parked = null;
		ReactDrawerControl drawer = null;
		_split = null;
		if (compact) {
			built = hasSelection() ? _detailControl : _selectorControl;
			parked = hasSelection() ? _selectorControl : null;
		} else if (_detailDisplay == DetailDisplay.DRAWER) {
			built = _selectorControl;
			drawer = buildDetailDrawer();
		} else {
			_split = buildRegularSplit();
			built = _split;
		}

		_parked = parked;
		_drawer = drawer;
		Object token = beginUpdate();
		if (drawer == null) {
			_drawerCommands = null;
		} else {
			_drawerCommands = new SelectionToolbar(_context, drawer, drawer::setToolbar);
			updateDrawer();
		}
		putState(CONTENT, built);
		putState(PARKED, parked);
		putState(OVERLAY, drawer);
		putStateIfChanged(REPLACING, Boolean.valueOf(compact));
		updateNames();
		updateBarCommands();
		commitUpdate(token);
		ReactControl discarded = retiredDetail;
		TeardownScope.run(() -> {
			retirePresentation(oldSplit, oldDrawer, discarded);
			// The parked selector stays attached.
			visibleChildrenChanged();
		});
	}

	/**
	 * Disposes what the presentation displayed now replaces.
	 *
	 * @param oldSplit
	 *        The split of the presentation before, {@code null} if it had none.
	 * @param oldDrawer
	 *        The drawer of the presentation before, {@code null} if it had none.
	 * @param retiredDetail
	 *        The detail that is not needed any longer, {@code null} if it is kept.
	 */
	private void retirePresentation(ReactSplitPanelControl oldSplit, ReactDrawerControl oldDrawer,
			ReactControl retiredDetail) {
		boolean compact = _displayModel.getDisplayClass() == DisplayClass.COMPACT;
		TeardownScope.run(() -> {
			if (oldSplit != null) {
				ContentControls.retire(oldSplit);
			}
			if (oldDrawer != null) {
				oldDrawer.setChild(null);
				ContentControls.retire(oldDrawer);
			}
			if (retiredDetail != null) {
				ContentControls.retire(retiredDetail);
			} else if (compact && !hasSelection() && _detailControl != null) {
				// Kept for its unsaved input only.
				_detailControl.detach();
			}
		});
	}

	private static void reportShownAlone(ReactControl side, boolean shownAlone) {
		if (side instanceof CollapsibleChild collapsible) {
			collapsible.setShownAlone(shownAlone);
		}
	}

	/** Gives the maximized panels displayed in the given content their normal size again. */
	private static void restorePanels(ReactControl content) {
		if (content == null) {
			return;
		}
		if (content instanceof ReactPanelControl panel) {
			panel.restore();
		}
		for (ReactControl child : content.displayedChildren()) {
			restorePanels(child);
		}
	}

	@Override
	protected void cleanupChildren() {
		super.cleanupChildren();
		// A detail kept for its unsaved input is not displayed.
		if (_detailControl != null) {
			_detailControl.cleanupTree();
		}
	}

	/**
	 * The {@link #PARKED} selector is rendered but covered by the detail: what it contains neither
	 * names anything in the URL nor takes up a route.
	 */
	@Override
	public List<ReactControl> visibleChildren() {
		if (_parked == null) {
			return super.visibleChildren();
		}
		List<ReactControl> result = new ArrayList<>(super.visibleChildren());
		result.remove(_parked);
		return result;
	}

	/**
	 * Brings the link back and the commands beside it in line with the selections.
	 */
	private void updateBar() {
		Object token = beginUpdate();
		updateNames();
		updateBarCommands();
		commitUpdate(token);
	}

	private void addLevelCommands(ViewChannel selection, CommandScope commands) {
		CommandScope former = _levelCommands.put(selection, commands);
		if (former != null) {
			former.removeListener(_levelCommandsListener);
		}
		commands.addListener(_levelCommandsListener);
		updateBarCommands();
	}

	private void removeLevelCommands(ViewChannel selection, CommandScope commands) {
		commands.removeListener(_levelCommandsListener);
		// A rebuilt level has reported its new commands before the former ones are given up.
		if (_levelCommands.remove(selection, commands)) {
			updateBarCommands();
		}
	}

	/**
	 * Offers the commands of the list the shown object was selected in, none while the list itself
	 * is displayed.
	 */
	private void updateBarCommands() {
		if (isDisposed() || !_coordinator) {
			return;
		}
		int shown = shownLevels();
		CommandScope commands = shown == 0 ? null : _levelCommands.get(_chain.get(shown - 1).selection());
		_barCommands.setCommands(commands == null ? List.of() : commands.getAllCommands());
	}

	/**
	 * The number of levels of the compact presentation the user has gone down: those from the first
	 * one on that have an object selected. Zero while the first list is displayed, and for every
	 * control showing no bar (not a coordinator, not compact).
	 */
	private int shownLevels() {
		if (!_coordinator || _chain == null || _displayModel.getDisplayClass() != DisplayClass.COMPACT) {
			return 0;
		}
		int result = 0;
		while (result < _chain.size() && selected(_chain.get(result).selection()) != null) {
			result++;
		}
		return result;
	}

	/**
	 * Builds the levels for the coordinator in compact mode: a home crumb plus one crumb per
	 * selected object down the chain. The client draws the link back to the previous level from
	 * them. Returns {@code null} when no bar should be shown (not a coordinator, not compact, or
	 * nothing selected yet).
	 */
	private List<Map<String, Object>> buildBreadcrumb() {
		int shown = shownLevels();
		if (shown == 0) {
			return null;
		}
		List<Map<String, Object>> items = new ArrayList<>();
		items.add(crumb(0, _homeLabel != null ? _homeLabel : Resources.getInstance().getString(I18NConstants.ADAPTIVE_DETAIL_HOME)));
		for (int i = 0; i < shown; i++) {
			Level level = _chain.get(i);
			items.add(crumb(i + 1, level.label().apply(selected(level.selection()))));
		}
		return items;
	}

	private static Map<String, Object> crumb(int depth, String label) {
		Map<String, Object> entry = new HashMap<>(2);
		entry.put("depth", Integer.valueOf(depth));
		entry.put("label", label);
		return entry;
	}

	private ReactSplitPanelControl buildRegularSplit() {
		// Read on each build: the sizes may have been dragged since the last split was built.
		SplitSizePersonalization personalization = new SplitSizePersonalization(
			_context.getPersonalizationKey() + KEY_SEGMENT, List.of(_selectorConstraint, _detailConstraint));
		ReactSplitPanelControl split = personalization.createSplitPanel(_context, Orientation.HORIZONTAL, true);
		personalization.addPane(split, 0, _selectorControl);
		personalization.addPane(split, 1, _detailControl);
		return split;
	}

	/**
	 * Builds the drawer the detail is displayed in, closed.
	 *
	 * <p>
	 * Dismissing the drawer drops the selection, which is what closes it - and what lets the same
	 * object be selected again to bring it back. A detail refusing to be left (unsaved changes)
	 * vetoes that channel write, and the drawer stays open.
	 * </p>
	 */
	private ReactDrawerControl buildDetailDrawer() {
		ReactDrawerControl drawer = new ReactDrawerControl(_context, null, Position.RIGHT, Size.MEDIUM,
			Anchor.CONTAINER, () -> _selectionChannel.set(null));
		drawer.setWidth(_drawerSize);
		drawer.setChild(_detailControl);
		return drawer;
	}

	private ReactControl buildSelector() {
		return ViewUnitControl.create(_selectorContext, ctx -> ContentControls.toControl(_selector, ctx));
	}

	private ReactControl buildDetail() {
		return ViewUnitControl.create(_detailContext, ctx -> ContentControls.toControl(_detail, ctx));
	}

	/**
	 * Navigates back to a level: clears the chain selections from the level's depth down,
	 * returning the drill-in to that level (the link back to the previous level).
	 *
	 * @param arguments
	 *        Command arguments; {@code "depth"} is the target chain depth to clear from.
	 */
	@ReactCommandHandler("navigate")
	void handleNavigate(Map<String, Object> arguments) {
		if (_chain == null) {
			return;
		}
		Object depthArg = arguments.get("depth");
		if (!(depthArg instanceof Number)) {
			return;
		}
		int depth = ((Number) depthArg).intValue();
		if (depth < 0 || depth >= _chain.size()) {
			return;
		}
		navigateTo(depth);
	}

	/**
	 * Clears the selections of the chain from the given depth down.
	 *
	 * <p>
	 * When unsaved changes object to it, the way back is retried as a whole: the deeper selections are
	 * cleared as well, so that none of them comes back below another object.
	 * </p>
	 */
	private void navigateTo(int depth) {
		try {
			for (int j = depth; j < _chain.size(); j++) {
				_chain.get(j).selection().set(null);
			}
		} catch (ChannelVetoException ex) {
			throw ex.withContinuation(() -> navigateTo(depth));
		}
	}

	@Override
	protected void onCleanup() {
		_disposed = true;
		super.onCleanup();
	}


	/**
	 * One level of a chain of nested {@link AdaptiveDetailElement}s.
	 *
	 * @param selection
	 *        The selection channel of the level.
	 * @param label
	 *        The text naming an object selected at the level, see
	 *        {@link AdaptiveDetailElement#label(Object)}.
	 */
	public record Level(ViewChannel selection, Function<Object, String> label) {
		// The components are the whole state.
	}

}
