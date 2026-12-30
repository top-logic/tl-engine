/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.layout;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.top_logic.basic.col.LRUCache;
import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.layout.DisplayUnit;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ReactParam;
import com.top_logic.layout.react.control.common.BadgeDisplay;
import com.top_logic.layout.react.control.overlay.ReactDrawerControl;
import com.top_logic.layout.react.control.overlay.ReactDrawerControl.Anchor;
import com.top_logic.layout.react.control.overlay.ReactDrawerControl.Position;
import com.top_logic.layout.react.control.overlay.ReactDrawerControl.Size;
import com.top_logic.layout.react.state.SideRailState;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.util.error.TopLogicException;

/**
 * A collapsible column beside another element, with sections, the component {@code TLSideRail}.
 *
 * <p>
 * The rail shows a strip with an icon per section and, while it is open, a column with the sections
 * stacked, each with a header that expands and collapses it. A click on a strip icon opens the rail
 * with that section expanded. A click on the icon of a section shown already collapses this section
 * and leaves the rail open; for a section without header, it closes the rail. Where the area of the
 * rail is too narrow for a column, the client reports it ({@link #SET_DRAWER_COMMAND}), the rail
 * keeps only its strip, and opening it opens a modal {@link ReactDrawerControl drawer} with the
 * sections over the neighbour.
 * </p>
 *
 * <p>
 * The rail keeps two open states: the user's choice for the column, and whether the drawer is open.
 * While the rail is a drawer, the column choice is neither read nor changed; it is what the rail
 * shows again when its area is wide enough again. {@link #isOpen()} is the state the user sees: the
 * column's while it is a column, the drawer's while it is a drawer.
 * </p>
 *
 * <p>
 * The badge of a section counts as seen when the section is shown: the rail is open and
 * {@link #setShown(boolean) shown}, and the section expanded and not hidden. The rail reports the sum
 * of what the sections count beyond what was seen of them to {@link Listener#unseenChanged(int)}.
 * A section whose badge is {@link #setBadgeWithheld(String, boolean) withheld} shows none and does not
 * count.
 * </p>
 *
 * <p>
 * In a split panel, the rail is a {@link CollapsibleChild}: closed or a drawer, its pane shrinks to
 * the strip; open, the column fills the pane, and an expanded section that asks for a width of its
 * own {@link CollapseContainer#requestSize(float, DisplayUnit) requests} it from the split panel for
 * as long as it is shown. The rail's own open state takes precedence over a collapse state the split
 * panel restored. The rail closes even as the last open pane of a split panel, without asking
 * {@link CollapseContainer#canCollapse()}: unlike a minimized panel, its strip stays usable and opens
 * it again. Outside a split panel the column has a width of its own, which the user drags.
 * </p>
 */
public class ReactSideRailControl extends ReactControl implements CollapsibleChild {

	private static final String REACT_MODULE = "TLSideRail";

	/**
	 * Command of a click on a strip icon.
	 *
	 * @see #handleShowSection(Map)
	 */
	public static final String SHOW_SECTION_COMMAND = "showSection";

	/**
	 * Command of a click on the header of a section in the column.
	 *
	 * @see ReactSideRailSectionsControl
	 */
	public static final String TOGGLE_SECTION_COMMAND = "toggleSection";

	/**
	 * Command by which the client reports whether the rail is a drawer.
	 *
	 * @see #handleSetDrawer(Map)
	 */
	public static final String SET_DRAWER_COMMAND = "setDrawer";

	/**
	 * Command by which the client reports the width the user dragged the column to.
	 *
	 * @see #handleSetWidth(Map)
	 */
	public static final String SET_WIDTH_COMMAND = "setWidth";

	/** Argument of {@link #SHOW_SECTION_COMMAND} and {@link #TOGGLE_SECTION_COMMAND}: the section name. */
	public static final String NAME_ARG = "name";

	/** Argument of {@link #SET_DRAWER_COMMAND}: whether the rail is a drawer. */
	public static final String DRAWER_ARG = "drawer";

	/** Argument of {@link #SET_WIDTH_COMMAND}: the width in pixels. */
	public static final String WIDTH_ARG = "width";

	/**
	 * The size in pixels the rail reports to its {@link CollapseContainer} when it shows only its
	 * strip.
	 */
	public static final float STRIP_SIZE = 48f;

