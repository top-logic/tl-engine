/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.security;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import junit.framework.Test;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.DisplayUnit;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.CollapsibleChild.CollapseContainer;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl.ExpansionState;
import com.top_logic.layout.react.control.layout.ReactSplitPanelControl;
import com.top_logic.layout.react.control.layout.ReactSplitPanelControl.ChildConstraint;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.structure.OrientationAware.Orientation;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelCondition;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DerivedViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.element.ContentControls;
import com.top_logic.layout.view.security.AccessChecks;
import com.top_logic.layout.view.security.AccessControl;
import com.top_logic.layout.view.security.AccessGuardControl;
import com.top_logic.layout.view.security.UnitAccess;
import com.top_logic.layout.view.security.UnitAccess.Display;
import com.top_logic.layout.view.security.WithAccessControl;
import com.top_logic.model.TLObject;

/**
 * Tests which content an {@link AccessGuardControl} keeps, and that content never hears of an object
 * the check did not allow.
 */
public class TestAccessGuardControl extends AbstractModelAccessTest {

	/** Name of the operation the unit checks. */
	private static final String READ = "Read";

	/** Channel a derived channel was declared on before the guard was built. */
	private static final String OBJECT = "object";

	/** Channel derived from {@link #OBJECT}, declared after {@link #_derived}. */
	private static final String CHECKED = "checked";

	/** The state field of a panel holding its {@link ExpansionState}. */
	private static final String EXPANSION_STATE = "expansionState";

	/** The state field of a panel telling whether it offers to be minimized. */
	private static final String SHOW_MINIMIZE = "showMinimize";

	/** The state field of a split panel holding its panes. */
	private static final String PANES = "children";

	/** The field of a pane telling whether it is collapsed. */
	private static final String PANE_COLLAPSED = "collapsed";

	/** The field of a pane holding its size. */
	private static final String PANE_SIZE = "size";

	private DefaultViewChannel _object;

	private DefaultViewChannel _shown;

	private DerivedViewChannel _derived;

	private DerivedViewChannel _checked;

	private ViewContext _context;

	/** The values the content heard, by channel. */
	private List<String> _heard;

	private List<ReactControl> _built;

	/** Creates the content of the guard. */
	private Function<ViewContext, ReactControl> _factory;

	private AccessGuardControl _guard;

