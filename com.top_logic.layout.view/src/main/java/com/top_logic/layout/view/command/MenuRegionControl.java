/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.layout.CollapseForwarder;
import com.top_logic.layout.react.control.layout.CollapsibleChild;
import com.top_logic.layout.react.control.overlay.ContextMenuContribution;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener.Targeted;
import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.util.error.TopLogicException;

/**
 * Chrome control produced by a menu-carrying view element.
 *
 * <p>
 * Wraps a single child content control and forwards {@link #CMD_OPEN_MENU} requests from the client
 * to the {@link ContextMenuOpener} of the enclosing frame. The {@link MenuTrigger} decides which
 * gesture the client listens for, and thus where the menu appears: at the pointer for
 * {@link MenuTrigger#CONTEXT_MENU}, hanging off the region for {@link MenuTrigger#CLICK}. The client
 * sends either the viewport coordinates or the ID of the element the menu is placed at, so the
 * opener needs to know nothing about the trigger.
 * </p>
 *
 * <p>
 * The commands arrive as several {@link ContextMenuContribution}s rather than one, because the
 * opener separates the entries of one contribution from those of the next: the groups are what
 * gives a menu of many entries its structure.
 * </p>
 *
 * <p>
 * A region built to hide while empty is {@link #setHidden(boolean) hidden} for as long as its menu
 * {@link #offersEntry() offers no entry}, so that a trigger never opens onto nothing. It
 * follows the commands' state changes, and shows again as soon as one of them becomes visible. A
 * visible command that is not executable keeps the region shown, since the menu offers it as a
 * disabled entry.
 * </p>
 *
 * @see com.top_logic.layout.view.element.ContextMenuElement
 * @see com.top_logic.layout.view.element.MenuElement
 */
public class MenuRegionControl extends ReactControl implements CollapsibleChild {

	private static final String REACT_MODULE = "TLMenuRegion";

	/** State key for the wrapped content control. */
	private static final String CHILD = "child";

	/** State key for the wrapped content control's ID. */
	private static final String CHILD_ID = "childId";

	/** State key for the {@link MenuTrigger} the client listens for. */
	private static final String TRIGGER = "trigger";

	/** The {@link ReactCommandHandler} sent when the region's menu is to be opened. */
	public static final String CMD_OPEN_MENU = "openMenu";

	/** Argument key for the viewport x coordinate the menu is placed at. */
	public static final String ARG_X = "x";

	/** Argument key for the viewport y coordinate the menu is placed at. */
	public static final String ARG_Y = "y";

	/**
	 * Argument key for the ID of the client-side element the menu hangs off; when given, it wins
	 * over {@link #ARG_X} and {@link #ARG_Y}.
	 */
	private static final String ARG_ANCHOR = "anchorId";

	/** State key for whether the menu this region opened is open, see {@link MenuTrigger#CLICK}. */
	private static final String MENU_OPEN = "menuOpen";

	private final ReactControl _child;

	private final CollapseForwarder _collapse = new CollapseForwarder();

	private final List<ContextMenuContribution> _contributions;

	private final ContextMenuOpener _opener;

	/** Tells the commands what the menu is opened on, or {@code null} for a menu that does not. */
	private final ContextMenuChannels _targetChannels;

	/** Supplies the head of the menu, or is {@code null} for a menu without one. */
	private final Supplier<MenuEntry> _header;

	/**
	 * Listener updating the visibility of this region when a command's state changes, or
	 * {@code null} when the region is shown regardless of its commands.
	 */
	private final Runnable _commandChangeHandler;

	/**
	 * Creates a {@link MenuRegionControl}.
	 *
	 * @param context
	 *        The React context.
	 * @param child
	 *        The child content control whose DOM region carries the trigger gesture.
	 * @param contributions
	 *        The groups of commands to offer, in order; the opener draws a separator between them.
	 * @param opener
	 *        The frame's context menu opener.
	 * @param trigger
	 *        The gesture that opens the menu.
	 * @param header
	 *        Supplies the head of the menu - who is logged in - when it opens, or {@code null} for a
	 *        menu without one.
	 * @param targetChannels
	 *        The channels telling the commands what the menu is opened on, or {@code null} for none.
	 * @param hideWhileEmpty
	 *        Whether the region is hidden while none of its commands is visible, see
	 *        {@link #offersEntry()}.
	 */
	public MenuRegionControl(ReactContext context, ReactControl child,
			List<ContextMenuContribution> contributions, ContextMenuOpener opener,
			MenuTrigger trigger, Supplier<MenuEntry> header, ContextMenuChannels targetChannels,
			boolean hideWhileEmpty) {
		super(context, null, REACT_MODULE);
		_child = child;
		_header = header;
		_targetChannels = targetChannels;
		_contributions = List.copyOf(contributions);
		_opener = opener;

		putState(CHILD, child);
		putState(CHILD_ID, child.getID());
		putState(TRIGGER, trigger.getExternalName());

		if (hideWhileEmpty) {
			_commandChangeHandler = this::updateHidden;
			for (ContextMenuContribution contribution : _contributions) {
				for (CommandModel command : contribution.commands()) {
					command.addStateChangeListener(_commandChangeHandler);
				}
			}
			updateHidden();
		} else {
			_commandChangeHandler = null;
		}
	}

