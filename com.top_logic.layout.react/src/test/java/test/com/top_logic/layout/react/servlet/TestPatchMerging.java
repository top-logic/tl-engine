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
		int before = written.indexOf(patch(_first, "{\"value\":\"a\"}"));
		int after = written.indexOf(patch(_first, "{\"value\":\"b\"}"));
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
			_first.put("value", "b");
		}

		assertEquals(message(4, "["
			+ patch(_first, "{\"value\":\"a\"}") + ","
			+ patch(_first, "{\"delta\":\"1\"}") + ","
			+ patch(_first, "{\"delta\":\"2\"}") + ","
			+ patch(_first, "{\"value\":\"b\"}") + "]"),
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
		int old = written.indexOf("old");
		int current = written.lastIndexOf("current");
		assertTrue(written, old >= 0);
		assertTrue("The current state is applied last: " + written, current > old);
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
		assertTrue(written, written.lastIndexOf("current") > written.indexOf("old"));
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

	/**
	 * A {@link ReactControl} whose state a test sets.
	 */
	private static final class StateControl extends ReactControl {

		StateControl(ReactContext context) {
			super(context, null, "TLPanel");
		}

		void put(String key, Object value) {
			putState(key, value);
		}

		void change(String key, Object value) {
			sendTransientState(key, value);
		}
	}

}
