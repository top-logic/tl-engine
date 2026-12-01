/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.view.navigation.FixtureViews;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.wrap.person.PersonalConfiguration;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactSplitPanelControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.sidebar.ReactSidebarControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.element.SplitSizePersonalization;

/**
 * Tests that the children of a container - the items of a sidebar, the tabs of a tab bar, the
 * children of a stack - get personalization keys of their own, so that a stateful element in one
 * child does not take over what the user did to the same kind of element in another child.
 */
public class TestChildPersonalizationKeys extends BasicTestCase {

	/** A sidebar, a tab bar and a stack, each with two {@link KeyProbe}s in different children. */
	private static final String KEYS_FIXTURE = "child-keys.view.xml";

	/** A sidebar with a split panel of the same configuration in each of its two items. */
	private static final String SPLIT_FIXTURE = "child-keys-split.view.xml";

	/** The personalization key of the context the views are created in. */
	private static final String ROOT_KEY = "view";

	/**
	 * The key the {@link SplitSizePersonalization} of the split panel of the sidebar item {@code a}
	 * in {@link #SPLIT_FIXTURE} is stored under.
	 */
	private static final String SPLIT_A_KEY = ROOT_KEY + ".sidebar-item.a.split-panel";

	/**
	 * The key the {@link SplitSizePersonalization} of the split panel of the sidebar item {@code b}
	 * in {@link #SPLIT_FIXTURE} is stored under.
	 */
	private static final String SPLIT_B_KEY = ROOT_KEY + ".sidebar-item.b.split-panel";

	/** The state field of a split panel holding its panes. */
	private static final String CHILDREN = "children";

	/** The state field of a pane holding its size. */
	private static final String SIZE = "size";

	/** Personalization keys the {@link KeyProbe}s were created with, by probe name. */
	static final Map<String, String> PROBED = new HashMap<>();

