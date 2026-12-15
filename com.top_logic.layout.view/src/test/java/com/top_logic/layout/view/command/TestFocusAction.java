/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.FocusTargets;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;
import com.top_logic.util.model.ModelService;

/**
 * Tests {@link FocusAction}: the focus request it sends to the control of the addressed element,
 * also to an element the same interaction builds only later, and the check of the addressed ids
 * when the view is loaded.
 */
public class TestFocusAction extends BasicTestCase {

	/** The probes built, by {@link Probe.Config#getName() name}. */
	static final Map<String, Probe.Built> PROBES = new HashMap<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		PROBES.clear();
	}

	/**
	 * Tests that the action asks the control of a built element to take the focus, and that each
	 * run is a request of its own.
	 */
	public void testFocusBuiltElement() throws Exception {
		buildView("focus-targets.view.xml");
		ReactControl target = control("target");
		assertNull("No focus without request.", focusRequest(target));

		focus("target");
		Object first = focusRequest(target);
		assertNotNull("The element is asked to take the focus.", first);

		focus("target");
		Object second = focusRequest(target);
		assertNotNull(second);
		assertFalse("A second run is a request of its own.", first.equals(second));

		assertNull("Another element is not focused.", focusRequest(control("source")));
	}

	/**
	 * Tests that an element the same interaction builds after the action - the content of a case of
	 * a {@code <switch>} - takes the focus when it is built.
	 */
	public void testFocusElementBuiltLater() throws Exception {
		buildView("focus-targets.view.xml");

		DeliveryScope.enter();
		try {
			focus("in-case-b");
			assertTrue("The request waits for the element.", targets().isPending("in-case-b"));
			assertFalse("The element is not built yet.", PROBES.containsKey("case-b-content"));

			channel("value").set("b");
			assertNotNull("The element takes the focus when it is built.",
				focusRequest(control("case-b-content")));
			assertFalse(targets().isPending("in-case-b"));
		} finally {
			DeliveryScope.exit();
		}
	}

	/**
	 * Tests that the id of a case of a {@code <switch>} moves the focus into the content of the
	 * case, built by the same interaction.
	 */
	public void testFocusCaseBuiltLater() throws Exception {
		buildView("focus-targets.view.xml");

		DeliveryScope.enter();
		try {
			focus("case-a");
			channel("value").set("a");
			assertNotNull("The content of the case takes the focus.", focusRequest(control("case-a-content")));
		} finally {
			DeliveryScope.exit();
		}
	}

	/**
	 * Tests that the id of a tab moves the focus into the content of the tab.
	 */
	public void testFocusTab() throws Exception {
		ReactControl root = buildView("focus-targets.view.xml");
		ReactTabBarControl tabBar = find(root, ReactTabBarControl.class);

		DeliveryScope.enter();
		try {
			focus("second-tab");
			assertFalse("The content of an inactive tab is not built.", PROBES.containsKey("second-tab-content"));

			tabBar.revealChild("second-tab");
			Object first = focusRequest(control("second-tab-content"));
			assertNotNull("The content of the tab takes the focus when it is built.", first);
		} finally {
			DeliveryScope.exit();
		}

		Object before = focusRequest(control("second-tab-content"));
		focus("second-tab");
		Object after = focusRequest(control("second-tab-content"));
		assertNotNull(after);
		assertFalse("The built content of the tab is asked again.", after.equals(before));
	}

	private static <T> T find(ReactControl control, Class<T> type) {
		if (type.isInstance(control)) {
			return type.cast(control);
		}
		for (ReactControl child : control.visibleChildren()) {
			T result = find(child, type);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	/**
	 * Tests that a request for an element the interaction does not build ends with the interaction:
	 * an element built later is not focused.
	 */
	public void testRequestExpires() throws Exception {
		buildView("focus-targets.view.xml");

		DeliveryScope.enter();
		try {
			focus("in-case-b");
			assertTrue(targets().isPending("in-case-b"));
		} finally {
			DeliveryScope.exit();
		}
		assertFalse("The request ends with the interaction.", targets().isPending("in-case-b"));

		channel("value").set("b");
		assertNull("An element built after the interaction is not focused.",
			focusRequest(control("case-b-content")));
	}

	/**
	 * Tests that a {@code <focus>} naming an id the view does not have is an error when the view is
	 * loaded.
	 */
	public void testUnknownIdIsLoadError() throws Exception {
		assertLoadError("focus-unknown.view.xml", "unknown");
	}

	/**
	 * Tests that an id only a view embedded by {@code <view-ref>} has is unknown in the embedding
	 * view: its {@code <focus>} is an error when the view is loaded.
	 */
	public void testIdOfEmbeddedViewIsLoadError() throws Exception {
		assertLoadError("focus-embedded.view.xml", "chat-in-embedded-view");
	}

	/**
	 * Tests that the id of a menu group, which has no content, is an error when the view is loaded.
	 */
	public void testMenuGroupIsLoadError() throws Exception {
		assertLoadError("focus-menu-group.view.xml", "group");
	}

	/**
	 * Tests that the ids of an element and of a tab are accepted.
	 */
	public void testValidTargets() throws Exception {
		assertNotNull(ViewLoader.instantiateView(readView("focus-valid.view.xml")));
	}

	private static void assertLoadError(String resource, String id) throws Exception {
		ViewElement.Config config = readView(resource);
		try {
			ViewLoader.instantiateView(config);
			fail("Loading must fail for the <focus> naming '" + id + "'.");
		} catch (ConfigurationException ex) {
			String message = String.valueOf(ex.getMessage()) + " " + String.valueOf(ex.getCause());
			assertTrue("The error names the id: " + message, message.contains("'" + id + "'"));
		}
	}

	private static ViewElement.Config readView(String resource) throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestFocusAction.class);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(
			"view", TypedConfiguration.getConfigurationDescriptor(ViewElement.Config.class)));
		reader.setSource(new ClassRelativeBinaryContent(TestFocusAction.class, resource));
		ViewElement.Config config = (ViewElement.Config) reader.read();
		context.checkErrors();
		return config;
	}

	private static ReactControl buildView(String resource) throws Exception {
		ViewElement view = ViewLoader.instantiateView(readView(resource));

		// The controls are never attached and observe no object, so the window reports no model
		// scope - which spares the test the knowledge base one is built from.
		ViewContext viewContext = new DefaultViewContext(new DefaultReactContext("", "test", new SSEUpdateQueue(),
			new ReactWindowRegistry("test")) {
			@Override
			public ModelScope getModelScope() {
				return null;
			}
		});
		return (ReactControl) viewContext.createControl(view);
	}

	private static void focus(String id) throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestFocusAction.class);
		FocusAction.Config config = TypedConfiguration.newConfigItem(FocusAction.Config.class);
		config.update(config.descriptor().getProperty(FocusAction.Config.ELEMENT), id);
		FocusAction action = context.getInstance(config);
		context.checkErrors();
		action.execute(PROBES.get("source").context(), null);
	}

	private static FocusTargets targets() {
		return PROBES.get("source").context().getScope(FocusTargets.class);
	}

	private static ViewChannel channel(String name) {
		return PROBES.get("source").context().resolveChannel(new ChannelRef(name));
	}

	private static ReactControl control(String probe) {
		Probe.Built built = PROBES.get(probe);
		assertNotNull("Probe '" + probe + "' is built.", built);
		return built.control();
	}

	/**
	 * The number of the last focus request of the given control, {@code null} for none.
	 */
	private static Object focusRequest(ReactControl control) {
		String state = control.stateAsJSON();
		int start = state.indexOf("\"focus\":");
		if (start < 0) {
			return null;
		}
		int end = start + "\"focus\":".length();
		while (end < state.length() && Character.isDigit(state.charAt(end))) {
			end++;
		}
		return state.substring(start, end);
	}

	/**
	 * Element recording the context it is built in and the control it builds.
	 */
	public static class Probe implements UIElement {

		/**
		 * Configuration of a {@link Probe}.
		 */
		@TagName("focus-probe")
		public interface Config extends UIElement.Config {

			@Override
			@ClassDefault(Probe.class)
			Class<? extends UIElement> getImplementationClass();

			/**
			 * The name the probe records its control under.
			 */
			@Name("name")
			String getName();
		}

		/**
		 * What a {@link Probe} recorded.
		 */
		record Built(ViewContext context, ReactControl control) {
			// Pure value.
		}

		private final String _name;

		/**
		 * Creates a {@link Probe}.
		 */
		@CalledByReflection
		public Probe(InstantiationContext context, Config config) {
			_name = config.getName();
		}

		@Override
		public IReactControl createControl(ViewContext context) {
			ReactControl control = new ReactControl(context, null, "TLStack");
			PROBES.put(_name, new Built(context, control));
			return control;
		}
	}

	/**
	 * Test suite with a knowledge base, in which the case tests are evaluated, and the services a
	 * view resolves its commands with.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestFocusAction.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				CommandGroupRegistry.Module.INSTANCE));
	}
}
