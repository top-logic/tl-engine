/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.layout;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import com.top_logic.layout.DisplayUnit;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactParam;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.layout.responsive.DisplayClassModel.DisplayClassListener;
import com.top_logic.layout.structure.OrientationAware.Orientation;
import com.top_logic.layout.structure.Scrolling;

/**
 * A {@link ReactControl} that arranges child controls along a single axis with optional drag
 * resizing.
 *
 * <p>
 * Tracks which children are collapsed. A child that is a {@link CollapsibleChild} reports when it
 * collapses, and its area shrinks to the size the child reports. When all children are collapsed,
 * the split panel itself collapses in its own container, being a {@link CollapsibleChild} itself
 * (cascading collapse).
 * </p>
 *
 * <p>
 * In a window of the {@link DisplayClass#COMPACT compact} display class, a horizontal split panel
 * stacks its panes one below the other: it is laid out as a vertical split, so that each pane gets
 * the full width of the narrow window. The panes share the height in equal parts; a pane that the
 * user resizes there keeps its height until the window is wide again, but this size is neither
 * reported for persistence nor does it change the sizes of the panes side by side, which the panes get
 * back as soon as the window is {@link DisplayClass#REGULAR regular} again. A size a child
 * {@link CollapseContainer#requestSize(float, DisplayUnit) asks for} and the minimum sizes are
 * widths and do not apply to stacked panes. Collapsing works in both layouts. A vertical split panel
 * is laid out the same way in both display classes. The display class is the one of the
 * {@link ReactContext#getDisplayClassModel() window} the split panel is displayed in; a split panel
 * follows a change of it while it is {@link #isAttached() displayed}.
 * </p>
 *
 * <p>
 * The React component {@code TLSplitPanel} receives the following state:
 * </p>
 * <ul>
 * <li>{@code orientation} - {@link #ORIENTATION_HORIZONTAL} or {@link #ORIENTATION_VERTICAL}, the
 * orientation the panes are laid out in</li>
 * <li>{@code resizable} - whether splitters are shown between children</li>
 * <li>{@code children} - list of child descriptors, each merging
 * {@code {controlId, module, state}} with layout constraint fields
 * {@code {size, unit, minSize, scrolling, collapsed, hidden}}</li>
 * </ul>
 */
public class ReactSplitPanelControl extends ReactControl implements CollapsibleChild {

	private static final String REACT_MODULE = "TLSplitPanel";

	/**
	 * State: the orientation the panes are laid out in, {@link #ORIENTATION_HORIZONTAL} or
	 * {@link #ORIENTATION_VERTICAL}.
	 *
	 * @see #ReactSplitPanelControl(ReactContext, Orientation, boolean)
	 */
	public static final String ORIENTATION = "orientation";

	/** Value of {@link #ORIENTATION}: the panes side by side. */
	public static final String ORIENTATION_HORIZONTAL = "horizontal";

	/** Value of {@link #ORIENTATION}: the panes one below the other. */
	public static final String ORIENTATION_VERTICAL = "vertical";

	/** @see #ReactSplitPanelControl(ReactContext, Orientation, boolean) */
	private static final String RESIZABLE = "resizable";

	/** @see #addChild(ReactControl, ChildConstraint) */
	private static final String CHILDREN = "children";

	/** Child descriptor: the child {@link ReactControl}. */
	private static final String CONTROL = "control";

	/** Child descriptor: size in the given unit. */
	private static final String SIZE = "size";

	/** Child descriptor: size unit ({@code "px"} or {@code "%"}). */
	private static final String UNIT = "unit";

	/** Child descriptor: minimum size in pixels. */
	private static final String MIN_SIZE = "minSize";

	/** Child descriptor: CSS overflow strategy. */
	private static final String SCROLLING = "scrolling";

	/** Child descriptor: whether the child is collapsed. */
	private static final String COLLAPSED = "collapsed";

	/**
	 * Child descriptor: whether the child left the layout, see
	 * {@link CollapsibleChild.CollapseContainer#hidden(boolean)}; written only while it is set.
	 */
	private static final String HIDDEN = "hidden";

	/**
	 * Command sent by the client after a splitter drag.
	 *
	 * @see #handleUpdateSizes(Map)
	 */
	public static final String UPDATE_SIZES_COMMAND = "updateSizes";

