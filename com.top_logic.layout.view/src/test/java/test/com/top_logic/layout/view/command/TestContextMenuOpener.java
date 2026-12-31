/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import junit.framework.TestCase;

import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.layout.view.model.DeletableItem;

import com.top_logic.basic.exception.ErrorSeverity;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.ButtonTone;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.SimpleCommandModel;
import com.top_logic.layout.react.control.overlay.ContextMenuContribution;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener.MenuRenderer;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener.Targeted;
import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.react.control.overlay.MenuPage;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.state.MenuState.EntryType;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;

/**
 * Test for {@link ContextMenuOpener}.
 */
public class TestContextMenuOpener extends TestCase {

	public void testOpenAssemblesMenuFromContributions() {
		AtomicReference<Object> rowTarget = new AtomicReference<>();
		AtomicReference<Object> cellTarget = new AtomicReference<>();

		CommandModel edit = FakeCommandModels.contextMenu("edit", "Edit", true, true);
		CommandModel delete = FakeCommandModels.contextMenu("delete", "Delete", true, true);
		CommandModel copy = FakeCommandModels.contextMenu("copy", "Copy Cell", true, true);

		ContextMenuContribution cellContribution =
			new ContextMenuContribution(cellTarget::set, List.of(copy));
		ContextMenuContribution rowContribution =
			new ContextMenuContribution(rowTarget::set, List.of(edit, delete));

		RecordingRenderer renderer = new RecordingRenderer();
		ContextMenuOpener opener = new ContextMenuOpener(renderer);

		opener.open(10, 20, List.of(
			new Targeted(cellContribution, "cellValue"),
			new Targeted(rowContribution, "rowValue")));

		assertEquals("cellValue", cellTarget.get());
		assertEquals("rowValue", rowTarget.get());

		List<MenuEntry> items = renderer.lastItems;
		assertEquals(4, items.size());
		assertEquals("0:0", items.get(0).id());
		assertEquals(EntryType.SEPARATOR, items.get(1).type());
		assertEquals("1:0", items.get(2).id());
		assertEquals("1:1", items.get(3).id());
		assertEquals(10, renderer.lastX);
		assertEquals(20, renderer.lastY);
	}

	public void testOpenSkipsEmptyContributionsAndDoesNotOpenIfAllEmpty() {
		AtomicReference<Object> t = new AtomicReference<>();
		CommandModel invisible = FakeCommandModels.contextMenu("x", "X", false, true);
		ContextMenuContribution contribution = new ContextMenuContribution(t::set, List.of(invisible));

		RecordingRenderer renderer = new RecordingRenderer();
		ContextMenuOpener opener = new ContextMenuOpener(renderer);

		opener.open(0, 0, List.of(new Targeted(contribution, "whatever")));

		assertFalse("Must not open an empty menu", renderer.opened);
	}

	public void testSelectDispatchesToCorrectCommand() {
		AtomicReference<Object> t0 = new AtomicReference<>();
		AtomicReference<Object> t1 = new AtomicReference<>();
		CountingCommandModel cmdA = new CountingCommandModel("edit");
		CountingCommandModel cmdB = new CountingCommandModel("edit");

		ContextMenuContribution c0 = new ContextMenuContribution(t0::set, List.of(cmdA));
		ContextMenuContribution c1 = new ContextMenuContribution(t1::set, List.of(cmdB));

		RecordingRenderer renderer = new RecordingRenderer();
		ContextMenuOpener opener = new ContextMenuOpener(renderer);

		opener.open(0, 0, List.of(new Targeted(c0, "obj0"), new Targeted(c1, "obj1")));
		renderer.selectHandler.accept("1:0");

		assertEquals(0, cmdA.invocations);
		assertEquals(1, cmdB.invocations);
	}

	/**
	 * The command whose effect is in force yields an entry marked as active, while the alternatives
	 * it is chosen among do not - and being the active one leaves the entry selectable, so that
	 * choosing it again still runs the command.
	 */
	public void testActiveCommandYieldsMarkedSelectableEntry() {
		AtomicReference<Object> target = new AtomicReference<>();
		CommandModel dark = FakeCommandModels.contextMenu("dark", "Dark", true, true, true);
		CommandModel light = FakeCommandModels.contextMenu("light", "Light", true, true, false);

		ContextMenuContribution themes =
			new ContextMenuContribution(target::set, List.of(dark, light));

		RecordingRenderer renderer = new RecordingRenderer();
		ContextMenuOpener opener = new ContextMenuOpener(renderer);

		opener.open(0, 0, List.of(new Targeted(themes, "anything")));

		List<MenuEntry> items = renderer.lastItems;
		assertEquals(2, items.size());
		assertTrue("The command in force must be marked.", items.get(0).active());
		assertFalse("An alternative not in force must not be marked.", items.get(1).active());
		assertFalse("The active entry stays selectable.", items.get(0).disabled());
	}

