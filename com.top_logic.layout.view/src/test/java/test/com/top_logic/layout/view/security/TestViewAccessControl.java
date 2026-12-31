/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.security;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.navigation.FixtureViews;

import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactCommandTarget;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.layout.CollapsibleChild.CollapseContainer;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ReferenceElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.security.AccessGuardControl;
import com.top_logic.layout.view.security.UnitAccess.Display;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;

/**
 * Tests that a view with an access control protects itself wherever it is embedded: without the
 * right, neither its content nor a command of it exists.
 */
public class TestViewAccessControl extends AbstractModelAccessTest {

	/** A view over the project in its channel {@link #PROJECT_CHANNEL}, guarded by reading it. */
	private static final String GUARDED_VIEW = "view-access-object.view.xml";

	/** The channel of {@link #GUARDED_VIEW} holding the object checked. */
	private static final String PROJECT_CHANNEL = "project";

	private SSEUpdateQueue _queue;

	/** The control displayed in the current window. */
	private ReactControl _display;

	/**
	 * The page with the granted rights shows nothing without the right to administrate.
	 */
	public void testGrants() throws Exception {
		assertProtected("admin/access-control/grants.view.xml");
	}

	/**
	 * The page with the secrets shows nothing without the right to administrate.
	 */
	public void testSecrets() throws Exception {
		assertProtected("admin/system/secrets.view.xml");
	}

	/**
	 * The SQL console shows nothing without the right to administrate.
	 */
	public void testSqlConsole() throws Exception {
		assertProtected("admin/system/sql-console.view.xml");
	}

	/**
	 * A user losing the right loses the content and its commands, a user getting it sees the view.
	 */
	public void testRightChangesWhileDisplayed() throws Exception {
		becomeUser(_root);
		AccessGuardControl guard = embed("admin/system/secrets.view.xml");
		guard.attach();
		List<ReactControl> content = content(guard);
		assertFalse(buttons(content).isEmpty());

		guard.detach();
		becomeUser(_roleless);
		guard.attach();
		assertEquals(Display.HIDDEN, guard.getDisplay());
		assertUnreachable(content);

		guard.detach();
		becomeUser(_root);
		guard.attach();
		assertEquals(Display.CONTENT, guard.getDisplay());
		assertFalse(buttons(content(guard)).isEmpty());
	}

	/**
	 * A check on an object sees the channels of the view itself.
	 */
	public void testCheckOnChannelOfView() throws Exception {
		becomeUser(_responsible);
		ViewElement view = new FixtureViews(TestViewAccessControl.class).getView(GUARDED_VIEW);
		ViewContext context = newContext();
		ViewChannel project = new DefaultViewChannel(PROJECT_CHANNEL);
		context.registerChannel(PROJECT_CHANNEL, project);

		ReactControl root = (ReactControl) view.createControl(context);
		root.attach();
		AccessGuardControl guard = guard(root);
		assertEquals(Display.EMPTY, guard.getDisplay());

		project.set(_project);
		assertEquals(Display.CONTENT, guard.getDisplay());
		List<ReactControl> content = content(guard);
		assertFalse(content.isEmpty());

		TLObject other = newObject(qualified(PROJECT), "other");
		project.set(other);
		assertEquals(Display.DENIED, guard.getDisplay());
		assertUnreachable(content);
	}

	/**
	 * A panel that is the content of a protected view collapses in the area the view is laid out in,
	 * also after the content was built anew.
	 */
	public void testPanelCollapsesInItsArea() throws Exception {
		becomeUser(_root);
		AccessGuardControl guard = embed("admin/system/secrets.view.xml");
		List<String> reports = new ArrayList<>();
		CollapseContainer container = (CollapseContainer) Proxy.newProxyInstance(getClass().getClassLoader(),
			new Class<?>[] { CollapseContainer.class }, (proxy, method, arguments) -> {
				switch (method.getName()) {
					case "canCollapse":
						return Boolean.TRUE;
					case "isCollapsed":
						return Boolean.FALSE;
					default:
						reports.add(method.getName());
						return null;
				}
			});
		guard.setCollapseContainer(container);
		guard.attach();
		collapse(guard);
		assertTrue("Reported to the area: " + reports, reports.contains("collapsed"));

		guard.detach();
		becomeUser(_roleless);
		reports.clear();
		guard.attach();
		assertTrue("The area opens when the panel is gone: " + reports, reports.contains("expanded"));
		guard.detach();
		becomeUser(_root);
		reports.clear();
		guard.attach();
		collapse(guard);
		assertTrue("Reported to the area: " + reports, reports.contains("collapsed"));
	}

