/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.navigation;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import junit.framework.Test;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.overlay.ReactDialogManagerControl;
import com.top_logic.layout.react.control.sidebar.ReactSidebarControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.routing.RouteChangeListener;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.routing.RouteMatch;
import com.top_logic.layout.react.routing.RoutePattern;
import com.top_logic.layout.react.routing.RouteSegment;
import com.top_logic.layout.react.routing.RoutingParticipant;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.command.DialogScope;
import com.top_logic.layout.view.command.OpenDialogAction;
import com.top_logic.layout.view.element.PopoverElement;
import com.top_logic.layout.view.element.SidebarElement;
import com.top_logic.layout.view.element.TabBarElement;
import com.top_logic.layout.view.navigation.Binding;
import com.top_logic.layout.view.navigation.DisplayTarget;
import com.top_logic.layout.view.navigation.DisplayTargets;
import com.top_logic.layout.view.navigation.ObjectNavigation;
import com.top_logic.layout.view.navigation.RevealPath;
import com.top_logic.layout.view.navigation.ShowObjectAction;
import com.top_logic.layout.view.navigation.ShowStep;
import com.top_logic.layout.view.navigation.ViewMounts;
import com.top_logic.layout.view.tiles.ReactTileStackControl;
import com.top_logic.layout.view.tiles.TileFrame;
import com.top_logic.layout.view.tiles.TileStackElement;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests for {@link ObjectNavigation} displaying an object where the application shows objects of its
 * type.
 */
public class TestObjectNavigation extends AbstractNavigationTest {

	private TLClass _type;

	private Supplier<ViewMounts> _mounts;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		TLModelImpl model = new TLModelImpl();
		model.addCoreModule();
		TLModule module = TLModelUtil.addModule(model, "test.navigation");
		_type = TLModelUtil.addClass(module, "Shown");