	/** Selecting the active entry runs its command again. */
	public void testActiveEntryIsStillDispatched() {
		AtomicReference<Object> target = new AtomicReference<>();
		CountingCommandModel active = new CountingCommandModel("dark", true);
		ContextMenuContribution themes = new ContextMenuContribution(target::set, List.of(active));

		RecordingRenderer renderer = new RecordingRenderer();
		ContextMenuOpener opener = new ContextMenuOpener(renderer);

		opener.open(0, 0, List.of(new Targeted(themes, "anything")));
		renderer.selectHandler.accept("0:0");

		assertEquals(1, active.invocations);
	}

	/**
	 * Selecting a command its rules refuse - whatever entry the client addresses, and however the
	 * menu displayed it - runs nothing, and the selection throws the refusal, which carries the
	 * reason the rule gave.
	 */
	public void testSelectingARefusedCommandReportsTheRefusal() {
		ResKey reason = ResKey.text("Only for open tickets.");
		CountingCommandModel refused = new CountingCommandModel("close");
		RecordingRenderer renderer = openMenuFor(refused);

		refused._state = ExecutableState.createDisabledState(reason);
		try {
			renderer.selectHandler.accept("0:0");
			fail("The refusal is reported.");
		} catch (TopLogicException ex) {
			assertEquals("A refusal is no malfunction.", ErrorSeverity.WARNING, ex.getSeverity());
			assertEquals("The user learns why.", reason, ex.getDetails());
		}

		assertEquals("A refused command must not run.", 0, refused.invocations);
		assertFalse("The menu closes nonetheless.", renderer.opened);
	}

	/** A refused command's entry is displayed disabled, and carries the state with the reason. */
	public void testTheEntryOfARefusedCommandCarriesItsState() {
		ExecutableState state = ExecutableState.createDisabledState(ResKey.text("Only for open tickets."));
		CountingCommandModel refused = new CountingCommandModel("close");
		refused._state = state;

		RecordingRenderer renderer = openMenuFor(refused);

		MenuEntry entry = renderer.lastItems.get(0);
		assertTrue(entry.disabled());
		assertSame(state, entry.state());
	}

	/**
	 * An entry carries the tooltip of its command, which for a disabled command is the reason it is
	 * disabled, so the menu can tell the user why the entry cannot be selected.
	 */
	public void testTheEntryCarriesTheTooltipOfItsCommand() {
		CountingCommandModel refused = new CountingCommandModel("delete");
		refused._state = ExecutableState.createDisabledState(ResKey.text("Not deleted here."));
		refused._tooltip = "Not deleted here.";
		CountingCommandModel plain = new CountingCommandModel("edit");

		AtomicReference<Object> target = new AtomicReference<>();
		ContextMenuContribution contribution = new ContextMenuContribution(target::set, List.of(refused, plain));
		RecordingRenderer renderer = new RecordingRenderer();
		new ContextMenuOpener(renderer).open(0, 0, List.of(new Targeted(contribution, "row")));

		assertEquals("Not deleted here.", renderer.lastItems.get(0).tooltip());
		assertNull("A command without tooltip makes an entry without one.", renderer.lastItems.get(1).tooltip());
	}

	/** An entry carries the description of its command, also on a page; one without gets none. */
	public void testTheEntryCarriesTheDescriptionOfItsCommand() {
		SimpleCommandModel described = SimpleCommandModel.create("system", "System", ctx -> {
			// Not run.
		}).setDescription("Light", "Dark");
		CommandModel plain = FakeCommandModels.contextMenu("edit", "Edit", true, true);

		List<MenuEntry> items = open(
			contribution(new MenuPage("Theme"), "Theme", described, plain));

		assertEquals("Light", items.get(1).description());
		assertEquals("Dark", items.get(1).descriptionDark());
		assertNull(items.get(2).description());
	}

	/**
	 * The failure of a selected command is the failure of the selection - it is not dropped on the
	 * way.
	 */
	public void testTheFailureOfTheSelectedCommandIsPassedOn() {
		CountingCommandModel failing = new CountingCommandModel("save");
		failing._failure = new TopLogicException(ResKey.text("Storage is full."));
		RecordingRenderer renderer = openMenuFor(failing);

		try {
			renderer.selectHandler.accept("0:0");
			fail("The command's own failure reaches the caller.");
		} catch (TopLogicException ex) {
			assertSame(failing._failure, ex);
		}

		assertEquals(1, failing.invocations);
	}

