/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.overlay;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.ReactImages;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.button.CommandIds;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.CommandTrigger;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.control.upload.FileChooserDisplay;
import com.top_logic.layout.react.control.upload.FileRequest;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.state.MenuState.EntryType;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;

/**
 * Composes a single context menu from multiple {@link ContextMenuContribution}s and dispatches
 * selections back to the contributing {@link CommandModel}.
 *
 * <p>
 * For each {@link Targeted} contribution the target value is published via the contribution's
 * {@link ContextMenuContribution#setTarget() setter} before reading the resulting
 * {@link ContextMenuContribution#visibleCommands()}. Items are ordered by contribution index,
 * separated by a {@link MenuEntry#separator() separator} between contributions and between cliques
 * within a contribution; a contribution carrying a {@link ContextMenuContribution#label() label}
 * opens with a {@link MenuEntry#header(String) header} naming its entries. The ID of an item is
 * {@code "<contributionIndex>:<commandIndex>"}, the index counting all
 * {@link ContextMenuContribution#commands() commands} of the contribution, so an ID names the same
 * command as long as the menu is open, whichever entries come and go. A command
 * that is {@link CommandModel#isActive() active} yields an entry marked as the alternative in
 * force. An entry carries the {@link CommandModel#getTooltip() tooltip} of its command, which for a
 * disabled command is the reason it is disabled.
 * </p>
 *
 * <p>
 * Contributions that share a {@link ContextMenuContribution#page() page} are shown behind one
 * {@link EntryType#PAGE page entry} of the first level, whose value is the label of the first
 * alternative in force on the page. The entries of the page follow that entry and name its ID in
 * {@link MenuEntry#page()}; the ID is the client's business, a selection never carries it. A
 * page with a single contribution takes its title from the page, so the contribution's heading is
 * dropped.
 * </p>
 *
 * <p>
 * A menu may open with an {@link EntryType#IDENTITY identity} head, which the opener asks for each
 * time it composes the entries and which a separator sets off from the entries. A menu with no
 * entry to offer shows no head either.
 * </p>
 *
 * <p>
 * An entry that {@link MenuEntry#keepsMenuOpen() keeps the menu open} - a choice on a page, a
 * {@link CommandModel#isToggle() switch} - leaves it: the opener composes the entries anew after
 * the command ran and shows them through {@link MenuRenderer#update(List)}, so that the choice in
 * force follows. A command that closes the menu itself, or whose effect reloads the page, ends the
 * menu as any other.
 * </p>
 *
 * <p>
 * An open menu follows its commands: when one reports a
 * {@link CommandModel#addStateChangeListener(Runnable) change of its state}, the entries are composed
 * anew, and the menu closes when no command is visible any more. Choosing an entry whose command has
 * vanished meanwhile, or whose object was deleted, is refused with a message.
 * </p>
 *
 * <p>
 * A selection runs the command through {@link CommandModel#executeCommand(ReactContext)}, and
 * its failure - the refusal of a command that is not executable included - is the failure of the
 * selection.
 * </p>
 *
 * <p>
 * The opener uses a {@link MenuRenderer} abstraction over {@code ReactMenuControl} so that it can
 * be unit-tested without a real control.
 * </p>
 */
public class ContextMenuOpener {

	/**
	 * Abstraction over {@link com.top_logic.layout.react.control.overlay.ReactMenuControl} so the
	 * opener is unit-testable.
	 */
	public interface MenuRenderer {
		/**
		 * Show a menu at the given pixel coordinates with the given items.
		 *
		 * @param selectHandler
		 *        Called with the ID of the selected item, see
		 *        {@link ReactMenuControl#setSelectHandler(Consumer)}.
		 */
		void show(int x, int y, List<MenuEntry> items, Consumer<String> selectHandler,
				Runnable closeHandler);