	/**
	 * Command sent by the client to give the panes their default sizes back.
	 *
	 * @see #handleResetSizes()
	 */
	public static final String RESET_SIZES_COMMAND = "resetSizes";

	/**
	 * Argument of {@link #UPDATE_SIZES_COMMAND}: map of the control IDs of the open panes to their
	 * sizes, each in the unit of its pane.
	 */
	public static final String SIZES_ARG = "sizes";

	private final List<ChildEntry> _children = new ArrayList<>();

	private final List<Map<String, Object>> _childDescriptors = new ArrayList<>();

	private final boolean _resizable;

	/** The orientation the split panel is configured with. */
	private final Orientation _orientation;

	/** The display class of the window the split panel is displayed in. */
	private final DisplayClassModel _displayModel;

	private final DisplayClassListener _displayListener = (sender, oldValue, newValue) -> updateLayout();

	/**
	 * Whether the panes of this horizontal split panel are stacked one below the other, because the
	 * window is {@link DisplayClass#COMPACT compact}.
	 */
	private boolean _stacked;

	private CollapseContainer _container;

	private final Consumer<Map<String, Float>> _onSizesChanged;

	private final BiConsumer<Integer, Boolean> _onChildCollapsed;

	private final Runnable _onSizesReset;

	/**
	 * Creates a new {@link ReactSplitPanelControl} with persistence callbacks.
	 *
	 * @param orientation
	 *        The layout orientation (horizontal or vertical).
	 * @param resizable
	 *        Whether draggable splitters are shown between children.
	 * @param onSizesChanged
	 *        Called after a drag-resize with a map of control ID to size of every pane in pane
	 *        order, each in the unit of its pane; for a collapsed pane, the size it expands to. May
	 *        be {@code null}.
	 * @param onChildCollapsed
	 *        Called when a child collapses or expands, with ({@code childIndex}, collapsed). May be
	 *        {@code null}.
	 */
	public ReactSplitPanelControl(ReactContext context, Orientation orientation, boolean resizable,
			Consumer<Map<String, Float>> onSizesChanged,
			BiConsumer<Integer, Boolean> onChildCollapsed) {
		this(context, orientation, resizable, onSizesChanged, onChildCollapsed, null);
	}

	/**
	 * Creates a new {@link ReactSplitPanelControl} with persistence callbacks.
	 *
	 * @param orientation
	 *        The layout orientation (horizontal or vertical).
	 * @param resizable
	 *        Whether draggable splitters are shown between children.
	 * @param onSizesChanged
	 *        Called after a drag-resize with a map of control ID to size of every pane in pane
	 *        order, each in the unit of its pane; for a collapsed pane, the size it expands to. May
	 *        be {@code null}.
	 * @param onChildCollapsed
	 *        Called when a child collapses or expands, with ({@code childIndex}, collapsed). May be
	 *        {@code null}.
	 * @param onSizesReset
	 *        Called after the user reset the panes to their default sizes, so that remembered sizes
	 *        are forgotten. May be {@code null}.
	 */
	public ReactSplitPanelControl(ReactContext context, Orientation orientation, boolean resizable,
			Consumer<Map<String, Float>> onSizesChanged,
			BiConsumer<Integer, Boolean> onChildCollapsed, Runnable onSizesReset) {
		super(context, null, REACT_MODULE);
		_resizable = resizable;
		_orientation = orientation;
		_onSizesChanged = onSizesChanged;
		_onChildCollapsed = onChildCollapsed;
		_onSizesReset = onSizesReset;
		_displayModel = context.getDisplayClassModel();
		_stacked = computeStacked();
		addCleanupAction(this::unobserveDisplayClass);

		putState(ORIENTATION, layoutOrientation());
		putState(RESIZABLE, Boolean.valueOf(resizable));
		putState(CHILDREN, _childDescriptors);
	}

	/**
	 * Whether the panes are laid out one below the other although the split panel is configured
	 * horizontal, because the window it is displayed in is {@link DisplayClass#COMPACT compact}.
	 */
	public boolean isStacked() {
		return _stacked;
	}