	/**
	 * The number of objects for which the rail remembers what was seen of the badge of a section. The
	 * badge of an object not looked at for longer counts as unseen again.
	 *
	 * @see #setBadge(String, BadgeDisplay, Object)
	 */
	public static final int MAX_SEEN_SUBJECTS = 100;

	/**
	 * The side of its neighbour a rail stands on.
	 */
	public enum Side implements ExternallyNamed {
		/** At the start; the drawer slides in from the start. */
		LEFT(SideRailState.Side.LEFT, Position.LEFT),

		/** At the end; the drawer slides in from the end. */
		RIGHT(SideRailState.Side.RIGHT, Position.RIGHT);

		private final SideRailState.Side _state;

		private final Position _drawer;

		Side(SideRailState.Side state, Position drawer) {
			_state = state;
			_drawer = drawer;
		}

		@Override
		public String getExternalName() {
			return _state.protocolName();
		}
	}

	/**
	 * A section of a rail.
	 *
	 * @param name
	 *        The name of the section, unique within the rail.
	 * @param label
	 *        The label in the header and on the strip icon.
	 * @param icon
	 *        The encoded theme image of the strip icon, {@code null} for a generic glyph.
	 * @param width
	 *        The width in pixels the section asks for while it is shown, {@code 0} for none.
	 * @param headless
	 *        Whether the section has no header and is always expanded, for content that brings a
	 *        title bar of its own.
	 * @param maxHeight
	 *        The largest height in pixels of a section that takes the height of its content,
	 *        {@code 0} for a section sharing the height of the column with the other expanded
	 *        sections.
	 * @param content
	 *        The content of the section.
	 */
	public record Section(String name, String label, String icon, int width, boolean headless,
			int maxHeight, ReactControl content) {
		// Sole record.
	}

	/**
	 * Receives what changes in a rail.
	 */
	public interface Listener {

		/**
		 * The state the user sees is about to change: the rail opens or closes, as a column or as a
		 * drawer.
		 *
		 * <p>
		 * Called before the rail changes. A listener that refuses the change with an exception leaves
		 * the rail as it is, and nothing about the change is reported to the other methods. With a
		 * {@link ChannelVetoException}, the whole change - also the section it shows - is made once
		 * the user has saved or discarded the unsaved changes. A listener that
		 * {@link ReactSideRailControl#setOpen(boolean) sets} the open state itself decides it.
		 * </p>
		 */
		default void openChanged(boolean open) {
			// Nothing to do.
		}

		/**
		 * The user's choice for the column changed; it is not changed while the rail is a drawer.
		 */
		default void columnOpenChanged(boolean open) {
			// Nothing to do.
		}

		/**
		 * The user expanded or collapsed a section.
		 */
		default void sectionExpandedChanged(String name, boolean expanded) {
			// Nothing to do.
		}

		/**
		 * The user dragged the column to the given width in pixels.
		 */
		default void widthChanged(int width) {
			// Nothing to do.
		}

		/**
		 * The sum of what the sections count beyond what was seen of them changed.
		 */
		default void unseenChanged(int unseen) {
			// Nothing to do.
		}
	}

	private static final Listener NO_LISTENER = new Listener() {
		// Nothing to do.
	};

	private final Map<String, Section> _sections = new LinkedHashMap<>();

	private final Set<String> _expanded = new HashSet<>();

	private final Set<String> _hidden = new HashSet<>();

	private final Map<String, BadgeDisplay> _badges = new HashMap<>();

	/** The names of the sections whose badge is neither shown nor counted. */
	private final Set<String> _badgeWithheld = new HashSet<>();

	/** The object the badge of each section counts for, see {@link #setBadge(String, BadgeDisplay, Object)}. */
	private final Map<String, Object> _badgeSubjects = new HashMap<>();

	/**
	 * What was seen of the badge of each section, as the count it showed, by the object it counted for.
	 *
	 * <p>
	 * Holds the {@link #MAX_SEEN_SUBJECTS} objects looked at last, and none of which nothing was seen.
	 * </p>
	 */
	private final Map<String, Map<Object, Integer>> _seen = new HashMap<>();

	private final ReactSideRailSectionsControl _body;

	private final ReactDrawerControl _drawer;

	private Listener _listener = NO_LISTENER;

	private CollapseContainer _container;

	private boolean _columnOpen;

