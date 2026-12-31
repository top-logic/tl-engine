/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.layout.view.command.FakeCommandModelBase;
import test.com.top_logic.layout.view.form.IdentifiedObject;
import test.com.top_logic.layout.view.form.RecordingScope;
import test.com.top_logic.layout.view.navigation.FixtureViews;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.BinaryContent;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.DisplayUnit;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.accordion.ReactAccordionControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.ReactMaximizeRootControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.layout.ReactSplitPanelControl;
import com.top_logic.layout.react.control.layout.ReactSplitPanelControl.ChildConstraint;
import com.top_logic.layout.react.control.layout.ReactToolbarControl;
import com.top_logic.layout.react.control.overlay.ReactDialogManagerControl;
import com.top_logic.layout.react.control.overlay.ReactDrawerControl;
import com.top_logic.layout.react.control.overlay.ReactWindowControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.state.ButtonState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.ContainerElement;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DerivedViewChannel;
import com.top_logic.layout.view.channel.InitializedViewChannel;
import com.top_logic.layout.view.channel.ObservingChannels;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ChannelCommandModel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.CommandScope;
import com.top_logic.layout.view.command.SelectionCommands;
import com.top_logic.layout.view.element.AdaptiveDetailElement;
import com.top_logic.layout.view.element.AdaptiveDetailElement.SideConfig;
import com.top_logic.layout.view.element.AdaptiveDetailElement.SideSize;
import com.top_logic.layout.view.element.DetachedPanels;
import com.top_logic.layout.view.element.DetailDisplay;
import com.top_logic.layout.view.element.ReactAdaptiveDetailControl;
import com.top_logic.layout.view.form.StateHandler;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Tests parsing and instantiation of {@link AdaptiveDetailElement} and its detail presentation
 * configuration, and the commands of its list that work on the selected object.
 */
public class TestAdaptiveDetailElement extends BasicTestCase {

	/** The commands of the list in {@code adaptive-detail-commands.view.xml} on the selected object. */
	private static final List<String> COMMANDS_OF_LIST = List.of("delete", "on-derived", "on-initialized",
		"second-input", "upload", "of-form", "section-delete", "in-active-tab");

	private static final String OTHER = "other";

	private static final String WINDOW = "test";

	private static final String BAR_VIEW = "adaptive-detail-bar.view.xml";

	private static final String DRAWER_VIEW = "adaptive-detail-drawer.view.xml";

	/** The labels in the bar for an object of the first list in {@code adaptive-detail-bar.view.xml}. */
	private static final Set<String> BAR_OF_LIST =
		Set.of("Delete", "Delete after asking", "Depending on the object");

	private ReactWindowRegistry _registry;

	private ViewContext _context;

	private RecordingScope _scope;

	private ViewChannel _selected;

	private ViewChannel _inner;

	private ViewChannel _item;