	/** An executable command runs. */
	public void testAnExecutableCommandRuns() {
		CountingCommandModel command = new CountingCommandModel("edit");
		RecordingRenderer renderer = openMenuFor(command);

		renderer.selectHandler.accept("0:0");

		assertEquals(1, command.invocations);
	}

	/**
	 * A menu opened at an element is shown there, and closing it without a selection tells the one
	 * who opened it - once.
	 */
	public void testOpenAtAnchorReportsTheClose() {
		AtomicInteger closed = new AtomicInteger();
		RecordingRenderer renderer = new RecordingRenderer();
		ContextMenuOpener opener = new ContextMenuOpener(renderer);

		boolean shown = opener.open("anchor-1", contributionsFor(new CountingCommandModel("edit")),
			closed::incrementAndGet);

		assertTrue("A menu with entries is shown.", shown);
		assertEquals("anchor-1", renderer.anchorId);
		assertEquals("Nothing is closed yet.", 0, closed.get());

		renderer.closeHandler.run();
		assertEquals(1, closed.get());

		renderer.closeHandler.run();
		assertEquals("The close is reported once.", 1, closed.get());
	}

	/** A selection closes the menu, and the one who opened it learns that, too. */
	public void testSelectionReportsTheClose() {
		AtomicInteger closed = new AtomicInteger();
		CountingCommandModel command = new CountingCommandModel("edit");
		RecordingRenderer renderer = new RecordingRenderer();
		ContextMenuOpener opener = new ContextMenuOpener(renderer);

		opener.open("anchor-1", contributionsFor(command), closed::incrementAndGet);
		renderer.selectHandler.accept("0:0");

		assertEquals(1, command.invocations);
		assertEquals(1, closed.get());
	}

	/**
	 * A menu opened elsewhere replaces the open one, whose opener learns that its menu is closed -
	 * but only once the new menu is actually shown: an opening that offers nothing leaves the open
	 * menu standing.
	 */
	public void testReplacingTheMenuReportsTheCloseOfTheOldOne() {
		AtomicInteger closedFirst = new AtomicInteger();
		AtomicInteger closedSecond = new AtomicInteger();
		RecordingRenderer renderer = new RecordingRenderer();
		ContextMenuOpener opener = new ContextMenuOpener(renderer);

		opener.open("anchor-1", contributionsFor(new CountingCommandModel("edit")), closedFirst::incrementAndGet);

		CommandModel invisible = FakeCommandModels.contextMenu("x", "X", false, true);
		boolean shown = opener.open("anchor-2", contributionsFor(invisible), closedSecond::incrementAndGet);
		assertFalse("A menu without entries is not shown.", shown);
		assertEquals("The open menu stays.", "anchor-1", renderer.anchorId);
		assertEquals(0, closedFirst.get());

		opener.open(5, 7, contributionsFor(new CountingCommandModel("copy")), closedSecond::incrementAndGet);
		assertEquals("The replaced menu is reported closed.", 1, closedFirst.get());
		assertEquals(0, closedSecond.get());

		renderer.closeHandler.run();
		assertEquals("The replaced menu's close is not reported again.", 1, closedFirst.get());
		assertEquals(1, closedSecond.get());
	}

	/**
	 * An open menu follows its commands: an entry vanishes with its command, the ID of another entry
	 * still names the same command, and the menu closes with the last entry.
	 */
	public void testOpenMenuFollowsItsCommands() {
		AtomicInteger closed = new AtomicInteger();
		CountingCommandModel first = new CountingCommandModel("first");
		CountingCommandModel second = new CountingCommandModel("second");
		RecordingRenderer renderer = new RecordingRenderer();
		new ContextMenuOpener(renderer).open("anchor-1",
			List.of(new Targeted(ContextMenuContribution.untargeted(List.of(first, second), null, null), null)),
			closed::incrementAndGet);
		String secondId = renderer.lastItems.get(1).id();

		first.fireStateChanged();
		assertEquals("Nothing changed.", 0, renderer.updates);

		first._state = ExecutableState.NOT_EXEC_HIDDEN;
		first.fireStateChanged();
		assertEquals(List.of(secondId), renderer.lastItems.stream().map(MenuEntry::id).toList());
		assertTrue(renderer.opened);

		second._state = ExecutableState.NOT_EXEC_HIDDEN;
		second.fireStateChanged();
		assertFalse("A menu without entries closes.", renderer.opened);
		assertEquals(1, closed.get());

		int updates = renderer.updates;
		first._state = ExecutableState.EXECUTABLE;
		first.fireStateChanged();
		assertEquals("A closed menu follows nothing.", updates, renderer.updates);
		assertFalse(renderer.opened);
	}