		/**
		 * Show a menu at the element with the given ID.
		 *
		 * <p>
		 * The menu hangs off the element and follows it, instead of standing at the point the
		 * element happened to occupy when the menu was requested. A renderer that cannot place a
		 * menu at an element refuses.
		 * </p>
		 *
		 * @param anchorId
		 *        The ID of the client-side element the menu is placed at.
		 * @param items
		 *        The entries of the menu.
		 * @param selectHandler
		 *        Called with the ID of the selected item, see
		 *        {@link ReactMenuControl#setSelectHandler(Consumer)}.
		 * @param closeHandler
		 *        Called when the menu is closed without a selection.
		 */
		default void show(String anchorId, List<MenuEntry> items, Consumer<String> selectHandler,
				Runnable closeHandler) {
			throw new UnsupportedOperationException("anchored menus");
		}

		/**
		 * Hide the currently displayed menu.
		 */
		void hide();

		/**
		 * Shows new entries in the menu that is open.
		 *
		 * <p>
		 * A renderer without an open menu ignores it.
		 * </p>
		 *
		 * @param items
		 *        The entries the menu shows from now on.
		 */
		default void update(List<MenuEntry> items) {
			// Nothing to update.
		}
	}

	/**
	 * Pairing of a {@link ContextMenuContribution} with the concrete target value to publish into
	 * the contribution's target sink.
	 *
	 * @param contribution
	 *        The contribution that produces the context menu.
	 * @param target
	 *        The concrete target value to publish into the contribution's target sink.
	 */
	public record Targeted(ContextMenuContribution contribution, Object target) {

		/**
		 * Checks that the target still exists: the menu shows its entries unchanged when the object it
		 * was opened on is deleted.
		 *
		 * @throws TopLogicException
		 *         If the {@link ContextMenuTarget#isDeleted() target is deleted}.
		 */
		void checkTarget() {
			if (isTargetDeleted()) {
				throw TopLogicException.warning(I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE);
			}
		}

		/** Whether the {@link ContextMenuTarget#isDeleted() target is deleted}. */
		boolean isTargetDeleted() {
			ContextMenuTarget opened =
				target instanceof ContextMenuTarget reported ? reported : ContextMenuTarget.only(target);
			return opened.isDeleted();
		}
	}

	private final MenuRenderer _renderer;

	private List<Targeted> _active = List.of();

	private List<MenuEntry> _activeItems = List.of();

	/** The listener at the commands of the menu currently shown, see {@link #refresh()}. */
	private final Runnable _commandListener = this::refresh;

	/**
	 * Whether the targets of a menu are being published: the changes this makes to the commands are part
	 * of composing that menu.
	 */
	private boolean _publishing;

	private Supplier<ReactContext> _contextSupplier;

	/** Told when the menu currently shown closes, see {@link #open(String, List, Runnable)}. */
	private Runnable _closed;

	/** Where the menu currently shown, or the one a command was just chosen from, is placed. */
	private Place _place;

	/** Whether a command chosen from the menu is being dispatched. */
	private boolean _dispatching;

	/**
	 * Where the menu was placed from which the command was chosen whose files are being processed,
	 * {@code null} while none are.
	 */
	private Place _uploadPlace;

	/** The head of the menu currently shown, or {@code null} for none. */
	private Supplier<MenuEntry> _header;

	/**
	 * Creates a {@link ContextMenuOpener} backed by the given {@link MenuRenderer}.
	 */
	public ContextMenuOpener(MenuRenderer renderer) {
		_renderer = renderer;
	}

	/**
	 * Installs a supplier for the {@link ReactContext} used when dispatching commands.
	 */
	public void bindReactContext(Supplier<ReactContext> supplier) {
		_contextSupplier = supplier;
	}

	/**
	 * Opens a composed context menu at the given coordinates.
	 *
	 * @see #open(int, int, List, Runnable)
	 */
	public void open(int x, int y, List<Targeted> contributions) {
		open(x, y, contributions, null);
	}

	/**
	 * Opens a composed context menu at the given coordinates.
	 *
	 * <p>
	 * Publishes each target through the corresponding contribution's setter, then assembles a flat
	 * menu from the visible commands. Does nothing if all contributions produce no visible
	 * commands.
	 * </p>
	 *
	 * @param closed
	 *        Told once when the menu closes - by a selection, without one, or because another menu
	 *        replaces it. May be {@code null}.
	 * @return Whether a menu is shown; {@code false} if no contribution offers a visible command.
	 */
	public boolean open(int x, int y, List<Targeted> contributions, Runnable closed) {
		return open(x, y, contributions, null, closed);
	}

