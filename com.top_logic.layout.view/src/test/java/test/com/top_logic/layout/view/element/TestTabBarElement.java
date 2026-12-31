/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.view.navigation.FixtureViews;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.element.TabBarElement;
import com.top_logic.layout.view.navigation.MountPath;
import com.top_logic.layout.view.navigation.ViewMounts;

/**
 * Tests the {@link TabBarElement.Config#getEmpty() empty content} of a {@code <tab-bar>}.
 */
public class TestTabBarElement extends BasicTestCase {

	/** A view whose tabs are shown depending on {@link #COUNT_CHANNEL}. */
	private static final String EMPTY_FIXTURE = "tab-bar-empty.view.xml";

	/** A view whose tab bar is written without tabs. */
	private static final String EMPTY_ONLY_FIXTURE = "tab-bar-empty-only.view.xml";

	/** The view displayed as empty content. */
	private static final String CONTENT_VIEW = "sidebar-item-content.view.xml";

	/** Name of the channel the conditions of the tabs read. */
	private static final String COUNT_CHANNEL = "count";

	private ViewChannel _count;

	private ViewContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_count = new DefaultViewChannel(COUNT_CHANNEL);
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_context.registerChannel(COUNT_CHANNEL, _count);
	}

	/**
	 * Tests that the empty content is displayed while the conditions hide all tabs, and that the
	 * configured start tab is opened once one change of the channel shows several tabs.
	 */
	public void testEmptyContentWithoutVisibleTab() throws Exception {
		ReactTabBarControl tabs = rendered(EMPTY_FIXTURE);
		assertEmptyContentShown(tabs);
		ReactControl empty = tabs.displayedChildren().get(0);

		DeliveryScope.enter();
		try {
			_count.set(Integer.valueOf(2));
		} finally {
			DeliveryScope.exit();
		}
		assertEquals("The start tab is shown as well, although written last.", "start", tabs.getActiveTabId());
		assertTrue("The empty content is disposed.", empty.isDisposed());

		_count.set(null);
		assertEmptyContentShown(tabs);
	}

	/** Tests that the first visible tab is opened if the start tab stays hidden. */
	public void testFirstVisibleTabIsOpened() throws Exception {
		ReactTabBarControl tabs = rendered(EMPTY_FIXTURE);

		_count.set(Integer.valueOf(1));

		assertEquals("other", tabs.getActiveTabId());
	}

	/** Tests that a tab bar without tabs shows its empty content. */
	public void testEmptyContentWithoutTabs() throws Exception {
		assertEmptyContentShown(rendered(EMPTY_ONLY_FIXTURE));
	}

	/**
	 * Tests that a view written into the empty content is known as part of the tab bar, without a step
	 * that would open it.
	 */
	public void testEmptyContentAddsNoStepOnTheWay() {
		ViewMounts mounts = ViewMounts.scan(EMPTY_FIXTURE, new FixtureViews(TestTabBarElement.class));

		List<MountPath> paths = mounts.getMounts(CONTENT_VIEW);
		assertEquals(1, paths.size());
		assertEquals(List.of(), paths.get(0).steps());
	}

	private static void assertEmptyContentShown(ReactTabBarControl tabs) {
		assertNull("No tab is selected.", tabs.getActiveTabId());
		assertEquals(1, tabs.displayedChildren().size());
	}

	/** The tab bar of the given view, displayed. */
	private ReactTabBarControl rendered(String view) throws Exception {
		ChildGroup group = new FixtureViews(TestTabBarElement.class).getView(view).getChildGroups().get(0);
		TabBarElement element = (TabBarElement) ((ChildGroup.Elements) group).children().get(0);
		ReactTabBarControl result = (ReactTabBarControl) element.createControl(_context);
		result.attach();
		result.write(new TagWriter());
		return result;
	}

	/**
	 * The suite of tests.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestTabBarElement.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE));
	}

}