	/** Choosing an entry that has vanished is refused with a message, whether or not others are left. */
	public void testChoosingAVanishedEntryIsReported() {
		CountingCommandModel command = new CountingCommandModel("edit");
		RecordingRenderer renderer = openMenuFor(command);
		String id = renderer.lastItems.get(0).id();
		command._state = ExecutableState.NOT_EXEC_HIDDEN;

		assertRefused(renderer, id);
		assertFalse(renderer.opened);
		assertRefused(renderer, id);
		assertEquals(0, command.invocations);
	}

	private static void assertRefused(RecordingRenderer renderer, String id) {
		try {
			renderer.selectHandler.accept(id);
		} catch (TopLogicException ex) {
			assertEquals(ErrorSeverity.WARNING, ex.getSeverity());
			return;
		}
		fail("The user learns that the entry is gone.");
	}

	/** The contributions of a menu offering the given command alone. */
	private static List<Targeted> contributionsFor(CommandModel command) {
		AtomicReference<Object> target = new AtomicReference<>();
		ContextMenuContribution contribution = new ContextMenuContribution(target::set, List.of(command));
		return List.of(new Targeted(contribution, "anything"));
	}

	/** Opens a menu offering the given command alone. */
	private static RecordingRenderer openMenuFor(CommandModel command) {
		AtomicReference<Object> target = new AtomicReference<>();
		ContextMenuContribution contribution = new ContextMenuContribution(target::set, List.of(command));
		RecordingRenderer renderer = new RecordingRenderer();
		new ContextMenuOpener(renderer).open(0, 0, List.of(new Targeted(contribution, "anything")));
		return renderer;
	}

	private static ContextMenuContribution contribution(MenuPage page, String heading, CommandModel... commands) {
		return new ContextMenuContribution(new AtomicReference<>()::set, List.of(commands), heading, page);
	}

	private static List<MenuEntry> open(ContextMenuContribution... contributions) {
		RecordingRenderer renderer = new RecordingRenderer();
		List<Targeted> targeted = new ArrayList<>();
		for (ContextMenuContribution c : contributions) {
			targeted.add(new Targeted(c, "anything"));
		}
		new ContextMenuOpener(renderer).open(0, 0, targeted);
		return renderer.lastItems;
	}

	private static List<String> shape(List<MenuEntry> items) {
		List<String> result = new ArrayList<>();
		for (MenuEntry e : items) {
			String text = switch (e.type()) {
				case PAGE -> "page " + e.id() + " " + e.label() + "=" + e.value();
				case SEPARATOR -> "---";
				case HEADER -> "# " + e.label();
				case IDENTITY -> "identity " + e.label() + "=" + e.value();
				default -> e.id() + " " + e.label();
			};
			result.add(text + (e.page() == null ? "" : " @" + e.page()));
		}
		return result;
	}

	/**
	 * A page with one contribution is a row of the first level whose value is the alternative in
	 * force; its entries follow, name the page and need no heading, the page's title names them.
	 */
	public void testAPageWithOneContributionIsARowWithTheValueInForce() {
		MenuPage theme = new MenuPage("Theme");
		List<MenuEntry> items = open(
			contribution(theme, "Theme",
				FakeCommandModels.contextMenu("dark", "Dark", true, true, false),
				FakeCommandModels.contextMenu("light", "Light", true, true, true)));

		assertEquals(List.of(
			"page page:0 Theme=Light",
			"0:0 Dark @page:0",
			"0:1 Light @page:0"), shape(items));
	}

	/**
	 * A page with several contributions names each by its heading and separates them; its value is
	 * the first alternative in force, a switch is no alternative.
	 */
	public void testAPageWithSeveralContributionsKeepsHeadingsAndSeparators() {
		MenuPage look = new MenuPage("Appearance");
		CommandModel zebra = SimpleCommandModel.create("zebra", "Zebra", ctx -> {
			// Not run.
		}).setToggle(true).setActive(() -> true);
		List<MenuEntry> items = open(
			contribution(look, "Density",
				FakeCommandModels.contextMenu("normal", "Normal", true, true, true),
				FakeCommandModels.contextMenu("compact", "Compact", true, true, false)),
			contribution(look, "Tables", zebra));

		assertEquals(List.of(
			"page page:0 Appearance=Normal",
			"# Density @page:0",
			"0:0 Normal @page:0",
			"0:1 Compact @page:0",
			"--- @page:0",
			"# Tables @page:0",
			"1:0 Zebra @page:0"), shape(items));
	}