	/**
	 * Opens a composed context menu at the given coordinates, with a head.
	 *
	 * @param header
	 *        Supplies the {@link EntryType#IDENTITY head} of the menu each time its entries are
	 *        composed, or {@code null} for no head; it may answer {@code null} for none. May be
	 *        {@code null}.
	 * @see #open(int, int, List, Runnable)
	 */
	public boolean open(int x, int y, List<Targeted> contributions, Supplier<MenuEntry> header, Runnable closed) {
		List<MenuEntry> menu = publishAndAssemble(contributions, header);
		if (menu == null) {
			return false;
		}
		activate(contributions, header, menu, closed);
		_place = new Place(null, x, y);
		_renderer.show(x, y, menu, this::handleSelect, this::handleClose);
		return true;
	}

	/**
	 * Opens a composed context menu at the client-side element with the given ID.
	 *
	 * <p>
	 * Assembles the menu as {@link #open(int, int, List, Runnable)} does. The menu hangs off the
	 * element, so a trigger that opens it - a drop-down button - can report its expanded state
	 * through the given callback.
	 * </p>
	 *
	 * @param anchorId
	 *        The ID of the client-side element the menu is placed at.
	 * @param contributions
	 *        The groups of commands to offer, each with the target to publish.
	 * @param closed
	 *        Told once when the menu closes - by a selection, without one, or because another menu
	 *        replaces it. May be {@code null}.
	 * @return Whether a menu is shown; {@code false} if no contribution offers a visible command.
	 */
	public boolean open(String anchorId, List<Targeted> contributions, Runnable closed) {
		return open(anchorId, contributions, null, closed);
	}

	/**
	 * Opens a composed context menu at the client-side element with the given ID, with a head.
	 *
	 * @param header
	 *        Supplies the {@link EntryType#IDENTITY head} of the menu each time its entries are
	 *        composed, or {@code null} for no head; it may answer {@code null} for none. May be
	 *        {@code null}.
	 * @see #open(String, List, Runnable)
	 */
	public boolean open(String anchorId, List<Targeted> contributions, Supplier<MenuEntry> header, Runnable closed) {
		List<MenuEntry> menu = publishAndAssemble(contributions, header);
		if (menu == null) {
			return false;
		}
		activate(contributions, header, menu, closed);
		_place = new Place(anchorId, 0, 0);
		_renderer.show(anchorId, menu, this::handleSelect, this::handleClose);
		return true;
	}

	/**
	 * Opens a menu asking the user for one of the given alternatives, as the follow-up of a command.
	 *
	 * <p>
	 * The menu hangs off the element the command was {@link CommandTrigger#currentId() triggered}
	 * from. A command chosen from another menu opens it where that menu was.
	 * </p>
	 *
	 * <p>
	 * Either one of the alternatives is executed, or the dismissal is reported, never both: a caller
	 * waiting for the answer learns of each outcome.
	 * </p>
	 *
	 * @param choices
	 *        The alternatives to choose from, in the order they are displayed.
	 * @param fallbackAnchorId
	 *        The ID of the client-side element the menu is placed at when the command has no trigger,
	 *        {@code null} for the corner of the window.
	 * @param dismissed
	 *        Told once when the menu closes without a choice, also when another menu replaces it. May
	 *        be {@code null}.
	 * @return Whether a menu is shown; {@code false} if there is no visible alternative. The dismissal
	 *         is not reported then.
	 */
	public boolean openChoice(List<? extends CommandModel> choices, String fallbackAnchorId, Runnable dismissed) {
		List<Targeted> contributions = List.of(new Targeted(new ContextMenuContribution(target -> {
			// The alternatives need no target.
		}, choices), null));
		Runnable closed = dismissed == null ? null : () -> {
			if (!_dispatching) {
				dismissed.run();
			}
		};
		String triggerId = CommandTrigger.currentId();
		if (triggerId != null) {
			return open(triggerId, contributions, closed);
		}
		Place chosenAt = _dispatching ? _place : _uploadPlace;
		if (chosenAt != null && chosenAt.anchorId() == null) {
			return open(chosenAt.x(), chosenAt.y(), contributions, closed);
		}
		if (fallbackAnchorId != null) {
			return open(fallbackAnchorId, contributions, closed);
		}
		return open(0, 0, contributions, closed);
	}

