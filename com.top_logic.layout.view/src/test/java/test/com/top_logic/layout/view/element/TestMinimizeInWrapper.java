/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.view.navigation.FixtureViews;
import test.com.top_logic.layout.view.wizard.TestWizardConfig;

import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.knowledge.wrap.person.PersonalConfiguration;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.CollapsibleChild;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.layout.ReactSplitPanelControl;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener.MenuRenderer;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.element.SplitSizePersonalization;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Tests that a panel in an element around a single content - {@code <form>}, {@code <inset>},
 * {@code <anchor>}, {@code <context-menu>} - shrinks the pane the element stands in when it is
 * minimized, that a panel beside others does not, and that a {@code <wizard>} shows the panel of a
 * step alone.
 *
 * @see CollapsibleChild
 */
public class TestMinimizeInWrapper extends BasicTestCase {

	/** The panels of the fixture that are the only content of their pane, in the order of the panes. */
	private static final List<String> SINGLE = List.of("Form", "Form in an inset", "Inset", "Anchor", "Context menu");

	/** The panels of the fixture beside another content of their pane, in the order of the panes. */
	private static final List<String> SEVERAL = List.of("Form of several", "Inset of several");

	/** The personalization key of the split panel of the fixture. */
	private static final String SPLIT_KEY = "view.split-panel";

	private ViewContext _context;

	private ReactControl _root;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		clearPersonalization();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")) {
				@Override
				public ModelScope getModelScope() {
					return null;
				}
			}).withContextMenuOpener(new ContextMenuOpener(new NoMenu()));
	}

	@Override
	protected void tearDown() throws Exception {
		if (_root != null) {
			_root.cleanupTree();
		}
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
	 * Tests that a panel that is the only content of a wrapper shrinks the pane, one beside another
	 * content offers no button.
	 */
	public void testPaneOfWrapper() throws Exception {
		channel("object", PersonManager.getManager().getRoot());
		display(TestMinimizeInWrapper.class, "panel-split-wrapped.view.xml");
		ReactSplitPanelControl split = find(_root, ReactSplitPanelControl.class).get(0);

		for (String title : SINGLE) {
			ReactPanelControl panel = panel(title);
			assertTrue(title, offersMinimize(panel));
			toggle(panel);
			assertTrue(title, collapsed(split, SINGLE.indexOf(title)));
			toggle(panel);
			assertFalse(title, collapsed(split, SINGLE.indexOf(title)));
		}
		for (String title : SEVERAL) {
			assertFalse(title, offersMinimize(panel(title)));
		}
	}

	/**
	 * Tests that the pane opens when the form in it has no object any longer, since it shows a message
	 * instead of the panel.
	 */
	public void testFormWithoutObjectOpensThePane() throws Exception {
		ViewChannel object = channel("object", PersonManager.getManager().getRoot());
		display(TestMinimizeInWrapper.class, "panel-split-wrapped.view.xml");
		ReactSplitPanelControl split = find(_root, ReactSplitPanelControl.class).get(0);
		toggle(panel("Form"));
		assertTrue(collapsed(split, 0));

		object.set(null);
		assertFalse(collapsed(split, 0));

		object.set(PersonManager.getManager().getRoot());
		assertFalse(collapsed(split, 0));
		assertTrue(offersMinimize(panel("Form")));
	}

	/**
	 * Tests that the panel of a wizard step does not offer to minimize it, although it is declared as
	 * minimizable: nothing would take its room.
	 */
	public void testWizardStep() throws Exception {
		ViewChannel step = channel("step", null);
		display(TestWizardConfig.class, "minimizable-step.view.xml");
		assertFalse(offersMinimize(panel("First step")));

		step.set("second");
		assertFalse(offersMinimize(panel("Second step")));
	}

	private ViewChannel channel(String name, Object value) {
		DefaultViewChannel result = new DefaultViewChannel(name);
		result.set(value);
		_context.registerChannel(name, result);
		return result;
	}

	private void display(Class<?> fixtures, String view) throws Exception {
		_root = (ReactControl) new FixtureViews(fixtures).getView(view).createControl(_context);
		_root.attach();
	}

	/** The displayed panel with the given title. */
	private ReactPanelControl panel(String title) throws Exception {
		for (ReactPanelControl panel : find(_root, ReactPanelControl.class)) {
			// The titles of the fixture are no resource keys with a text, they read as "[title]".
			if (("[" + title + "]").equals(state(panel).get("title"))) {
				return panel;
			}
		}
		throw new AssertionError("No panel " + title);
	}

	private static void toggle(ReactPanelControl panel) {
		panel.executeCommand(ReactPanelControl.TOGGLE_MINIMIZE_COMMAND, Map.of());
	}

	private static boolean offersMinimize(ReactPanelControl panel) throws Exception {
		return Boolean.TRUE.equals(state(panel).get("showMinimize"));
	}

	private static boolean collapsed(ReactSplitPanelControl split, int pane) throws Exception {
		return Boolean.TRUE.equals(((Map<?, ?>) ((List<?>) state(split).get("children")).get(pane)).get("collapsed"));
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

	/** Frame for a {@code <context-menu>} that is never opened. */
	private static final class NoMenu implements MenuRenderer {

		NoMenu() {
			super();
		}

		@Override
		public void show(int x, int y, List<MenuEntry> items, Consumer<String> selectHandler, Runnable closeHandler) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void hide() {
			// Nothing is shown.
		}
	}

	/**
	 * The suite of tests: the elements are configured with scripts, the personalization of the split
	 * panel is stored in the personal configuration of the test user.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestMinimizeInWrapper.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE,
				PersonManager.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE));
	}
}