	/** A page whose entries are all switches has no value. */
	public void testAPageOfSwitchesHasNoValue() {
		MenuPage tables = new MenuPage("Tables");
		CommandModel zebra = SimpleCommandModel.create("zebra", "Zebra", ctx -> {
			// Not run.
		}).setToggle(true).setActive(() -> true);

		assertNull(open(contribution(tables, null, zebra)).get(0).value());
	}

	/**
	 * Consecutive pages form one section of the first level: a separator stands between it and the
	 * entries before it, none between the rows.
	 */
	public void testConsecutivePagesFormOneSection() {
		MenuPage language = new MenuPage("Language");
		MenuPage theme = new MenuPage("Theme");
		List<MenuEntry> items = open(
			contribution(null, null, FakeCommandModels.contextMenu("logout", "Log out", true, true)),
			contribution(language, "Language", FakeCommandModels.contextMenu("de", "Deutsch", true, true, true)),
			contribution(theme, "Theme", FakeCommandModels.contextMenu("dark", "Dark", true, true, true)),
			contribution(null, null, FakeCommandModels.contextMenu("about", "About", true, true)));

		assertEquals(List.of(
			"0:0 Log out",
			"---",
			"page page:0 Language=Deutsch",
			"1:0 Deutsch @page:0",
			"page page:1 Theme=Dark",
			"2:0 Dark @page:1",
			"---",
			"3:0 About"), shape(items));
	}

	/** A page none of whose contributions offers anything is not shown at all. */
	public void testAPageWithoutVisibleContributionIsLeftOut() {
		MenuPage language = new MenuPage("Language");
		List<MenuEntry> items = open(
			contribution(language, "Language", FakeCommandModels.contextMenu("de", "Deutsch", false, true)),
			contribution(null, null, FakeCommandModels.contextMenu("about", "About", true, true)));

		assertEquals(List.of("1:0 About"), shape(items));
	}

	/** The contributions of a page must follow each other. */
	public void testTheContributionsOfAPageMustBeConsecutive() {
		MenuPage page = new MenuPage("Page");
		try {
			open(
				contribution(page, null, FakeCommandModels.contextMenu("a", "A", true, true)),
				contribution(null, null, FakeCommandModels.contextMenu("b", "B", true, true)),
				contribution(page, null, FakeCommandModels.contextMenu("c", "C", true, true)));
			fail("A page split by another contribution is a programming error.");
		} catch (IllegalStateException ex) {
			// Expected.
		}
	}

	/**
	 * A switch leaves the menu open: nothing is hidden, the entries are shown anew with the switch
	 * in its new position, and the next selection still reaches its command.
	 */
	public void testASwitchLeavesTheMenuOpenAndShowsItsNewPosition() {
		AtomicBoolean on = new AtomicBoolean();
		AtomicInteger runs = new AtomicInteger();
		CommandModel zebra = SimpleCommandModel.create("zebra", "Zebra", ctx -> {
			runs.incrementAndGet();
			on.set(!on.get());
		}).setToggle(true).setActive(on::get);
		AtomicInteger closed = new AtomicInteger();
		RecordingRenderer renderer = new RecordingRenderer();
		ContextMenuOpener opener = new ContextMenuOpener(renderer);

		opener.open(0, 0, contributionsFor(zebra), closed::incrementAndGet);
		assertFalse(renderer.lastItems.get(0).active());

		renderer.selectHandler.accept("0:0");

		assertEquals(1, runs.get());
		assertTrue("The menu stays open.", renderer.opened);
		assertEquals("The opener is not told of a close.", 0, closed.get());
		assertEquals(1, renderer.updates);
		assertTrue("The switch shows its new position.", renderer.lastItems.get(0).active());

		renderer.selectHandler.accept("0:0");

		assertEquals("The menu is still dispatched to.", 2, runs.get());
		assertEquals(2, renderer.updates);
		assertFalse(renderer.lastItems.get(0).active());
	}

	/** The head comes first, set off from the entries by a separator; a menu without head is unchanged. */
	public void testTheHeadComesFirstAndIsSetOffFromTheEntries() {
		RecordingRenderer renderer = new RecordingRenderer();
		ContextMenuOpener opener = new ContextMenuOpener(renderer);
		List<Targeted> contributions = contributionsFor(FakeCommandModels.contextMenu("edit", "Edit", true, true));

		opener.open(0, 0, contributions, () -> MenuEntry.identity("Giulia Ferrante", "gferrante"), null);

		assertEquals(List.of("identity Giulia Ferrante=gferrante", "---", "0:0 Edit"), shape(renderer.lastItems));

		opener.open(0, 0, contributions, () -> null, null);
		assertEquals("A head that answers nothing is left out.", List.of("0:0 Edit"), shape(renderer.lastItems));

		opener.open(0, 0, contributions, null, null);
		assertEquals(List.of("0:0 Edit"), shape(renderer.lastItems));
	}