		ViewMounts mounts = ViewMounts.forRootView(ROOT_VIEW);
		_mounts = () -> mounts;
	}

	/**
	 * Displaying an object opens the tab holding the view of its type and writes the object into the
	 * view's channel.
	 */
	public void testShowInMountedView() {
		TLObject object = newObject();
		Recorder chain = new Recorder();

		ObjectNavigation.show(_root, targets(showing(ITEM_VIEW)), object, chain);

		assertEquals("The tab holding the view is displayed.", TAB_SECOND, activeTab());
		assertSame("The view displayed there received the object.", object, itemOf(TAB_SECOND));
		assertEquals("The chain continued with the displayed object.", List.of(object), chain._resumed);
	}

	/**
	 * A view displayed at two places is opened at the one nearest to where the request comes from.
	 */
	public void testNearestMountWins() {
		TLObject object = newObject();
		ViewContext caller = _root.withScope(RevealPath.class, RevealPath.ROOT.append(_tabBar, TAB_THIRD));

		ObjectNavigation.show(caller, targets(showing(ITEM_VIEW)), object, new Recorder());

		assertEquals("The mount under the caller wins over the one declared first.",
			TAB_THIRD, activeTab());
		assertSame(object, itemOf(TAB_THIRD));
		assertNull("The other place stayed untouched.", instanceOf(ITEM_VIEW, TAB_SECOND));
	}

	/**
	 * Without a caller, the place found first is opened.
	 */
	public void testFirstMountWithoutHint() {
		TLObject object = newObject();

		ObjectNavigation.show(_root, targets(showing(ITEM_VIEW)), object, new Recorder());

		assertEquals(TAB_SECOND, activeTab());
	}

	/**
	 * A view sitting on a tab of a frame drilled down to is revealed on that tab, rather than being
	 * drilled down to itself.
	 */
	public void testShowInTabOfDrilledDownFrame() {
		TLObject object = newObject();
		Recorder chain = new Recorder();

		ObjectNavigation.show(_root,
			targets(target(plainShow(HOME_VIEW), frameShow(FRAME), itemShow(ITEM_VIEW))), object, chain);

		assertEquals("The tab holding the stack is displayed.", TAB_STACK, activeTab());
		assertEquals("The frame alone was pushed: what it holds was revealed within it, not drilled"
			+ " down to as a further frame.", List.of(FRAME_VIEW), pushedViews());
		assertEquals("The tab of the frame holding the view is displayed.",
			FRAME_TAB_DETAIL, frameActiveTab());
		assertSame("The view on that tab received the object.", object,
			itemOf(frameInstance(ITEM_VIEW, FRAME_TAB_DETAIL)));
		assertEquals("The chain continued with the displayed object.", List.of(object), chain._resumed);
	}

	/**
	 * A view that only the drilled-down frame holds is revealed on its tab of the frame.
	 *
	 * <p>
	 * The view is displayed at no place within the window at all, so it is found solely by looking
	 * within the frame the show before it displayed: without that, it would be drilled down to as a
	 * second frame, which is what the length of the stack's path rules out.
	 * </p>
	 */
	public void testShowViewOnlyInsideTheFrame() {
		TLObject object = newObject();
		Recorder chain = new Recorder();

		ObjectNavigation.show(_root,
			targets(target(plainShow(HOME_VIEW), frameShow(FRAME), itemShow(DETAIL_VIEW))), object, chain);

		assertEquals("The tab holding the stack is displayed.", TAB_STACK, activeTab());
		assertEquals("The frame alone was pushed: the view it holds was revealed within it, not"
			+ " drilled down to as a further frame.", List.of(FRAME_VIEW), pushedViews());
		assertEquals("The tab of the frame holding the view is displayed.",
			FRAME_TAB_INNER, frameActiveTab());
		assertSame("The view on that tab received the object.", object,
			itemOf(frameInstance(DETAIL_VIEW, FRAME_TAB_INNER)));
		assertEquals("The chain continued with the displayed object.", List.of(object), chain._resumed);
	}

	/**
	 * A view the frame does not hold is still revealed at its place within the window.
	 */
	public void testFallBackToPlaceInWindow() {
		TLObject object = newObject();

		ObjectNavigation.show(_root,
			targets(target(plainShow(HOME_VIEW), frameShow(FRAME), itemShow(OTHER_VIEW))), object,
			new Recorder());

		assertEquals("The tab holding the view is displayed.", TAB_FIRST, activeTab());
		assertSame("The view displayed there received the object.", object,
			itemOf(instanceOf(OTHER_VIEW, TAB_FIRST)));
		assertEquals("The view was revealed where the window displays it, not drilled down to.",
			List.of(FRAME_VIEW), pushedViews());
	}

	/**
	 * Only a show following the one that displayed the frame looks inside it: on its own, a view is
	 * looked for within the window.
	 */
	public void testFrameContentNeedsThePrecedingShow() {
		ObjectNavigation.show(_root, targets(target(plainShow(HOME_VIEW), frameShow(FRAME))),
			newObject(), new Recorder());
		assertEquals(List.of(FRAME_VIEW), pushedViews());

		TLObject object = newObject();
		ObjectNavigation.show(_root, targets(showing(ITEM_VIEW)), object, new Recorder());

		assertEquals("The view was displayed where the window holds it.", TAB_SECOND, activeTab());
		assertSame(object, itemOf(instanceOf(ITEM_VIEW, TAB_SECOND)));
		assertNull("The tab of the frame was not opened.",
			frameInstance(ITEM_VIEW, FRAME_TAB_DETAIL));
	}

	/**
	 * An object of a type the application does not display is reported.
	 */
	public void testMissingTarget() {
		TLObject object = newObject();

		try {
			ObjectNavigation.show(_root, targets(), object, new Recorder());
			fail("A type without a display target cannot be displayed.");
		} catch (TopLogicException expected) {
			assertTrue(expected.getMessage(), expected.getMessage().contains("Shown"));
		}
	}

	/**
	 * A view that is displayed nowhere cannot be revealed: a frame to drill down to is named by its
	 * declaration.
	 */
	public void testUnmountedViewIsNotDisplayed() {
		TLObject object = newObject();

		try {
			ObjectNavigation.show(_root, targets(showing(ORPHAN_VIEW)), object, new Recorder());
			fail("The view is displayed nowhere.");
		} catch (TopLogicException expected) {
			assertTrue(expected.getMessage(), expected.getMessage().contains(ORPHAN_VIEW));
		}
	}

	/**
	 * A frame is drilled down to only within a stack.
	 */
	public void testFrameNeedsStack() {
		try {
			ObjectNavigation.show(_root, targets(target(frameShow(FRAME))), newObject(), new Recorder());
			fail("Nothing here holds a stack of drilled-down views.");
		} catch (TopLogicException expected) {
			assertTrue(expected.getMessage(), expected.getMessage().contains(FRAME));
		}
	}

	/**
	 * The frames of consecutive steps follow the frame graph of the stack: the path the display
	 * arrives at holds the frames of the declarations the steps name, with the parameters their
	 * bindings compute.
	 */
	public void testFrameChainFollowsGraph() {
		TLObject object = newObject();
		Recorder chain = new Recorder();

		ObjectNavigation.show(_root,
			targets(target(plainShow(HOME_VIEW), frameShow(FRAME), itemFrameShow(ORPHAN_FRAME))), object, chain);

		assertEquals(List.of(FRAME_VIEW, ORPHAN_VIEW), pushedViews());
		List<?> path = (List<?>) _root.resolveChannel(new ChannelRef(PATH_CHANNEL)).get();
		TileFrame orphan = (TileFrame) path.get(1);
		assertEquals(ORPHAN_FRAME, orphan.getFrameId());
		assertEquals(Map.of(ITEM_CHANNEL, object), orphan.getParams());
		assertEquals(List.of(object), chain._resumed);
	}

	/**
	 * A step naming a frame that does not follow the frame of the step before is reported.
	 */
	public void testFrameChainViolatingGraphIsReported() {
		try {
			ObjectNavigation.show(_root, targets(target(plainShow(HOME_VIEW), itemFrameShow(ORPHAN_FRAME))),
				newObject(), new Recorder());
			fail("The orphan frame follows the frame, not the initial view.");
		} catch (TopLogicException expected) {
			assertTrue(expected.getMessage(), expected.getMessage().contains(ORPHAN_FRAME));
		}
		assertEquals("Nothing is drilled down to.", List.of(), pushedViews());

		try {
			ObjectNavigation.show(_root, targets(target(plainShow(HOME_VIEW), frameShow(FRAME), frameShow(FRAME))),
				newObject(), new Recorder());
			fail("The frame does not follow itself.");
		} catch (TopLogicException expected) {
			assertTrue(expected.getMessage(), expected.getMessage().contains(FRAME));
		}
	}

	/**
	 * A step naming a frame without binding all of its parameters is reported.
	 */
	public void testFrameStepMissingParameterIsReported() {
		try {
			ObjectNavigation.show(_root,
				targets(target(plainShow(HOME_VIEW), frameShow(FRAME), frameShow(ORPHAN_FRAME))), newObject(),
				new Recorder());
			fail("The orphan frame holds the parameter item.");
		} catch (TopLogicException expected) {
			assertTrue(expected.getMessage(), expected.getMessage().contains(ITEM_CHANNEL));
		}
	}

	/**
	 * A display passing through several routes on its way to the object reports one history entry,
	 * for the place it arrives at.
	 */
	public void testDisplayIsOneHistoryEntry() {
		RouteManager routes = _root.getRouteManager();
		Watcher watcher = new Watcher();
		routes.register(watcher);
		// The page is loaded with an address the display reproduces.
		routes.adoptUrl("");
		routes.finishAdoption();
		List<String> urls = new ArrayList<>();
		List<Boolean> replaceFlags = new ArrayList<>();
		routes.setUrlChangeHandler((url, title, replace) -> {
			urls.add(url);
			replaceFlags.add(replace);
		});
		// Drilling down changes the route twice, as revealing an area and then writing the path do.
		_root.resolveChannel(new ChannelRef(PATH_CHANNEL)).addListener((sender, oldValue, newValue) -> {
			watcher.show("area");
			watcher.show("area/frame");
		});

		TLObject object = newObject();
		Recorder chain = new Recorder();
		ObjectNavigation.show(_root,
			targets(target(plainShow(HOME_VIEW), frameShow(FRAME), itemShow(ITEM_VIEW))), object, chain);

		assertEquals("The display took place.", List.of(object), chain._resumed);
		assertEquals(List.of("area/frame"), urls);
		assertEquals(List.of(Boolean.FALSE), replaceFlags);
	}

	/**
	 * A display failing on its way leaves the address bar following the display afterwards.
	 */
	public void testFailedDisplayEndsItsNavigation() {
		RouteManager routes = _root.getRouteManager();
		Watcher watcher = new Watcher();
		routes.register(watcher);
		// The page is loaded with an address the display reproduces.
		routes.adoptUrl("");
		routes.finishAdoption();
		List<String> urls = new ArrayList<>();
		routes.setUrlChangeHandler((url, title, replace) -> urls.add(url));

		try {
			ObjectNavigation.show(_root, targets(showing(ORPHAN_VIEW)), newObject(), new Recorder());
			fail("Nothing here holds a stack of drilled-down views.");
		} catch (TopLogicException expected) {
			// Expected.
		}

		watcher.show("elsewhere");
		assertEquals(List.of("elsewhere"), urls);
	}

	/**
	 * Nothing to display passes the surrounding command chain on unchanged.
	 */
	public void testNoInputPassesThrough() {
		ShowObjectAction action = newShowObjectAction();
		Recorder chain = new Recorder();

		action.execute(_root, null, chain);

		assertEquals(Collections.singletonList(null), chain._resumed);
		assertFalse(chain._aborted);
	}

	/**
	 * An empty selection is nothing to display either.
	 */
	public void testEmptySelectionPassesThrough() {
		ShowObjectAction action = newShowObjectAction();
		Recorder chain = new Recorder();
		List<Object> selection = List.of();

		action.execute(_root, selection, chain);

		assertEquals(List.of(selection), chain._resumed);
	}

	/**
	 * A participant of the window's routing whose route the test sets.
	 */
	private static final class Watcher implements RoutingParticipant {

		private final List<RouteChangeListener> _listeners = new ArrayList<>();

		private RouteSegment _segment;

		/**
		 * Displays the given route and reports the change.
		 */
		void show(String path) {
			_segment = new RouteSegment(path);
			for (RouteChangeListener listener : new ArrayList<>(_listeners)) {
				listener.onRouteChange(this, _segment);
			}
		}

		@Override
		public List<RoutePattern> declaredRoutes() {
			return List.of();
		}

		@Override
		public void activateRoute(RouteMatch match) {
			// Declares no route.
		}

		@Override
		public RouteSegment activeRouteSegment() {
			return _segment;
		}

		@Override
		public void addRouteChangeListener(RouteChangeListener listener) {
			_listeners.add(listener);
		}

		@Override
		public void removeRouteChangeListener(RouteChangeListener listener) {
			_listeners.remove(listener);
		}
	}

	/**
	 * A view behind a sidebar item whose entry is not drawn is not displayed: the show is refused
	 * with the message the select command gives, and no channel of the view is written - neither of
	 * one never displayed nor of one displayed before. Once the entry is drawn, the show works.
	 *
	 * <p>
	 * The entry is withheld through the control, as a visibility condition or an access check of the
	 * item does.
	 * </p>
	 */
	public void testShowRefusedForWithheldSidebarItem() throws Exception {
		ViewElement view = ViewLoader.getOrLoadView(ViewLoader.fullPath(SIDEBAR_VIEW));
		ViewContext root = new DefaultViewContext(new DefaultReactContext("", "test", new SSEUpdateQueue(),
			new ReactWindowRegistry("test")), SIDEBAR_VIEW);
		view.createControl(root);
		SidebarElement sidebarElement =
			(SidebarElement) ((ChildGroup.Elements) view.getChildGroups().get(0)).children().get(0);
		ReactSidebarControl sidebar =
			(ReactSidebarControl) root.getRevealRegistry().getContainer(sidebarElement, RevealPath.ROOT);
		RevealPath guardedPlace = RevealPath.ROOT.append(sidebarElement, SIDEBAR_GUARDED);
		ViewMounts mounts = ViewMounts.forRootView(SIDEBAR_VIEW);
		DisplayTargets targets = new DisplayTargets(List.of(showing(ITEM_VIEW)), () -> mounts);

		sidebar.setItemWithheld(SIDEBAR_GUARDED, true);
		assertRefused(root, targets, newObject());
		assertEquals(SIDEBAR_OPEN, sidebar.getActiveItemId());
		assertNull("The view behind the item was not displayed.",
			root.getRevealRegistry().getView(ITEM_VIEW, guardedPlace));

		ReactDialogManagerControl dialogs = new ReactDialogManagerControl(root);
		OpenDialogAction.openDialog(root, ViewLoader.fullPath(ORPHAN_VIEW), true, Map.of(), List.of());
		assertRefused(root, targets, newObject());
		assertEquals("The dialog stays open.", 1, dialogs.displayedChildren().size());

		sidebar.setItemWithheld(SIDEBAR_GUARDED, false);
		TLObject first = newObject();
		Recorder chain = new Recorder();
		ObjectNavigation.show(root, targets, first, chain);
		assertEquals(0, dialogs.displayedChildren().size());
		assertEquals(SIDEBAR_GUARDED, sidebar.getActiveItemId());
		ViewContext item = root.getRevealRegistry().getView(ITEM_VIEW, guardedPlace);
		assertSame(first, itemOf(item));
		assertEquals(List.of(first), chain._resumed);

		sidebar.selectItem(SIDEBAR_OPEN);
		sidebar.setItemWithheld(SIDEBAR_GUARDED, true);
		assertRefused(root, targets, newObject());
		assertEquals(SIDEBAR_OPEN, sidebar.getActiveItemId());
		assertSame("The view displayed before keeps its value.", first, itemOf(item));
	}

	/**
	 * A view displayed both on a tab and in a popover is opened in the popover when the request comes
	 * from neither: the popover shows it on top of the page, whereas opening the tab would replace
	 * what the user looks at.
	 */
	public void testOverlayPlaceWinsOverReplacingPlace() throws Exception {
		OverlayScenario scenario = new OverlayScenario();
		scenario._tabs.selectTab(TAB_FIRST);
		ViewContext caller = scenario._window.withScope(RevealPath.class,
			RevealPath.ROOT.append(scenario._tabBar, TAB_FIRST));

		TLObject object = newObject();
		Recorder chain = new Recorder();
		ObjectNavigation.show(caller, scenario._targets, object, chain);

		assertEquals("The page the user is on stays displayed.", TAB_FIRST, scenario._tabs.getActiveTabId());
		assertSame("The view in the popover received the object.", object,
			itemOf(scenario.popoverInstance()));
		assertNull("The tab holding the view was not opened.", scenario.tabInstance());
		assertEquals(List.of(object), chain._resumed);
	}

	/**
	 * A request coming from within the replacing container's content still opens the view there:
	 * the place sharing the longer way with the request wins, whether or not it replaces something.
	 */
	public void testNearerReplacingPlaceWinsOverOverlay() throws Exception {
		OverlayScenario scenario = new OverlayScenario();
		ViewContext caller = scenario._window.withScope(RevealPath.class,
			RevealPath.ROOT.append(scenario._tabBar, TAB_SECOND));

		TLObject object = newObject();
		ObjectNavigation.show(caller, scenario._targets, object, new Recorder());

		assertEquals(TAB_SECOND, scenario._tabs.getActiveTabId());
		assertSame(object, itemOf(scenario.tabInstance()));
		assertNull("The popover was not opened.", scenario.popoverInstance());
	}

	/**
	 * Of two places that both replace what is displayed and are equally near, the one found first
	 * is opened.
	 */
	public void testFirstReplacingPlaceWinsTie() {
		ViewContext caller = _root.withScope(RevealPath.class, RevealPath.ROOT.append(_tabBar, TAB_FIRST));

		ObjectNavigation.show(caller, targets(showing(ITEM_VIEW)), newObject(), new Recorder());

		assertEquals(TAB_SECOND, activeTab());
		assertNull(instanceOf(ITEM_VIEW, TAB_THIRD));
	}

	/**
	 * Following a link out of a dialog closes the dialog, since it would cover the place the object is
	 * displayed at.
	 */
	public void testDialogIsClosed() {
		withDialogs();
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		TLObject object = newObject();
		Recorder chain = new Recorder();

		ObjectNavigation.show(dialog, targets(showing(ITEM_VIEW)), object, chain);

		assertEquals("Without unsaved input, nothing is asked.", 0, openDialogs());
		assertEquals(List.of(DIALOG_VIEW), _closed);
		assertShown(object, chain);
	}

	/**
	 * Unsaved input of the dialog is asked about before anything happens, and saved on request.
	 */
	public void testDialogInputIsSaved() {
		withDialogs();
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		Input input = enter(dialog, "dialog");
		TLObject object = newObject();
		Recorder chain = new Recorder();

		ObjectNavigation.show(dialog, targets(showing(ITEM_VIEW)), object, chain);

		assertEquals("The question lies above the dialog.", 2, openDialogs());
		assertEquals(List.of("dialog"), asked());
		assertUntouched(chain);

		answerSave();

		assertTrue(input._saved);
		assertEquals(0, openDialogs());
		assertShown(object, chain);
	}

	/**
	 * Input the user discards does not keep the dialog open.
	 */
	public void testDialogInputIsDiscarded() {
		withDialogs();
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		Input input = enter(dialog, "dialog");
		TLObject object = newObject();
		Recorder chain = new Recorder();

		ObjectNavigation.show(dialog, targets(showing(ITEM_VIEW)), object, chain);
		answerDiscard();

		assertTrue(input._discarded);
		assertEquals(0, openDialogs());
		assertShown(object, chain);
	}

	/**
	 * A user who cancels the question is where they were: in the dialog, with their input, above the
	 * same page.
	 */
	public void testCancelLeavesEverything() {
		withDialogs();
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		Input input = enter(dialog, "dialog");
		Recorder chain = new Recorder();

		ObjectNavigation.show(dialog, targets(showing(ITEM_VIEW)), newObject(), chain);
		answerCancel();

		assertTrue("The input is kept.", input.isDirty());
		assertEquals("The dialog stays open.", 1, openDialogs());
		assertUntouched(chain);
		assertTrue("The chain is given up.", chain._aborted);
	}

	/**
	 * Input of the page and of the dialog is asked about in one question.
	 */
	public void testOneQuestionForPageAndDialog() {
		withDialogs();
		Input page = enter(firstPage(), "page");
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		Input input = enter(dialog, "dialog");
		TLObject object = newObject();
		Recorder chain = new Recorder();

		ObjectNavigation.show(dialog, targets(showing(ITEM_VIEW)), object, chain);

		assertEquals(List.of("dialog", "page"), asked());
		assertUntouched(chain);

		answerDiscard();

		assertTrue(page._discarded);
		assertTrue(input._discarded);
		assertEquals("There is no second question.", 0, openDialogs());
		assertShown(object, chain);
	}

	/**
	 * A dialog without input stays open as well when the user cancels the question about the page.
	 */
	public void testCancelForPageKeepsDialog() {
		withDialogs();
		Input page = enter(firstPage(), "page");
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		Recorder chain = new Recorder();

		ObjectNavigation.show(dialog, targets(showing(ITEM_VIEW)), newObject(), chain);
		assertEquals(List.of("page"), asked());
		answerCancel();

		assertTrue(page.isDirty());
		assertEquals(1, openDialogs());
		assertUntouched(chain);
	}

	/**
	 * Input of the page that is not given up on the way to the object is not asked about.
	 */
	public void testInputOfStayingPageIsNotAsked() {
		withDialogs();
		Input page = enter(firstPage(), "page");
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		enter(dialog, "dialog");
		TLObject object = newObject();

		ObjectNavigation.show(dialog, targets(showing(OTHER_VIEW)), object, new Recorder());
		assertEquals(List.of("dialog"), asked());
		answerDiscard();

		assertTrue("The page keeps its input.", page.isDirty());
		assertEquals(0, openDialogs());
		assertSame(object, itemOf(instanceOf(OTHER_VIEW, TAB_FIRST)));
	}

	/**
	 * Input of a frame that the way to the object drops is part of the one question.
	 */
	public void testOneQuestionForFrameAndDialog() {
		withDialogs();
		DisplayTargets targets =
			targets(target(plainShow(HOME_VIEW), frameShow(FRAME), itemFrameShow(ORPHAN_FRAME)));
		ObjectNavigation.show(_root, targets, newObject(), new Recorder());
		enter(registry().getView(ORPHAN_VIEW,
			framePlaceAt(1)), "frame");
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		enter(dialog, "dialog");
		TLObject object = newObject();
		Recorder chain = new Recorder();

		ObjectNavigation.show(dialog, targets, object, chain);
		assertEquals(List.of("dialog", "frame"), asked());
		answerDiscard();

		assertEquals(0, openDialogs());
		assertEquals(List.of(FRAME_VIEW, ORPHAN_VIEW), pushedViews());
		assertSame(object, itemOf(registry().getView(ORPHAN_VIEW, framePlaceAt(1))));
		assertEquals(List.of(object), chain._resumed);
	}

	/**
	 * All dialogs covering the page are closed, topmost first, after one question about all of them.
	 */
	public void testStackedDialogsAreClosed() {
		withDialogs();
		ViewContext lower = openDialog(_root, DIALOG_VIEW);
		enter(lower, "lower");
		ViewContext upper = openDialog(lower, ORPHAN_VIEW);
		enter(upper, "upper");
		TLObject object = newObject();
		Recorder chain = new Recorder();

		ObjectNavigation.show(upper, targets(showing(ITEM_VIEW)), object, chain);
		assertEquals(List.of("lower", "upper"), asked());
		answerDiscard();

		assertEquals(List.of(ORPHAN_VIEW, DIALOG_VIEW), _closed);
		assertEquals(0, openDialogs());
		assertShown(object, chain);
	}

	/**
	 * A target that opens as a dialog lies on top of the dialogs, which stay as they are.
	 */
	public void testDialogTargetClosesNothing() {
		withDialogs();
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		Input input = enter(dialog, "dialog");
		TLObject object = newObject();
		Recorder chain = new Recorder();

		ObjectNavigation.show(dialog, targets(target(
			new ShowStep(ORPHAN_VIEW, true, null, null, List.of(new Binding(ITEM_CHANNEL, null))))), object, chain);

		assertEquals(2, openDialogs());
		assertEquals(List.of(), _closed);
		assertTrue(input.isDirty());
		assertSame(object, itemOf(registry().getView(ORPHAN_VIEW, RevealPath.of(dialog).append(null, ORPHAN_VIEW))));
		assertEquals(List.of(object), chain._resumed);
	}

	/**
	 * An object displayed in a frame of an open dialog closes the dialogs above that one only. Input
	 * of the frame it replaces is part of the question.
	 */
	public void testTargetInOpenDialogKeepsIt() {
		withDialogs();
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		ViewContext inStack = registry().getView(HOME_VIEW, dialogPlace(TileStackElement.Config.INITIAL));
		DisplayTargets targets = targets(target(itemFrameShow(ORPHAN_FRAME)));
		ObjectNavigation.show(inStack, targets, newObject(), new Recorder());
		assertEquals("Nothing covers the frame.", 1, openDialogs());
		Input frame = enter(dialogFrame(), "frame");
		enter(openDialog(dialog, OTHER_VIEW), "above");
		TLObject object = newObject();
		Recorder chain = new Recorder();

		ObjectNavigation.show(inStack, targets, object, chain);
		assertEquals(List.of("above", "frame"), asked());
		answerDiscard();

		assertTrue(frame._discarded);
		assertEquals(List.of(OTHER_VIEW), _closed);
		assertEquals("The dialog displaying the object stays open.", 1, openDialogs());
		assertSame(object, itemOf(dialogFrame()));
		assertEquals(List.of(object), chain._resumed);
	}

	/**
	 * A frame of a dialog knows the dialog it is displayed in.
	 */
	public void testFrameKnowsItsDialog() {
		withDialogs();
		openDialog(_root, DIALOG_VIEW);
		ViewContext inStack = registry().getView(HOME_VIEW, dialogPlace(TileStackElement.Config.INITIAL));

		assertNotNull(inStack.getScope(DialogScope.class));
		assertNull("A frame of the page is in no dialog.", _root.getScope(DialogScope.class));
	}

	/**
	 * A dialog that must stay open refuses the display, which then changes nothing.
	 */
	public void testUnclosableDialogRefuses() {
		withDialogs();
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		dialog.getScope(DialogScope.class).handle().setClosable(false);
		openDialog(dialog, ORPHAN_VIEW);
		Recorder chain = new Recorder();

		try {
			ObjectNavigation.show(dialog, targets(showing(ITEM_VIEW)), newObject(), chain);
			fail("A dialog that is not closable covers the place.");
		} catch (TopLogicException expected) {
			assertEquals(com.top_logic.layout.view.command.I18NConstants.ERROR_DIALOG_COMMAND_RUNNING,
				expected.getErrorKey());
		}

		assertEquals("Also the closable dialog above stays.", 2, openDialogs());
		assertUntouched(chain);
	}

	/**
	 * An object that is displayed nowhere leaves the dialog open, and nothing is asked.
	 */
	public void testMissingTargetKeepsDialog() {
		withDialogs();
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		enter(dialog, "dialog");
		firstPage();
		Recorder chain = new Recorder();

		for (DisplayTargets targets : List.of(
			targets(),
			targets(showing(ORPHAN_VIEW)),
			targets(target(new ShowStep(OTHER_VIEW, false, null, null, List.of(new Binding("missing", null))))),
			targets(target(itemFrameShow(ORPHAN_FRAME))))) {
			try {
				ObjectNavigation.show(dialog, targets, newObject(), chain);
				fail("The object is displayed nowhere.");
			} catch (TopLogicException expected) {
				// Expected.
			}
			assertEquals("The dialog stays open, and nothing is asked.", 1, openDialogs());
			assertUntouched(chain);
		}
	}

	/**
	 * An object deleted while the user was asked is not displayed: they are told, and keep the dialog.
	 */
	public void testObjectDeletedWhileAsked() {
		withDialogs();
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		boolean[] valid = { true };
		TLObject object = deletable(valid);
		enter(dialog, "dialog")._onSave = () -> valid[0] = false;
		Recorder chain = new Recorder();

		ObjectNavigation.show(dialog, targets(showing(ITEM_VIEW)), object, chain);
		try {
			answerSave();
			fail("There is no object to display any more.");
		} catch (TopLogicException expected) {
			assertEquals(com.top_logic.layout.view.command.I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE,
				 expected.getErrorKey());
		}

		assertEquals("The dialog stays open, only the question is closed.", 1, openDialogs());
		assertUntouched(chain);
	}

	/**
	 * The same holds for a question about the page alone.
	 */
	public void testObjectDeletedWhileAskedAboutPage() {
		withDialogs();
		boolean[] valid = { true };
		TLObject object = deletable(valid);
		enter(firstPage(), "page")._onSave = () -> valid[0] = false;
		Recorder chain = new Recorder();

		ObjectNavigation.show(_root, targets(showing(ITEM_VIEW)), object, chain);
		try {
			answerSave();
			fail("There is no object to display any more.");
		} catch (TopLogicException expected) {
			assertEquals(com.top_logic.layout.view.command.I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE,
				 expected.getErrorKey());
		}
		assertUntouched(chain);
	}

	/**
	 * An object that exists as long as the given flag says.
	 */
	private TLObject deletable(boolean[] valid) {
		TLObject object = newObject();
		return (TLObject) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] { TLObject.class },
			(proxy, method, args) -> method.getName().equals("tValid") ? Boolean.valueOf(valid[0])
				: method.invoke(object, args));
	}

	/**
	 * Asserts that the page displays the given object on the tab {@link #TAB_SECOND}, and that the
	 * chain continued.
	 */
	private void assertShown(TLObject object, Recorder chain) {
		assertEquals(TAB_SECOND, activeTab());
		assertSame(object, itemOf(TAB_SECOND));
		assertEquals(List.of(object), chain._resumed);
		assertFalse(chain._aborted);
	}

	/**
	 * Asserts that no dialog was closed, the page displays what it displayed at the start, and the
	 * chain did not continue.
	 */
	private void assertUntouched(Recorder chain) {
		assertEquals(List.of(), _closed);
		assertEquals(TAB_FIRST, activeTab());
		assertEquals(List.of(), chain._resumed);
	}

	/**
	 * The view of the page displayed at the start. A tab creates its content when it is drawn or
	 * switched to, and nothing draws the page here.
	 */
	private ViewContext firstPage() {
		ReactTabBarControl tabs = (ReactTabBarControl) registry().getContainer(_tabBar, RevealPath.ROOT);
		tabs.revealChild(TAB_THIRD);
		tabs.revealChild(TAB_FIRST);
		return instanceOf(OTHER_VIEW, TAB_FIRST);
	}

	/** The view of the frame drilled down to in the stack of the {@link #DIALOG_VIEW}. */
	private ViewContext dialogFrame() {
		return registry().getView(ORPHAN_VIEW, dialogPlace(ReactTileStackControl.frameKey(0)));
	}

	/** The place the stack of the {@link #DIALOG_VIEW} opened from the page displays the given child at. */
	private static RevealPath dialogPlace(String key) {
		ViewElement dialogView;
		try {
			dialogView = ViewLoader.getOrLoadView(ViewLoader.fullPath(DIALOG_VIEW));
		} catch (ConfigurationException ex) {
			throw new AssertionError("The view of the dialog can be loaded.", ex);
		}
		UIElement stack = ((ChildGroup.Elements) dialogView.getChildGroups().get(0)).children().get(0);
		return RevealPath.ROOT.append(null, DIALOG_VIEW).append(stack, key);
	}

	/** The place of the frame at the given position of the stack of the page. */
	private RevealPath framePlaceAt(int position) {
		return RevealPath.ROOT.append(_tabBar, TAB_STACK).append(_stack, ReactTileStackControl.frameKey(position));
	}

	/**
	 * The window of the {@link #OVERLAY_VIEW}, displaying the {@link #ITEM_VIEW} on a tab and in a
	 * popover.
	 */
	private final class OverlayScenario {

		final ViewContext _window;

		final TabBarElement _tabBar;

		final ReactTabBarControl _tabs;

		final PopoverElement _popover;

		final DisplayTargets _targets;

		OverlayScenario() throws Exception {
			ViewElement view = ViewLoader.getOrLoadView(ViewLoader.fullPath(OVERLAY_VIEW));
			_window = new DefaultViewContext(new DefaultReactContext("", "test", new SSEUpdateQueue(),
				new ReactWindowRegistry("test")), OVERLAY_VIEW);
			view.createControl(_window);
			UIElement stack = ((ChildGroup.Elements) view.getChildGroups().get(0)).children().get(0);
			List<UIElement> children = ((ChildGroup.Elements) stack.getChildGroups().get(0)).children();
			_tabBar = (TabBarElement) children.get(0);
			_popover = (PopoverElement) children.get(1);
			_tabs = (ReactTabBarControl) _window.getRevealRegistry().getContainer(_tabBar, RevealPath.ROOT);
			ViewMounts mounts = ViewMounts.forRootView(OVERLAY_VIEW);
			_targets = new DisplayTargets(List.of(showing(ITEM_VIEW)), () -> mounts);
		}

		ViewContext tabInstance() {
			return _window.getRevealRegistry().getView(ITEM_VIEW, RevealPath.ROOT.append(_tabBar, TAB_SECOND));
		}

		ViewContext popoverInstance() {
			return _window.getRevealRegistry().getView(ITEM_VIEW,
				RevealPath.ROOT.append(_popover, PopoverElement.CONTENT_KEY));
		}
	}

	private static void assertRefused(ViewContext root, DisplayTargets targets, TLObject object) {
		Recorder chain = new Recorder();
		try {
			ObjectNavigation.show(root, targets, object, chain);
			fail("The view behind a withheld sidebar item must not be displayed.");
		} catch (TopLogicException expected) {
			assertEquals(com.top_logic.layout.react.I18NConstants.ERROR_NAVIGATION_NOT_AVAILABLE,
				expected.getErrorKey());
		}
		assertTrue("The chain did not continue.", chain._resumed.isEmpty());
	}

	private DisplayTargets targets(DisplayTarget... targets) {
		return new DisplayTargets(List.of(targets), _mounts);
	}

	/**
	 * A target displaying the given view with the shown object in its {@link #ITEM_CHANNEL}.
	 */
	private DisplayTarget showing(String viewRef) {
		return target(itemShow(viewRef));
	}

	/**
	 * A target displaying the given views in turn.
	 */
	private DisplayTarget target(ShowStep... shows) {
		return new DisplayTarget(_type, false, List.of(shows));
	}

	/**
	 * Displaying the given view with the shown object in its {@link #ITEM_CHANNEL}.
	 */
	private static ShowStep itemShow(String viewRef) {
		return new ShowStep(viewRef, false, null, null, List.of(new Binding(ITEM_CHANNEL, null)));
	}

	/**
	 * Drilling down to the frame of the given declaration, which holds no parameters.
	 */
	private static ShowStep frameShow(String frame) {
		return ShowStep.ofFrame(frame, List.of());
	}

	/**
	 * Drilling down to the frame of the given declaration with the shown object as its
	 * {@link #ITEM_CHANNEL} parameter.
	 */
	private static ShowStep itemFrameShow(String frame) {
		return ShowStep.ofFrame(frame, List.of(new Binding(ITEM_CHANNEL, null)));
	}

	/**
	 * Displaying the given view, which receives nothing.
	 */
	private static ShowStep plainShow(String viewRef) {
		return new ShowStep(viewRef, false, null, null, List.of());
	}

	private TLObject newObject() {
		return TransientObjectFactory.INSTANCE.createObject(_type, null);
	}

	private static ShowObjectAction newShowObjectAction() {
		ShowObjectAction.Config config = TypedConfiguration.newConfigItem(ShowObjectAction.Config.class);
		return (ShowObjectAction) new DefaultInstantiationContext(TestObjectNavigation.class).getInstance(config);
	}

	/**
	 * Test suite requiring the {@link TypeIndex} and the session resources the tab labels are
	 * resolved with.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestObjectNavigation.class,
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE, AttributeSettings.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE, ThemeFactory.Module.INSTANCE));
	}
}