	/**
	 * The open state the {@link Listener#openChanged(boolean) listener} is being told, or the one it
	 * decided for; {@code null} while it is told none.
	 */
	private Boolean _announced;

	private boolean _drawerMode;

	private int _width;

	private int _unseen;

	private boolean _shown = true;

	/**
	 * Creates a {@link ReactSideRailControl}.
	 *
	 * @param context
	 *        The context of the control.
	 * @param side
	 *        The side of its neighbour the rail stands on.
	 * @param strip
	 *        Whether the strip of section icons is shown.
	 * @param drawerBelow
	 *        The width in rem of the area of the rail below which it is a drawer, {@code 0} for
	 *        never.
	 * @param width
	 *        The width of the column in pixels outside a split panel.
	 * @param open
	 *        Whether the column is open.
	 * @param sections
	 *        The sections, top to bottom.
	 * @param expanded
	 *        The names of the expanded sections.
	 */
	public ReactSideRailControl(ReactContext context, Side side, boolean strip, int drawerBelow, int width,
			boolean open, List<Section> sections, Collection<String> expanded) {
		super(context, null, REACT_MODULE);
		for (Section section : sections) {
			if (_sections.put(section.name(), section) != null) {
				throw new IllegalArgumentException("Duplicate section name: " + section.name());
			}
			if (section.headless()) {
				_expanded.add(section.name());
			}
		}
		for (String name : expanded) {
			if (_sections.containsKey(name)) {
				_expanded.add(name);
			}
		}
		_columnOpen = open;
		_width = width;

		_body = new ReactSideRailSectionsControl(context, this);
		_drawer = new ReactDrawerControl(context, null, side._drawer, Size.NARROW, Anchor.CONTAINER,
			() -> setOpen(false)) {
			/**
			 * The only drawer of the rail, addressed by its role: its label lists the sections it
			 * shows, so it changes with them.
			 */
			@Override
			public String scriptingName() {
				return "";
			}
		};
		_drawer.setModal(true);
		_drawer.setChild(_body);

		putState(SideRailState.SIDE__PROP, side._state.protocolName());
		putState(SideRailState.STRIP__PROP, Boolean.valueOf(strip));
		putState(SideRailState.DRAWER_BELOW__PROP, Integer.valueOf(Math.max(0, drawerBelow)));
		putState(SideRailState.BODY__PROP, _body);
		putState(SideRailState.DRAWER__PROP, _drawer);
		putState(SideRailState.WIDTH__PROP, Integer.valueOf(width));
		putState(SideRailState.RESIZABLE__PROP, Boolean.TRUE);
		putState(SideRailState.OPEN__PROP, Boolean.valueOf(open));
		writeSections();
		updateSeen();
	}

	/**
	 * Sets the receiver of what changes in this rail.
	 */
	public void setListener(Listener listener) {
		_listener = listener == null ? NO_LISTENER : listener;
	}

	/**
	 * The column with the sections, the {@link SideRailState#BODY__PROP body} of the rail.
	 */
	ReactSideRailSectionsControl getBody() {
		return _body;
	}

	/**
	 * The drawer showing the {@link #getBody() column} while the rail is a drawer.
	 */
	ReactDrawerControl getDrawer() {
		return _drawer;
	}

	/**
	 * Whether the rail is open, as the user sees it: its column, or its drawer while it is one.
	 */
	public boolean isOpen() {
		return _drawerMode ? _drawer.isOpen() : _columnOpen;
	}

	/**
	 * Whether the rail is a drawer, as the client last reported.
	 */
	public boolean isDrawer() {
		return _drawerMode;
	}

	/**
	 * Whether the section with the given name is expanded.
	 */
	public boolean isExpanded(String name) {
		return _expanded.contains(name);
	}

	/**
	 * The sum of what the sections count beyond what was seen of them.
	 */
	public int getUnseen() {
		return _unseen;
	}

	/**
	 * Opens or closes the rail: the column, or the drawer while the rail is one.
	 *
	 * <p>
	 * A change of the column is the user's choice and reported to
	 * {@link Listener#columnOpenChanged(boolean)}; every change to {@link Listener#openChanged(boolean)}.
	 * </p>
	 */
	public void setOpen(boolean open) {
		changeOpen(open, true);
	}