	private boolean computeStacked() {
		return _orientation == Orientation.HORIZONTAL && _displayModel.getDisplayClass() == DisplayClass.COMPACT;
	}

	private String layoutOrientation() {
		return _orientation == Orientation.HORIZONTAL && !_stacked ? ORIENTATION_HORIZONTAL : ORIENTATION_VERTICAL;
	}

	@Override
	protected void onAttach() {
		super.onAttach();
		_displayModel.addListener(DisplayClassModel.DISPLAY_CLASS, _displayListener);
		// The display class may have changed while the split panel was not displayed.
		updateLayout();
	}

	@Override
	protected void onDetach() {
		unobserveDisplayClass();
		super.onDetach();
	}

	private void unobserveDisplayClass() {
		_displayModel.removeListener(DisplayClassModel.DISPLAY_CLASS, _displayListener);
	}

	/**
	 * Lays the panes out for the current display class of the window.
	 */
	private void updateLayout() {
		if (isDisposed()) {
			// Notified from a snapshot of the listeners after the split panel was disposed.
			return;
		}
		boolean stacked = computeStacked();
		if (stacked == _stacked) {
			return;
		}
		_stacked = stacked;
		Object token = beginUpdate();
		putState(ORIENTATION, layoutOrientation());
		updateDescriptors();
		commitUpdate(token);
	}

	/**
	 * Creates a new {@link ReactSplitPanelControl} without persistence callbacks.
	 *
	 * @param orientation
	 *        The layout orientation (horizontal or vertical).
	 * @param resizable
	 *        Whether draggable splitters are shown between children.
	 */
	public ReactSplitPanelControl(ReactContext context, Orientation orientation, boolean resizable) {
		this(context, orientation, resizable, null, null);
	}

	/**
	 * Adds a child control with the given layout constraint.
	 *
	 * @param child
	 *        The child control.
	 * @param constraint
	 *        The layout constraint for the child.
	 */
	public void addChild(ReactControl child, ChildConstraint constraint) {
		addChild(child, constraint, false, 0, null);
	}

	/**
	 * Adds a child control with the given constraint and initial collapse state.
	 *
	 * <p>
	 * Use this overload to restore a previously persisted collapse state. The {@code savedSize} and
	 * {@code savedUnit} define the size the child will expand to when uncollapsed.
	 * </p>
	 *
	 * @param child
	 *        The child control.
	 * @param constraint
	 *        The layout constraint for the child (containing the current/collapsed size).
	 * @param initialCollapsed
	 *        Whether the child starts collapsed.
	 * @param savedSize
	 *        The size to restore when expanding.
	 * @param savedUnit
	 *        The unit of the saved size.
	 */
	public void addChild(ReactControl child, ChildConstraint constraint,
			boolean initialCollapsed, float savedSize, DisplayUnit savedUnit) {
		ChildEntry entry = new ChildEntry(child, constraint);
		if (initialCollapsed) {
			entry._collapsed = true;
			entry._savedSize = savedSize;
			entry._savedUnit = savedUnit;
		}
		_children.add(entry);

		if (_stacked) {
			// The stacked panes share the height equally, so the share of every pane changes.
			rebuildDescriptors();
		} else {
			_childDescriptors.add(descriptor(entry));
		}

		if (child instanceof CollapsibleChild collapsible) {
			collapsible.setCollapseContainer(new EntryContainer(entry));
		}

		if (isAttached()) {
			// Added into an already displayed split panel.
			child.attach();
		}
	}

	/**
	 * Removes the child at the given index.
	 *
	 * @param index
	 *        The index of the child to remove.
	 */
	public void removeChild(int index) {
		ReactControl removed = releaseChild(index);

		TeardownScope.run(() -> {
			// No longer displayed, so its contributions to the surroundings are withdrawn before
			// disposal.
			removed.detach();

			// Unregister removed child and its subtree from SSE.
			removed.cleanupTree();
		});
	}