	/** A menu with no entry to offer is not shown for its head alone. */
	public void testTheHeadAloneDoesNotOpenAMenu() {
		RecordingRenderer renderer = new RecordingRenderer();

		boolean shown = new ContextMenuOpener(renderer).open(0, 0,
			contributionsFor(FakeCommandModels.contextMenu("x", "X", false, true)),
			() -> MenuEntry.identity("Giulia Ferrante", "gferrante"), null);

		assertFalse(shown);
		assertFalse(renderer.opened);
	}

	/**
	 * The head is composed again with the entries when a switch leaves the menu open, and is asked
	 * for anew each time: what its supplier answers then is shown.
	 */
	public void testTheHeadSurvivesTheNewCompositionAfterASwitch() {
		AtomicBoolean on = new AtomicBoolean();
		AtomicReference<String> name = new AtomicReference<>("Giulia");
		CommandModel zebra = SimpleCommandModel.create("zebra", "Zebra", ctx -> on.set(!on.get()))
			.setToggle(true).setActive(on::get);
		RecordingRenderer renderer = new RecordingRenderer();
		ContextMenuOpener opener = new ContextMenuOpener(renderer);
		opener.open(0, 0, contributionsFor(zebra), () -> MenuEntry.identity(name.get(), "g"), null);

		name.set("Ferrante");
		renderer.selectHandler.accept("0:0");

		assertEquals(List.of("identity Ferrante=g", "---", "0:0 Zebra"), shape(renderer.lastItems));
		assertTrue(renderer.lastItems.get(2).active());
	}

	/** The head does not move the rows of a page, whose values are filled in afterwards. */
	public void testTheHeadDoesNotDisturbThePageValues() {
		RecordingRenderer renderer = new RecordingRenderer();
		MenuPage theme = new MenuPage("Theme");
		List<Targeted> contributions = List.of(new Targeted(contribution(theme, "Theme",
			FakeCommandModels.contextMenu("dark", "Dark", true, true, false),
			FakeCommandModels.contextMenu("light", "Light", true, true, true)), "x"));

		new ContextMenuOpener(renderer).open(0, 0, contributions,
			() -> MenuEntry.identity("Giulia Ferrante", "gferrante"), null);

		assertEquals(List.of(
			"identity Giulia Ferrante=gferrante",
			"---",
			"page page:0 Theme=Light",
			"0:0 Dark @page:0",
			"0:1 Light @page:0"), shape(renderer.lastItems));
	}

	/** A theme chooser: the command chooses its alternative, which then is the one in force. */
	private static CommandModel theme(String name, AtomicReference<String> inForce, Runnable alsoDo) {
		return SimpleCommandModel.create(name, name, ctx -> {
			inForce.set(name);
			alsoDo.run();
		}).setActive(() -> name.equals(inForce.get()));
	}

	/**
	 * An alternative on a page leaves the menu open: nothing is hidden, the entries are shown anew
	 * with the choice in force, and the row of the page shows it as its value. A command of the
	 * first level closes the menu as before.
	 */
	public void testAnAlternativeOnAPageLeavesTheMenuOpenAndAFirstLevelCommandCloses() {
		AtomicReference<String> inForce = new AtomicReference<>("Dark");
		AtomicInteger closed = new AtomicInteger();
		AtomicInteger logouts = new AtomicInteger();
		RecordingRenderer renderer = new RecordingRenderer();
		ContextMenuOpener opener = new ContextMenuOpener(renderer);
		MenuPage page = new MenuPage("Theme");

		opener.open(0, 0, List.of(
			new Targeted(contribution(page, "Theme", theme("Dark", inForce, () -> {
				// Nothing else.
			}), theme("Light", inForce, () -> {
				// Nothing else.
			})), "x"),
			new Targeted(contribution(null, null, SimpleCommandModel.create("logout", "Log out",
				ctx -> logouts.incrementAndGet())), "x")), closed::incrementAndGet);
		assertEquals("page page:0 Theme=Dark", shape(renderer.lastItems).get(0));

		renderer.selectHandler.accept("0:1");

		assertTrue("The menu stays open.", renderer.opened);
		assertEquals(0, closed.get());
		assertEquals(1, renderer.updates);
		assertEquals("The row shows the choice in force.", "page page:0 Theme=Light",
			shape(renderer.lastItems).get(0));

		renderer.selectHandler.accept("1:0");

		assertEquals(1, logouts.get());
		assertFalse("A command of the first level closes the menu.", renderer.opened);
		assertEquals(1, renderer.updates);
		assertEquals(1, closed.get());
	}