	/**
	 * Shows the section with the given name: opens the rail - its column, or its drawer while it is
	 * one - and expands the section.
	 *
	 * <p>
	 * Not a choice of the user: neither the open column nor the expanded section is reported as
	 * one. Used for a section whose content appeared and asks to be seen, e.g. something an agent
	 * presented.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         With {@link I18NConstants#ERROR_NAVIGATION_NOT_AVAILABLE} for a hidden section.
	 */
	public void reveal(String name) {
		checkSection(name);
		checkNotHidden(name);
		try {
			changeOpen(true, false);
		} catch (ChannelVetoException ex) {
			throw ex.withContinuation(() -> {
				if (!_hidden.contains(name)) {
					reveal(name);
				}
			});
		}
		if (_expanded.add(name)) {
			writeSections();
			reportLayout();
			updateSeen();
		}
	}

	/**
	 * Closes the drawer of a rail that is a drawer, e.g. because the user picked something in it.
	 *
	 * <p>
	 * The column of a rail that is no drawer is left as it is, and nothing is remembered.
	 * </p>
	 */
	public void dismissDrawer() {
		if (_drawerMode) {
			changeOpen(false, false);
		}
	}

	private void changeOpen(boolean open, boolean choice) {
		if (_announced != null) {
			_announced = Boolean.valueOf(open);
			return;
		}
		if (isOpen() == open) {
			return;
		}
		boolean accepted = announceOpen(open, () -> changeOpen(open, choice));
		if (isOpen() == accepted) {
			return;
		}
		applyOpen(accepted);
		if (choice && !_drawerMode) {
			_listener.columnOpenChanged(accepted);
		}
	}

	/**
	 * Tells the listener the open state the rail is about to take.
	 *
	 * @param open
	 *        The open state to take.
	 * @param retry
	 *        Makes the whole change once the unsaved changes the listener asks about are settled.
	 * @return The open state to take, which the listener may have decided differently.
	 */
	private boolean announceOpen(boolean open, Runnable retry) {
		_announced = Boolean.valueOf(open);
		try {
			_listener.openChanged(open);
			return _announced.booleanValue();
		} catch (ChannelVetoException ex) {
			throw ex.withContinuation(retry);
		} finally {
			_announced = null;
		}
	}

	private void applyOpen(boolean open) {
		if (_drawerMode) {
			if (open) {
				_drawer.open();
			} else {
				_drawer.close();
			}
		} else {
			_columnOpen = open;
		}
		putState(SideRailState.OPEN__PROP, Boolean.valueOf(open));
		reportLayout();
		updateSeen();
	}

	/**
	 * Expands or collapses the section with the given name.
	 */
	public void setExpanded(String name, boolean expanded) {
		checkSection(name);
		if (!expanded && _sections.get(name).headless()) {
			// Without a header, there is nothing to expand it again.
			return;
		}
		boolean changed = expanded ? _expanded.add(name) : _expanded.remove(name);
		if (!changed) {
			return;
		}
		writeSections();
		reportLayout();
		updateSeen();
		_listener.sectionExpandedChanged(name, expanded);
	}

	/**
	 * Leaves the section with the given name out of the rail, or takes it in again.
	 *
	 * <p>
	 * A rail without any section takes no room: neither its strip nor its column is displayed. It
	 * keeps whether it is open and shows itself again with the first section taken in.
	 * </p>
	 *
	 * @see #isEmpty()
	 */
	public void setHidden(String name, boolean hidden) {
		checkSection(name);
		boolean changed = hidden ? _hidden.add(name) : _hidden.remove(name);
		if (!changed) {
			return;
		}
		writeSections();
		reportLayout();
		updateSeen();
	}

	/**
	 * Whether the rail displays nothing, because all of its sections are
	 * {@link #setHidden(String, boolean) hidden}.
	 */
	public boolean isEmpty() {
		return _hidden.size() == _sections.size();
	}

	/**
	 * Sets the badge of the section with the given name, {@code null} for none, which always counts
	 * the same.
	 *
	 * @see #setBadge(String, BadgeDisplay, Object)
	 */
	public void setBadge(String name, BadgeDisplay badge) {
		setBadge(name, badge, null);
	}