	/**
	 * Gives up the child at the given index without disposing it, so that another container can
	 * display it.
	 *
	 * <p>
	 * The child stays {@link #isAttached() attached}: moved to its new container within the same
	 * update, it does not notice the change. A caller that does not display it any more detaches it.
	 * </p>
	 *
	 * @param index
	 *        The index of the child to release.
	 * @return The released child, now owned by the caller.
	 */
	public ReactControl releaseChild(int index) {
		ChildEntry removed = _children.remove(index);
		if (_stacked) {
			rebuildDescriptors();
		} else {
			_childDescriptors.remove(index);
		}

		if (removed._control instanceof CollapsibleChild collapsible) {
			collapsible.setCollapseContainer(null);
		}

		return removed._control;
	}

	/**
	 * Sets the size the given child returns to when the user resets the panes.
	 *
	 * <p>
	 * By default it is the size the child was added with. A child added with a size the user dragged it to earlier is
	 * given its configured size here.
	 * </p>
	 */
	public void setDefaultSize(ReactControl child, float size, DisplayUnit unit) {
		for (ChildEntry entry : _children) {
			if (entry._control == child) {
				entry._defaultSize = size;
				entry._defaultUnit = unit;
				return;
			}
		}
		throw new IllegalArgumentException("Not a child of this split panel: " + child.getID());
	}

	/**
	 * Updates the collapse state of the given child, reported through its {@link CollapseContainer}.
	 *
	 * <p>
	 * When all children are collapsed afterwards, the split panel collapses in its own container to
	 * the sum of the collapsed sizes; when a child expands out of that state, it expands again.
	 * </p>
	 *
	 * @param entry
	 *        The child that collapsed or expanded.
	 * @param collapsed
	 *        {@code true} if the child collapsed, {@code false} if it expanded.
	 * @param collapsedSize
	 *        The pixel size of the collapsed child (e.g. toolbar header height).
	 */
	private void childCollapsed(ChildEntry entry, boolean collapsed, float collapsedSize) {
		int childIndex = _children.indexOf(entry);
		if (childIndex < 0) {
			// No longer a child.
			return;
		}
		boolean changed = entry._collapsed != collapsed;
		if (!changed && !collapsed) {
			return;
		}
		boolean allCollapsedBefore = allCollapsed();

		if (collapsed) {
			if (changed) {
				// Store original size for later restoration.
				entry._savedSize = entry._constraint._size;
				entry._savedUnit = entry._constraint._unit;
			}

			entry._constraint._size = collapsedSize;
			entry._constraint._unit = DisplayUnit.PIXEL;
			entry._collapsed = true;
		} else {
			// Restore original size.
			entry._constraint._size = entry._savedSize;
			entry._constraint._unit = entry._savedUnit;
			entry._collapsed = false;
		}

		// Update the serialized child list.
		_childDescriptors.set(childIndex, descriptor(entry));

		// Patch the client.
		patchChildren();

		// Cascading collapse.
		if (_container != null) {
			if (allCollapsed()) {
				_container.collapsed(collapsedSize());
			} else if (allCollapsedBefore) {
				_container.expanded();
			}
		}
		if (changed && _onChildCollapsed != null) {
			_onChildCollapsed.accept(Integer.valueOf(childIndex), Boolean.valueOf(collapsed));
		}
	}

	/**
	 * Updates whether the given child left the layout, reported through its
	 * {@link CollapseContainer}.
	 *
	 * <p>
	 * The other children share the room of a child that left. When all children left, the split
	 * panel leaves the layout of its own container as well, and is hidden where it has none. The
	 * collapse state of the split panel follows the children that remain.
	 * </p>
	 *
	 * @param entry
	 *        The child that left or came back.
	 * @param hidden
	 *        {@code true} if the child left the layout, {@code false} if it came back.
	 */
	private void childHidden(ChildEntry entry, boolean hidden) {
		if (entry._hidden == hidden || !_children.contains(entry)) {
			return;
		}
		boolean allHiddenBefore = allHidden();
		boolean allCollapsedBefore = allCollapsed();

		entry._hidden = hidden;
		updateDescriptors();
		setHidden(allHidden());

		if (_container != null) {
			if (allHidden()) {
				if (!allHiddenBefore) {
					_container.hidden(true);
				}
				return;
			}
			if (allHiddenBefore) {
				_container.hidden(false);
			}
			if (allCollapsed()) {
				if (!allCollapsedBefore || allHiddenBefore) {
					_container.collapsed(collapsedSize());
				}
			} else if (allCollapsedBefore) {
				_container.expanded();
			}
		}
	}