	/** A project {@link #_responsible} may read, like {@link #_project}. */
	private TLObject _ownProject;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_ownProject = newOwnProject("own");
		_object = new DefaultViewChannel(OBJECT);
		_shown = new DefaultViewChannel("shown");
		_shown.set(Boolean.TRUE);
		_derived = derived("derived");
		_checked = derived(CHECKED);
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_context.registerChannel(OBJECT, _object);
		_context.registerChannel(CHECKED, _checked);
		_heard = new ArrayList<>();
		_built = new ArrayList<>();
		_factory = context -> ContentControls.toControl(List.of(), context);
		_object.set(_project);
	}

	@Override
	protected void tearDown() throws Exception {
		if (_guard != null) {
			_guard.cleanupTree();
		}
		super.tearDown();
	}

	private DerivedViewChannel derived(String name) {
		DerivedViewChannel result = new DerivedViewChannel(name);
		result.bind(List.of(_object), args -> args[0]);
		return result;
	}

	/** Displayed content hears nothing of an object the user may not read. */
	public void testDisplayedContentHearsNoRefusedObject() throws Exception {
		ReactControl content = displayed(OBJECT, "$object");

		_object.set(_otherProject);
		assertEquals(List.of(), _heard);
		assertTrue(content.isDisposed());
		assertEquals(Display.DENIED, _guard.getDisplay());
		assertNotNull("The placeholder is shown.", _guard.getActive());
		assertTrue(_guard.getActive().isAttached());

		_object.set(_project);
		assertEquals(Display.CONTENT, _guard.getDisplay());
		assertEquals("The content is built anew.", 2, _built.size());
	}

	/** The same for a check reading a channel derived from the one the content depends on. */
	public void testCheckOfDerivedChannel() throws Exception {
		ReactControl content = displayed(CHECKED, "$checked");

		_object.set(_otherProject);
		assertEquals(List.of(), _heard);
		assertTrue(content.isDisposed());
		assertEquals(Display.DENIED, _guard.getDisplay());
	}

	/** Displayed content stays, and follows the new object, if the check allows both objects. */
	public void testAllowedForBothObjects() throws Exception {
		for (String checked : List.of(OBJECT, CHECKED)) {
			ReactControl content = displayed(checked, "$" + checked);
			_heard.clear();

			_object.set(_ownProject);
			assertSame(content, _guard.getActive());
			assertFalse(content.isDisposed());
			assertEquals(List.of("derived=own", "object=own"), _heard);

			_object.set(_project);
			assertSame(content, _guard.getActive());
			_guard.cleanupTree();
			_built.clear();
		}
	}

	/** Content is kept while only the condition fails, and displayed again. */
	public void testKeptWhileHidden() throws Exception {
		ReactControl content = displayed(OBJECT, "$object");

		_shown.set(Boolean.FALSE);
		assertEquals(Display.EMPTY, _guard.getDisplay());
		assertNotSame(content, _guard.getActive());
		assertFalse(content.isAttached());
		assertFalse(content.isDisposed());

		_shown.set(Boolean.TRUE);
		assertSame(content, _guard.getActive());
		assertTrue(content.isAttached());
		assertEquals(1, _built.size());
	}

	/** Kept content is disposed with the guard. */
	public void testKeptContentDisposedWithGuard() throws Exception {
		ReactControl content = displayed(OBJECT, "$object");
		_shown.set(Boolean.FALSE);
		_guard.cleanupTree();
		assertTrue(content.isDisposed());
	}

	/**
	 * Kept content hears nothing of another object, whether the user may read it or not: nobody
	 * checks it while the unit is hidden.
	 */
	public void testKeptContentHearsNoOtherObject() throws Exception {
		for (String checked : List.of(OBJECT, CHECKED)) {
			for (TLObject other : List.of(_otherProject, _ownProject)) {
				ReactControl content = displayed(checked, "$" + checked);
				_shown.set(Boolean.FALSE);

				_object.set(other);
				assertEquals(List.of(), _heard);
				assertTrue("Retired at once.", content.isDisposed());

				_shown.set(Boolean.TRUE);
				assertEquals(other == _ownProject ? Display.CONTENT : Display.DENIED, _guard.getDisplay());
				assertNotSame(content, _guard.getActive());
				_guard.cleanupTree();
				_built.clear();
				_object.set(_project);
			}
		}
	}

	/** Content is retired when the new object is the reason for the condition to fail. */
	public void testObjectFailsCondition() throws Exception {
		ChannelCondition isProject = ChannelCondition.of(() -> _object.get() != _ownProject, List.of(_object));
		ReactControl content = display(OBJECT, "$object", isProject);

		_object.set(_ownProject);
		assertEquals(List.of(), _heard);
		assertTrue(content.isDisposed());
		assertEquals(Display.EMPTY, _guard.getDisplay());
	}

	/** Content is retired when the expression of the check fails for the new object. */
	public void testFailingExpression() throws Exception {
		ReactControl content = displayed(OBJECT, "$object.get(`TestViewModelAccess:Project#name`) == 'own' "
			+ "? throw('No object.') : $object");
		_shown.set(Boolean.FALSE);

		_object.set(_ownProject);
		assertEquals(List.of(), _heard);
		assertTrue(content.isDisposed());
	}

	/** Kept content is not displayed again if the user lost the right meanwhile. */
	public void testRightLostWhileHidden() throws Exception {
		ReactControl content = displayed(OBJECT, "$object");
		_shown.set(Boolean.FALSE);
		loseRight();
		assertFalse("No check while the unit is hidden.", content.isDisposed());

		_shown.set(Boolean.TRUE);
		assertTrue(content.isDisposed());
		assertNotSame(Display.CONTENT, _guard.getDisplay());
	}

	/** Displayed content is retired as soon as the check refuses it. */
	public void testRightLostWhileDisplayed() throws Exception {
		ReactControl content = displayed(OBJECT, "$object");
		loseRight();
		// Attaching decides anew, as every commit does in a window.
		_guard.detach();
		_guard.attach();
		assertTrue(content.isDisposed());
		assertNotSame(Display.CONTENT, _guard.getDisplay());
	}

	/** Refused content that fails to be disposed does not leave the guard believing it is displayed. */
	public void testRefusedContentFailsToBeDisposed() throws Exception {
		ReactControl content = displayed(OBJECT, "$object");
		RuntimeException failure = new RuntimeException("Expected in test.");
		content.addCleanupAction(() -> {
			throw failure;
		});

		try {
			_object.set(_otherProject);
			fail("The failure is reported.");
		} catch (RuntimeException ex) {
			assertSame(failure, ex);
		}
		assertTrue(content.isDisposed());
		assertEquals(List.of(), _heard);
		assertNotSame(Display.CONTENT, _guard.getDisplay());

		_object.set(_project);
		_guard.detach();
		_guard.attach();
		assertEquals(Display.CONTENT, _guard.getDisplay());
		assertSame("The content is built anew.", _built.get(1), _guard.getActive());
	}

	/**
	 * A panel displayed again after it was kept takes over the state of its area and still collapses
	 * in it. While it is kept, it reports nothing to the area.
	 */
	public void testKeptPanelCollapsesAgain() throws Exception {
		Area area = new Area();
		ReactPanelControl panel = displayedPanel(area);
		toggleMinimize(panel);
		assertTrue("Collapses in the area of the guard.", area._collapsed);

		_shown.set(Boolean.FALSE);
		area._reports.clear();
		toggleMinimize(panel);
		toggleMinimize(panel);
		panel.setDetached(true);
		panel.setDetached(false);
		assertEquals("Kept content does not hold on to the area.", List.of(), area._reports);
		assertTrue("The choice of the user stays.", area._collapsed);

		_shown.set(Boolean.TRUE);
		assertSame(panel, _guard.getActive());
		assertTrue("Displayed as the area is laid out.", isMinimized(panel));
		toggleMinimize(panel);
		assertFalse("Expands in the area again.", area._collapsed);
		toggleMinimize(panel);
		assertTrue("Collapses in the area again.", area._collapsed);
	}

	/**
	 * A panel shown elsewhere leaves the area while it is displayed only: what is displayed in its
	 * place gets the area.
	 */
	public void testKeptPanelShownElsewhere() throws Exception {
		Area area = new Area();
		ReactPanelControl panel = displayedPanel(area);
		panel.setDetached(true);
		area.requestSize(100, DisplayUnit.PIXEL);
		assertTrue(area._hidden);

		_shown.set(Boolean.FALSE);
		assertFalse(area._hidden);
		assertFalse("The size was asked for by the panel.", area._requested);

		_shown.set(Boolean.TRUE);
		assertSame(panel, _guard.getActive());
		assertTrue("The panel is still shown elsewhere.", area._hidden);
	}

	/**
	 * Content given up lets go of the area, and content built later starts in the area as the user
	 * left it.
	 */
	public void testContentBuiltLaterCollapses() throws Exception {
		Area area = new Area();
		ReactPanelControl panel = displayedPanel(area);
		toggleMinimize(panel);

		_object.set(_otherProject);
		assertEquals(Display.DENIED, _guard.getDisplay());
		area._reports.clear();
		toggleMinimize(panel);
		assertEquals("Retired content does not hold on to the area.", List.of(), area._reports);

		_object.set(_project);
		ReactPanelControl later = (ReactPanelControl) _guard.getActive();
		assertNotSame(panel, later);
		assertTrue("Starts collapsed.", isMinimized(later));
		toggleMinimize(later);
		assertFalse("Expands in the area.", area._collapsed);
	}

	/**
	 * In a split panel, the pane stays as the user left it while the content is kept, opens for the
	 * placeholder, and is collapsed again with the content built when the object is allowed again.
	 */
	public void testInSplitPanel() throws Exception {
		_factory = TestAccessGuardControl::panel;
		ReactPanelControl panel = (ReactPanelControl) displayed(OBJECT, "$object");
		ReactSplitPanelControl split = new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true);
		split.addChild(_guard, ChildConstraint.pixels(300));
		split.addChild(panel(_context), ChildConstraint.percent(100));
		split.attach();
		try {
			assertEquals("The panel can be minimized.", Boolean.TRUE, state(panel).get(SHOW_MINIMIZE));
			toggleMinimize(panel);
			assertPane(split, true);

			_shown.set(Boolean.FALSE);
			assertPane(split, true);
			_shown.set(Boolean.TRUE);
			assertSame(panel, _guard.getActive());
			assertTrue(isMinimized(panel));
			assertPane(split, true);

			_object.set(_otherProject);
			assertEquals(Display.DENIED, _guard.getDisplay());
			assertPane(split, false);

			_object.set(_project);
			ReactPanelControl later = (ReactPanelControl) _guard.getActive();
			assertNotSame(panel, later);
			assertTrue(isMinimized(later));
			assertPane(split, true);

			toggleMinimize(later);
			assertPane(split, false);
			assertEquals("The pane has its size again.", 300, ((Number) pane(split).get(PANE_SIZE)).intValue());

			// The user has opened the pane: nothing is left to restore.
			_object.set(_otherProject);
			_object.set(_project);
			assertFalse(isMinimized((ReactPanelControl) _guard.getActive()));
			assertPane(split, false);
		} finally {
			split.cleanupTree();
		}
	}

	/** The condition, the object and the right change while the page is covered: nothing is built then. */
	public void testChangesWhileCovered() throws Exception {
		Area area = new Area();
		ReactPanelControl panel = displayedPanel(area);
		toggleMinimize(panel);

		_guard.detach();
		_object.set(_ownProject);
		assertSame("Allowed for the other object as well.", panel, _guard.getActive());
		_shown.set(Boolean.FALSE);
		_shown.set(Boolean.TRUE);
		assertFalse(panel.isDisposed());
		_object.set(_otherProject);
		assertTrue("Refused content is given up at once.", panel.isDisposed());
		assertNull(_guard.getActive());
		_object.set(_project);
		assertEquals("Nothing is built while covered.", 1, _built.size());

		_guard.attach();
		assertEquals(2, _built.size());
		assertTrue("Minimized as the user left it.", isMinimized((ReactPanelControl) _guard.getActive()));
		assertTrue(area._collapsed);
	}

	private static ReactPanelControl panel(ViewContext context) {
		return new ReactPanelControl(context, "Panel", ContentControls.toControl(List.of(), context), null, null,
			true, false, false);
	}

	private static void assertPane(ReactSplitPanelControl split, boolean collapsed) throws JSON.ParseException {
		assertEquals(collapsed, Boolean.TRUE.equals(pane(split).get(PANE_COLLAPSED)));
	}

	/** The pane of the guard. */
	private static Map<?, ?> pane(ReactSplitPanelControl split) throws JSON.ParseException {
		return (Map<?, ?>) ((List<?>) state(split).get(PANES)).get(0);
	}

	private static Map<?, ?> state(ReactControl control) throws JSON.ParseException {
		return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
	}

	private ReactPanelControl displayedPanel(Area area) throws ConfigurationException {
		_factory = TestAccessGuardControl::panel;
		ReactControl panel = displayed(OBJECT, "$object");
		_guard.setCollapseContainer(area);
		return (ReactPanelControl) panel;
	}

	private static void toggleMinimize(ReactPanelControl panel) {
		panel.executeCommand(ReactPanelControl.TOGGLE_MINIMIZE_COMMAND, Map.of());
	}

	private static boolean isMinimized(ReactPanelControl panel) throws JSON.ParseException {
		return ExpansionState.MINIMIZED.name()
			.equals(state(panel).get(EXPANSION_STATE));
	}

	private void loseRight() {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(RESPONSIBLE, null);
			tx.commit();
		}
	}

	private ReactControl displayed(String input, String object) throws ConfigurationException {
		return display(input, object, ChannelCondition.of(_shown::get, List.of(_shown)));
	}

	private ReactControl display(String input, String object, ChannelCondition visible)
			throws ConfigurationException {
		becomeUser(_responsible);
		UnitAccess access = access("<access-control operation='" + READ + "' inputs='" + input + "' object=\""
			+ object + "\" type='" + qualified(PROJECT) + "'/>");
		_heard.clear();
		_guard = (AccessGuardControl) AccessChecks.guard(access, visible,
			AccessChecks.contentContext(access, _context), ctx -> {
				ReactControl content = _factory.apply(ctx);
				listen(content, "derived", _derived);
				listen(content, OBJECT, _object);
				_built.add(content);
				return content;
			}, true);
		_guard.attach();
		assertEquals(Display.CONTENT, _guard.getDisplay());
		return _guard.getActive();
	}

	private void listen(ReactControl content, String name, ViewChannel channel) {
		content.addCleanupAction(channel.addListener(
			(sender, oldValue, newValue) -> _heard.add(name + "=" + ((TLObject) newValue).tValueByName(NAME)))::dispose);
	}

	private static UnitAccess access(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestAccessGuardControl.class);
		ConfigurationDescriptor descriptor = TypedConfiguration.getConfigurationDescriptor(AccessControl.class);
		ConfigurationReader reader =
			new ConfigurationReader(context, new HashMap<>(Map.of(WithAccessControl.ACCESS_CONTROL, descriptor)));
		reader.setSource(CharacterContents.newContent(xml));
		UnitAccess result = UnitAccess.create(context, (AccessControl) reader.read());
		context.checkErrors();
		return result;
	}

	/** The area the guard is laid out in, recording what is reported to it. */
	private static final class Area implements CollapseContainer {

		final List<String> _reports = new ArrayList<>();

		boolean _collapsed;

		boolean _hidden;

		boolean _requested;

		@Override
		public boolean isCollapsed() {
			return _collapsed;
		}

		@Override
		public boolean canCollapse() {
			return true;
		}

		@Override
		public void collapsed(float collapsedSize) {
			_reports.add("collapsed");
			_collapsed = true;
		}

		@Override
		public void expanded() {
			_reports.add("expanded");
			_collapsed = false;
		}

		@Override
		public void hidden(boolean hidden) {
			_reports.add("hidden=" + hidden);
			_hidden = hidden;
		}

		@Override
		public void requestSize(float size, DisplayUnit unit) {
			_reports.add("requestSize");
			_requested = true;
		}

		@Override
		public void releaseSize() {
			_reports.add("releaseSize");
			_requested = false;
		}
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return suiteWith(TestAccessGuardControl.class, TypeIndex.Module.INSTANCE);
	}

}