	private static void collapse(AccessGuardControl guard) {
		ReactPanelControl panel = (ReactPanelControl) guard.getActive();
		panel.executeCommand(ReactPanelControl.TOGGLE_MINIMIZE_COMMAND, Map.of());
	}

	private void assertProtected(String viewRef) throws Exception {
		becomeUser(_root);
		AccessGuardControl allowed = embed(viewRef);
		allowed.attach();
		assertEquals(Display.CONTENT, allowed.getDisplay());
		List<ReactControl> content = content(allowed);
		List<ReactButtonControl> buttons = buttons(content);
		assertFalse("The administrator sees the commands of " + viewRef, buttons.isEmpty());
		for (ReactButtonControl button : buttons) {
			assertSame("A request reaches the command.", button, _queue.getControl(button.getID()));
		}

		becomeUser(_roleless);
		AccessGuardControl denied = embed(viewRef);
		denied.attach();
		assertEquals(Display.HIDDEN, denied.getDisplay());
		assertTrue("Nothing of the view exists: " + content(denied), content(denied).isEmpty());
		assertNothingRegistered(content);
	}

	/**
	 * Asserts that a request naming one of the given controls finds none in the current window.
	 */
	private void assertUnreachable(List<ReactControl> controls) {
		for (ReactControl control : controls) {
			assertNull("Reachable by a request: " + control.getClass().getName(),
				_queue.getControl(control.getID()));
		}
	}

	/**
	 * Asserts that the current window knows no control but the ones embedding the view.
	 *
	 * @param content
	 *        The controls of the same view in the window of a user having the right. Every window
	 *        numbers its controls alike, so their ids cover the ones a control could have.
	 */
	private void assertNothingRegistered(List<ReactControl> content) {
		List<ReactControl> embedding = new ArrayList<>(List.of(_display));
		collect(_display, embedding);
		for (ReactControl control : content) {
			ReactCommandTarget found = _queue.getControl(control.getID());
			assertTrue("Reachable by a request: " + found, found == null || embedding.contains(found));
		}
	}

	/**
	 * Displays the given view in a window of its own, embedded without any other access control.
	 */
	private AccessGuardControl embed(String viewRef) throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestViewAccessControl.class);
		ReferenceElement.Config config = TypedConfiguration.newConfigItem(ReferenceElement.Config.class);
		config.update(config.descriptor().getProperty(ReferenceElement.Config.VIEW), new ViewRef(viewRef));
		ReferenceElement element = (ReferenceElement) context.getInstance(config);
		context.checkErrors();
		_display = (ReactControl) element.createControl(newContext());
		return guard(_display);
	}

	private ViewContext newContext() {
		_queue = new SSEUpdateQueue();
		return new DefaultViewContext(
			new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test")));
	}

	private static AccessGuardControl guard(ReactControl root) {
		if (root instanceof AccessGuardControl guard) {
			return guard;
		}
		for (ReactControl child : root.visibleChildren()) {
			if (child instanceof AccessGuardControl || !child.visibleChildren().isEmpty()) {
				return guard(child);
			}
		}
		throw new AssertionError("Not guarded: " + root);
	}

	/**
	 * The controls displayed below the given guard, without the empty control of a guard showing
	 * nothing.
	 */
	private static List<ReactControl> content(AccessGuardControl guard) {
		List<ReactControl> result = new ArrayList<>();
		if (guard.getDisplay() == Display.CONTENT) {
			collect(guard, result);
		} else {
			for (ReactControl child : guard.visibleChildren()) {
				collect(child, result);
			}
		}
		return result;
	}

	private static void collect(ReactControl control, List<ReactControl> result) {
		for (ReactControl child : control.visibleChildren()) {
			result.add(child);
			collect(child, result);
		}
	}

	private static List<ReactButtonControl> buttons(List<ReactControl> controls) {
		return controls.stream()
			.filter(ReactButtonControl.class::isInstance)
			.map(ReactButtonControl.class::cast)
			.toList();
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return suiteWith(TestViewAccessControl.class, TypeIndex.Module.INSTANCE, CommandCliqueService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, FieldControlService.Module.INSTANCE);
	}

}