	/**
	 * Checks whether the given child is allowed to collapse.
	 *
	 * <p>
	 * Returns {@code false} only when collapsing the child would make ALL children collapsed AND the
	 * collapse cannot escalate to the container of this split panel. This prevents the display from
	 * becoming broken when no visible panel remains.
	 * </p>
	 *
	 * @param entry
	 *        The child that wants to collapse.
	 * @return {@code true} if the collapse is allowed, {@code false} if it must be prevented.
	 */
	private boolean canChildCollapse(ChildEntry entry) {
		for (ChildEntry other : _children) {
			if (other != entry && !other._collapsed && !other._hidden) {
				return true;
			}
		}
		// All siblings already collapsed --- this would make ALL children collapsed.
		if (_container == null) {
			return false; // Root: cannot escalate.
		}
		return _container.canCollapse();
	}

	/**
	 * Sets the container of this split panel and reports to it whether all children are collapsed,
	 * since this split panel is collapsed exactly then.
	 */
	@Override
	public void setCollapseContainer(CollapseContainer container) {
		_container = container;
		if (container != null) {
			if (allHidden()) {
				container.hidden(true);
			} else if (allCollapsed()) {
				container.collapsed(collapsedSize());
			} else {
				container.expanded();
			}
		}
	}

	private float collapsedSize() {
		float result = 0;
		for (ChildEntry e : _children) {
			if (!e._hidden) {
				result += e._constraint._size;
			}
		}
		return result;
	}

	private void patchChildren() {
		putState(CHILDREN, _childDescriptors);
	}

	/**
	 * Whether all children that take part in the layout are collapsed, and there is one at least.
	 */
	private boolean allCollapsed() {
		return _children.stream().anyMatch(e -> !e._hidden)
			&& _children.stream().allMatch(e -> e._collapsed || e._hidden);
	}

	/**
	 * Whether all children left the layout, and there is one at least.
	 */
	private boolean allHidden() {
		return !_children.isEmpty() && _children.stream().allMatch(e -> e._hidden);
	}

	/**
	 * The number of children that take part in the layout.
	 */
	private int shownChildren() {
		return (int) _children.stream().filter(e -> !e._hidden).count();
	}

	/**
	 * The {@link CollapseContainer} of a child of this split panel.
	 */
	private final class EntryContainer implements CollapseContainer {

		private final ChildEntry _entry;

		EntryContainer(ChildEntry entry) {
			_entry = entry;
		}

		@Override
		public boolean isCollapsed() {
			return _entry._collapsed;
		}

		@Override
		public boolean canCollapse() {
			return canChildCollapse(_entry);
		}

		@Override
		public void collapsed(float collapsedSize) {
			childCollapsed(_entry, true, collapsedSize);
		}

		@Override
		public void expanded() {
			childCollapsed(_entry, false, 0);
		}

		@Override
		public void hidden(boolean hidden) {
			childHidden(_entry, hidden);
		}

		@Override
		public void requestSize(float size, DisplayUnit unit) {
			if (_entry._requestedUnit == unit && _entry._requestedSize == size) {
				return;
			}
			_entry._requestedSize = size;
			_entry._requestedUnit = unit;
			updateDescriptor(_entry);
		}

		@Override
		public void releaseSize() {
			if (_entry._requestedUnit == null) {
				return;
			}
			_entry._requestedUnit = null;
			updateDescriptor(_entry);
		}
	}

	private void updateDescriptor(ChildEntry entry) {
		int index = _children.indexOf(entry);
		if (index < 0) {
			// No longer a child.
			return;
		}
		_childDescriptors.set(index, descriptor(entry));
		patchChildren();
	}

	/**
	 * Sends the layout of all panes anew.
	 */
	private void updateDescriptors() {
		rebuildDescriptors();
		patchChildren();
	}

	private void rebuildDescriptors() {
		_childDescriptors.clear();
		for (ChildEntry entry : _children) {
			_childDescriptors.add(descriptor(entry));
		}
	}

