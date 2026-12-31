/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.view.navigation.FixtureViews;

import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.knowledge.wrap.person.PersonalConfiguration;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.CollapsibleChild;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl.ExpansionState;
import com.top_logic.layout.react.control.layout.ReactSideRailControl;
import com.top_logic.layout.react.control.layout.ReactSplitPanelControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.element.ReactContentSwapControl;
import com.top_logic.layout.view.element.SplitSizePersonalization;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Tests that the content of an element showing one of several contents - {@code <switch>},
 * {@code <visible-if>}, {@code <display-switch>} - collapses in a pane of a split panel like a content
 * standing in the pane itself, and that the pane opens when another content is shown.
 *
 * @see ReactContentSwapControl
 * @see CollapsibleChild
 */
public class TestSwapInSplitPanel extends BasicTestCase {

	private static final String VIEW = "panel-split-swap.view.xml";

	/** The channel choosing the contents of {@link #VIEW}. */
	private static final String SHOWN = "shown";

	/** The personalization key of the split panel of {@link #VIEW}. */
	private static final String SPLIT_KEY = "view.split-panel";

	private static final int SWITCH_PANE = 0;

	private static final int VISIBLE_IF_PANE = 1;

	private static final int DISPLAY_SWITCH_PANE = 2;

	private static final int RAIL_PANE = 3;

	private static final int NESTED_SPLIT_PANE = 4;

	private DisplayClassModel _display;

	private ViewChannel _shown;