	private FixtureViews _views;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		PROBED.clear();
		_views = new FixtureViews(TestChildPersonalizationKeys.class);
		clearPersonalization();
	}

	@Override
	protected void tearDown() throws Exception {
		clearPersonalization();
		PROBED.clear();
		_views = null;
		super.tearDown();
	}

	private static void clearPersonalization() {
		PersonalConfiguration pc = PersonalConfiguration.getPersonalConfiguration();
		for (String key : List.of(SPLIT_A_KEY, SPLIT_B_KEY)) {
			pc.setJSONValue(key + SplitSizePersonalization.SIZES_SUFFIX, null);
			pc.setJSONValue(key + SplitSizePersonalization.CONFIG_SIGNATURE_SUFFIX, null);
			pc.setJSONValue(key + SplitSizePersonalization.COLLAPSE_SUFFIX, null);
		}
	}

	/**
	 * Tests that the items of a sidebar, the tabs of a tab bar and the children of a stack hand
	 * their content keys of their own: named by the id of the item, tab or child, or by the index
	 * of an anonymous child.
	 */
	public void testChildrenHaveKeysOfTheirOwn() {
		ReactControl root = build(KEYS_FIXTURE);
		find(root, ReactSidebarControl.class).selectItem("b");
		find(root, ReactTabBarControl.class).selectTab("t2");

		assertEquals(ROOT_KEY + ".0.sidebar-item.a", PROBED.get("item-a"));
		assertEquals(ROOT_KEY + ".0.sidebar-item.b", PROBED.get("item-b"));
		assertEquals(ROOT_KEY + ".1.tab.t1", PROBED.get("tab-1"));
		assertEquals(ROOT_KEY + ".1.tab.t2", PROBED.get("tab-2"));
		assertEquals(ROOT_KEY + ".2.0", PROBED.get("anonymous"));
		assertEquals(ROOT_KEY + ".2.named", PROBED.get("named"));
	}

	/**
	 * Tests that the key of a child is the same in every build of the view, so that what is stored
	 * under it is found again.
	 */
	public void testKeysAreStable() {
		build(KEYS_FIXTURE);
		Map<String, String> first = new HashMap<>(PROBED);
		PROBED.clear();

		build(KEYS_FIXTURE);
		assertEquals(first, PROBED);
	}

	/**
	 * Tests that the sizes the user dragged a split panel in one sidebar item to apply to that split
	 * panel when the view is built again, but not to the split panel of the same configuration in
	 * another item.
	 */
	public void testSplitPanelInOtherItemKeepsItsSizes() {
		ReactControl root = build(SPLIT_FIXTURE);
		ReactSplitPanelControl splitA = find(root, ReactSplitPanelControl.class);
		List<ReactControl> panes = splitA.displayedChildren();
		splitA.executeCommand(ReactSplitPanelControl.UPDATE_SIZES_COMMAND,
			Map.of(ReactSplitPanelControl.SIZES_ARG,
				Map.of(panes.get(0).getID(), 45, panes.get(1).getID(), 55)));
		assertNotNull("The dragged sizes are stored for the split panel of item a.",
			PersonalConfiguration.getPersonalConfiguration().getJSONValue(SPLIT_A_KEY + SplitSizePersonalization.SIZES_SUFFIX));
		assertNull("Nothing is stored for the split panel of item b.",
			PersonalConfiguration.getPersonalConfiguration().getJSONValue(SPLIT_B_KEY + SplitSizePersonalization.SIZES_SUFFIX));

		ReactControl rebuilt = build(SPLIT_FIXTURE);
		assertEquals("The split panel of item a keeps the dragged size.", 45f,
			firstPaneSize(find(rebuilt, ReactSplitPanelControl.class)), 0.001f);

		ReactSidebarControl sidebar = find(rebuilt, ReactSidebarControl.class);
		sidebar.selectItem("b");
		assertEquals("The split panel of item b keeps its configured size.", 30f,
			firstPaneSize(find(sidebar, ReactSplitPanelControl.class)), 0.001f);
	}

	private ReactControl build(String viewRef) {
		ViewContext context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		assertEquals(ROOT_KEY, context.getPersonalizationKey());
		ReactControl result = (ReactControl) view(viewRef).createControl(context);
		result.attach();
		// The active item of a sidebar and the active tab are built when they are first written.
		try {
			result.write(new TagWriter());
		} catch (IOException ex) {
			throw new AssertionError("Cannot render the view.", ex);
		}
		return result;
	}

	private ViewElement view(String viewRef) {
		try {
			return _views.getView(viewRef);
		} catch (ConfigurationException ex) {
			throw new AssertionError("Not a readable view: " + viewRef, ex);
		}
	}

	private static float firstPaneSize(ReactSplitPanelControl split) {
		try {
			Map<?, ?> state = (Map<?, ?>) JSON.fromString(split.stateAsJSON());
			Map<?, ?> pane = (Map<?, ?>) ((List<?>) state.get(CHILDREN)).get(0);
			return ((Number) pane.get(SIZE)).floatValue();
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}

	/**
	 * The first control of the given kind in the displayed tree below the given control.
	 */
	private static <T> T find(ReactControl control, Class<T> kind) {
		T result = findOrNull(control, kind);
		assertNotNull("No " + kind.getSimpleName() + " is displayed.", result);
		return result;
	}

	private static <T> T findOrNull(ReactControl control, Class<T> kind) {
		if (kind.isInstance(control)) {
			return kind.cast(control);
		}
		for (ReactControl child : control.displayedChildren()) {
			T result = findOrNull(child, kind);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	/**
	 * Element recording the personalization key of the context it is created in.
	 */
	public static class KeyProbe implements UIElement {

		/**
		 * Configuration of a {@link KeyProbe}.
		 */
		@TagName("test-key-probe")
		public interface Config extends UIElement.Config {

			@Override
			@ClassDefault(KeyProbe.class)
			Class<? extends UIElement> getImplementationClass();

			/**
			 * The name the key is recorded under.
			 */
			@Name("name")
			@Mandatory
			String getName();
		}

		private final String _name;

		/**
		 * Creates a {@link KeyProbe}.
		 */
		@CalledByReflection
		public KeyProbe(InstantiationContext context, Config config) {
			_name = config.getName();
		}

		@Override
		public IReactControl createControl(ViewContext context) {
			PROBED.put(_name, context.getPersonalizationKey());
			return new ReactStackControl(context, List.of());
		}
	}

	/**
	 * The suite of tests: the view elements are found through the type index, the personalization
	 * is stored in the personal configuration of the test user.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestChildPersonalizationKeys.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE));
	}
}