	/**
	 * Sets the badge of the section with the given name.
	 *
	 * @param badge
	 *        The badge, {@code null} for none.
	 * @param subject
	 *        The object the badge counts for, e.g. the project whose tickets it counts, {@code null} for
	 *        none. What was seen is remembered for each object: a count seen for one object says nothing
	 *        about the count of another one. At most {@link #MAX_SEEN_SUBJECTS} objects are remembered.
	 */
	public void setBadge(String name, BadgeDisplay badge, Object subject) {
		checkSection(name);
		boolean sameSubject = Objects.equals(_badgeSubjects.put(name, subject), subject);
		if (Objects.equals(_badges.get(name), badge)) {
			if (!sameSubject) {
				updateSeen();
			}
			return;
		}
		if (badge == null) {
			_badges.remove(name);
		} else {
			_badges.put(name, badge);
		}
		writeSections();
		updateSeen();
	}

	/**
	 * Withholds the badge of the section with the given name, or shows it again.
	 *
	 * <p>
	 * A withheld badge is neither shown nor counted, whether the section is hidden or not: for a
	 * section whose content the user must not see, since the badge would tell something about it. What
	 * was seen of the badge is remembered meanwhile.
	 * </p>
	 */
	public void setBadgeWithheld(String name, boolean withheld) {
		checkSection(name);
		boolean changed = withheld ? _badgeWithheld.add(name) : _badgeWithheld.remove(name);
		if (!changed) {
			return;
		}
		writeSections();
		updateSeen();
	}

	/**
	 * Handles a click on a strip icon: opens the rail with the section expanded. A click on the icon
	 * of a section that is shown already collapses it, as a click on its header does; the rail stays
	 * open. Only a section without header, which cannot be collapsed, closes the rail instead. A
	 * hidden section is refused, as in {@link #reveal(String)}.
	 */
	@ReactCommandHandler(value = SHOW_SECTION_COMMAND, params = @ReactParam(name = NAME_ARG, type = "string",
		required = true, description = "Name of the section whose strip icon was clicked."))
	void handleShowSection(Map<String, Object> arguments) {
		String name = (String) arguments.get(NAME_ARG);
		if (!_sections.containsKey(name)) {
			return;
		}
		checkNotHidden(name);
		if (isDisplayed(name)) {
			if (_sections.get(name).headless()) {
				setOpen(false);
			} else {
				setExpanded(name, false);
			}
			return;
		}
		show(name);
	}

	private void show(String name) {
		checkNotHidden(name);
		try {
			setOpen(true);
		} catch (ChannelVetoException ex) {
			throw ex.withContinuation(() -> show(name));
		}
		setExpanded(name, true);
	}

	/**
	 * Handles a click on the header of a section, sent by the {@link ReactSideRailSectionsControl}. A
	 * hidden section is refused, as in {@link #reveal(String)}.
	 */
	void handleToggleSection(String name) {
		if (!_sections.containsKey(name)) {
			return;
		}
		checkNotHidden(name);
		setExpanded(name, !_expanded.contains(name));
	}

	/**
	 * Handles the report of the client whether the rail is a drawer.
	 *
	 * <p>
	 * Entering the drawer state leaves the column choice alone and starts with a closed drawer;
	 * leaving it gives the rail the column choice back. The room the rail has is a fact, which the
	 * {@link Listener#openChanged(boolean) listener} cannot refuse; where it refuses opening or closing
	 * the rail with it, the rail stays open or closed in its other state.
	 * </p>
	 */
	@ReactCommandHandler(value = SET_DRAWER_COMMAND, technical = true, params = @ReactParam(name = DRAWER_ARG,
		type = "boolean", required = true, description = "Whether the area of the rail is too narrow for its column."))
	void handleSetDrawer(Map<String, Object> arguments) {
		setDrawer(Boolean.TRUE.equals(arguments.get(DRAWER_ARG)));
	}

	/**
	 * Switches between column and drawer, see {@link #handleSetDrawer(Map)}.
	 */
	public void setDrawer(boolean drawer) {
		if (_drawerMode == drawer) {
			return;
		}
		boolean wasOpen = isOpen();
		boolean open = !drawer && _columnOpen;
		RuntimeException refusal = null;
		if (open != wasOpen) {
			boolean wanted = open;
			try {
				open = announceOpen(wanted, () -> changeOpen(wanted, false));
			} catch (RuntimeException ex) {
				refusal = ex;
				open = wasOpen;
			}
		}
		_drawer.close();
		_drawerMode = drawer;
		applyOpen(open);
		if (refusal != null) {
			throw refusal;
		}
	}

