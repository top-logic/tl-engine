/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.DefaultFileManager;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.common.ReactAlertControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.layout.ReactSplitPanelControl;
import com.top_logic.layout.react.control.layout.ReactSplitPanelControl.ChildConstraint;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.overlay.ReactSnackbarControl.Variant;
import com.top_logic.layout.react.control.sidebar.ReactSidebarControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.layout.structure.OrientationAware.Orientation;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.ViewUnitControl;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.element.ReactAdaptiveDetailControl;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.util.Resources;

/**
 * Tests that a unit of the view failing while it is built replaces only itself with a placeholder,
 * and that the placeholder builds the unit again on request - for a referenced view, and for
 * contents built on demand: a navigation item, a tab, and the detail of a master-detail element
 * built anew after its selection changed.
 */
public class TestViewUnitControl extends BasicTestCase {

	/** The view embedding a working element and a view that fails while it is built. */
	private static final String OUTER_VIEW = "unit-outer.view.xml";

	/** The view referenced by {@link #OUTER_VIEW}, containing the {@link #BROKEN} probe. */
	private static final String BROKEN_VIEW = "unit-broken.view.xml";

	/** The view embedding a working element and a view file that does not exist. */
	private static final String MISSING_REF_VIEW = "unit-missing-ref.view.xml";

	/** The view file that does not exist. */
	private static final String MISSING_VIEW = "unit-missing.view.xml";

	/** A sidebar whose active start item fails while it is built. */
	private static final String SIDEBAR_VIEW = "unit-sidebar.view.xml";

	/** A tab bar whose active tab fails while it is built. */
	private static final String TABS_VIEW = "unit-tabs.view.xml";

	/** A master-detail element whose detail fails while it is built. */
	private static final String ADAPTIVE_VIEW = "unit-adaptive.view.xml";

	/** A master-detail element whose sides reference {@link #MINIMIZABLE_VIEW}. */
	private static final String ADAPTIVE_REF_VIEW = "unit-adaptive-ref.view.xml";

	/** A view showing a panel declared as minimizable. */
	private static final String MINIMIZABLE_VIEW = "unit-minimizable.view.xml";

	/** The selection channel of {@link #ADAPTIVE_VIEW} and {@link #ADAPTIVE_REF_VIEW}. */
	private static final String SELECTED = "selected";

	/** Name of the probe embedded directly in the outer views. */
	private static final String SIBLING = "sibling";

	/** Name of the probe in {@link #BROKEN_VIEW}. */
	private static final String BROKEN = "broken";

	/** The message of the failure of a {@link UnitProbe}. */
	private static final String FAILURE_MESSAGE = "Probe failure.";

	/** Names of the {@link UnitProbe}s failing when built. */
	static final Set<String> FAILING = new HashSet<>();

	/**
	 * Names of the {@link UnitProbe}s failing when built because they read a value the user must
	 * not read.
	 */
	static final Set<String> DENIED = new HashSet<>();

	/**
	 * Names of the {@link UnitProbe}s failing when built with a problem that has several messages
	 * for the user.
	 */
	static final Set<String> REFUSED = new HashSet<>();

	/** Names of the {@link UnitProbe}s built successfully, in build order. */
	static final List<String> BUILT = new ArrayList<>();

	private File _webapp;

	private FileManager _fileManagerBefore;

	private SSEUpdateQueue _sseQueue;

	private ReactControl _root;

	private ViewContext _viewContext;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		FAILING.clear();
		DENIED.clear();
		REFUSED.clear();
		BUILT.clear();