	/**
	 * Where a menu is placed.
	 *
	 * @param anchorId
	 *        The ID of the client-side element the menu hangs off, {@code null} for a menu at a point.
	 * @param x
	 *        The horizontal position of a menu at a point.
	 * @param y
	 *        The vertical position of a menu at a point.
	 */
	private record Place(String anchorId, int x, int y) {
		// record
	}

	/**
	 * Publishes the targets and composes the entries of the menu, or returns {@code null} if no
	 * contribution offers a visible command.
	 */
	private List<MenuEntry> publishAndAssemble(List<Targeted> contributions, Supplier<MenuEntry> header) {
		publishTargets(contributions);
		return assemble(currentReactContext(), contributions, header);
	}

	/**
	 * Composes the entries of the menu from the current state of the commands, or returns
	 * {@code null} if no contribution offers a visible command.
	 */
	private static List<MenuEntry> assemble(ReactContext context, List<Targeted> contributions,
			Supplier<MenuEntry> header) {
		List<List<CommandModel>> perContributionCommands = new ArrayList<>();
		Map<MenuPage, Integer> contributionsOfPage = new IdentityHashMap<>();
		for (Targeted t : contributions) {
			ContextMenuContribution contribution = t.contribution();
			List<CommandModel> visible = contribution.visibleCommands();
			List<CommandModel> sorted = new ArrayList<>(visible);
			sorted.sort(Comparator.comparing(cmd -> nullSafe(cmd.getClique())));
			perContributionCommands.add(sorted);
			if (!sorted.isEmpty() && contribution.page() != null) {
				contributionsOfPage.merge(contribution.page(), 1, Integer::sum);
			}
		}

		List<MenuEntry> items = new ArrayList<>();
		Map<MenuPage, Integer> pageRows = new IdentityHashMap<>();
		MenuPage current = null;
		String currentId = null;
		Set<MenuPage> finished = Collections.newSetFromMap(new IdentityHashMap<>());
		boolean anything = false;
		for (int i = 0; i < contributions.size(); i++) {
			ContextMenuContribution contribution = contributions.get(i).contribution();
			List<CommandModel> sorted = perContributionCommands.get(i);
			if (sorted.isEmpty()) {
				continue;
			}
			MenuPage page = contribution.page();
			if (page == current) {
				// The next group of the same page, or of the first level.
				if (anything) {
					items.add(onPage(MenuEntry.separator(), currentId));
				}
			} else {
				if (current != null) {
					finished.add(current);
				}
				if (page == null) {
					items.add(MenuEntry.separator());
					currentId = null;
				} else {
					if (finished.contains(page)) {
						throw new IllegalStateException(
							"The contributions of the page '" + page.label() + "' do not follow each other.");
					}
					// Entries of consecutive pages form one section of the first level.
					if (anything && current == null) {
						items.add(MenuEntry.separator());
					}
					currentId = "page:" + pageRows.size();
					pageRows.put(page, items.size());
					items.add(MenuEntry.page(currentId, page.label(), ReactImages.encode(context, page.image()), null));
				}
				current = page;
			}
			String label = contribution.label();
			boolean heading = label != null && !label.isEmpty()
				&& (page == null || contributionsOfPage.get(page) > 1);
			if (heading) {
				items.add(onPage(MenuEntry.header(label), currentId));
			}
			appendCliqued(context, items, i, contribution.commands(), sorted, currentId);
			anything = true;
		}
		if (!anything) {
			return null;
		}
		for (Map.Entry<MenuPage, Integer> row : pageRows.entrySet()) {
			String id = items.get(row.getValue()).id();
			String value = valueOf(items, id);
			if (value != null) {
				MenuEntry entry = items.get(row.getValue());
				items.set(row.getValue(), MenuEntry.page(id, entry.label(), entry.icon(), value));
			}
		}
		MenuEntry head = header == null ? null : header.get();
		if (head != null) {
			// After the values of the pages were filled in, which address their rows by index.
			items.add(0, head);
			items.add(1, MenuEntry.separator());
		}
		return items;
	}