	private ReactDialogManagerControl _dialogs;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_registry = new ReactWindowRegistry("test-session");
		_scope = new RecordingScope();
		_context = new DefaultViewContext(
			new DefaultReactContext("", WINDOW, _registry.getOrCreateQueue(WINDOW), _registry) {
				@Override
				public ModelScope getModelScope() {
					return _scope;
				}
			});
		_dialogs = new ReactDialogManagerControl(_context);
		_registry.getOrCreateQueue(WINDOW).setDialogManager(_dialogs);
		_selected = register(new DefaultViewChannel("selected"), "selected");
		_inner = register(new DefaultViewChannel("inner"), "inner");
		_item = register(new DefaultViewChannel("item"), "item");
		register(new DefaultViewChannel(OTHER), OTHER);

		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(_selected), values -> values[0]);
		DerivedViewChannel derivedTwice = new DerivedViewChannel("derivedTwice");
		derivedTwice.bind(List.of(derived), values -> values[0]);
		register(derivedTwice, "derivedTwice");

		InitializedViewChannel initialized = new InitializedViewChannel("initialized");
		initialized.bind(List.of(_selected), values -> values[0], Set.of());
		register(initialized, "initialized");
	}

	private ViewChannel register(ViewChannel channel, String name) {
		_context.registerChannel(name, channel);
		return channel;
	}

	private List<UIElement.Config> parseTestView() throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestAdaptiveDetailElement.class);

		Map<String, ConfigurationDescriptor> descriptors = Collections.singletonMap(
			"view", TypedConfiguration.getConfigurationDescriptor(ViewElement.Config.class));

		BinaryContent source =
			new ClassRelativeBinaryContent(TestAdaptiveDetailElement.class, "test-adaptive-detail.view.xml");

		ConfigurationReader reader = new ConfigurationReader(context, descriptors);
		reader.setSource(source);
		ViewElement.Config config = (ViewElement.Config) reader.read();
		context.checkErrors();

		assertTrue("Content should be a container of the tested elements",
			config.getContent() instanceof ContainerElement.Config);
		return ((ContainerElement.Config) config.getContent()).getChildren();
	}

	private AdaptiveDetailElement.Config adaptiveDetail(int index) throws Exception {
		PolymorphicConfiguration<? extends UIElement> child = parseTestView().get(index);
		assertTrue("Child " + index + " should be an AdaptiveDetailElement config",
			child instanceof AdaptiveDetailElement.Config);
		return (AdaptiveDetailElement.Config) child;
	}

	/**
	 * Tests that an {@code <adaptive-detail>} saying nothing about its detail presentation divides
	 * the width in a split.
	 */
	public void testDetailDisplayDefaults() throws Exception {
		AdaptiveDetailElement.Config config = adaptiveDetail(0);

		assertEquals("Selection channel", "selectedSplit", config.getSelection().getChannelName());
		assertEquals("Detail display defaults to a split", DetailDisplay.SPLIT, config.getDetailDisplay());
		assertEquals("Drawer size defaults to the configured default",
			AdaptiveDetailElement.Config.DEFAULT_DRAWER_SIZE, config.getDrawerSize());
		assertEquals("Default drawer size", 420, config.getDrawerSize());
	}

	/**
	 * Tests that an {@code <adaptive-detail>} asking for a drawer of an explicit width parses both
	 * values.
	 */
	public void testDetailDisplayDrawer() throws Exception {
		AdaptiveDetailElement.Config config = adaptiveDetail(1);

		assertEquals("Selection channel", "selectedDrawer", config.getSelection().getChannelName());
		assertEquals("Detail display", DetailDisplay.DRAWER, config.getDetailDisplay());
		assertEquals("Drawer size", 360, config.getDrawerSize());
	}

	/**
	 * Tests that the sides of an {@code <adaptive-detail>} saying nothing about their sizes divide
	 * the width as 32 to 68 percent with minimum widths of 240 and 320 pixels.
	 */
	public void testSideSizeDefaults() throws Exception {
		AdaptiveDetailElement.Config config = adaptiveDetail(0);

		SideConfig selector = config.getSelector();
		SideConfig detail = config.getDetail();
		assertEquals("Selector content", 1, selector.getChildren().size());
		assertEquals("Detail content", 1, detail.getChildren().size());

		assertEquals(new SideSize(32f, DisplayUnit.PERCENT, 240),
			AdaptiveDetailElement.resolveSideSize(selector, detail));
		assertEquals(new SideSize(68f, DisplayUnit.PERCENT, 320),
			AdaptiveDetailElement.resolveSideSize(detail, selector));
	}

	/**
	 * Tests that sizes given on both sides parse and are taken as given, without the remainder
	 * rule adjusting either.
	 */
	public void testSideSizesExplicit() throws Exception {
		AdaptiveDetailElement.Config config = adaptiveDetail(2);

		SideConfig selector = config.getSelector();
		SideConfig detail = config.getDetail();
		assertEquals(300f, selector.getSize(), 0f);
		assertEquals(DisplayUnit.PIXEL, selector.getUnit());
		assertEquals(200, selector.getMinSize());
		assertEquals(70f, detail.getSize(), 0f);
		assertEquals(DisplayUnit.PERCENT, detail.getUnit());
		assertEquals(400, detail.getMinSize());

		assertEquals(new SideSize(300f, DisplayUnit.PIXEL, 200),
			AdaptiveDetailElement.resolveSideSize(selector, detail));
		assertEquals(new SideSize(70f, DisplayUnit.PERCENT, 400),
			AdaptiveDetailElement.resolveSideSize(detail, selector));
	}

	/**
	 * Tests that a percent size given only on the selector leaves the detail the rest of the 100
	 * percent.
	 */
	public void testSideSizeRemainder() throws Exception {
		AdaptiveDetailElement.Config config = adaptiveDetail(3);

		SideConfig selector = config.getSelector();
		SideConfig detail = config.getDetail();
		assertEquals(new SideSize(55f, DisplayUnit.PERCENT, 240),
			AdaptiveDetailElement.resolveSideSize(selector, detail));
		assertEquals("Detail takes the remainder", new SideSize(45f, DisplayUnit.PERCENT, 320),
			AdaptiveDetailElement.resolveSideSize(detail, selector));
	}

	/**
	 * Tests that the parsed configuration instantiates into a {@link UIElement} tree.
	 */
	public void testInstantiateAdaptiveDetailElements() throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestAdaptiveDetailElement.class);
		for (PolymorphicConfiguration<? extends UIElement> child : parseTestView()) {
			UIElement element = context.getInstance(child);
			context.checkErrors();
			assertTrue("Should be an AdaptiveDetailElement", element instanceof AdaptiveDetailElement);
		}
	}

	/**
	 * Tests that the commands on the selected object are those of the list reading the selection
	 * channel - as any of their inputs, over channels computed from it, declared at the panel, a form
	 * or an accordion section -, and neither the other commands of the list nor those of the detail.
	 */
	public void testSelectionCommandsOfTheList() throws Exception {
		assertEquals(COMMANDS_OF_LIST, names(commandsView()));
	}

	/**
	 * Tests that a list inside the detail collects the commands on its own selection only.
	 */
	public void testSelectionCommandsOfNestedDetail() throws Exception {
		_selected.set("a");
		ReactAdaptiveDetailControl outer = commandsView();

		assertEquals(List.of("inner-delete"), names(find(outer, ReactAdaptiveDetailControl.class)));
		assertEquals(COMMANDS_OF_LIST, names(outer));
	}

	/**
	 * Tests that the outer one of two lists containing each other sees the commands on its selection
	 * wherever they are declared.
	 */
	public void testSelectionCommandsOfListInList() throws Exception {
		ReactAdaptiveDetailControl outer = display("adaptive-detail-in-list.view.xml");

		assertEquals(List.of("on-selected"), names(outer));
		assertEquals(List.of("on-inner"), names(find(outer, ReactAdaptiveDetailControl.class)));
	}

	/**
	 * Tests that the commands follow the list: those of a tab count while the tab is active, those of
	 * an accordion section while the section is shown.
	 */
	public void testSelectionCommandsFollowTheDisplay() throws Exception {
		ReactAdaptiveDetailControl control = commandsView();
		int[] changes = { 0 };
		control.getSelectionCommands().addListener(() -> changes[0]++);

		find(control, ReactTabBarControl.class).selectTab("inactive");
		assertFalse(names(control).contains("in-active-tab"));
		assertTrue(names(control).contains("in-inactive-tab"));
		assertTrue("The change is reported.", changes[0] > 0);

		ReactAccordionControl accordion = find(control, ReactAccordionControl.class);
		accordion.setSectionHidden("shown", true);
		assertFalse(names(control).contains("section-delete"));
		accordion.setSectionHidden("shown", false);
		assertTrue(names(control).contains("section-delete"));
	}

	/**
	 * Tests that a command added to or removed from a scope of the list is followed.
	 */
	public void testSelectionCommandsFollowTheScope() {
		SelectionCommands list = new SelectionCommands(_selected, null);
		ViewContext context = _context.withScope(SelectionCommands.class, list);
		CommandScope scope = new CommandScope(List.of());
		ReactControl host = new ReactTextControl(context, "host");
		SelectionCommands.contribute(context, scope, host);
		host.attach();

		CommandModel reading = new ReadingCommand("reading", List.of(_selected));
		CommandModel other = new ReadingCommand("other", List.of(new DefaultViewChannel("any")));
		int[] changes = { 0 };
		list.getCommands().addListener(() -> changes[0]++);

		scope.addCommand(reading);
		assertEquals(List.of(reading), list.getCommands().getAllCommands());
		scope.addCommand(other);
		assertEquals(List.of(reading), list.getCommands().getAllCommands());
		assertEquals("A command not reading the selection is no change.", 1, changes[0]);
		scope.removeCommand(reading);
		assertEquals(List.of(), list.getCommands().getAllCommands());

		host.cleanupTree();
		scope.addCommand(reading);
		assertEquals("A disposed host is no part of the list.", List.of(), list.getCommands().getAllCommands());
	}

	/**
	 * Tests that content of a dialog opened from the list is no part of the list.
	 */
	public void testDialogIsNoPartOfTheList() {
		SelectionCommands list = new SelectionCommands(_selected, null);
		ViewContext dialogContext = new DefaultViewContext(_context.withScope(SelectionCommands.class, list));
		ReactControl host = new ReactTextControl(dialogContext, "host");
		SelectionCommands.contribute(dialogContext,
			new CommandScope(List.of(new ReadingCommand("reading", List.of(_selected)))), host);
		host.attach();

		assertEquals(List.of(), list.getCommands().getAllCommands());
	}

	/**
	 * Tests that a panel of the list shown in a window of its own is no part of the list there.
	 */
	public void testDetachedPanelIsNoPartOfTheList() throws Exception {
		_context = _context.withScope(DetachedPanels.class, DetachedPanels.unlisted());
		ReactAdaptiveDetailControl control = commandsView();
		ReactPanelControl panel = find(control, ReactPanelControl.class);

		panel.executeCommand(ReactPanelControl.POP_OUT_COMMAND, Map.of());
		String window =
			_registry.windowNames().stream().filter(name -> !WINDOW.equals(name)).findFirst().orElseThrow();
		List<String> before = names(control);
		ReactControl inWindow = _registry.getWindow(window).getControlProvider()
			.createControl(new DefaultReactContext("", window, _registry.getOrCreateQueue(window), _registry), null);
		inWindow.attach();

		assertEquals(before, names(control));
	}

	/**
	 * Tests that the compact presentation offers the commands of the list with and without a
	 * selection, once each, and that they are the models the list displays.
	 */
	public void testSelectionCommandsWhileListIsHidden() throws Exception {
		ReactAdaptiveDetailControl control = commandsView();
		DisplayClassModel display = _context.getDisplayClassModel();
		try {
			display.setDisplayClass(DisplayClass.COMPACT);
			control.write(new TagWriter());
			assertEquals(COMMANDS_OF_LIST, names(control));
			List<CommandModel> models = control.getSelectionCommands().getAllCommands();

			_selected.set("a");
			control.write(new TagWriter());
			assertEquals("The hidden list keeps its commands.", models,
				control.getSelectionCommands().getAllCommands());

			_selected.set(null);
			assertEquals(models, control.getSelectionCommands().getAllCommands());
		} finally {
			display.setDisplayClass(DisplayClass.REGULAR);
		}
		control.write(new TagWriter());
		assertEquals(COMMANDS_OF_LIST, names(control));

		control.cleanupTree();
		assertEquals("Nothing is left of a disposed list.", List.of(), names(control));
	}

	/**
	 * Tests that a selection channel handing what is written to it on to another channel counts the
	 * commands reading that channel, too, but not those reading what it is merely computed from.
	 */
	public void testCommandsOnWriteTargetOfSelection() {
		ViewChannel base = new DefaultViewChannel("base");
		ViewChannel filter = new DefaultViewChannel("filter");
		DerivedViewChannel fromBase = new DerivedViewChannel("fromBase");
		fromBase.bind(List.of(base), values -> values[0]);
		CommandModel onBase = new ReadingCommand("base", List.of(base));
		CommandModel onFromBase = new ReadingCommand("fromBase", List.of(fromBase));
		CommandModel onFilter = new ReadingCommand("filter", List.of(filter));
		List<CommandModel> commands = List.of(onBase, onFromBase, onFilter);

		DerivedViewChannel writable = new DerivedViewChannel("writable");
		writable.bind(List.of(base, filter), values -> values[0], value -> value);
		assertEquals(List.of(onBase, onFromBase), commandsOn(writable, commands));

		DerivedViewChannel overWritable = new DerivedViewChannel("overWritable");
		overWritable.bind(List.of(writable), values -> values[0], value -> value);
		assertEquals(List.of(onBase, onFromBase), commandsOn(overWritable, commands));

		DerivedViewChannel readOnly = new DerivedViewChannel("readOnly");
		readOnly.bind(List.of(base, filter), values -> values[0]);
		assertEquals(List.of(), commandsOn(readOnly, commands));
	}

	/**
	 * Of the given commands of a list, those counted as working on the given selection.
	 */
	private List<CommandModel> commandsOn(ViewChannel selection, List<CommandModel> commands) {
		SelectionCommands list = new SelectionCommands(selection, null);
		ViewContext context = _context.withScope(SelectionCommands.class, list);
		ReactControl host = new ReactTextControl(context, "host");
		SelectionCommands.contribute(context, new CommandScope(commands), host);
		host.attach();
		return list.getCommands().getAllCommands();
	}

	/**
	 * Tests that the bar of the compact presentation offers the commands of the list on the selected
	 * object while one is selected, and that there is no toolbar otherwise.
	 */
	public void testBarOffersCommandsWithSelection() throws Exception {
		ReactAdaptiveDetailControl control = compact(BAR_VIEW);
		assertNull("Nothing is selected.", bar(control));

		select(control, _selected, "a");
		assertEquals(BAR_OF_LIST, buttons(control).keySet());

		select(control, _selected, null);
		assertNull(bar(control));

		select(control, _selected, "b");
		assertEquals(BAR_OF_LIST, buttons(control).keySet());

		ReactToolbarControl bar = bar(control);
		ReactButtonControl button = buttons(control).get("Delete");
		control.cleanupTree();
		assertTrue("The toolbar is disposed with the element.", bar.isDisposed() && button.isDisposed());
		assertTrue(_selected.set("c"));
	}

	/**
	 * Tests that a selection made before the element is displayed has its commands in the bar.
	 */
	public void testBarOfInitialSelection() throws Exception {
		_selected.set("a");
		assertEquals(BAR_OF_LIST, buttons(compact(BAR_VIEW)).keySet());
	}

	/**
	 * Tests that the bar offers a command once although a panel of the list references it, by the
	 * reference only where the original has no button of its own.
	 */
	public void testBarWithReferencedCommands() throws Exception {
		_selected.set("a");
		assertEquals(Set.of("Delete", "Offered"),
			buttons(compact("adaptive-detail-bar-reference.view.xml")).keySet());
	}

	/**
	 * Tests that a command in the bar that clears the selection leads back to the list.
	 */
	public void testDeletingLeadsBackToTheList() throws Exception {
		ReactAdaptiveDetailControl control = compact(BAR_VIEW);
		ReactPanelControl list = find(control, ReactPanelControl.class);
		select(control, _selected, "a");
		assertNotSame(list, find(control, ReactPanelControl.class));

		click(buttons(control).get("Delete"));
		control.write(new TagWriter());

		assertNull(_selected.get());
		assertNull(bar(control));
		assertSame("The list is displayed again.", list, find(control, ReactPanelControl.class));
	}

	/**
	 * Tests that a command asking first works from the bar: the bar stays while the question is open,
	 * and after a refusal.
	 */
	public void testConfirmationOfCommandInTheBar() throws Exception {
		ReactAdaptiveDetailControl control = compact(BAR_VIEW);
		select(control, _selected, "a");

		click(buttons(control).get("Delete after asking"));
		assertEquals("a", _selected.get());
		click(answers().get(0));
		assertNull("The question is answered.", findOrNull(_dialogs, ReactWindowControl.class));
		assertEquals("a", _selected.get());
		assertEquals(BAR_OF_LIST, buttons(control).keySet());

		click(buttons(control).get("Delete after asking"));
		click(answers().get(1));
		assertNull(_selected.get());
		assertNull(bar(control));
	}

	/**
	 * Tests that the buttons in the bar follow the shown object, although the list is hidden: a
	 * command may be hidden or disabled for an object.
	 */
	public void testBarFollowsTheShownObject() throws Exception {
		ReactAdaptiveDetailControl control = compact(BAR_VIEW);
		select(control, _selected, "a");
		ReactButtonControl button = buttons(control).get("Depending on the object");
		assertFalse(button.isHidden());
		assertEquals(Boolean.FALSE, state(button).get(ButtonState.DISABLED__PROP));

		select(control, _selected, "disabling");
		assertFalse(button.isHidden());
		assertEquals(Boolean.TRUE, state(button).get(ButtonState.DISABLED__PROP));

		select(control, _selected, "hiding");
		assertTrue(button.isHidden());

		select(control, _selected, "a");
		assertFalse(button.isHidden());
		assertEquals(Boolean.FALSE, state(button).get(ButtonState.DISABLED__PROP));
	}

	/**
	 * Tests that the bar offers the commands of the deepest level with a selection only, sent by the
	 * outermost element.
	 */
	public void testBarOfNestedLevels() throws Exception {
		ReactAdaptiveDetailControl control = compact(BAR_VIEW);
		select(control, _selected, "a");
		assertEquals(BAR_OF_LIST, buttons(control).keySet());

		select(control, _inner, "x");
		assertEquals(Set.of("Delete inner"), buttons(control).keySet());
		assertNull("Only the outermost element has a bar.", bar(find(control, ReactAdaptiveDetailControl.class)));

		select(control, _item, "y");
		assertNull("The commands of the levels above are not offered.", bar(control));

		select(control, _item, null);
		click(buttons(control).get("Delete inner"));
		control.write(new TagWriter());
		assertNull(_inner.get());
		assertEquals("a", _selected.get());
		assertEquals(BAR_OF_LIST, buttons(control).keySet());

		select(control, _inner, "x");
		select(control, _selected, null);
		assertNull(bar(control));
	}

	/**
	 * Tests that only the compact presentation has the commands in its bar, also when the width
	 * changes while an object is selected on two levels.
	 */
	public void testBarFollowsTheWidth() throws Exception {
		_selected.set("a");
		_inner.set("x");
		ReactAdaptiveDetailControl control = display(BAR_VIEW);
		control.write(new TagWriter());
		assertNull(bar(control));

		setDisplayClass(DisplayClass.COMPACT);
		control.write(new TagWriter());
		assertEquals(Set.of("Delete inner"), buttons(control).keySet());

		setDisplayClass(DisplayClass.REGULAR);
		control.write(new TagWriter());
		assertNull(bar(control));

		setDisplayClass(DisplayClass.COMPACT);
		control.write(new TagWriter());
		assertEquals(Set.of("Delete inner"), buttons(control).keySet());
		select(control, _inner, null);
		assertEquals(BAR_OF_LIST, buttons(control).keySet());
	}

	/**
	 * Tests that the head of the drawer offers the commands of the list on the selected object, and
	 * nothing while the drawer is closed.
	 */
	public void testDrawerOffersCommandsWhileOpen() throws Exception {
		ReactAdaptiveDetailControl control = drawer();
		ReactDrawerControl drawer = find(control, ReactDrawerControl.class);
		assertFalse(drawer.isOpen());
		assertNull("Nothing is selected.", bar(drawer));

		select(control, _selected, "a");
		assertTrue(drawer.isOpen());
		assertEquals(BAR_OF_LIST, buttons(drawer).keySet());
		assertNull("The wide presentation has no bar.", bar(control));

		ReactButtonControl button = buttons(drawer).get("Delete");
		select(control, _selected, null);
		assertFalse(drawer.isOpen());
		assertNull(bar(drawer));
		assertTrue("The buttons of a closed drawer are gone.", button.isDisposed());

		select(control, _selected, "b");
		ReactToolbarControl bar = bar(drawer);
		assertEquals(BAR_OF_LIST, buttons(drawer).keySet());
		control.cleanupTree();
		assertTrue("The toolbar is disposed with the element.", bar.isDisposed());
		assertTrue(_selected.set("c"));
	}

	/**
	 * Tests that an object selected before the element is displayed has its commands in the drawer.
	 */
	public void testDrawerOfInitialSelection() throws Exception {
		_selected.set("a");
		assertEquals(BAR_OF_LIST, buttons(find(drawer(), ReactDrawerControl.class)).keySet());
	}

	/**
	 * Tests that the head of the drawer follows the shown object: a command may be hidden or disabled
	 * for it.
	 */
	public void testDrawerFollowsTheShownObject() throws Exception {
		ReactAdaptiveDetailControl control = drawer();
		select(control, _selected, "a");
		ReactButtonControl button =
			buttons(find(control, ReactDrawerControl.class)).get("Depending on the object");
		assertFalse(button.isHidden());

		select(control, _selected, "disabling");
		assertEquals(Boolean.TRUE, state(button).get(ButtonState.DISABLED__PROP));
		select(control, _selected, "hiding");
		assertTrue(button.isHidden());
	}

	/**
	 * Tests that a command in the head of the drawer that clears the selection closes the drawer, also
	 * when it asks first.
	 */
	public void testDeletingClosesTheDrawer() throws Exception {
		ReactAdaptiveDetailControl control = drawer();
		ReactDrawerControl drawer = find(control, ReactDrawerControl.class);
		select(control, _selected, "a");
		click(buttons(drawer).get("Delete"));
		assertNull(_selected.get());
		assertFalse(drawer.isOpen());

		select(control, _selected, "b");
		click(buttons(drawer).get("Delete after asking"));
		click(answers().get(0));
		assertTrue(drawer.isOpen());
		assertEquals(BAR_OF_LIST, buttons(drawer).keySet());

		click(buttons(drawer).get("Delete after asking"));
		click(answers().get(1));
		assertFalse(drawer.isOpen());
		assertNull(bar(drawer));
	}

	/**
	 * Tests that a drawer with unsaved changes stays open with its commands until the question about
	 * them is answered, whether it is to be closed or its object deleted.
	 */
	public void testDrawerWithUnsavedChanges() throws Exception {
		ReactAdaptiveDetailControl control = drawer();
		ReactDrawerControl drawer = find(control, ReactDrawerControl.class);
		UnsavedChanges changes = new UnsavedChanges();
		_selected.addVetoListener(
			(sender, oldValue, newValue) -> changes.isDirty() ? List.of(changes) : List.of());

		List<Runnable> waysOut = List.of(
			() -> drawer.executeCommand(ReactDrawerControl.CMD_CLOSE, Map.of()),
			() -> click(deleteButton(drawer)));
		for (Runnable wayOut : waysOut) {
			select(control, _selected, "a");
			changes._dirty = true;

			wayOut.run();
			click(answers().get(0));
			assertTrue("The changes are kept.", drawer.isOpen());
			assertEquals(BAR_OF_LIST, buttons(drawer).keySet());

			wayOut.run();
			click(answers().get(1));
			assertFalse("The changes are discarded.", drawer.isOpen());
			assertNull(bar(drawer));
		}
	}

	/**
	 * Tests that the way back to the list names the unsaved changes that dropping the selection asks
	 * about, where it drops the selection.
	 */
	public void testUnsavedChangesInTheWayOfTheList() throws Exception {
		_selected.set("a");
		ReactAdaptiveDetailControl control = drawer();
		UnsavedChanges changes = new UnsavedChanges();
		changes._dirty = true;
		_selected.addVetoListener(
			(sender, oldValue, newValue) -> changes.isDirty() ? List.of(changes) : List.of());

		assertEquals("The list is displayed beside the detail.", List.of(),
			control.dirtyHandlers(AdaptiveDetailElement.Config.SELECTOR));

		setDisplayClass(DisplayClass.COMPACT);
		assertEquals(List.of(changes), control.dirtyHandlers(AdaptiveDetailElement.Config.SELECTOR));
		assertEquals(List.of(), control.dirtyHandlers(AdaptiveDetailElement.Config.DETAIL));
		assertEquals("a", _selected.get());
	}

	private static ReactButtonControl deleteButton(ReactDrawerControl drawer) {
		try {
			return buttons(drawer).get("Delete");
		} catch (Exception ex) {
			throw new AssertionError(ex);
		}
	}

	/**
	 * Tests that each of two drawers inside each other offers the commands of the list it lies over,
	 * and that a drawer over a list without commands has no toolbar.
	 */
	public void testDrawerInDrawer() throws Exception {
		ReactAdaptiveDetailControl control = drawer();
		ReactDrawerControl outer = find(control, ReactDrawerControl.class);
		ReactDrawerControl inner = find(outer, ReactDrawerControl.class);
		ReactDrawerControl innermost = find(inner, ReactDrawerControl.class);
		select(control, _selected, "a");
		assertNull(bar(inner));

		select(control, _inner, "x");
		assertEquals(BAR_OF_LIST, buttons(outer).keySet());
		assertEquals(Set.of("Delete inner"), buttons(inner).keySet());

		select(control, _item, "y");
		assertTrue(innermost.isOpen());
		assertNull("The list has no commands.", bar(innermost));
		assertEquals(Set.of("Delete inner"), buttons(inner).keySet());

		click(buttons(inner).get("Delete inner"));
		assertFalse(inner.isOpen());
		assertTrue(outer.isOpen());
		assertEquals(BAR_OF_LIST, buttons(outer).keySet());
	}

	/**
	 * Tests that the commands change between the head of the drawer and the bar with the width.
	 */
	public void testDrawerFollowsTheWidth() throws Exception {
		_selected.set("a");
		ReactAdaptiveDetailControl control = drawer();
		ReactToolbarControl inDrawer = bar(find(control, ReactDrawerControl.class));
		assertNull(bar(control));

		setDisplayClass(DisplayClass.COMPACT);
		control.write(new TagWriter());
		assertTrue(inDrawer.isDisposed());
		assertNull(findOrNull(control, ReactDrawerControl.class));
		assertEquals(BAR_OF_LIST, buttons(control).keySet());

		setDisplayClass(DisplayClass.REGULAR);
		control.write(new TagWriter());
		assertNull(bar(control));
		assertEquals(BAR_OF_LIST, buttons(find(control, ReactDrawerControl.class)).keySet());
	}

	/**
	 * Tests that the title of an open drawer is the present name of the object shown, also after it was
	 * renamed while the drawer was open or while the page was covered.
	 */
	public void testDrawerTitleFollowsTheObject() throws Exception {
		NamedObject object = new NamedObject("Old name");
		ReactAdaptiveDetailControl control = drawer();
		ReactDrawerControl drawer = find(control, ReactDrawerControl.class);
		select(control, _selected, object);
		assertEquals("Old name", state(drawer).get("title"));

		object.rename("New name");
		_scope.reportUpdate(object);
		assertEquals("New name", state(drawer).get("title"));

		control.detach();
		assertEquals("Nothing is observed while the page is covered.", List.of(), _scope.listeners(object));
		object.rename("Latest name");
		control.attach();
		assertEquals("Latest name", state(drawer).get("title"));

		select(control, _selected, null);
		assertEquals(List.of(), _scope.listeners(object));
	}

	/**
	 * Tests that the link back is named by the present name of the object of the level before.
	 */
	public void testLinkBackFollowsTheObject() throws Exception {
		NamedObject object = new NamedObject("Old name");
		ReactAdaptiveDetailControl control = compact(BAR_VIEW);
		select(control, _selected, object);
		select(control, _inner, "x");
		assertEquals("Old name", levelName(control, 1));

		object.rename("New name");
		_scope.reportUpdate(object);
		assertEquals("New name", levelName(control, 1));
	}

	/**
	 * Tests that the client is told when the bar belongs to another object: neither when the same
	 * object changes nor when another level is shown.
	 */
	public void testSubjectOfTheBar() throws Exception {
		NamedObject object = new NamedObject("Old name");
		ReactAdaptiveDetailControl control = compact(BAR_VIEW);
		select(control, _selected, object);
		assertNull(subject(control));

		object.rename("New name");
		_scope.reportUpdate(object);
		assertNull(subject(control));

		select(control, _selected, "b");
		Object second = subject(control);
		assertNotNull(second);

		select(control, _inner, "x");
		assertEquals(second, subject(control));
		assertNull("Only the outermost element has a bar.",
			subject(find(control, ReactAdaptiveDetailControl.class)));
		select(control, _inner, "y");
		Object inner = subject(control);
		assertFalse(second.equals(inner));
		select(control, _inner, null);
		assertEquals(inner, subject(control));

		select(control, _selected, null);
		assertEquals(inner, subject(control));
	}

	/**
	 * Tests that the client is told when the head of the drawer belongs to another object, but not
	 * for a selection inside the drawer.
	 */
	public void testSubjectOfTheDrawer() throws Exception {
		ReactAdaptiveDetailControl control = drawer();
		select(control, _selected, "a");
		assertNull(subject(control));
		select(control, _inner, "x");
		select(control, _inner, "y");
		assertNull(subject(control));

		select(control, _selected, "b");
		assertNotNull(subject(control));
	}

	private static Object subject(ReactControl control) throws Exception {
		return state(control).get(ReactAdaptiveDetailControl.SUBJECT);
	}

	private static Object levelName(ReactControl control, int level) throws Exception {
		return ((Map<?, ?>) ((List<?>) state(control).get("breadcrumb")).get(level)).get("label");
	}

	/**
	 * Tests that a page covered by another one builds nothing for an object deleted meanwhile when the
	 * width changes: the other presentation is built when the page is displayed again, without the
	 * object.
	 */
	public void testWidthChangesWhileCoveredAndObjectIsDeleted() throws Exception {
		NamedObject object = new NamedObject("Deleted");
		ReactAdaptiveDetailControl control = compact(BAR_VIEW);
		((DefaultViewChannel) _selected).attach(_scope);
		select(control, _selected, object);
		ReactControl detail = control.visibleChildren().get(0);

		control.detach();
		control.attach();
		assertSame("Shown again without a change of the width, the detail stays.", detail,
			control.visibleChildren().get(0));
		assertNotNull(bar(control));

		control.detach();
		((DefaultViewChannel) _selected).detach();
		object.delete();
		setDisplayClass(DisplayClass.REGULAR);
		assertSame("Nothing is built while the page is covered.", detail, control.visibleChildren().get(0));

		((DefaultViewChannel) _selected).attach(_scope);
		control.attach();
		assertNull(_selected.get());
		assertSame("The detail is taken along.", detail,
			((ReactControl) find(control, ReactSplitPanelControl.class)).visibleChildren().get(1));
		assertTrue(detail.isAttached());
	}

	/**
	 * Tests that the list and the detail are the same in every presentation, over several changes of
	 * the width, and that only the detail is disposed when the narrow display has nothing to show in it.
	 */
	public void testListAndDetailAreTakenAlong() throws Exception {
		for (boolean inDrawer : new boolean[] { false, true }) {
			setDisplayClass(DisplayClass.REGULAR);
			_selected.set("a");
			ReactAdaptiveDetailControl control = inDrawer ? drawer() : display(BAR_VIEW);
			ReactPanelControl list = panel(control, "List");
			ReactAdaptiveDetailControl detail = find(control, ReactAdaptiveDetailControl.class);
			int[] detached = { 0 };
			list.addDetachListener(() -> detached[0]++);
			detail.addDetachListener(() -> detached[0]++);

			for (int n = 0; n < 3; n++) {
				setDisplayClass(DisplayClass.COMPACT);
				assertSame(detail, control.visibleChildren().stream()
					.filter(ReactAdaptiveDetailControl.class::isInstance).findFirst().orElseThrow());
				assertFalse("Hidden behind the detail.", control.visibleChildren().contains(list));
				assertTrue(control.displayedChildren().contains(list));
				assertEquals(BAR_OF_LIST, buttons(control).keySet());

				setDisplayClass(DisplayClass.REGULAR);
				assertSame(list, panel(control, "List"));
				assertSame(detail, find(control, ReactAdaptiveDetailControl.class));
				assertNull(bar(control));
			}
			assertEquals("They stay displayed on their way.", 0, detached[0]);
			assertTrue(list.isAttached() && detail.isAttached());
			assertEquals("Each command of the list is known once.",
				Set.copyOf(names(control)).size(), names(control).size());

			_selected.set(null);
			setDisplayClass(DisplayClass.COMPACT);
			assertSame(list, control.visibleChildren().get(0));
			assertTrue(detail.isDisposed());
			control.cleanupTree();
			assertTrue(list.isDisposed());
		}
	}

	/**
	 * Tests that the inner list of a nested element is taken along with its commands, when the width
	 * changes while an object is selected on both levels.
	 */
	public void testNestedDetailIsTakenAlong() throws Exception {
		for (boolean inDrawer : new boolean[] { false, true }) {
			setDisplayClass(DisplayClass.REGULAR);
			_selected.set("a");
			_inner.set("x");
			ReactAdaptiveDetailControl control = inDrawer ? drawer() : display(BAR_VIEW);
			ReactPanelControl innerList = panel(control, "Inner list");
			ReactPanelControl innerDetail = panel(control, "List without commands");

			setDisplayClass(DisplayClass.COMPACT);
			assertEquals(Set.of("Delete inner"), buttons(control).keySet());
			assertSame(innerDetail, panel(control, "List without commands"));
			setDisplayClass(DisplayClass.REGULAR);
			assertSame(innerList, panel(control, "Inner list"));
			assertSame(innerDetail, panel(control, "List without commands"));

			setDisplayClass(DisplayClass.COMPACT);
			click(buttons(control).get("Delete inner"));
			assertNull(_inner.get());
			assertSame(innerList, panel(control, "Inner list"));
			assertEquals(BAR_OF_LIST, buttons(control).keySet());
			control.cleanupTree();
			assertTrue(innerList.isDisposed());
		}
	}

	/**
	 * Tests that a panel minimized in the split is open on the narrow display, and minimized again when
	 * the display is wide.
	 */
	public void testMinimizedPanelOpensOnNarrowDisplay() throws Exception {
		_selected.set(null);
		ReactAdaptiveDetailControl control = display(BAR_VIEW);
		ReactPanelControl list = panel(control, "List");
		list.executeCommand(ReactPanelControl.TOGGLE_MINIMIZE_COMMAND, Map.of());
		assertEquals(ReactPanelControl.ExpansionState.MINIMIZED.name(), expansion(list));

		setDisplayClass(DisplayClass.COMPACT);
		assertEquals(ReactPanelControl.ExpansionState.NORMALIZED.name(), expansion(list));
		setDisplayClass(DisplayClass.REGULAR);
		assertSame(list, panel(control, "List"));
		assertEquals(ReactPanelControl.ExpansionState.MINIMIZED.name(), expansion(list));

		// Leaves no collapsed pane to the other tests.
		list.executeCommand(ReactPanelControl.TOGGLE_MINIMIZE_COMMAND, Map.of());
	}

	/**
	 * Tests that the list and the detail offer to minimize them only in the split, although their panels
	 * are declared as minimizable, and that a panel minimized there is open on a narrow display.
	 */
	public void testMinimizeOnlyBesideOther() throws Exception {
		_selected.set("a");
		ReactAdaptiveDetailControl control = display("adaptive-detail-minimizable.view.xml");
		ReactPanelControl list = panel(control, "List");
		ReactPanelControl detail = panel(control, "Detail");
		assertTrue(offersMinimize(list));
		assertTrue(offersMinimize(detail));
		toggleMinimize(detail);
		assertEquals(ReactPanelControl.ExpansionState.MINIMIZED.name(), expansion(detail));

		setDisplayClass(DisplayClass.COMPACT);
		assertSame(detail, panel(control, "Detail"));
		assertEquals(ReactPanelControl.ExpansionState.NORMALIZED.name(), expansion(detail));
		assertNotMinimizable(detail);
		assertNotMinimizable(list);

		_selected.set("other");
		assertNotMinimizable(panel(control, "Other detail"));
		_selected.set("wrapped");
		assertNotMinimizable(panel(control, "Wrapped"));
		_selected.set("several");
		assertTrue("Not alone in the inset.", offersMinimize(panel(control, "One of several")));
		_selected.set(null);
		assertNotMinimizable(panel(control, "List"));
		_selected.set("a");
		assertNotMinimizable(panel(control, "Detail"));

		setDisplayClass(DisplayClass.REGULAR);
		assertTrue(offersMinimize(list));
		detail = panel(control, "Detail");
		assertTrue(offersMinimize(detail));
		assertEquals("The split remembers its collapsed pane.",
			ReactPanelControl.ExpansionState.MINIMIZED.name(), expansion(detail));
		// Leaves no collapsed pane to the other tests.
		toggleMinimize(detail);
		toggleMinimize(list);
		assertEquals(ReactPanelControl.ExpansionState.MINIMIZED.name(), expansion(list));
		toggleMinimize(list);
		control.cleanupTree();
	}

	/**
	 * Tests that neither the list below a drawer nor the detail in it offers to minimize it.
	 */
	public void testNoMinimizeWithDrawer() throws Exception {
		_selected.set("a");
		ReactAdaptiveDetailControl control = display("adaptive-detail-minimizable-drawer.view.xml");
		assertNotMinimizable(panel(control, "List"));
		assertNotMinimizable(panel(control, "Detail"));

		_selected.set("other");
		assertNotMinimizable(panel(control, "Other detail"));
		control.cleanupTree();
	}

	/**
	 * Tests that the panels of a split panel in the detail can be minimized on a narrow display, up to
	 * the last open one.
	 */
	public void testMinimizeInSplitOnNarrowDisplay() throws Exception {
		_selected.set("split");
		setDisplayClass(DisplayClass.COMPACT);
		ReactAdaptiveDetailControl control = display("adaptive-detail-minimizable.view.xml");
		ReactPanelControl upper = panel(control, "Upper");
		ReactPanelControl lower = panel(control, "Lower");
		assertTrue(offersMinimize(upper));
		assertTrue(offersMinimize(lower));

		toggleMinimize(upper);
		assertEquals(ReactPanelControl.ExpansionState.MINIMIZED.name(), expansion(upper));
		toggleMinimize(lower);
		assertEquals(ReactPanelControl.ExpansionState.NORMALIZED.name(), expansion(lower));

		toggleMinimize(upper);
		control.cleanupTree();
	}

	private static void assertNotMinimizable(ReactPanelControl panel) throws Exception {
		assertFalse(offersMinimize(panel));
		toggleMinimize(panel);
		assertEquals(ReactPanelControl.ExpansionState.NORMALIZED.name(), expansion(panel));
	}

	private static boolean offersMinimize(ReactPanelControl panel) throws Exception {
		return Boolean.TRUE.equals(state(panel).get("showMinimize"));
	}

	private static void toggleMinimize(ReactPanelControl panel) {
		panel.executeCommand(ReactPanelControl.TOGGLE_MINIMIZE_COMMAND, Map.of());
	}

	/**
	 * Tests that a maximized panel in the list or in the detail has its normal size again when the
	 * width changes, in both presentations of a wide display.
	 */
	public void testMaximizedPanelIsRestored() throws Exception {
		ReactMaximizeRootControl root = new ReactMaximizeRootControl(_context);
		_context = _context.withScope(ReactMaximizeRootControl.class, root);
		for (boolean inDrawer : new boolean[] { false, true }) {
			for (String title : List.of("List", "Inner list")) {
				setDisplayClass(DisplayClass.REGULAR);
				_selected.set("a");
				ReactAdaptiveDetailControl control = inDrawer ? drawer() : display(BAR_VIEW);
				ReactPanelControl panel = panel(control, title);
				panel.executeCommand(ReactPanelControl.TOGGLE_MAXIMIZE_COMMAND, Map.of());
				assertSame(panel, root.getMaximizedPanel());

				setDisplayClass(DisplayClass.COMPACT);
				assertNull(root.getMaximizedPanel());
				assertEquals(ReactPanelControl.ExpansionState.NORMALIZED.name(), expansion(panel));
				setDisplayClass(DisplayClass.REGULAR);
				assertEquals(ReactPanelControl.ExpansionState.NORMALIZED.name(), expansion(panel));
				control.cleanupTree();
			}
		}
	}

	private static Object expansion(ReactPanelControl panel) throws Exception {
		return state(panel).get("expansionState");
	}

	/** The displayed panel with the given title. */
	private static ReactPanelControl panel(ReactControl root, String title) throws Exception {
		ReactPanelControl result = panelOrNull(root, title);
		assertNotNull("No panel " + title, result);
		return result;
	}

	private static ReactPanelControl panelOrNull(ReactControl root, String title) throws Exception {
		for (ReactControl child : root.visibleChildren()) {
			if (child instanceof ReactPanelControl panel
				&& title.equals(((String) state(panel).get("title")).replaceAll("^\\[|\\]$", ""))) {
				return panel;
			}
			ReactPanelControl result = panelOrNull(child, title);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	/**
	 * Tests that no presentation is built with an object deleted while the page was covered, in a view
	 * whose content is the element itself: its control learns that it is displayed before the channels
	 * of the view do.
	 */
	public void testNothingIsBuiltWithDeletedObject() throws Exception {
		for (DetailDisplay display : DetailDisplay.values()) {
			for (DisplayClass before : DisplayClass.values()) {
				for (DisplayClass after : DisplayClass.values()) {
					checkNothingIsBuiltWithDeletedObject(display, before, after);
				}
			}
		}
	}

	private void checkNothingIsBuiltWithDeletedObject(DetailDisplay display, DisplayClass before,
			DisplayClass after) throws Exception {
		String message = display + ", " + before + " to " + after;
		setDisplayClass(before);
		DefaultViewChannel selection = new DefaultViewChannel("selection");
		DerivedViewChannel derived = new DerivedViewChannel("derivedSelection");
		derived.bind(List.of(selection), values -> values[0]);
		List<Object> built = new ArrayList<>();
		UIElement list = context -> new ReactTextControl(context, "List");
		UIElement detail = context -> {
			built.add(selection.get());
			built.add(derived.get());
			return new ReactTextControl(context, "Detail");
		};
		ChildConstraint half = ChildConstraint.percent(50);
		ReactAdaptiveDetailControl control = new ReactAdaptiveDetailControl(_context,
			(AdaptiveDetailElement) content(BAR_VIEW), List.of(list), List.of(detail), selection, List.of(), false,
			null, null, display, 400, half, half);
		ObservingChannels.observeWhileDisplayed(control, List.of(selection, derived), _context);
		control.attach();
		NamedObject object = new NamedObject("Deleted");
		selection.set(object);
		control.write(new TagWriter());

		control.detach();
		object.delete();
		built.clear();
		setDisplayClass(after);
		control.attach();
		control.write(new TagWriter());

		assertFalse(message, built.contains(object));
		assertNull(message, selection.get());
		assertNull(message, derived.get());
		control.detach();
		control.cleanupTree();
	}

	/**
	 * Tests that a page that is not displayed keeps its presentation when the width changes and has its
	 * former value again when the page is displayed.
	 */
	public void testCoveredKeepsPresentationForFormerWidth() throws Exception {
		for (DetailDisplay display : DetailDisplay.values()) {
			Coverable page = new Coverable(display, DisplayClass.REGULAR);
			page._selection.set("a");
			Class<? extends ReactControl> type =
				display == DetailDisplay.DRAWER ? ReactDrawerControl.class : ReactSplitPanelControl.class;
			ReactControl presentation = find(page._control, type);

			page._control.detach();
			setDisplayClass(DisplayClass.COMPACT);
			setDisplayClass(DisplayClass.REGULAR);
			page._control.attach();

			assertSame(presentation, find(page._control, type));
			assertFalse(presentation.isDisposed());
			assertEquals(1, page._built.size());
			page._control.cleanupTree();
		}
	}

	/**
	 * Tests that a page built but not displayed yet takes its presentation for a changed width when it
	 * is displayed for the first time.
	 */
	public void testWidthChangesBeforeFirstDisplay() throws Exception {
		Coverable page = new Coverable(DetailDisplay.SPLIT, DisplayClass.REGULAR, false);
		setDisplayClass(DisplayClass.COMPACT);
		assertNotNull(find(page._control, ReactSplitPanelControl.class));

		page._control.attach();
		assertNull(findOrNull(page._control, ReactSplitPanelControl.class));
		assertSame(page._list, page._control.visibleChildren().get(0));
		page._control.cleanupTree();
	}

	/**
	 * Tests that an object selected in a narrow window while the page is not displayed gets its detail
	 * when the page is displayed again: once, and with the current value of a channel observing the
	 * model.
	 */
	public void testSelectionWhileCovered() throws Exception {
		Coverable page = new Coverable(DetailDisplay.SPLIT, DisplayClass.COMPACT);
		page._control.detach();
		page._stored = "new";
		page._selection.set("a");
		assertEquals("Nothing is built while the page is covered.", List.of(), page._built);

		page._control.attach();
		assertEquals(List.of("new"), page._built);
		assertFalse(page._control.visibleChildren().contains(page._list));
		page._control.cleanupTree();
	}

	/**
	 * Tests that a selection dropped in a narrow window while the page is not displayed shows the list
	 * when the page is displayed again.
	 */
	public void testSelectionDroppedWhileCovered() throws Exception {
		Coverable page = new Coverable(DetailDisplay.SPLIT, DisplayClass.COMPACT);
		page._selection.set("a");
		ReactControl detail = page._control.visibleChildren().get(0);

		page._control.detach();
		page._selection.set(null);
		page._control.attach();

		assertSame(page._list, page._control.visibleChildren().get(0));
		assertTrue(detail.isDisposed());
		page._control.cleanupTree();
	}

	/**
	 * Tests that a detail disposed while its page is being displayed again - the list drops the
	 * selection on being attached - does not come back.
	 */
	public void testSelectionDroppedWhileDisplayedAgain() throws Exception {
		Coverable page = new Coverable(DetailDisplay.SPLIT, DisplayClass.COMPACT);
		page._selection.set("a");
		ReactControl detail = page._control.visibleChildren().get(0);

		page._control.detach();
		// Runs only now, since a list that is displayed already tells a listener at once.
		page._list.addAttachListener(() -> page._selection.set(null));
		page._control.attach();

		assertSame(page._list, page._control.visibleChildren().get(0));
		assertTrue(detail.isDisposed());
		assertFalse("A disposed detail is not displayed again.", detail.isAttached());
		assertTrue(page._list.isAttached());
		page._control.cleanupTree();
	}

	/**
	 * Tests that the detail of an object that a channel selects at the moment the page is displayed is
	 * built after all channels of the view have their current value.
	 */
	public void testSelectionByObservingChannel() throws Exception {
		Object[] selected = { null };
		DerivedViewChannel selection = new DerivedViewChannel("selection");
		selection.bind(List.of(), values -> selected[0]);
		Coverable page = new Coverable(DetailDisplay.SPLIT, DisplayClass.COMPACT, selection);
		page._control.attach();

		page._control.detach();
		selected[0] = "a";
		page._stored = "new";
		page._control.attach();

		assertEquals(List.of("new"), page._built);
		page._control.cleanupTree();
	}

	/**
	 * Tests that an open drawer follows a selection changed while the page is not displayed.
	 */
	public void testDrawerFollowsSelectionWhileCovered() throws Exception {
		Coverable page = new Coverable(DetailDisplay.DRAWER, DisplayClass.REGULAR);
		page._selection.set("a");
		ReactDrawerControl drawer = find(page._control, ReactDrawerControl.class);
		assertTrue(drawer.isOpen());

		page._control.detach();
		page._selection.set(null);
		page._control.attach();
		assertSame(drawer, find(page._control, ReactDrawerControl.class));
		assertFalse(drawer.isOpen());

		page._control.detach();
		page._selection.set("b");
		page._control.attach();
		assertTrue(drawer.isOpen());
		page._control.cleanupTree();
	}

	/**
	 * A view whose content is an element with a list and a detail reading a channel that observes the
	 * model.
	 */
	private final class Coverable {

		/** What the observing channel computes its value from. */
		Object _stored = "old";

		final ViewChannel _selection;

		/** The value of the observing channel at each build of the detail. */
		final List<Object> _built = new ArrayList<>();

		ReactControl _list;

		final ReactAdaptiveDetailControl _control;

		/** A displayed page. */
		Coverable(DetailDisplay display, DisplayClass displayClass) throws Exception {
			this(display, displayClass, true);
		}

		Coverable(DetailDisplay display, DisplayClass displayClass, boolean displayed) throws Exception {
			this(display, displayClass, new DefaultViewChannel("selection"));
			if (displayed) {
				_control.attach();
			}
		}

		/** A page that is not displayed yet. */
		Coverable(DetailDisplay display, DisplayClass displayClass, ViewChannel selection) throws Exception {
			setDisplayClass(displayClass);
			_selection = selection;
			DerivedViewChannel rows = new DerivedViewChannel("rows");
			rows.bind(List.of(), values -> _stored);
			UIElement list = context -> _list = new ReactTextControl(context, "List");
			UIElement detail = context -> {
				_built.add(rows.get());
				return new ReactTextControl(context, "Detail");
			};
			ChildConstraint half = ChildConstraint.percent(50);
			_control = new ReactAdaptiveDetailControl(_context, (AdaptiveDetailElement) content(BAR_VIEW),
				List.of(list), List.of(detail), selection, List.of(), false, null, null, display, 400, half, half);
			ObservingChannels.observeWhileDisplayed(_control, List.of(selection, rows), _context);
		}
	}

	/**
	 * Tests that an empty set of selected objects shows the list, as no selection does.
	 */
	public void testEmptySetIsNoSelection() throws Exception {
		ReactAdaptiveDetailControl control = compact(BAR_VIEW);
		select(control, _selected, Set.of("a"));
		assertNotNull(bar(control));

		select(control, _selected, Set.of());
		assertNull(bar(control));
		assertNull(state(control).get("parked"));
	}

	/** A stored object with a name that changes. */
	private static final class NamedObject extends IdentifiedObject {

		private String _name;

		NamedObject(String name) {
			super(null);
			_name = name;
		}

		void rename(String name) {
			_name = name;
		}

		@Override
		public String toString() {
			return _name;
		}

	}

	/** Unsaved changes of a form. */
	private static final class UnsavedChanges implements StateHandler {

		boolean _dirty;

		@Override
		public boolean isDirty() {
			return _dirty;
		}

		@Override
		public boolean hasErrors() {
			return false;
		}

		@Override
		public void executeSave() {
			_dirty = false;
		}

		@Override
		public void executeDiscard() {
			_dirty = false;
		}

		@Override
		public String getDescription() {
			return "dirty";
		}
	}

	/**
	 * Tests that channels computed from each other in a cycle are searched only once.
	 */
	public void testComputedFromInCycle() {
		DerivedViewChannel a = new DerivedViewChannel("a");
		DerivedViewChannel b = new DerivedViewChannel("b");
		a.bind(List.of(b), values -> null);
		b.bind(List.of(a, _selected), values -> null);

		assertTrue(ChannelInputs.isComputedFrom(a, _selected));
		assertFalse(ChannelInputs.isComputedFrom(a, _context.resolveChannel(new ChannelRef(OTHER))));
		assertFalse(ChannelInputs.isComputedFrom(_selected, a));

		a.bind(List.of(b), values -> null, value -> value);
		b.bind(List.of(a), values -> null, value -> value);
		assertEquals(Set.of(a, b), new HashSet<>(ChannelInputs.writeTargets(a)));
	}

	/**
	 * {@link ChannelCommandModel} reading given channels.
	 */
	private static final class ReadingCommand extends FakeCommandModelBase implements ChannelCommandModel {

		private final List<ViewChannel> _inputs;

		ReadingCommand(String name, List<ViewChannel> inputs) {
			super(name);
			_inputs = inputs;
		}

		@Override
		public List<ViewChannel> getInputChannels() {
			return _inputs;
		}
	}

	@Override
	protected void tearDown() throws Exception {
		setDisplayClass(DisplayClass.REGULAR);
		super.tearDown();
	}

	private void setDisplayClass(DisplayClass displayClass) {
		_context.getDisplayClassModel().setDisplayClass(displayClass);
	}

	/** The rendered control of the given view on a narrow screen. */
	private ReactAdaptiveDetailControl compact(String viewRef) throws Exception {
		setDisplayClass(DisplayClass.COMPACT);
		ReactAdaptiveDetailControl result = display(viewRef);
		result.write(new TagWriter());
		return result;
	}

	/** The rendered control of {@link #DRAWER_VIEW} on a wide screen. */
	private ReactAdaptiveDetailControl drawer() throws Exception {
		ReactAdaptiveDetailControl result = display(DRAWER_VIEW);
		result.write(new TagWriter());
		return result;
	}

	/** Changes the selection and renders the control anew. */
	private static void select(ReactAdaptiveDetailControl control, ViewChannel channel, Object value)
			throws Exception {
		channel.set(value);
		control.write(new TagWriter());
	}

	/** The toolbar in the bar or drawer head given, {@code null} if it sends none. */
	private static ReactToolbarControl bar(ReactControl control) throws Exception {
		Object sent = state(control).get(ReactAdaptiveDetailControl.TOOLBAR);
		for (ReactControl child : control.visibleChildren()) {
			if (child instanceof ReactToolbarControl toolbar) {
				assertNotNull(sent);
				assertTrue(toolbar.isAttached());
				return toolbar;
			}
		}
		assertNull(sent);
		return null;
	}

	/** The buttons in the bar or drawer head given by their label. */
	private static Map<String, ReactButtonControl> buttons(ReactControl control) throws Exception {
		ReactToolbarControl bar = bar(control);
		assertNotNull("There is a toolbar.", bar);
		Map<String, ReactButtonControl> result = new HashMap<>();
		for (ReactControl child : bar.visibleChildren()) {
			// The labels of the fixture are no resource keys with a text, they read as "[label]".
			String label = ((String) state(child).get(ButtonState.LABEL__PROP)).replaceAll("^\\[|\\]$", "");
			assertNull(result.put(label, (ReactButtonControl) child));
		}
		return result;
	}

	/** The buttons answering the open question: the refusing one first. */
	private List<ReactButtonControl> answers() {
		List<ReactButtonControl> result = new ArrayList<>();
		collectButtons(find(_dialogs, ReactWindowControl.class), result);
		return result;
	}

	private static void collectButtons(ReactControl root, List<ReactButtonControl> result) {
		for (ReactControl child : root.visibleChildren()) {
			if (child instanceof ReactButtonControl button) {
				result.add(button);
			}
			collectButtons(child, result);
		}
	}

	private static void click(ReactButtonControl button) {
		assertNull(CommandFailures.outcome(() -> button.executeClientCommand(ReactButtonControl.CMD_CLICK, Map.of())));
	}

	private static Map<?, ?> state(ReactControl control) throws Exception {
		return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
	}

	private ReactAdaptiveDetailControl commandsView() throws Exception {
		return display("adaptive-detail-commands.view.xml");
	}

	/**
	 * The attached control of the {@code <adaptive-detail>} that is the content of the given view.
	 */
	private ReactAdaptiveDetailControl display(String viewRef) throws Exception {
		ReactAdaptiveDetailControl result =
			(ReactAdaptiveDetailControl) content(viewRef).createControl(_context);
		result.attach();
		return result;
	}

	private static UIElement content(String viewRef) throws Exception {
		ViewElement view = new FixtureViews(TestAdaptiveDetailElement.class).getView(viewRef);
		return ((ChildGroup.Elements) view.getChildGroups().get(0)).children().get(0);
	}

	private static List<String> names(ReactAdaptiveDetailControl control) {
		return control.getSelectionCommands().getAllCommands().stream().map(CommandModel::getName).toList();
	}

	/**
	 * The first control of the given type below the given one.
	 */
	private static <T extends ReactControl> T find(ReactControl root, Class<T> type) {
		T result = findOrNull(root, type);
		assertNotNull("No " + type.getSimpleName() + " displayed.", result);
		return result;
	}

	private static <T extends ReactControl> T findOrNull(ReactControl root, Class<T> type) {
		for (ReactControl child : root.displayedChildren()) {
			T result = type.isInstance(child) ? type.cast(child) : findOrNull(child, type);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	/**
	 * Test suite requiring the {@link TypeIndex}, the cliques of the toolbars, and a session with
	 * the personalization of the split.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestAdaptiveDetailElement.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE));
	}
}