	private ReactSplitPanelControl _split;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		clearPersonalization();
		_split = build();
	}

	@Override
	protected void tearDown() throws Exception {
		_split.cleanupTree();
		clearPersonalization();
		super.tearDown();
	}

	private static void clearPersonalization() {
		PersonalConfiguration pc = PersonalConfiguration.getPersonalConfiguration();
		pc.setJSONValue(SPLIT_KEY + SplitSizePersonalization.SIZES_SUFFIX, null);
		pc.setJSONValue(SPLIT_KEY + SplitSizePersonalization.CONFIG_SIGNATURE_SUFFIX, null);
		pc.setJSONValue(SPLIT_KEY + SplitSizePersonalization.COLLAPSE_SUFFIX, null);
	}

	/**
	 * Tests that a panel offers to minimize it without the attribute, and shrinks its pane.
	 */
	public void testPanelShrinksItsPane() throws Exception {
		for (int pane : List.of(SWITCH_PANE, VISIBLE_IF_PANE, DISPLAY_SWITCH_PANE)) {
			ReactPanelControl panel = panel(pane);
			assertTrue(offersMinimize(panel));
			Object size = pane(pane).get("size");

			toggle(panel);
			assertTrue("Pane " + pane, collapsed(pane));

			toggle(panel);
			assertFalse("Pane " + pane, collapsed(pane));
			assertEquals(size, pane(pane).get("size"));
		}
	}

	/**
	 * Tests that the pane of a minimized panel opens when a {@code <switch>} shows another panel, which
	 * can be minimized in turn, and when it shows a content that is no panel.
	 */
	public void testSwitchOpensThePane() throws Exception {
		ReactPanelControl first = panel(SWITCH_PANE);
		toggle(first);

		_shown.set("other");
		ReactPanelControl second = panel(SWITCH_PANE);
		assertNotSame(first, second);
		assertFalse(collapsed(SWITCH_PANE));
		assertFalse(minimized(second));
		assertTrue(offersMinimize(second));

		toggle(second);
		assertTrue(collapsed(SWITCH_PANE));
		_shown.set("text");
		assertTrue(panels(SWITCH_PANE).isEmpty());
		assertFalse(collapsed(SWITCH_PANE));
	}

	/**
	 * Tests that a pane opens when its {@code <visible-if>} shows nothing any longer, and that the
	 * panel is open when it is back.
	 */
	public void testVisibleIfOpensThePane() throws Exception {
		toggle(panel(VISIBLE_IF_PANE));

		_shown.set("other");
		assertTrue(panels(VISIBLE_IF_PANE).isEmpty());
		assertFalse(collapsed(VISIBLE_IF_PANE));

		_shown.set(null);
		assertFalse(collapsed(VISIBLE_IF_PANE));
		assertFalse(minimized(panel(VISIBLE_IF_PANE)));
		toggle(panel(VISIBLE_IF_PANE));
		assertTrue(collapsed(VISIBLE_IF_PANE));
	}

	/**
	 * Tests that a pane opens when its {@code <display-switch>} shows the content of another display
	 * class.
	 */
	public void testDisplaySwitchOpensThePane() throws Exception {
		toggle(panel(DISPLAY_SWITCH_PANE));

		_display.setDisplayClass(DisplayClass.COMPACT);
		assertEquals("Compact", title(panel(DISPLAY_SWITCH_PANE)));
		assertFalse(collapsed(DISPLAY_SWITCH_PANE));
		assertFalse(minimized(panel(DISPLAY_SWITCH_PANE)));

		toggle(panel(DISPLAY_SWITCH_PANE));
		assertTrue(collapsed(DISPLAY_SWITCH_PANE));
		_display.setDisplayClass(DisplayClass.REGULAR);
		assertEquals("Regular", title(panel(DISPLAY_SWITCH_PANE)));
		assertFalse(collapsed(DISPLAY_SWITCH_PANE));
	}

	/**
	 * Tests that a panel given up while its page is covered leaves an open pane.
	 */
	public void testChangeWhileCovered() throws Exception {
		toggle(panel(SWITCH_PANE));

		_split.detach();
		_shown.set("other");
		_split.attach();

		assertEquals("Other case", title(panel(SWITCH_PANE)));
		assertFalse(collapsed(SWITCH_PANE));
		toggle(panel(SWITCH_PANE));
		assertTrue(collapsed(SWITCH_PANE));
	}

	/**
	 * Tests that a panel is minimized again when the view is built anew, and that a remembered
	 * collapsed pane is open where the content shown is no panel.
	 */
	public void testRememberedPane() throws Exception {
		toggle(panel(SWITCH_PANE));

		_split.cleanupTree();
		_split = build();
		assertTrue(collapsed(SWITCH_PANE));
		assertTrue(minimized(panel(SWITCH_PANE)));

		_split.cleanupTree();
		_split = build("text");
		assertFalse(collapsed(SWITCH_PANE));
	}

	/**
	 * Tests that the last open pane does not collapse.
	 */
	public void testLastPaneStaysOpen() throws Exception {
		assertTrue("The rail shows its strip only.", collapsed(RAIL_PANE));
		toggle(panel(SWITCH_PANE));
		toggle(panel(VISIBLE_IF_PANE));
		for (ReactPanelControl panel : panels(NESTED_SPLIT_PANE)) {
			toggle(panel);
		}
		assertTrue("The nested split panel collapses with its panels.", collapsed(NESTED_SPLIT_PANE));

		toggle(panel(DISPLAY_SWITCH_PANE));
		assertFalse(collapsed(DISPLAY_SWITCH_PANE));
		assertFalse(minimized(panel(DISPLAY_SWITCH_PANE)));
	}

	/**
	 * Tests that a side rail leaves its width to the pane, gets the size it asks for, and leaves
	 * nothing of it behind when it is gone.
	 */
	public void testSideRail() throws Exception {
		ReactSideRailControl rail = find(content(RAIL_PANE), ReactSideRailControl.class).get(0);
		assertEquals("The pane is resized instead.", Boolean.FALSE, state(rail).get("resizable"));

		rail.setOpen(true);
		assertFalse(collapsed(RAIL_PANE));
		assertEquals(560, ((Number) pane(RAIL_PANE).get("size")).intValue());

		_shown.set("other");
		assertFalse(collapsed(RAIL_PANE));
		assertEquals("The pane has its own size again.", 280, ((Number) pane(RAIL_PANE).get("size")).intValue());
	}

	private ReactSplitPanelControl build() throws Exception {
		return build(null);
	}

	private ReactSplitPanelControl build(Object shown) throws Exception {
		_display = new DisplayClassModel();
		_shown = new DefaultViewChannel(SHOWN);
		_shown.set(shown);
		ViewContext context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")) {
				@Override
				public DisplayClassModel getDisplayClassModel() {
					return _display;
				}

				@Override
				public ModelScope getModelScope() {
					return null;
				}
			});
		context.registerChannel(SHOWN, _shown);
		ReactControl root =
			(ReactControl) new FixtureViews(TestSwapInSplitPanel.class).getView(VIEW).createControl(context);
		root.attach();
		return find(root, ReactSplitPanelControl.class).get(0);
	}

	private Map<?, ?> pane(int index) throws Exception {
		return (Map<?, ?>) ((List<?>) state(_split).get("children")).get(index);
	}

	private boolean collapsed(int index) throws Exception {
		return Boolean.TRUE.equals(pane(index).get("collapsed"));
	}

	private ReactControl content(int index) {
		return _split.displayedChildren().get(index);
	}

	private List<ReactPanelControl> panels(int index) {
		return find(content(index), ReactPanelControl.class);
	}

	/** The only panel in the pane with the given index. */
	private ReactPanelControl panel(int index) {
		List<ReactPanelControl> panels = panels(index);
		assertEquals(1, panels.size());
		return panels.get(0);
	}

	private static void toggle(ReactPanelControl panel) {
		panel.executeCommand(ReactPanelControl.TOGGLE_MINIMIZE_COMMAND, Map.of());
	}

	private static boolean minimized(ReactPanelControl panel) throws Exception {
		return ExpansionState.MINIMIZED.name().equals(state(panel).get("expansionState"));
	}

	private static boolean offersMinimize(ReactPanelControl panel) throws Exception {
		return Boolean.TRUE.equals(state(panel).get("showMinimize"));
	}

	private static String title(ReactPanelControl panel) throws Exception {
		// The titles of the fixture are no resource keys with a text, they read as "[title]".
		return ((String) state(panel).get("title")).replaceAll("^\\[|\\]$", "");
	}

	private static Map<?, ?> state(ReactControl control) throws Exception {
		return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
	}

	/** The controls of the given kind from the given one down, in tree order. */
	private static <T> List<T> find(ReactControl control, Class<T> kind) {
		List<T> result = new ArrayList<>();
		collect(control, kind, result);
		return result;
	}

	private static <T> void collect(ReactControl control, Class<T> kind, List<T> result) {
		if (kind.isInstance(control)) {
			result.add(kind.cast(control));
		}
		for (ReactControl child : control.displayedChildren()) {
			collect(child, kind, result);
		}
	}

	/**
	 * The suite of tests: the conditions of the elements are scripts, the personalization of the split
	 * panel is stored in the personal configuration of the test user.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestSwapInSplitPanel.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE));
	}
}