	/**
	 * The label of the first alternative in force on the page with the given ID, or {@code null}
	 * if there is none: a switch is no alternative.
	 */
	private static String valueOf(List<MenuEntry> items, String pageId) {
		for (MenuEntry entry : items) {
			if (pageId.equals(entry.page()) && entry.type() == EntryType.ITEM && entry.active()
				&& !entry.toggle()) {
				return entry.label();
			}
		}
		return null;
	}

	private static MenuEntry onPage(MenuEntry entry, String pageId) {
		return pageId == null ? entry : entry.onPage(pageId);
	}

	/**
	 * Makes the given menu the one selections are dispatched to.
	 *
	 * <p>
	 * Called right before the menu is shown: the menu it replaces is closed only now, so that an
	 * opening that shows nothing leaves the open menu - and its trigger's expanded state - alone.
	 * </p>
	 */
	private void activate(List<Targeted> contributions, Supplier<MenuEntry> header, List<MenuEntry> menu,
			Runnable closed) {
		unobserveCommands();
		notifyClosed();
		_active = List.copyOf(contributions);
		_header = header;
		_activeItems = menu;
		_closed = closed;
		for (Targeted t : _active) {
			for (CommandModel command : t.contribution().commands()) {
				command.addStateChangeListener(_commandListener);
			}
		}
	}

	private void unobserveCommands() {
		for (Targeted t : _active) {
			for (CommandModel command : t.contribution().commands()) {
				command.removeStateChangeListener(_commandListener);
			}
		}
	}

	/**
	 * Shows the current state of the commands in the open menu, and closes it when none is visible any
	 * more.
	 *
	 * <p>
	 * A menu whose object was deleted stays as it is: its commands have lost their object and would only
	 * say that there is none. Choosing an entry tells that the object was deleted, see
	 * {@link Targeted#checkTarget()}.
	 * </p>
	 */
	private void refresh() {
		if (_publishing || _active.isEmpty() || _active.stream().anyMatch(Targeted::isTargetDeleted)) {
			return;
		}
		List<MenuEntry> menu = assemble(currentReactContext(), _active, _header);
		if (menu == null) {
			close();
		} else if (!menu.equals(_activeItems)) {
			_activeItems = menu;
			_renderer.update(menu);
		}
	}

	/**
	 * Tells the opener of the current menu that it is closed, once.
	 */
	private void notifyClosed() {
		Runnable closed = _closed;
		_closed = null;
		if (closed != null) {
			closed.run();
		}
	}

	private static void appendCliqued(ReactContext context, List<MenuEntry> out, int contributionIndex,
			List<CommandModel> all, List<CommandModel> sorted, String pageId) {
		String currentClique = null;
		boolean first = true;
		for (int j = 0; j < sorted.size(); j++) {
			CommandModel cmd = sorted.get(j);
			String clique = nullSafe(cmd.getClique());
			if (!first && !clique.equals(currentClique)) {
				out.add(onPage(MenuEntry.separator(), pageId));
			}
			MenuEntry entry = MenuEntry.item(
				contributionIndex + ":" + all.indexOf(cmd),
				cmd.getLabel(),
				ReactImages.encode(context, cmd.getImage()),
				cmd.getExecutableState(),
				cmd.getCssClasses(),
				cmd.isActive(),
				cmd.isToggle(),
				cmd.getTone(),
				cmd.getTooltip()).withCommandId(CommandIds.idOf(cmd));
			if (cmd.getDescription() != null) {
				entry = entry.withDescription(cmd.getDescription(), cmd.getDescriptionDark());
			}
			FileChooserDisplay chooser = FileChooserDisplay.of(cmd);
			if (chooser != null) {
				entry = entry.withFileChooser(chooser);
			}
			out.add(onPage(entry, pageId));
			currentClique = clique;
			first = false;
		}
	}

	private static String nullSafe(String s) {
		return s == null ? "" : s;
	}

