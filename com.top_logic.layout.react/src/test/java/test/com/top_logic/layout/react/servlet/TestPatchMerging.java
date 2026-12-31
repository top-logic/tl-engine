/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.servlet;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.layout.ReactToolbarControl;
import com.top_logic.layout.react.control.layout.ToolbarGroupDisplay;
import com.top_logic.layout.react.protocol.JSSnipplet;
import com.top_logic.layout.react.protocol.StateEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that an interaction reaches the client as one message, in which each control has at most
 * one patch per run of patches, so that the client renders what the interaction changed once.
 *
 * @see SSEUpdateQueue#enqueue(com.top_logic.layout.react.protocol.SSEEvent)
 * @see SSEUpdateQueue#flush()
 */
public class TestPatchMerging extends TestCase {

	private ReactWindowRegistry _registry;

	private SSEUpdateQueue _queue;

	private StateControl _first;

	private StateControl _second;

	private FakeAsyncRequest _stream;

	/** Where the messages of the test start in the body of {@link #_stream}. */
	private int _start;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_registry = new ReactWindowRegistry("test");
		_queue = new SSEUpdateQueue();
		ReactContext context = new DefaultReactContext("", "test", _queue, _registry);
		_first = new StateControl(context);
		_first.write(new TagWriter());
		_second = new StateControl(context);
		_second.write(new TagWriter());