	/**
	 * A command on a page that ends the menu itself - as the reload of the window after a language
	 * does - is not followed by an update: there is no menu to show the entries in.
	 */
	public void testACommandOnAPageThatClosesTheMenuIsNotFollowedByAnUpdate() {
		AtomicReference<String> inForce = new AtomicReference<>("Dark");
		RecordingRenderer renderer = new RecordingRenderer();
		ContextMenuOpener opener = new ContextMenuOpener(renderer);

		opener.open(0, 0, List.of(new Targeted(contribution(new MenuPage("Theme"), "Theme",
			theme("Dark", inForce, () -> {
				// Nothing else.
			}), theme("Light", inForce, () -> renderer.closeHandler.run())), "x")));

		renderer.selectHandler.accept("0:1");

		assertEquals(0, renderer.updates);
		assertFalse(renderer.opened);
	}

	static final class RecordingRenderer implements MenuRenderer {
		List<MenuEntry> lastItems;

		int lastX;

		int lastY;

		String anchorId;

		boolean opened;

		Consumer<String> selectHandler;

		Runnable closeHandler;

		@Override
		public void show(int x, int y, List<MenuEntry> items, Consumer<String> selectHandler,
				Runnable closeHandler) {
			this.opened = true;
			this.lastX = x;
			this.lastY = y;
			this.anchorId = null;
			this.lastItems = items;
			this.selectHandler = selectHandler;
			this.closeHandler = closeHandler;
		}

		@Override
		public void show(String anchor, List<MenuEntry> items, Consumer<String> selectHandler,
				Runnable closeHandler) {
			this.opened = true;
			this.anchorId = anchor;
			this.lastItems = items;
			this.selectHandler = selectHandler;
			this.closeHandler = closeHandler;
		}

		@Override
		public void hide() {
			this.opened = false;
		}

		@Override
		public void update(List<MenuEntry> items) {
			this.updates++;
			this.lastItems = items;
		}

		int updates;
	}

	static final class CountingCommandModel extends FakeCommandModelBase {
		int invocations;

		private final boolean _active;

		/** The state the command's rules assign, see {@link #getExecutableState()}. */
		ExecutableState _state = ExecutableState.EXECUTABLE;

		/** What the command throws when it runs, {@code null} for none. */
		TopLogicException _failure;

		/** The text explaining the command, see {@link #getTooltip()}. */
		String _tooltip;

		private final List<Runnable> _listeners = new ArrayList<>();

		@Override
		public void addStateChangeListener(Runnable listener) {
			_listeners.add(listener);
		}

		@Override
		public void removeStateChangeListener(Runnable listener) {
			_listeners.remove(listener);
		}

		void fireStateChanged() {
			List.copyOf(_listeners).forEach(Runnable::run);
		}

		CountingCommandModel(String name) {
			this(name, false);
		}

		CountingCommandModel(String name, boolean active) {
			super(name);
			_active = active;
		}

		@Override
		public boolean isActive() {
			return _active;
		}

		@Override
		public boolean isExecutable() {
			return _state.isExecutable();
		}

		@Override
		public boolean isVisible() {
			return _state.isVisible();
		}

		@Override
		public ExecutableState getExecutableState() {
			return _state;
		}

		@Override
		public String getTooltip() {
			return _tooltip;
		}

		@Override
		public void perform(ReactContext ctx) {
			invocations++;
			if (_failure != null) {
				throw _failure;
			}
		}
	}

	/**
	 * The entry of a destructive command is destructive, the entry of an ordinary one is not -
	 * within one group, so that nothing but the tone tells them apart.
	 */
	public void testADestructiveCommandMakesADestructiveEntry() {
		AtomicReference<Object> target = new AtomicReference<>();
		CommandModel edit = FakeCommandModels.contextMenu("edit", "Edit", true, true);
		CommandModel delete = FakeCommandModels.contextMenu("delete", "Delete", true, true, false, ButtonTone.DANGER);
		ContextMenuContribution contribution = new ContextMenuContribution(target::set, List.of(edit, delete));

		RecordingRenderer renderer = new RecordingRenderer();
		new ContextMenuOpener(renderer).open(0, 0, List.of(new Targeted(contribution, "row")));

		List<MenuEntry> items = renderer.lastItems;
		assertEquals(2, items.size());
		assertEquals(ButtonTone.DEFAULT, items.get(0).tone());
		assertEquals(ButtonTone.DANGER, items.get(1).tone());
	}