	/**
	 * Handles the width the user dragged the column to.
	 */
	@ReactCommandHandler(value = SET_WIDTH_COMMAND, technical = true, params = @ReactParam(name = WIDTH_ARG,
		type = "number", required = true, description = "The width of the column in pixels."))
	void handleSetWidth(Map<String, Object> arguments) {
		Object width = arguments.get(WIDTH_ARG);
		if (!(width instanceof Number)) {
			return;
		}
		int newWidth = Math.max(0, ((Number) width).intValue());
		if (newWidth == _width) {
			return;
		}
		_width = newWidth;
		putState(SideRailState.WIDTH__PROP, Integer.valueOf(newWidth));
		_listener.widthChanged(newWidth);
	}

	/**
	 * Sets the container of this rail and reports its own state to it: the rail decides whether it
	 * is open, not a collapse state the container restored.
	 */
	@Override
	public void setCollapseContainer(CollapseContainer container) {
		_container = container;
		putState(SideRailState.RESIZABLE__PROP, Boolean.valueOf(container == null));
		reportLayout();
	}

	/**
	 * Tells the rail whether it is on screen, e.g. {@code false} while the frame around it is
	 * closed.
	 *
	 * <p>
	 * While the rail is not on screen, nothing in it counts as seen; whether it is open is not
	 * changed. Becoming shown again marks what it shows as seen.
	 * </p>
	 */
	public void setShown(boolean shown) {
		if (_shown == shown) {
			return;
		}
		_shown = shown;
		updateSeen();
	}

	/**
	 * Whether the section with the given name is shown: the rail is on screen and open, the section
	 * expanded and not hidden.
	 */
	public boolean isShown(String name) {
		return _shown && isDisplayed(name);
	}

	/**
	 * Whether the rail displays the section with the given name: the rail is open, the section
	 * expanded and not hidden.
	 */
	private boolean isDisplayed(String name) {
		return isOpen() && _expanded.contains(name) && !_hidden.contains(name);
	}

	/**
	 * The width an expanded section asks for while it is shown: the largest one among the shown
	 * sections, {@code 0} for none.
	 */
	public int getSectionWidth() {
		int result = 0;
		for (Section section : _sections.values()) {
			if (isDisplayed(section.name())) {
				result = Math.max(result, section.width());
			}
		}
		return result;
	}

	/**
	 * The sections in the form of their state, for the strip without content, for the column with.
	 */
	List<Map<String, Object>> sectionState(boolean withContent) {
		List<Map<String, Object>> result = new ArrayList<>(_sections.size());
		for (Section section : _sections.values()) {
			String name = section.name();
			Map<String, Object> entry = new LinkedHashMap<>();
			entry.put(SideRailState.Section.NAME__PROP, name);
			entry.put(SideRailState.Section.LABEL__PROP, section.label());
			if (section.icon() != null) {
				entry.put(SideRailState.Section.ICON__PROP, section.icon());
			}
			entry.put(SideRailState.Section.EXPANDED__PROP, Boolean.valueOf(_expanded.contains(name)));
			entry.put(SideRailState.Section.HIDDEN__PROP, Boolean.valueOf(_hidden.contains(name)));
			if (section.headless()) {
				entry.put(SideRailState.Section.HEADLESS__PROP, Boolean.TRUE);
			}
			if (section.maxHeight() > 0) {
				entry.put(SideRailState.Section.MAX_HEIGHT__PROP, Integer.valueOf(section.maxHeight()));
			}
			BadgeDisplay badge = _badges.get(name);
			if (badge != null && !_badgeWithheld.contains(name)) {
				entry.put(SideRailState.Section.BADGE__PROP, badge.toState());
			}
			if (withContent) {
				entry.put(SideRailState.Section.CONTENT__PROP, section.content());
			}
			result.add(entry);
		}
		return result;
	}

	/**
	 * The column is seen while the rail is open, in the {@link #getDrawer() drawer} while the rail
	 * {@link #isDrawer() is one}.
	 */
	@Override
	public List<ReactControl> visibleChildren() {
		if (!isOpen() || isEmpty()) {
			return List.of();
		}
		return List.of(_drawerMode ? _drawer : _body);
	}