	/**
	 * Whether the menu of this region currently has an entry to show.
	 *
	 * <p>
	 * Exactly the commands the {@link ContextMenuOpener} shows count: the
	 * {@link ContextMenuContribution#visibleCommands() visible} ones, whether executable or not.
	 * </p>
	 */
	public boolean offersEntry() {
		for (ContextMenuContribution contribution : _contributions) {
			if (!contribution.visibleCommands().isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Hands the given container on to the content: the region adds nothing to it.
	 */
	@Override
	public void setCollapseContainer(CollapseContainer container) {
		_collapse.setCollapseContainer(container, _child);
	}

	/**
	 * Hands the information on to the content, the only one shown in the place of this control.
	 */
	@Override
	public void setShownAlone(boolean shownAlone) {
		_collapse.setShownAlone(shownAlone, _child);
	}

	private void updateHidden() {
		boolean hidden = !offersEntry();
		if (hidden != isHidden()) {
			setHidden(hidden);
		}
	}

	@Override
	protected void onCleanup() {
		if (_commandChangeHandler != null) {
			for (ContextMenuContribution contribution : _contributions) {
				for (CommandModel command : contribution.commands()) {
					command.removeStateChangeListener(_commandChangeHandler);
				}
			}
		}
		super.onCleanup();
	}

	/**
	 * Opens the menu.
	 *
	 * <p>
	 * What the menu is opened on is written to the {@link ContextMenuChannels channels} of the menu
	 * first, and the commands decide anew for what they see now: a channel that holds the same object
	 * already notifies nobody, however much the object has changed since.
	 * </p>
	 *
	 * <p>
	 * Where a form with unsaved input depends on one of the channels, the user is asked first. The
	 * menu opens for the same target once the input is saved or discarded, unless the region is gone
	 * or the target deleted by then.
	 * </p>
	 *
	 * <p>
	 * The menu hangs off the element the client names in {@link #ARG_ANCHOR}, or stands at the
	 * viewport coordinates {@link #ARG_X}, {@link #ARG_Y} if it names none. While the menu is open,
	 * the region's state {@link #MENU_OPEN} says so, so that a drop-down trigger reports itself as
	 * expanded.
	 * </p>
	 */
	@ReactCommandHandler(CMD_OPEN_MENU)
	void handleOpen(Map<String, Object> arguments) {
		ContextMenuTarget target = _targetChannels == null ? null : _targetChannels.takeReported();
		open(target, arguments);
	}

	private void open(ContextMenuTarget target, Map<String, Object> arguments) {
		if (_targetChannels != null) {
			try {
				_targetChannels.publish(target);
			} catch (ChannelVetoException veto) {
				throw veto.withContinuation(() -> {
					if (isDisposed()) {
						return;
					}
					if (target.isDeleted()) {
						throw TopLogicException.warning(
							com.top_logic.layout.react.I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE);
					}
					open(target, arguments);
				});
			}
		}
		for (ContextMenuContribution contribution : _contributions) {
			for (CommandModel command : contribution.commands()) {
				if (command instanceof ViewCommandModel model) {
					model.revalidate();
				}
			}
		}
		List<Targeted> targeted = new ArrayList<>(_contributions.size());
		for (ContextMenuContribution contribution : _contributions) {
			// The opener publishes the target again for files uploaded by a command of the menu, which may
			// have been opened on another element since.
			targeted.add(new Targeted(_targetChannels == null ? contribution
				: contribution.withSetTarget(value -> _targetChannels.publish((ContextMenuTarget) value)), target));
		}
		Runnable closed = () -> putState(MENU_OPEN, false);
		Object anchor = arguments.get(ARG_ANCHOR);
		boolean shown;
		if (anchor instanceof String anchorId && !anchorId.isEmpty()) {
			shown = _opener.open(anchorId, targeted, _header, closed);
		} else {
			shown = _opener.open(intArg(arguments, ARG_X), intArg(arguments, ARG_Y), targeted, _header, closed);
		}
		if (shown) {
			putState(MENU_OPEN, true);
		}
	}

	private static int intArg(Map<String, Object> arguments, String key) {
		Object value = arguments.get(key);
		if (value instanceof Number) {
			return ((Number) value).intValue();
		}
		if (value instanceof String) {
			return (int) Double.parseDouble((String) value);
		}
		return 0;
	}

	/**
	 * The id of the wrapped control only wires the rendered menu to it; it is allocated per session,
	 * so it is left out of the headless projection, where the wrapped control is a node of its own.
	 */
	@Override
	protected Set<String> scriptingPresentationKeys() {
		return presentationKeys(super.scriptingPresentationKeys(), CHILD_ID);
	}

}