	/**
	 * The descriptor the client lays the pane of the given child out with.
	 */
	private Map<String, Object> descriptor(ChildEntry entry) {
		if (_stacked && !entry._collapsed) {
			float size = entry._stackedSize != null ? entry._stackedSize.floatValue()
				: 100f / Math.max(1, shownChildren());
			return entry.toDescriptor(size, DisplayUnit.PERCENT, 0);
		}
		if (entry.hasRequest()) {
			return entry.toDescriptor(entry._requestedSize, entry._requestedUnit, entry._constraint._minSize);
		}
		return entry.toDescriptor(entry._constraint._size, entry._constraint._unit, entry._constraint._minSize);
	}

	/**
	 * Layout constraint for a child in a split panel.
	 */
	public static class ChildConstraint {

		float _size;

		DisplayUnit _unit;

		int _minSize;

		Scrolling _scrolling;

		/**
		 * Creates a new {@link ChildConstraint}.
		 *
		 * @param size
		 *        The size in the given unit.
		 * @param unit
		 *        The unit ({@link DisplayUnit#PIXEL} or {@link DisplayUnit#PERCENT}).
		 * @param minSize
		 *        The minimum size in pixels (0 for no minimum).
		 * @param scrolling
		 *        The scrolling strategy.
		 */
		public ChildConstraint(float size, DisplayUnit unit, int minSize, Scrolling scrolling) {
			_size = size;
			_unit = unit;
			_minSize = minSize;
			_scrolling = scrolling;
		}

		/**
		 * The size in {@link #getUnit()}.
		 */
		public float getSize() {
			return _size;
		}

		/**
		 * The unit of {@link #getSize()}.
		 */
		public DisplayUnit getUnit() {
			return _unit;
		}

		/**
		 * The minimum size in pixels (0 for no minimum).
		 */
		public int getMinSize() {
			return _minSize;
		}

		/**
		 * The scrolling strategy.
		 */
		public Scrolling getScrolling() {
			return _scrolling;
		}

		/**
		 * Creates a percentage-based constraint with default minimum size and auto scrolling.
		 *
		 * @param percent
		 *        The percentage size.
		 */
		public static ChildConstraint percent(float percent) {
			return new ChildConstraint(percent, DisplayUnit.PERCENT, 0, Scrolling.AUTO);
		}

		/**
		 * Creates a pixel-based constraint with auto scrolling.
		 *
		 * @param pixels
		 *        The pixel size.
		 */
		public static ChildConstraint pixels(float pixels) {
			return new ChildConstraint(pixels, DisplayUnit.PIXEL, 0, Scrolling.AUTO);
		}
	}

	/**
	 * Internal entry tracking a child control with its constraint and collapse state.
	 */
	private static class ChildEntry {

		final ReactControl _control;

		final ChildConstraint _constraint;

		boolean _collapsed;

		/**
		 * Whether the child left the layout, see {@link CollapseContainer#hidden(boolean)}.
		 */
		boolean _hidden;

		float _savedSize;

		DisplayUnit _savedUnit;

		float _defaultSize;

		DisplayUnit _defaultUnit;

		/**
		 * The size the child asks for while it is open, see {@link CollapseContainer#requestSize(float,
		 * DisplayUnit)}.
		 */
		float _requestedSize;

		/** The unit of {@link #_requestedSize}, {@code null} without a request. */
		DisplayUnit _requestedUnit;

		/**
		 * The size in percent the user gave the pane while the panes are
		 * {@link ReactSplitPanelControl#isStacked() stacked}, {@code null} for an equal share.
		 */
		Float _stackedSize;

		ChildEntry(ReactControl control, ChildConstraint constraint) {
			_control = control;
			_constraint = constraint;
			_defaultSize = constraint._size;
			_defaultUnit = constraint._unit;
		}

		/**
		 * Whether the child is laid out with the size it asked for instead of the size of its
		 * constraint.
		 */
		boolean hasRequest() {
			return _requestedUnit != null && !_collapsed;
		}

		/**
		 * Creates a merged descriptor map containing both the child control descriptor and the
		 * given layout of its pane.
		 */
		Map<String, Object> toDescriptor(float size, DisplayUnit unit, int minSize) {
			Map<String, Object> map = new HashMap<>();
			// The ReactControl itself will be serialized as {controlId, module, state} by
			// writeJsonValue.
			map.put(CONTROL, _control);
			map.put(SIZE, Float.valueOf(size));
			map.put(UNIT, unit.getExternalName());
			map.put(MIN_SIZE, Integer.valueOf(minSize));
			map.put(SCROLLING, _constraint._scrolling.toOverflowAttribute());
			map.put(COLLAPSED, Boolean.valueOf(_collapsed));
			if (_hidden) {
				map.put(HIDDEN, Boolean.TRUE);
			}
			return map;
		}
	}

