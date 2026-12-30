/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.view.command.FakeCommandModelBase;
import test.com.top_logic.layout.view.navigation.FixtureViews;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.BinaryContent;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.DisplayUnit;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.accordion.ReactAccordionControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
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

	private ReactWindowRegistry _registry;

	private ViewContext _context;

	private ViewChannel _selected;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_registry = new ReactWindowRegistry("test-session");
		_context = new DefaultViewContext(
			new DefaultReactContext("", WINDOW, _registry.getOrCreateQueue(WINDOW), _registry));
		_selected = register(new DefaultViewChannel("selected"), "selected");
		register(new DefaultViewChannel("inner"), "inner");
		register(new DefaultViewChannel("item"), "item");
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

	private ReactAdaptiveDetailControl commandsView() throws Exception {
		return display("adaptive-detail-commands.view.xml");
	}

	/**
	 * The attached control of the {@code <adaptive-detail>} that is the content of the given view.
	 */
	private ReactAdaptiveDetailControl display(String viewRef) throws Exception {
		ViewElement view = new FixtureViews(TestAdaptiveDetailElement.class).getView(viewRef);
		UIElement content = ((ChildGroup.Elements) view.getChildGroups().get(0)).children().get(0);
		ReactAdaptiveDetailControl result = (ReactAdaptiveDetailControl) content.createControl(_context);
		result.attach();
		return result;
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
		for (ReactControl child : root.visibleChildren()) {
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
				CommandCliqueService.Module.INSTANCE));
	}
}