	/**
	 * An entry chosen for an object deleted while the menu was open tells so instead of running
	 * without an object, and the menu closes.
	 */
	public void testAnEntryForADeletedObjectIsRefused() {
		DeletableItem item = new DeletableItem("item");
		DeletableItem other = new DeletableItem("other");
		assertRefusedOnceDeleted(item, item);
		assertRefusedOnceDeleted(item = new DeletableItem("item"), ContextMenuTarget.only(item));
		assertRefusedOnceDeleted(item = new DeletableItem("item"), new ContextMenuTarget(item, Set.of(item, other)));
	}

	private void assertRefusedOnceDeleted(DeletableItem item, Object target) {
		for (boolean switching : List.of(false, true)) {
			AtomicInteger runs = new AtomicInteger();
			RecordingRenderer renderer = new RecordingRenderer();
			AtomicInteger closed = new AtomicInteger();
			new ContextMenuOpener(renderer).open(0, 0,
				List.of(new Targeted(new ContextMenuContribution(published -> {
					// Not relevant here.
				}, List.of(SimpleCommandModel.create("run", "Run", ctx -> runs.incrementAndGet())
					.setToggle(switching))), target)),
				closed::incrementAndGet);
			item.markDeleted();

			assertEquals(I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE, CommandFailures
				.failure("The object is deleted.", () -> renderer.selectHandler.accept("0:0")).getErrorKey());
			assertEquals(0, runs.get());
			assertEquals("The menu is closed.", 1, closed.get());
		}
	}

	/**
	 * A menu whose object is deleted does not follow its commands, which have lost their object then:
	 * the user would read that no object is selected, or see the menu vanish.
	 */
	public void testMenuOfADeletedObjectStaysUntilAnEntryIsChosen() {
		for (ExecutableState state : List.of(ExecutableState.NOT_EXEC_HIDDEN, ExecutableState.NO_EXEC_NO_MODEL)) {
			DeletableItem item = new DeletableItem("item");
			CountingCommandModel command = new CountingCommandModel("edit");
			RecordingRenderer renderer = new RecordingRenderer();
			new ContextMenuOpener(renderer).open(0, 0,
				List.of(new Targeted(new ContextMenuContribution(published -> {
					// Not relevant here.
				}, List.of(command)), ContextMenuTarget.only(item))));

			item.markDeleted();
			command._state = state;
			command.fireStateChanged();
			assertEquals(0, renderer.updates);
			assertTrue(renderer.opened);

			assertEquals(I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE, CommandFailures
				.failure("The object is deleted.", () -> renderer.selectHandler.accept("0:0")).getErrorKey());
			assertFalse(renderer.opened);
			assertEquals(0, command.invocations);
		}
	}

	/** An entry chosen for a selection some objects of which are deleted runs for the others. */
	public void testAnEntryRunsForTheRestOfASelection() {
		DeletableItem kept = new DeletableItem("kept");
		DeletableItem deleted = new DeletableItem("deleted");
		AtomicInteger runs = new AtomicInteger();
		RecordingRenderer renderer = new RecordingRenderer();
		new ContextMenuOpener(renderer).open(0, 0,
			List.of(new Targeted(new ContextMenuContribution(published -> {
				// Not relevant here.
			}, List.of(SimpleCommandModel.create("run", "Run", ctx -> runs.incrementAndGet()))),
				new ContextMenuTarget(kept, Set.of(kept, deleted)))));
		deleted.markDeleted();

		renderer.selectHandler.accept("0:0");

		assertEquals(1, runs.get());
	}

	/**
	 * The entry of a toggle command is a toggle whose position is the command's active state; the
	 * entry of an ordinary command is none.
	 */
	public void testAToggleCommandMakesAToggleEntry() {
		AtomicReference<Object> target = new AtomicReference<>();
		CommandModel striped = SimpleCommandModel.create("striped", "Striped", ctx -> {
			// Not run.
		}).setToggle(true).setActive(() -> true);
		CommandModel edit = FakeCommandModels.contextMenu("edit", "Edit", true, true, true);
		ContextMenuContribution contribution = new ContextMenuContribution(target::set, List.of(striped, edit));

		RecordingRenderer renderer = new RecordingRenderer();
		new ContextMenuOpener(renderer).open(0, 0, List.of(new Targeted(contribution, "row")));

		List<MenuEntry> items = renderer.lastItems;
		assertTrue(items.get(0).toggle());
		assertTrue(items.get(0).active());
		assertFalse(items.get(1).toggle());
	}
}