	/**
	 * The contents of the sections the open rail shows, in display order: those expanded and not
	 * hidden.
	 */
	List<ReactControl> displayedContents() {
		List<ReactControl> result = new ArrayList<>();
		for (Section section : _sections.values()) {
			if (isDisplayed(section.name())) {
				result.add(section.content());
			}
		}
		return result;
	}

	/**
	 * The name of the section with the given content, {@code null} if there is none.
	 */
	String sectionOf(ReactControl content) {
		for (Section section : _sections.values()) {
			if (section.content() == content) {
				return section.name();
			}
		}
		return null;
	}

	private void writeSections() {
		putState(SideRailState.SECTIONS__PROP, sectionState(false));
		_body.writeSections();
		_drawer.setLabel(drawerLabel());
	}

	/**
	 * The name of the drawer for assistive technology: the labels of the sections it shows.
	 */
	private String drawerLabel() {
		List<String> labels = new ArrayList<>();
		for (Section section : _sections.values()) {
			String name = section.name();
			if (_expanded.contains(name) && !_hidden.contains(name)) {
				labels.add(section.label());
			}
		}
		return labels.isEmpty() ? null : String.join(", ", labels);
	}

	/**
	 * Tells the client and the container how much room the rail takes.
	 */
	private void reportLayout() {
		int sectionWidth = getSectionWidth();
		putState(SideRailState.SECTION_WIDTH__PROP, Integer.valueOf(sectionWidth));
		if (_container == null) {
			return;
		}
		_container.hidden(isEmpty());
		boolean collapsed = _drawerMode || !_columnOpen;
		if (collapsed) {
			_container.collapsed(STRIP_SIZE);
		} else {
			_container.expanded();
		}
		if (!collapsed && sectionWidth > 0) {
			_container.requestSize(sectionWidth, DisplayUnit.PIXEL);
		} else {
			_container.releaseSize();
		}
	}

	/**
	 * Marks the badges of the shown sections as seen and reports a new sum of what is unseen.
	 */
	private void updateSeen() {
		int unseen = 0;
		for (Section section : _sections.values()) {
			String name = section.name();
			if (_badgeWithheld.contains(name)) {
				continue;
			}
			int count = count(_badges.get(name));
			Object subject = _badgeSubjects.get(name);
			Map<Object, Integer> seenBySubject = _seen.computeIfAbsent(name, key -> new LRUCache<>(MAX_SEEN_SUBJECTS));
			if (isShown(name)) {
				setSeen(seenBySubject, subject, count);
				continue;
			}
			int seen = seenBySubject.getOrDefault(subject, Integer.valueOf(0)).intValue();
			if (count < seen) {
				// The count went down: what is left was seen.
				setSeen(seenBySubject, subject, count);
				continue;
			}
			unseen += count - seen;
		}
		if (unseen != _unseen) {
			_unseen = unseen;
			_listener.unseenChanged(unseen);
		}
	}

	/**
	 * Remembers how many of the things counted for the given object were seen.
	 */
	private static void setSeen(Map<Object, Integer> seenBySubject, Object subject, int count) {
		if (count == 0) {
			// The same as an object never looked at.
			seenBySubject.remove(subject);
		} else {
			seenBySubject.put(subject, Integer.valueOf(count));
		}
	}

	/**
	 * What a badge counts: the number it shows, one more than the largest count shown with digits
	 * for an overflow, {@code 0} for a dot or a text.
	 */
	static int count(BadgeDisplay badge) {
		if (badge == null || badge.dot() || badge.content() == null) {
			return 0;
		}
		String content = badge.content();
		if (content.endsWith("+")) {
			return parse(content.substring(0, content.length() - 1)) + 1;
		}
		return parse(content);
	}

	private static int parse(String digits) {
		if (digits.isEmpty() || !digits.chars().allMatch(Character::isDigit)) {
			return 0;
		}
		try {
			return Integer.parseInt(digits);
		} catch (NumberFormatException ex) {
			return 0;
		}
	}

	private void checkSection(String name) {
		if (!_sections.containsKey(name)) {
			throw new IllegalArgumentException("No section of this rail: " + name);
		}
	}

	private void checkNotHidden(String name) {
		if (_hidden.contains(name)) {
			throw new TopLogicException(I18NConstants.ERROR_NAVIGATION_NOT_AVAILABLE);
		}
	}
}