		_stream = new FakeAsyncRequest();
		_queue.setConnection(_stream.context());
		_start = _stream.body().length();
	}

	@Override
	protected void tearDown() throws Exception {
		_queue.shutdown();
		super.tearDown();
	}

	/** What was written to the stream since the connection was set up. */
	private String written() {
		return _stream.body().substring(_start);
	}

	/** The changes of a control within an interaction reach the client as one patch. */
	public void testPatchesOfAControlAreMerged() {
		try (Interaction interaction = _registry.beginInteraction()) {
			_first.put("dirty", Boolean.TRUE);
			_first.put("value", "a");
			_first.put("dirty", Boolean.FALSE);
		}

		assertEquals(message(1, patch(_first, "{\"dirty\":false,\"value\":\"a\"}")), written());
	}

	/** The events of an interaction are written as one message, numbered with the last one. */
	public void testAnInteractionIsOneMessage() {
		try (Interaction interaction = _registry.beginInteraction()) {
			_first.put("value", "a");
			_queue.enqueue(JSSnipplet.create().setCode("x"));
			_second.put("value", "b");
			_first.put("value", "c");
		}

		assertEquals(message(3,
			"[" + patch(_first, "{\"value\":\"c\"}") + ","
				+ "[\"JSSnipplet\",{\"code\":\"x\"}],"
				+ patch(_second, "{\"value\":\"b\"}") + "]"),
			written());
	}

	/** A patch written to the client is not changed afterwards: the next one follows it. */
	public void testAWrittenPatchIsNotMergedInto() {
		_first.put("value", "a");
		_first.put("value", "b");

		assertEquals(message(1, patch(_first, "{\"value\":\"a\"}"))
			+ message(2, patch(_first, "{\"value\":\"b\"}")), written());
	}

	/** The full state of a control ends the merging: the patches after it are applied after it. */
	public void testAStateEventEndsTheMerging() {
		try (Interaction interaction = _registry.beginInteraction()) {
			_first.put("value", "a");
			_queue.enqueue(StateEvent.create().setControlId(_first.getID()).setState("{}"));
			_first.put("value", "b");
		}

		String written = written();
		int state = written.indexOf("[\"StateEvent\"");
		int before = written.indexOf(patch(_first, "{\"value\":\"b\"}"));
		int after = written.lastIndexOf(patch(_first, "{\"value\":\"b\"}"));
		assertTrue(written, before >= 0);
		assertTrue(written, state > before);
		assertTrue(written, after > state);
	}

	/** A value describing a change is neither merged into a patch, nor has a patch merged into it. */
	public void testTransientValuesAreNotMerged() {
		try (Interaction interaction = _registry.beginInteraction()) {
			_first.put("value", "a");
			_first.change("delta", "1");
			_first.change("delta", "2");
			_first.put("other", "b");
		}

		assertEquals(message(4, "["
			+ patch(_first, "{\"value\":\"a\"}") + ","
			+ patch(_first, "{\"delta\":\"1\"}") + ","
			+ patch(_first, "{\"delta\":\"2\"}") + ","
			+ patch(_first, "{\"other\":\"b\"}") + "]"),
			written());
	}

	/**
	 * The full state of a control written into the patch of its parent ends the merging as well: a
	 * later patch of the control is applied after the state its parent describes, not moved ahead of
	 * it into a patch waiting from before.
	 */
	public void testAChildDescriptorEndsTheMerging() {
		try (Interaction interaction = _registry.beginInteraction()) {
			_second.put("value", "a");
			_first.put("child", _second);
			_second.put("value", "b");
		}

		String written = written();
		int descriptor = written.indexOf("\\\"controlId\\\":\\\"" + _second.getID() + "\\\"");
		int after = written.lastIndexOf(patch(_second, "{\"value\":\"b\"}"));
		assertTrue(written, descriptor >= 0);
		assertTrue("The patch of the child follows its descriptor: " + written, after > descriptor);
	}

	/**
	 * A child that changes because the child written after it is displayed is left with the change: its
	 * patch follows the patch of the parent describing the child without the change.
	 */
	public void testAPatchSentWhileWritingFollowsTheWrittenOne() {
		StateControl third = new StateControl(_first.getReactContext());
		third.addAttachListener(() -> _second.put("value", "contributed"));
		try (Interaction interaction = _registry.beginInteraction()) {
			_first.put("children", List.of(_second, third));
		}

		String written = written();
		int descriptor = written.indexOf("\\\"controlId\\\":\\\"" + _second.getID() + "\\\"");
		int change = written.lastIndexOf(patch(_second, "{\"value\":\"contributed\"}"));
		assertTrue(written, descriptor >= 0);
		assertTrue("The patch of the child follows its descriptor: " + written, change > descriptor);
	}

	/** A change sent while writing is not sent again where the state written afterwards contains it. */
	public void testAChangeWrittenAfterwardsIsSentOnce() {
		StateControl third = new StateControl(_first.getReactContext());
		third.addAttachListener(() -> _second.put("value", "contributed"));
		try (Interaction interaction = _registry.beginInteraction()) {
			_first.put("children", List.of(third, _second));
		}

		String written = written();
		int change = written.indexOf("contributed");
		assertTrue(written, change >= 0);
		assertEquals(written, change, written.lastIndexOf("contributed"));
	}

	/**
	 * The full state of a child is not moved ahead of an older patch of the child, into a patch of the
	 * parent waiting from before.
	 */
	public void testADescriptorIsNotMovedAheadOfAnOlderPatch() {
		try (Interaction interaction = _registry.beginInteraction()) {
			_first.put("value", "x");
			_second.put("value", "old");
			_second.detach();
			_second.put("value", "current");
			_first.put("child", _second);
		}

		String written = written();
		assertFalse("No update holds the former state: " + written, written.contains("old"));
		assertTrue(written, written.contains("current"));
	}

	/**
	 * A value replaced within the interaction is not sent, also where the patch replacing it must not
	 * be merged into the waiting one: the former value may be one the user is not to see.
	 */
	public void testAReplacedValueIsNotSentAheadOfADescriptor() {
		try (Interaction interaction = _registry.beginInteraction()) {
			_first.put("child", "replaced");
			_first.put("value", "kept");
			_second.put("value", "old");
			_second.detach();
			_second.put("value", "current");
			_first.put("child", _second);
		}

		String written = written();
		assertFalse(written, written.contains("replaced"));
		assertTrue(written, written.contains("kept"));
		assertFalse(written, written.contains("old"));
		assertTrue(written, written.contains("current"));
	}

	/**
	 * A value replaced within the interaction is not sent as part of another control either, whose state
	 * was written while the value was still set.
	 */
	public void testAReplacedValueIsNotSentWithinADescriptor() {
		try (Interaction interaction = _registry.beginInteraction()) {
			_second.put("value", "replaced");
			_first.put("child", _second);
			_second.put("value", "current");
		}

		String written = written();
		assertFalse(written, written.contains("replaced"));
		assertTrue(written, written.contains("current"));
	}

	/**
	 * A value a control replaced while it was taken off the display, or recorded silently, is not sent
	 * by the patch waiting from before either.
	 */
	public void testAValueReplacedWithoutAPatchIsNotSent() {
		try (Interaction interaction = _registry.beginInteraction()) {
			_second.put("value", "replaced");
			_second.silently("value", "current");
			_first.put("value", "other");
		}

		String written = written();
		assertFalse(written, written.contains("replaced"));
		assertTrue(written, written.contains("current"));
	}

	/** A content taken off the display again is not sent, however deep it was written. */
	public void testAContentRemovedAgainIsNotSent() {
		StateControl third = new StateControl(_first.getReactContext());
		third.put("value", "removed");
		try (Interaction interaction = _registry.beginInteraction()) {
			_second.put("child", third);
			_first.put("child", _second);
			_second.put("child", null);
			third.detach();
		}

		String written = written();
		assertFalse(written, written.contains("removed"));
	}

	/**
	 * A change already contained in a state written anew is not sent again: the client would apply it
	 * twice.
	 */
	public void testAChangeIsNotAppliedToAStateContainingIt() {
		try (Interaction interaction = _registry.beginInteraction()) {
			_first.put("child", _second);
			_second.silently("whole", "ab");
			_second.change("delta", "b");
			_second.put("value", "current");
		}

		String written = written();
		assertTrue(written, written.contains("ab"));
		assertFalse(written, written.contains("delta"));
	}

	/**
	 * A control that replaces a value after it sent a change sends its full state instead of both: the
	 * change would be applied to the new value.
	 */
	public void testAValueReplacedAfterAChangeIsSentWithTheFullState() {
		try (Interaction interaction = _registry.beginInteraction()) {
			_first.put("value", "replaced");
			_first.change("delta", "1");
			_first.put("value", "current");
		}

		String written = written();
		assertFalse(written, written.contains("replaced"));
		assertFalse(written, written.contains("delta"));
		assertTrue(written, written.contains("[\"StateEvent\""));
		assertTrue(written, written.contains("current"));
	}

	/** A change sent from another thread is kept: the state need not contain it. */
	public void testAChangeOfAnotherThreadIsKept() {
		try (Interaction interaction = _registry.beginInteraction()) {
			_first.put("child", _second);
			_second.changeAsync("frame", "7");
			_second.put("value", "current");
		}

		assertTrue(written(), written().contains(patch(_second, "{\"frame\":\"7\"}")));
	}

	/**
	 * While an update is written anew, which runs code of the application, another thread sends its
	 * events and reads the number of the last one without waiting.
	 */
	public void testAnotherThreadDoesNotWaitForAnUpdateWrittenAnew() {
		QueueUser child = new QueueUser(_first.getReactContext(), _queue);
		try (Interaction interaction = _registry.beginInteraction()) {
			_first.put("child", child);
			child.put("value", "current");
			child.probe();
			_queue.flush();
			assertEquals(Boolean.TRUE, child.answered());
		}
		assertTrue(written(), written().contains("current"));
	}

	/** The same while a poll sends the events that wait. */
	public void testAnotherThreadDoesNotWaitForAPollWritingAnUpdateAnew() {
		QueueUser child = new QueueUser(_first.getReactContext(), _queue);
		FakeAsyncRequest poll = new FakeAsyncRequest();
		try (Interaction interaction = _registry.beginInteraction()) {
			_first.put("child", child);
			child.put("value", "current");
			child.probe();
			_queue.poll(poll.context(), 0, false);
			assertEquals(Boolean.TRUE, child.answered());
		}
		assertTrue(poll.body(), poll.body().contains("current"));
	}

	/** The same while a poll is answered with the full state of the controls. */
	public void testAnotherThreadDoesNotWaitForAPollReadingTheFullState() throws Exception {
		QueueUser child = new QueueUser(_first.getReactContext(), _queue);
		_first.put("child", child);
		FakeAsyncRequest poll = new FakeAsyncRequest();
		child.probe();
		_queue.poll(poll.context(), 0, true);
		assertEquals(Boolean.TRUE, child.answered());
		assertTrue(poll.done());
	}

	/**
	 * What is sent while the full state for a poll is written is read by the next poll: the answer
	 * carries the number of the last event before.
	 */
	public void testAnEventSentWhileThePollReadsTheFullStateIsNotLost() {
		QueueUser child = new QueueUser(_first.getReactContext(), _queue);
		_first.put("child", child);
		child.probe(() -> _queue.enqueue(JSSnipplet.create().setCode("meanwhile")));
		long before = _queue.lastSeq();
		FakeAsyncRequest poll = new FakeAsyncRequest();
		_queue.poll(poll.context(), 0, true);
		assertEquals(Boolean.TRUE, child.answered());
		assertFalse(poll.body(), poll.body().contains("meanwhile"));

		FakeAsyncRequest next = new FakeAsyncRequest();
		_queue.poll(next.context(), before, false);
		assertTrue(next.body(), next.body().contains("meanwhile"));
	}

	/**
	 * A toolbar of a panel emptied and filled again with new commands within one interaction is
	 * displayed with the new commands: the client ends with a state of the toolbar that references
	 * live controls only.
	 *
	 * <p>
	 * The panel takes an empty toolbar out of its state and puts it back once it holds commands
	 * again, writing the toolbar's full state into its own patch. Each further rebuild of the toolbar
	 * replaces the buttons of that state by new ones.
	 * </p>
	 */
	public void testToolbarEmptiedAndRefilled() throws IOException {
		ReactContext context = _first.getReactContext();
		ReactToolbarControl toolbar = new ReactToolbarControl(context);
		ReactControl initial = button(context, "initial");
		toolbar.addGroup("commands", ToolbarGroupDisplay.INLINE, null, null, List.of(initial));
		ReactPanelControl panel =
			new ReactPanelControl(context, "Panel", button(context, "content"), toolbar, null, false, false, false);
		panel.write(new TagWriter());
		_start = _stream.body().length();

		List<ReactControl> retired = new ArrayList<>(List.of(initial));
		ReactControl refilled = null;
		try (Interaction interaction = _registry.beginInteraction()) {
			// The commands of the previous content leave the toolbar.
			toolbar.replaceGroups(new ReactToolbarControl(context));
			// The commands of the new content enter it, one rebuild per command.
			for (int n = 0; n < 3; n++) {
				if (refilled != null) {
					retired.add(refilled);
				}
				ReactToolbarControl rebuilt = new ReactToolbarControl(context);
				refilled = button(context, "new" + n);
				rebuilt.addGroup("commands", ToolbarGroupDisplay.INLINE, null, null, List.of(refilled));
				toolbar.replaceGroups(rebuilt);
			}
		}

		String written = written();
		assertTrue(refilled.isAttached());
		assertNotNull(_queue.getControl(refilled.getID()));
		int live = written.lastIndexOf(id(refilled));
		assertTrue(written, live >= 0);
		for (ReactControl button : retired) {
			assertNull(_queue.getControl(button.getID()));
			// The state of the toolbar the client applies last is the one written last.
			assertTrue("The client is left with the retired button " + button.getID() + ": " + written,
				written.lastIndexOf(id(button)) < live);
		}
	}

	private static ReactControl button(ReactContext context, String text) {
		return new ReactTextControl(context, text);
	}

	private static String id(ReactControl control) {
		return id(control.getID());
	}

	private static String id(String controlId) {
		return "\\\"" + controlId + "\\\"";
	}

	private static String message(int id, String data) {
		return "id: " + id + "\ndata: " + data + "\n\n";
	}

	private static String patch(ReactControl control, String patch) {
		return "[\"PatchEvent\",{\"controlId\":\"" + control.getID() + "\",\"patch\":\""
			+ patch.replace("\"", "\\\"") + "\"}]";
	}

	/** A control another thread uses the queue for while it is written. */
	private static final class QueueUser extends StateControl {

		private final SSEUpdateQueue _usedQueue;

		private Runnable _action;

		private Boolean _answered;

		QueueUser(ReactContext context, SSEUpdateQueue queue) {
			super(context);
			_usedQueue = queue;
		}

		/** Lets another thread flush the queue and read its number when this control is written next. */
		void probe() {
			probe(() -> { /* Only using the queue. */ });
		}

		/** Like {@link #probe()}, the other thread performing the given action before. */
		void probe(Runnable action) {
			_action = action;
			_answered = null;
		}

		/** Whether the other thread came back while this control was written, {@code null} if not written. */
		Boolean answered() {
			return _answered;
		}

		@Override
		protected void onBeforeWrite() {
			super.onBeforeWrite();
			Runnable action = _action;
			if (action == null) {
				return;
			}
			_action = null;
			Thread other = new Thread(() -> {
				action.run();
				_usedQueue.flush();
				_usedQueue.lastSeq();
			});
			other.setDaemon(true);
			other.start();
			try {
				other.join(3000);
			} catch (InterruptedException ex) {
				throw new RuntimeException(ex);
			}
			_answered = Boolean.valueOf(!other.isAlive());
		}
	}

	/**
	 * A {@link ReactControl} whose state a test sets.
	 */
	private static class StateControl extends ReactControl {

		StateControl(ReactContext context) {
			super(context, null, "TLPanel");
		}

		void put(String key, Object value) {
			putState(key, value);
		}

		void silently(String key, Object value) {
			updateStateSilently(() -> putState(key, value));
		}

		void changeAsync(String key, Object value) {
			assertTrue(sendTransientStateAsync(key, value));
		}

		void change(String key, Object value) {
			sendTransientState(key, value);
		}
	}

}