	private void handleSelect(String itemId) {
		int colon = itemId.indexOf(':');
		int contributionIdx = Integer.parseInt(itemId.substring(0, colon));
		int commandIdx = Integer.parseInt(itemId.substring(colon + 1));
		// The menu may have been closed or replaced since the client displayed the entry.
		List<CommandModel> commands =
			contributionIdx < _active.size() ? _active.get(contributionIdx).contribution().commands() : List.of();
		CommandModel cmd = commandIdx < commands.size() ? commands.get(commandIdx) : null;
		if (cmd != null) {
			// Before the state of the command, which may have changed with the deletion.
			try {
				_active.get(contributionIdx).checkTarget();
			} catch (TopLogicException ex) {
				close();
				throw ex;
			}
		}
		if (cmd == null || !cmd.isVisible()) {
			close();
			throw CommandErrors.notExecutable(ExecutableState.NOT_EXEC_HIDDEN);
		}

		if (keepsMenuOpen(itemId)) {
			// A choice on a page and a switch leave the menu open, showing the new state.
			execute(cmd, _active.get(contributionIdx), _place);
			List<MenuEntry> menu = publishAndAssemble(_active, _header);
			if (menu == null) {
				close();
			} else {
				_activeItems = menu;
				_renderer.update(menu);
			}
			return;
		}

		// Closing the menu is part of dispatching the selection, so it happens before the command
		// runs. Otherwise a command that itself opens a menu (e.g. to choose among element types)
		// would have that menu closed again right after opening it.
		Targeted chosen = _active.get(contributionIdx);
		Place place = _place;
		_dispatching = true;
		try {
			close();
			// A menu the command opens hangs off the element this one did.
			runTriggered(place, () -> execute(cmd, chosen, place));
		} finally {
			_dispatching = false;
		}
	}

	/**
	 * Executes a command chosen from a menu. Files it asks for are processed for the target the menu
	 * was opened on, also if the menu is closed or shows another target when they arrive.
	 *
	 * @param chosen
	 *        The contribution offering the command, with its target.
	 * @param place
	 *        Where the menu is placed.
	 */
	private void execute(CommandModel cmd, Targeted chosen, Place place) {
		FileRequest.runIn(processing -> processFiles(chosen, place, processing),
			() -> cmd.executeCommand(currentReactContext()));
	}

	/**
	 * Processes the files of a command with the target it was chosen for, and gives the menu open
	 * meanwhile its own targets back once they are settled.
	 *
	 * <p>
	 * Where the target cannot be published before the user is asked about unsaved input, the files are
	 * processed once the user has saved or discarded the input. Nothing is processed for a target that
	 * is deleted by then.
	 * </p>
	 */
	private void processFiles(Targeted chosen, Place place, Consumer<Runnable> processing) {
		chosen.checkTarget();
		try {
			chosen.contribution().setTarget().accept(chosen.target());
		} catch (ChannelVetoException veto) {
			throw veto.withContinuation(() -> processFiles(chosen, place, processing));
		}
		Place before = _uploadPlace;
		_uploadPlace = place;
		try {
			runTriggered(place, () -> processing.accept(this::publishTargets));
		} catch (RuntimeException | Error ex) {
			publishTargets();
			throw ex;
		} finally {
			_uploadPlace = before;
		}
	}

	private static void runTriggered(Place place, Runnable execution) {
		if (place != null && place.anchorId() != null) {
			CommandTrigger.runTriggeredBy(place.anchorId(), execution);
		} else {
			execution.run();
		}
	}

	/**
	 * Publishes the targets of the menu currently shown.
	 */
	private void publishTargets() {
		publishTargets(_active);
	}

	private void publishTargets(List<Targeted> contributions) {
		boolean before = _publishing;
		_publishing = true;
		try {
			for (Targeted t : contributions) {
				t.contribution().setTarget().accept(t.target());
			}
		} finally {
			_publishing = before;
		}
	}

	private boolean keepsMenuOpen(String itemId) {
		for (MenuEntry entry : _activeItems) {
			if (itemId.equals(entry.id())) {
				return entry.keepsMenuOpen();
			}
		}
		return false;
	}

	private void close() {
		_renderer.hide();
		handleClose();
	}

	private void handleClose() {
		unobserveCommands();
		_active = List.of();
		_header = null;
		_activeItems = List.of();
		notifyClosed();
	}

	/**
	 * Returns the {@link ReactContext} to use for command execution, or {@code null} if none is
	 * bound.
	 */
	protected ReactContext currentReactContext() {
		return _contextSupplier == null ? null : _contextSupplier.get();
	}

}