		_webapp = Files.createTempDirectory("tl-view-unit").toFile();
		File views = new File(_webapp, ViewLoader.VIEW_BASE_PATH.substring(1));
		views.mkdirs();
		write(views, OUTER_VIEW, "<view><stack>"
			+ "<test-unit-probe name='" + SIBLING + "'/>"
			+ "<view-ref view='" + BROKEN_VIEW + "'/>"
			+ "</stack></view>");
		write(views, BROKEN_VIEW, "<view><test-unit-probe name='" + BROKEN + "'/></view>");
		write(views, MISSING_REF_VIEW, "<view><stack>"
			+ "<test-unit-probe name='" + SIBLING + "'/>"
			+ "<view-ref view='" + MISSING_VIEW + "'/>"
			+ "</stack></view>");
		write(views, SIDEBAR_VIEW, "<view><sidebar active-item='" + BROKEN + "'><items>"
			+ "<nav-item id='" + BROKEN + "'><label><en>Broken</en></label>"
			+ "<test-unit-probe name='" + BROKEN + "'/></nav-item>"
			+ "<nav-item id='" + SIBLING + "'><label><en>Sibling</en></label>"
			+ "<test-unit-probe name='" + SIBLING + "'/></nav-item>"
			+ "</items></sidebar></view>");
		write(views, TABS_VIEW, "<view><tab-bar active-tab='" + BROKEN + "'><tabs>"
			+ "<tab id='" + BROKEN + "'><label><en>Broken</en></label>"
			+ "<test-unit-probe name='" + BROKEN + "'/></tab>"
			+ "<tab id='" + SIBLING + "'><label><en>Sibling</en></label>"
			+ "<test-unit-probe name='" + SIBLING + "'/></tab>"
			+ "</tabs></tab-bar></view>");
		write(views, ADAPTIVE_VIEW, "<view><channels><channel name='" + SELECTED + "'/></channels>"
			+ "<adaptive-detail selection='" + SELECTED + "'>"
			+ "<selector><test-unit-probe name='" + SIBLING + "'/></selector>"
			+ "<detail><test-unit-probe name='" + BROKEN + "'/></detail>"
			+ "</adaptive-detail></view>");
		write(views, ADAPTIVE_REF_VIEW, "<view><channels><channel name='" + SELECTED + "'/></channels>"
			+ "<adaptive-detail selection='" + SELECTED + "'>"
			+ "<selector><view-ref view='" + MINIMIZABLE_VIEW + "'/></selector>"
			+ "<detail><view-ref view='" + MINIMIZABLE_VIEW + "'/></detail>"
			+ "</adaptive-detail></view>");
		write(views, MINIMIZABLE_VIEW, "<view><panel minimizable='true' title='Panel'/></view>");
		_fileManagerBefore = FileManager.getInstanceOrNull();
		FileManager.setInstance(new DefaultFileManager(_webapp));

