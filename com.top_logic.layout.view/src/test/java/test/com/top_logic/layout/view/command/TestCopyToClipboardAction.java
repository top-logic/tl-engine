/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.protocol.CopyTextEvent;
import com.top_logic.layout.react.protocol.SSEEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.ActionScript;
import com.top_logic.layout.view.command.CopyToClipboardAction;
import com.top_logic.layout.view.command.I18NConstants;
import com.top_logic.layout.view.command.ViewActionChain;
import com.top_logic.util.Resources;

/**
 * Tests {@link CopyToClipboardAction}, the action copying a text to the clipboard of the user.
 */
public class TestCopyToClipboardAction extends AbstractModelAccessTest {

	/** Name of the channel that is the input of the commands under test. */
	private static final String SELECTION = TestConfiguredActionArguments.SELECTION;

	/** Name of a further channel of the view the commands under test run in. */
	private static final String OTHER = TestConfiguredActionArguments.OTHER;

	/**
	 * A window queue remembering the events enqueued to it, without a browser connected.
	 */
	private static final class Window extends SSEUpdateQueue {

		final List<SSEEvent> _events = new ArrayList<>();

		@Override
		public void enqueue(SSEEvent event) {
			_events.add(event);
			super.enqueue(event);
		}
	}

	private final Window _window = new Window();

	@Override
	protected Person initialUser() {
		return _root;
	}

	/**
	 * Tests that the text the script computes from the argument is copied, and that the chain goes
	 * on with its value.
	 */
	public void testCopiesComputedText() {
		Object contact = new Object();
		ActionScript expr = (context, arguments, additional) -> {
			assertSame(contact, arguments.value());
			return "contact@example.com";
		};

		Object result = run(new CopyToClipboardAction(expr, true), contact);

		assertSame("The chain continues with its value.", contact, result);
		assertCopied("contact@example.com", true);
	}

	/**
	 * Tests that without a script, the value the action processes is copied, and that the user is
	 * not told so when configured.
	 */
	public void testCopiesValueSilently() {
		assertEquals("some text", run(new CopyToClipboardAction(null, false), "some text"));

		assertCopied("some text", false);
	}

	/**
	 * Tests that a text is copied unchanged, with its white space and line breaks.
	 */
	public void testKeepsWhiteSpace() {
		assertCopiedAs("  first\n\tsecond \r\n\n", "  first\n\tsecond \r\n\n");
		assertCopiedAs(" ", " ");
	}

	/**
	 * Tests that an object is copied as its label, and an internationalized text in the language of
	 * the user.
	 */
	public void testCopiesLabel() {
		assertCopiedAs("project", _project);

		ResKey key = I18NConstants.NOTIFY_TITLE_WARNING;
		assertCopiedAs(Resources.getInstance().getString(key), key);
	}

	/**
	 * Tests that a collection is copied as the labels of its elements separated by a comma and a
	 * space: a list in its order, a set in sorted order.
	 */
	public void testCopiesCollection() {
		assertCopiedAs("task, project", List.of(_task, _project));
		assertCopiedAs("a, b, c", new HashSet<>(List.of("c", "a", "b")));
	}

	/**
	 * Tests that a chain with nothing to copy copies nothing and goes on.
	 */
	public void testNothingToCopy() {
		Object value = new Object();
		assertSame(value, run(new CopyToClipboardAction((context, arguments, additional) -> null, true), value));
		assertSame(value, run(new CopyToClipboardAction((context, arguments, additional) -> "", true), value));
		assertSame(value, run(new CopyToClipboardAction((context, arguments, additional) -> List.of(), true), value));
		assertNull(run(new CopyToClipboardAction(null, true), null));

		assertTrue("Nothing is copied.", _window._events.isEmpty());
	}

	/**
	 * Tests that a chain without a window - running headless - goes on with its value.
	 */
	public void testHeadless() {
		assertEquals("some text", run(new CopyToClipboardAction(null, true), context(null), "some text"));
	}

	/**
	 * Tests that a configured action copies the value of the chain and tells the user so by
	 * default.
	 */
	public void testConfiguredDefaults() throws Exception {
		execute("<copy-to-clipboard/>");

		assertCopied("project", true);
	}

	/**
	 * Tests that a configured action copies without telling the user.
	 */
	public void testConfiguredWithoutConfirmation() throws Exception {
		execute("<copy-to-clipboard confirm='false'/>");

		assertCopied("project", false);
	}

	/**
	 * Tests that a configured action copies the argument selected by name instead of the result of
	 * the enclosing action.
	 */
	public void testConfiguredValue() throws Exception {
		execute("<execute-script function=\"'computed'\"><with-result>"
			+ "<copy-to-clipboard/>"
			+ "<copy-to-clipboard value='" + SELECTION + "'/>"
			+ "</with-result></execute-script>");

		assertEquals(2, _window._events.size());
		assertEquals("computed", ((CopyTextEvent) _window._events.get(0)).getText());
		assertEquals("project", ((CopyTextEvent) _window._events.get(1)).getText());
	}

	/**
	 * Tests that the script of a configured action uses the arguments of the chain and the inputs
	 * of the action as variables.
	 */
	public void testConfiguredScriptWithInputs() throws Exception {
		execute("<copy-to-clipboard inputs='" + OTHER + " as suffix'"
			+ " expr=\"$" + SELECTION + ".get(`" + qualified(PROJECT) + "#" + NAME + "`) + '\\n' + $suffix\"/>");

		assertCopied("project\nother", true);
	}

	/**
	 * Tests that the action is refused in a transaction, since the clipboard keeps the text when
	 * the commit fails.
	 */
	public void testRefusedInTransaction() throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestCopyToClipboardAction.class);
		context.getInstance(TestConfiguredActionArguments.parse(context,
			"<generic-command><with-transaction><copy-to-clipboard/></with-transaction></generic-command>"));

		assertTrue(context.hasErrors());
	}

	/** Runs a command over the project with the given configured actions. */
	private void execute(String actions) throws Exception {
		DefaultViewContext context = new DefaultViewContext(context(_window));
		register(context, SELECTION, _project);
		register(context, OTHER, "other");

		TestConfiguredActionArguments
			.command("<generic-command inputs='" + SELECTION + "'>" + actions + "</generic-command>")
			.execute(context, _project);
	}

	private static void register(DefaultViewContext context, String name, Object value) {
		DefaultViewChannel channel = new DefaultViewChannel(name);
		channel.set(value);
		context.registerChannel(name, channel);
	}

	private void assertCopiedAs(String expectedText, Object value) {
		_window._events.clear();
		assertSame(value, run(new CopyToClipboardAction(null, true), value));
		assertCopied(expectedText, true);
	}

	private void assertCopied(String expectedText, boolean expectedConfirm) {
		assertEquals(1, _window._events.size());
		CopyTextEvent event = (CopyTextEvent) _window._events.get(0);
		assertEquals(expectedText, event.getText());
		assertEquals(expectedConfirm, event.isConfirm());
	}

	private static ReactContext context(SSEUpdateQueue queue) {
		return new DefaultReactContext("", "test", queue, new ReactWindowRegistry("test"));
	}

	private Object run(CopyToClipboardAction action, Object value) {
		return run(action, context(_window), value);
	}

	/** Runs the given action on the given value, returning the value the chain goes on with. */
	private static Object run(CopyToClipboardAction action, ReactContext context, Object value) {
		Object[] result = new Object[1];
		ViewActionChain.run(context, List.of(action), ActionArguments.of("contact", value),
			done -> result[0] = done);
		return result[0];
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return suite(TestCopyToClipboardAction.class);
	}
}