	/**
	 * Handles the {@link #UPDATE_SIZES_COMMAND} sent by the React client after a splitter drag.
	 *
	 * <p>
	 * The client sends the sizes of the open panes, each in the unit of its pane. Every pane keeps its
	 * unit. A collapsed pane is left untouched: its constraint holds the size of its collapsed header,
	 * and the size it expands to does not change by a drag. A pane laid out with the size its child
	 * {@link CollapseContainer#requestSize(float, DisplayUnit) asked for} takes the dragged size for as
	 * long as the request holds, in the unit of the request; the size the user gave the pane stays
	 * remembered and is what the pane gets back when the request ends.
	 * </p>
	 *
	 * <p>
	 * While the panes are {@link #isStacked() stacked}, the sizes are the percentages of the stacked
	 * panes. They last until the panes are side by side again and are not reported for persistence.
	 * </p>
	 */
	@SuppressWarnings("unchecked")
	@ReactCommandHandler(value = UPDATE_SIZES_COMMAND, params = @ReactParam(name = SIZES_ARG, type = "object",
		required = true, description = "Map of child control id to its new size in the pane's unit; only open panes."))
	void handleUpdateSizes(Map<String, Object> arguments) {
		Map<String, Object> sizes = (Map<String, Object>) arguments.get(SIZES_ARG);
		if (sizes != null && _stacked) {
			for (ChildEntry entry : _children) {
				Object newSize = sizes.get(entry._control.getID());
				if (!entry._collapsed && newSize instanceof Number) {
					entry._stackedSize = Float.valueOf(((Number) newSize).floatValue());
				}
			}
			updateDescriptors();
		} else if (sizes != null) {
			for (ChildEntry entry : _children) {
				if (entry._collapsed) {
					continue;
				}
				Object newSize = sizes.get(entry._control.getID());
				if (newSize instanceof Number) {
					float size = ((Number) newSize).floatValue();
					if (entry.hasRequest()) {
						// The size is in the unit of the request, and lasts as long as the request.
						entry._requestedSize = size;
						continue;
					}
					entry._constraint._size = size;
				}
			}
			updateDescriptors();
			if (_onSizesChanged != null) {
				Map<String, Float> sizeMap = new LinkedHashMap<>();
				for (ChildEntry entry : _children) {
					float size = entry._collapsed ? entry._savedSize : entry._constraint._size;
					sizeMap.put(entry._control.getID(), Float.valueOf(size));
				}
				_onSizesChanged.accept(sizeMap);
			}
		}
	}

	/**
	 * Handles the {@link #RESET_SIZES_COMMAND} sent by the React client on a double click on a splitter: every pane
	 * gets its default size back, a collapsed one the size it expands to.
	 *
	 * <p>
	 * While the panes are {@link #isStacked() stacked}, the stacked panes get their equal shares back;
	 * the sizes of the panes side by side, and what is remembered of them, stay.
	 * </p>
	 */
	@ReactCommandHandler(value = RESET_SIZES_COMMAND)
	void handleResetSizes() {
		if (_stacked) {
			for (ChildEntry entry : _children) {
				entry._stackedSize = null;
			}
			updateDescriptors();
			return;
		}
		for (ChildEntry entry : _children) {
			if (entry._collapsed) {
				entry._savedSize = entry._defaultSize;
				entry._savedUnit = entry._defaultUnit;
			} else {
				entry._constraint._size = entry._defaultSize;
				entry._constraint._unit = entry._defaultUnit;
			}
		}
		updateDescriptors();
		if (_onSizesReset != null) {
			_onSizesReset.run();
		}
	}

	/**
	 * Structural: a split-pane layout container, elided from the headless projection (its panels
	 * remain as addressable nodes).
	 */
	@Override
	public boolean scriptingTransparent() {
		return true;
	}
}