		_sseQueue = new SSEUpdateQueue();
	}

	@Override
	protected void tearDown() throws Exception {
		if (_root != null) {
			_root.cleanupTree();
			_root = null;
		}
		_viewContext = null;
		_sseQueue.shutdown();
		_sseQueue = null;
		FileManager.setInstance(_fileManagerBefore);
		FileUtilities.deleteR(_webapp);
		FAILING.clear();
		BUILT.clear();
		super.tearDown();
	}

	/**
	 * Tests that a working view is shown without a placeholder.
	 */
	public void testWorkingViewHasNoPlaceholder() {
		_root = build(OUTER_VIEW);

		assertEquals(List.of(SIBLING, BROKEN), BUILT);
		assertNull("A view built without failure shows no placeholder.", find(_root, ReactAlertControl.class));
	}

	/**
	 * Tests that a view failing while it is built is replaced by the placeholder, while the
	 * enclosing view is built and rendered. A user who is no administrator does not see the reason.
	 */
	public void testFailingViewIsReplacedByPlaceholder() {
		FAILING.add(BROKEN);

		_root = buildAsUser(OUTER_VIEW);
		render();

		assertEquals("The enclosing view is built.", List.of(SIBLING), BUILT);
		ReactAlertControl alert = find(_root, ReactAlertControl.class);
		assertNotNull("The failing view is replaced by a placeholder.", alert);
		assertEquals(Variant.ERROR, alert.getVariant());
		assertEquals(Resources.getInstance().getString(I18NConstants.ERROR_VIEW_NOT_DISPLAYED), alert.getTitle());
		assertFalse("A user who is no administrator does not see the reason: " + alert.getMessage(),
			alert.getMessage().contains(FAILURE_MESSAGE));
		assertFalse("A user who is no administrator does not see the view: " + alert.getMessage(),
			alert.getMessage().contains(BROKEN_VIEW));
		assertEquals("The placeholder offers to try again.", 1, alert.actions().size());
	}

	/**
	 * Tests that a view failing because a script reads a value the user must not read is replaced
	 * by a placeholder showing the message of that problem, also to a user who is no
	 * administrator, instead of an internal error.
	 */
	public void testReadDeniedShowsItsMessage() {
		DENIED.add(BROKEN);

		_root = buildAsUser(OUTER_VIEW);
		render();

		assertEquals("The enclosing view is built.", List.of(SIBLING), BUILT);
		ReactAlertControl alert = find(_root, ReactAlertControl.class);
		assertNotNull("The failing view is replaced by a placeholder.", alert);
		assertEquals(Resources.getInstance().getString(I18NConstants.ERROR_VIEW_NOT_DISPLAYED), alert.getTitle());
		assertEquals("The placeholder shows the message of the problem.",
			Resources.getInstance().getString(ReadDenied.INSTANCE.getErrorKey()), alert.getMessage());
		assertEquals("The placeholder offers to try again.", 1, alert.actions().size());

		DENIED.clear();
		retry(alert);
		assertEquals("Trying again builds the view.", List.of(SIBLING, BROKEN), BUILT);
	}

	/**
	 * Tests that the placeholder of a view failing with a problem the user is told about shows all
	 * messages of that problem.
	 */
	public void testAllReasonsOfAProblemAreShown() {
		REFUSED.add(BROKEN);

		_root = buildAsUser(OUTER_VIEW);

		ReactAlertControl alert = find(_root, ReactAlertControl.class);
		assertNotNull("The failing view is replaced by a placeholder.", alert);
		assertEquals("The object is incomplete. It has no owner.", alert.getMessage());
	}

	/**
	 * Tests that an administrator sees the view and the reason of the failure in the placeholder.
	 */
	public void testAdministratorSeesTheReason() {
		FAILING.add(BROKEN);

		_root = ThreadContext.withoutSecurityChecks(() -> {
			return build(OUTER_VIEW);
		});

		ReactAlertControl alert = find(_root, ReactAlertControl.class);
		assertNotNull(alert);
		assertTrue("An administrator sees the reason: " + alert.getMessage(),
			alert.getMessage().contains(FAILURE_MESSAGE));
		assertTrue("An administrator sees the view: " + alert.getMessage(),
			alert.getMessage().contains(BROKEN_VIEW));
	}

	/**
	 * Tests that trying again builds the view once its failure is gone, and shows the placeholder
	 * again as long as it persists.
	 */
	public void testRetryBuildsTheView() {
		FAILING.add(BROKEN);
		_root = build(OUTER_VIEW);
		render();

		retry(find(_root, ReactAlertControl.class));
		assertEquals("A view still failing is not built.", List.of(SIBLING), BUILT);
		ReactAlertControl alert = find(_root, ReactAlertControl.class);
		assertNotNull("A view still failing shows the placeholder again.", alert);

		FAILING.clear();
		retry(alert);
		render();

		assertEquals("Trying again builds the view.", List.of(SIBLING, BROKEN), BUILT);
		assertNull("The rebuilt view replaces the placeholder.", find(_root, ReactAlertControl.class));
		assertTrue("The replaced placeholder is disposed.", alert.isDisposed());
	}

	/**
	 * Tests that a view that cannot be loaded is shown as the load error placeholder: naming the
	 * view and the reason to everybody, without offering to try again.
	 */
	public void testLoadErrorShowsLoadPlaceholder() {
		_root = buildAsUser(MISSING_REF_VIEW);
		render();

		assertEquals(List.of(SIBLING), BUILT);
		ReactAlertControl alert = find(_root, ReactAlertControl.class);
		assertNotNull("The view that cannot be loaded is replaced by a placeholder.", alert);
		assertEquals(Resources.getInstance().getString(I18NConstants.ERROR_VIEW_NOT_LOADED), alert.getTitle());
		assertTrue("The placeholder names the view: " + alert.getMessage(),
			alert.getMessage().contains(MISSING_VIEW));
		assertTrue("A load error offers no retry.", alert.actions().isEmpty());
	}

	/**
	 * Tests that a navigation item failing while it is built as the active start item leaves the
	 * window intact: the state of the window is written completely, with the placeholder in place of
	 * the item's content, and the other items work.
	 */
	public void testFailingStartItemOfSidebar() {
		FAILING.add(BROKEN);
		_root = build(SIDEBAR_VIEW);
		render();

		writtenState();
		assertNotNull("The failing item shows a placeholder.", find(_root, ReactAlertControl.class));

		find(_root, ReactSidebarControl.class).selectItem(SIBLING);
		writtenState();
		assertEquals("Another item works.", List.of(SIBLING), BUILT);
		assertNull("The other item shows its content.", find(_root, ReactAlertControl.class));
	}

	/**
	 * Tests that a tab failing while it is built as the active tab leaves the window intact: the
	 * state of the window is written completely, and the other tabs work.
	 */
	public void testFailingActiveTab() {
		FAILING.add(BROKEN);
		_root = build(TABS_VIEW);
		render();

		writtenState();
		assertNotNull("The failing tab shows a placeholder.", find(_root, ReactAlertControl.class));

		find(_root, ReactTabBarControl.class).selectTab(SIBLING);
		writtenState();
		assertEquals("Another tab works.", List.of(SIBLING), BUILT);
		assertNull("The other tab shows its content.", find(_root, ReactAlertControl.class));
	}

	/**
	 * Tests that a detail of a master-detail element failing while it is built anew after the
	 * selection changed replaces only the detail, and is built on request once the failure is gone.
	 */
	public void testFailingDetailAfterSelectionChange() {
		DisplayClassModel display = DisplayClassModel.forCurrentSubSession();
		DisplayClass displayBefore = display.getDisplayClass();
		// On a narrow viewport, a selection change replaces the selector by the detail.
		display.setDisplayClass(DisplayClass.COMPACT);
		try {
			FAILING.add(BROKEN);
			_root = build(ADAPTIVE_VIEW);
			render();
			assertEquals(List.of(SIBLING), BUILT);

			ViewChannel selection = _viewContext.resolveChannel(new ChannelRef(SELECTED));
			selection.set("item");
			writtenState();
			ReactAlertControl alert = find(_root, ReactAlertControl.class);
			assertNotNull("The failing detail shows a placeholder.", alert);
			assertEquals(List.of(SIBLING), BUILT);

			FAILING.clear();
			retry(alert);
			writtenState();
			assertEquals("Trying again builds the detail.", List.of(SIBLING, BROKEN), BUILT);
			assertNull(find(_root, ReactAlertControl.class));

			selection.set(null);
			writtenState();
			assertEquals("The selector kept behind the detail is shown again, not built anew.",
				List.of(SIBLING, BROKEN), BUILT);
		} finally {
			display.setDisplayClass(displayBefore);
		}
	}

	/**
	 * Tests that the compact presentation of a master-detail element keeps its selector while the
	 * detail is displayed, displays the very same selector again when the selection is dropped, and
	 * disposes of it with the element.
	 */
	public void testCompactKeepsSelector() {
		FAILING.clear();
		inDisplayClass(DisplayClass.COMPACT, () -> {
			_root = build(ADAPTIVE_VIEW);
			render();
			ReactAdaptiveDetailControl adaptive = find(_root, ReactAdaptiveDetailControl.class);
			List<ReactControl> shown = adaptive.visibleChildren();
			assertEquals(1, shown.size());
			ReactControl selector = shown.get(0);

			ViewChannel selection = _viewContext.resolveChannel(new ChannelRef(SELECTED));
			selection.set("item");
			writtenState();
			assertTrue("The selector stays a child of the element.", adaptive.displayedChildren().contains(selector));
			assertFalse("The selector is covered by the detail.", adaptive.visibleChildren().contains(selector));
			assertFalse(selector.isDisposed());
			assertTrue("The kept selector stays displayed.", selector.isAttached());

			List<ReactControl> detail = adaptive.visibleChildren();
			selection.set("other");
			writtenState();
			assertTrue(adaptive.displayedChildren().contains(selector));
			assertEquals("The detail follows the channel and is kept.", detail, adaptive.visibleChildren());
			assertFalse(detail.get(0).isDisposed());

			selection.set(null);
			writtenState();
			assertEquals("The same selector is shown again.", List.of(selector), adaptive.visibleChildren());
			assertEquals(List.of(selector), adaptive.displayedChildren());
			assertFalse(selector.isDisposed());
			assertEquals("The selector is built once.", 1, BUILT.stream().filter(SIBLING::equals).count());

			_root.cleanupTree();
			_root = null;
			assertTrue("The selector is disposed of with the element.", selector.isDisposed());
		});
	}

	/**
	 * Tests that a change of the display class builds the presentation of the new class with the same
	 * selector and detail, and disposes of the split of the former one only.
	 */
	public void testDisplayClassChangeKeepsSelectorAndDetail() {
		inDisplayClass(DisplayClass.COMPACT, () -> {
			_root = build(ADAPTIVE_VIEW);
			render();
			ReactAdaptiveDetailControl adaptive = find(_root, ReactAdaptiveDetailControl.class);
			ReactControl selector = adaptive.visibleChildren().get(0);
			ViewChannel selection = _viewContext.resolveChannel(new ChannelRef(SELECTED));
			selection.set("item");
			writtenState();
			ReactControl detail = adaptive.visibleChildren().get(0);

			DisplayClassModel.forCurrentSubSession().setDisplayClass(DisplayClass.REGULAR);
			writtenState();
			ReactControl split = adaptive.visibleChildren().get(0);
			assertEquals(List.of(split), adaptive.displayedChildren());
			assertEquals(List.of(selector, detail), split.displayedChildren());

			DisplayClassModel.forCurrentSubSession().setDisplayClass(DisplayClass.COMPACT);
			writtenState();
			assertTrue(split.isDisposed());
			List<ReactControl> compactAgain = adaptive.displayedChildren();
			assertEquals("The detail, and the selector behind it.", Set.of(detail, selector), Set.copyOf(compactAgain));
			assertEquals(List.of(detail), adaptive.visibleChildren());
			assertTrue(compactAgain.stream().noneMatch(ReactControl::isDisposed));
		});
	}

	/**
	 * Tests that a panel included with a view reference frees the pane of the split panel it
	 * stands in when it leaves its place, just like a panel standing in the pane itself.
	 */
	public void testIncludedPanelFreesItsPane() {
		ViewContext context = new DefaultViewContext(new PageContext(_sseQueue), "unit-split");
		ReactPanelControl panel = new ReactPanelControl(context, "Panel",
			new ReactTextControl(context, "content"), null, null, true, false, false);
		ReactSplitPanelControl split = new ReactSplitPanelControl(context, Orientation.VERTICAL, true);
		split.addChild(new ViewUnitControl(context, ctx -> panel), ChildConstraint.percent(50));
		split.addChild(new ReactTextControl(context, SIBLING), ChildConstraint.percent(50));
		_root = split;
		assertFalse(paneHidden(split, 0));

		panel.setDetached(true);
		assertTrue("The pane of the included panel leaves the layout.", paneHidden(split, 0));
		assertFalse(paneHidden(split, 1));

		panel.setDetached(false);
		assertFalse("The pane comes back with the panel.", paneHidden(split, 0));
	}

	/**
	 * Tests that a panel included with a view reference learns that it is shown alone, also after the
	 * unit was built anew, and offers to minimize it again when it is not alone any longer.
	 */
	public void testContentShownAlone() {
		ViewContext context = new DefaultViewContext(new PageContext(_sseQueue), "unit-alone");
		List<ReactPanelControl> built = new ArrayList<>();
		ViewUnitControl inner = new ViewUnitControl(context, ctx -> {
			ReactPanelControl panel = new ReactPanelControl(ctx, "Panel",
				new ReactTextControl(ctx, "content"), null, null, true, false, false);
			built.add(panel);
			return panel;
		});
		ViewUnitControl unit = new ViewUnitControl(context, ctx -> inner);
		_root = unit;
		assertEquals(Boolean.TRUE, offersMinimize(built.get(0)));

		unit.setShownAlone(true);
		assertEquals(Boolean.FALSE, offersMinimize(built.get(0)));

		inner.rebuild();
		assertEquals(2, built.size());
		assertEquals(Boolean.FALSE, offersMinimize(built.get(1)));

		unit.setShownAlone(false);
		assertEquals(Boolean.TRUE, offersMinimize(built.get(1)));
		inner.rebuild();
		assertEquals(Boolean.TRUE, offersMinimize(built.get(2)));
	}

	/**
	 * Tests that the referenced list and detail of a master-detail element offer to minimize them only
	 * while they stand side by side, also when their view is built anew.
	 */
	public void testReferencedSidesShownAlone() {
		inDisplayClass(DisplayClass.COMPACT, () -> {
			_root = build(ADAPTIVE_REF_VIEW);
			render();
			ReactAdaptiveDetailControl adaptive = find(_root, ReactAdaptiveDetailControl.class);
			assertEquals(Boolean.FALSE, offersMinimize(find(adaptive.visibleChildren().get(0), ReactPanelControl.class)));

			_viewContext.resolveChannel(new ChannelRef(SELECTED)).set("item");
			ViewUnitControl detail = find(adaptive.visibleChildren().get(0), ViewUnitControl.class);
			assertEquals(Boolean.FALSE, offersMinimize(find(detail, ReactPanelControl.class)));
			detail.rebuild();
			assertEquals(Boolean.FALSE, offersMinimize(find(detail, ReactPanelControl.class)));

			DisplayClassModel.forCurrentSubSession().setDisplayClass(DisplayClass.REGULAR);
			assertEquals(Boolean.TRUE, offersMinimize(find(detail, ReactPanelControl.class)));
			detail.rebuild();
			assertEquals(Boolean.TRUE, offersMinimize(find(detail, ReactPanelControl.class)));
		});
	}

	/**
	 * Tests that the pane of a minimized panel opens when building the unit anew fails: the placeholder
	 * could not be opened again.
	 */
	public void testPlaceholderOpensThePane() {
		ViewContext context = new DefaultViewContext(new PageContext(_sseQueue), "unit-placeholder");
		boolean[] fails = { false };
		ViewUnitControl unit = new ViewUnitControl(context, ctx -> {
			if (fails[0]) {
				throw new IllegalStateException(FAILURE_MESSAGE);
			}
			return new ReactPanelControl(ctx, "Panel",
				new ReactTextControl(ctx, "content"), null, null, true, false, false);
		});
		ReactSplitPanelControl split = new ReactSplitPanelControl(context, Orientation.VERTICAL, true);
		split.addChild(unit, ChildConstraint.percent(50));
		split.addChild(new ReactTextControl(context, SIBLING), ChildConstraint.percent(50));
		_root = split;
		find(unit, ReactPanelControl.class).executeCommand(ReactPanelControl.TOGGLE_MINIMIZE_COMMAND, Map.of());
		assertEquals(Boolean.TRUE, pane(split, 0).get("collapsed"));

		unit.rebuild();
		assertEquals("The same panel stays minimized.", Boolean.TRUE, pane(split, 0).get("collapsed"));

		fails[0] = true;
		unit.rebuild();
		assertNotNull(find(unit, ReactAlertControl.class));
		assertFalse(Boolean.TRUE.equals(pane(split, 0).get("collapsed")));
	}

	private static Object offersMinimize(ReactPanelControl panel) {
		try {
			return ((Map<?, ?>) JSON.fromString(panel.stateAsJSON())).get("showMinimize");
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state of the panel is not JSON.", ex);
		}
	}

	private static boolean paneHidden(ReactSplitPanelControl split, int index) {
		return Boolean.TRUE.equals(pane(split, index).get("hidden"));
	}

	private static Map<?, ?> pane(ReactSplitPanelControl split, int index) {
		try {
			Map<?, ?> state = (Map<?, ?>) JSON.fromString(split.stateAsJSON());
			return (Map<?, ?>) ((List<?>) state.get("children")).get(index);
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state of the split panel is not JSON.", ex);
		}
	}

	private static void inDisplayClass(DisplayClass displayClass, Runnable test) {
		DisplayClassModel display = DisplayClassModel.forCurrentSubSession();
		DisplayClass displayBefore = display.getDisplayClass();
		display.setDisplayClass(displayClass);
		try {
			test.run();
		} finally {
			display.setDisplayClass(displayBefore);
		}
	}

	/**
	 * The state of the window, as written to the client: it must be a complete JSON document.
	 */
	private Map<?, ?> writtenState() {
		try {
			return (Map<?, ?>) JSON.fromString(_root.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state of the window is not written completely.", ex);
		}
	}

	private ReactControl build(String view) {
		String path = ViewLoader.fullPath(view);
		ReactContext reactContext = new PageContext(_sseQueue);
		ViewContext viewContext = new DefaultViewContext(reactContext, path);
		_viewContext = viewContext;
		try {
			return ViewUnitControl.forView(viewContext, path, ViewLoader.getOrLoadView(path));
		} catch (Exception ex) {
			throw new AssertionError("Cannot load the view.", ex);
		}
	}

	/**
	 * Builds the view with the security checks of a user who is no administrator: the test itself
	 * runs in a system context.
	 */
	private ReactControl buildAsUser(String view) {
		return ThreadContext.withSecurityChecks(true, () -> {
			assertFalse("Built for a user who is no administrator.", ThreadContext.isAdmin());
			return build(view);
		});
	}

	private void render() {
		_root.attach();
		try {
			_root.write(new TagWriter());
		} catch (IOException ex) {
			throw new AssertionError("Cannot render the view.", ex);
		}
	}

	private static void retry(ReactAlertControl alert) {
		ReactButtonControl button = (ReactButtonControl) alert.actions().get(0);
		button.executeCommand(ReactButtonControl.CMD_CLICK, Map.of());
	}

	private static <T> T find(ReactControl control, Class<T> kind) {
		if (kind.isInstance(control)) {
			return kind.cast(control);
		}
		for (ReactControl child : control.displayedChildren()) {
			T result = find(child, kind);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private static void write(File dir, String name, String content) throws IOException {
		Files.writeString(new File(dir, name).toPath(), content, StandardCharsets.UTF_8);
	}

	/**
	 * Element standing for any content of a view, failing while it is built when its name is among
	 * the {@link TestViewUnitControl#FAILING} ones.
	 */
	public static class UnitProbe implements UIElement {

		/**
		 * Configuration of a {@link UnitProbe}.
		 */
		@TagName("test-unit-probe")
		public interface Config extends UIElement.Config {

			@Override
			@ClassDefault(UnitProbe.class)
			Class<? extends UIElement> getImplementationClass();

			/**
			 * The name of the probe.
			 */
			@Name("name")
			@Mandatory
			String getName();
		}

		private final String _name;

		/**
		 * Creates a {@link UnitProbe}.
		 */
		@CalledByReflection
		public UnitProbe(InstantiationContext context, Config config) {
			_name = config.getName();
		}

		@Override
		public IReactControl createControl(ViewContext context) {
			if (FAILING.contains(_name)) {
				throw new IllegalStateException(FAILURE_MESSAGE);
			}
			if (DENIED.contains(_name)) {
				throw ReadDenied.INSTANCE;
			}
			if (REFUSED.contains(_name)) {
				throw CommandErrors.error(ResKey.text("The object is incomplete."),
					List.of(ResKey.text("It has no owner.")));
			}
			BUILT.add(_name);
			return new ReactStackControl(context, List.of());
		}
	}

	private static final class PageContext extends DefaultReactContext {

		PageContext(SSEUpdateQueue sseQueue) {
			super("", "test", sseQueue, new ReactWindowRegistry("test"));
		}

		@Override
		public ModelScope getModelScope() {
			return null;
		}
	}

	/**
	 * The suite of tests: the view elements are found through the type index, the placeholder
	 * resolves its texts and its theme icon.
	 */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(TestViewUnitControl.class,
			TypeIndex.Module.INSTANCE, ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
			CommandCliqueService.Module.INSTANCE));
	}
}
