/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control;

import java.io.IOException;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactNumberInputControl;
import com.top_logic.layout.react.protocol.PatchEvent;
import com.top_logic.layout.react.protocol.SSEEvent;
import com.top_logic.layout.react.protocol.StateEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.model.listen.ModelScope;

/**
 * Tests the dispatch-origin-dependent echo behavior of {@link ReactFormFieldControl}.
 *
 * <p>
 * A {@code valueChanged} dispatched by the browser client is not echoed back — the client holds
 * the value optimistically, and a late echo would overwrite newer keystrokes. The same command
 * dispatched programmatically (script replay, headless interface) must be pushed, since no browser
 * has anticipated it. In both cases the server-side state must reflect the applied value, so
 * later renders and agent observations see it.
 * </p>
 */
public class TestReactFormFieldControl extends TestCase {

	private CapturingQueue _queue;

	private AbstractFieldModel _model;

	private TextControl _field;

	@Override
	protected void setUp() throws Exception {
		_queue = new CapturingQueue();
		_model = new AbstractFieldModel("");
		_field = new TextControl(new TestReactContext(_queue), _model);
		// Render, so state changes produce patch events instead of pre-render state updates.
		_field.write(new TagWriter());
		_queue.clear();
	}

	/**
	 * A replayed or agent-dispatched value change reaches the client: the handler records it as a
	 * silent change (the client-already-knows assumption), and the framework compensates by
	 * resending the control state after the command — the UI update gap that made a replayed text
	 * edit change only the server-side value.
	 */
	public void testProgrammaticValueChangeIsPushed() {
		_field.executeCommand("valueChanged", Map.of("value", "replayed"));

		assertEquals("replayed", _model.getValue());
		assertEquals("replayed", _field.state("value"));
		StateEvent state = _queue.singleEvent(StateEvent.class);
		assertEquals(_field.getID(), state.getControlId());
		assertTrue(state.getState(), state.getState().contains("replayed"));
	}

	/**
	 * A client-dispatched value change is not echoed back, but the server-side state still
	 * reflects the applied value.
	 */
	public void testClientValueChangeIsRecordedButNotEchoed() {
		_field.executeClientCommand("valueChanged", Map.of("value", "typed"));

		assertEquals("typed", _model.getValue());
		assertEquals("The server-side state must reflect the applied client value.",
			"typed", _field.state("value"));
		assertEquals("No echo of the value the client already holds.",
			List.of(), _queue.events());
	}

	/**
	 * A value the client sent reaches it again where the container of the field was sent with the former
	 * value meanwhile, e.g. because the change opened an area beside the field: the client has replaced
	 * what it showed by the former value.
	 */
	public void testClientValueIsSentAfterTheContainerSentTheFormerOne() throws IOException {
		TestReactContext context = new TestReactContext(_queue);
		AbstractFieldModel model = new AbstractFieldModel("former");
		Container container = new Container(context);
		// Told before the field.
		model.addListener(new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				container.send();
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				// Reacts to the value only.
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// Reacts to the value only.
			}
		});
		TextControl field = new TextControl(context, model);
		container._child = field;
		container.send();
		container.write(new TagWriter());
		_queue.clear();

		field.executeClientCommand("valueChanged", Map.of("value", "sent"));

		assertEquals(2, _queue.events().size());
		assertTrue(((PatchEvent) _queue.events().get(0)).getPatch().contains("former"));
		StateEvent state = (StateEvent) _queue.events().get(1);
		assertEquals(field.getID(), state.getControlId());
		assertTrue(state.getState(), state.getState().contains("sent"));
	}

	/**
	 * A model change during client dispatch that differs from the sent value (a server coercion or
	 * a dependent change) is still pushed.
	 */
	public void testDivergingModelValueIsEchoedToClient() {
		_model.addListener(new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source,
					Object oldValue, Object newValue) {
				if ("raw".equals(newValue)) {
					source.setValue("coerced");
				}
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				// Value coercion only.
			}

			@Override
			public void onEditabilityChanged(FieldModel source,
					boolean editable) {
				// Value coercion only.
			}
		});

		_field.executeClientCommand("valueChanged", Map.of("value", "raw"));

		assertEquals("coerced", _model.getValue());
		assertEquals("coerced", _field.state("value"));
		assertTrue("The coerced value differs from the sent one and must reach the client.",
			_queue.singleEvent(PatchEvent.class).getPatch().contains("coerced"));
	}

	/**
	 * A number entered in another form than the field writes it is sent back in the form of the
	 * field, also where the value of the field does not change by it.
	 */
	public void testRewrittenTextIsSent() throws IOException {
		AbstractFieldModel model = new AbstractFieldModel(Long.valueOf(10));
		ReactNumberInputControl field = new ReactNumberInputControl(new TestReactContext(_queue), model,
			new DecimalFormat("0.00", DecimalFormatSymbols.getInstance(Locale.GERMANY)));
		field.write(new TagWriter());
		_queue.clear();

		type(field, "10");
		assertValueSentOnce("10,00");

		type(field, "10,00");
		assertEquals("The client shows the text of the field.", List.of(), _queue.events());

		type(field, "abc");
		assertNotNull(model.getRejectedInput());
		assertNoValueSent();
		type(field, "10");
		assertNull(model.getRejectedInput());
		assertValueSentOnce("10,00");

		type(field, "abc");
		_queue.clear();
		type(field, "10,00");
		assertNoValueSent();

		type(field, "12,5");
		assertValueSentOnce("12,50");

		type(field, "");
		_queue.clear();
		type(field, "");
		assertNoValueSent();
	}

	/**
	 * A field that sends a text while the user is still typing is not told another form of it.
	 */
	public void testTextBeingTypedIsNotReplaced() {
		_field.executeClientCommand("valueChanged", Map.of("value", "a"));
		_field.showOtherText("A");
		_queue.clear();

		_field.executeClientCommand("valueChanged", Map.of("value", "a"));
		assertNoValueSent();

		_field.setSendValueOnBlur(true);
		_field.showOtherText("A");
		_queue.clear();
		_field.executeClientCommand("valueChanged", Map.of("value", "a"));
		assertValueSentOnce("A");
	}

	private static void type(ReactFormFieldControl field, String text) {
		field.executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED, Map.of("value", text));
	}

	private List<String> valuesSent() {
		List<String> result = _queue.events().stream()
			.filter(PatchEvent.class::isInstance)
			.map(event -> ((PatchEvent) event).getPatch())
			.filter(patch -> patch.contains("\"" + FieldState.VALUE__PROP + "\":"))
			.collect(Collectors.toList());
		_queue.clear();
		return result;
	}

	private void assertNoValueSent() {
		assertEquals(List.of(), valuesSent());
	}

	private void assertValueSentOnce(String text) {
		List<String> values = valuesSent();
		assertEquals(values.toString(), 1, values.size());
		assertTrue(values.get(0), values.get(0).contains("\"" + FieldState.VALUE__PROP + "\":\"" + text + "\""));
	}

	/**
	 * A value sent by the client that a listener told before the control replaces by another one:
	 * the control keeps the replacing value, and the client, which displays the value it sent,
	 * receives it.
	 */
	public void testReplacedClientValueIsNotRestored() throws IOException {
		TextControl field = fieldReplacing("sent", "replaced");

		field.executeClientCommand("valueChanged", Map.of("value", "sent"));

		assertEquals("replaced", field.getFieldModel().getValue());
		assertEquals("replaced", field.state(FieldState.VALUE__PROP));
		assertLastValueSent("\"replaced\"");
	}

	/**
	 * A listener told before the control sets the field back to the value it held before: the
	 * client receives this value, although the control has held it all the time.
	 */
	public void testRevertedClientValueReachesTheClient() throws IOException {
		TextControl field = fieldReplacing("sent", null);

		field.executeClientCommand("valueChanged", Map.of("value", "sent"));

		assertNull(field.getFieldModel().getValue());
		assertNull(field.state(FieldState.VALUE__PROP));
		assertLastValueSent("null");
	}

	/** A replaced value is not restored either if it was set on the server. */
	public void testReplacedServerValueIsNotRestored() throws IOException {
		TextControl field = fieldReplacing("set", "replaced");

		field.getFieldModel().setValue("set");

		assertEquals("replaced", field.state(FieldState.VALUE__PROP));
		assertLastValueSent("\"replaced\"");

		_queue.clear();
		field.getFieldModel().setValue("other");
		assertEquals("An ordinary change still arrives.", "other", field.state(FieldState.VALUE__PROP));
		assertLastValueSent("\"other\"");

		_queue.clear();
		field.executeClientCommand("valueChanged", Map.of("value", "typed"));
		assertEquals("typed", field.state(FieldState.VALUE__PROP));
		assertEquals("An ordinary client value is not echoed.", List.of(), _queue.events());
	}

	/**
	 * A model reporting a value in another representation than the one it answers loses no change,
	 * and a value the client sent is not echoed.
	 */
	public void testValueReportedInAnotherRepresentation() throws IOException {
		AbstractFieldModel model = new AbstractFieldModel("a") {
			@Override
			public Object getValue() {
				return List.of(super.getValue());
			}
		};
		TextControl field = rendered(model);

		model.setValue("b");
		assertEquals("b", field.state(FieldState.VALUE__PROP));
		assertLastValueSent("\"b\"");

		_queue.clear();
		field.executeClientCommand("valueChanged", Map.of("value", "c"));
		assertEquals("c", field.state(FieldState.VALUE__PROP));
		assertEquals(List.of(), _queue.events());
	}

	/**
	 * A displayed field over an empty model with a listener, told before the control, that replaces
	 * the given value.
	 */
	private TextControl fieldReplacing(Object replaced, Object replacement) throws IOException {
		AbstractFieldModel model = new AbstractFieldModel(null);
		model.addListener(new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				if (replaced.equals(newValue)) {
					source.setValue(replacement);
				}
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				// Replaces values only.
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// Replaces values only.
			}
		});
		return rendered(model);
	}

	private TextControl rendered(AbstractFieldModel model) throws IOException {
		TextControl result = new TextControl(new TestReactContext(_queue), model);
		result.write(new TagWriter());
		_queue.clear();
		return result;
	}

	/** Checks the value the client displays after processing all events sent to it. */
	private void assertLastValueSent(String json) {
		List<SSEEvent> events = _queue.events();
		assertFalse("The value must reach the client.", events.isEmpty());
		String patch = ((PatchEvent) events.get(events.size() - 1)).getPatch();
		assertTrue(patch, patch.contains("\"" + FieldState.VALUE__PROP + "\":" + json));
	}

	/**
	 * The initial state carries the disabled state of the model.
	 */
	public void testInitialDisabledState() {
		assertEquals(Boolean.FALSE, _field.state(FieldState.DISABLED__PROP));

		AbstractFieldModel disabledModel = new AbstractFieldModel("");
		disabledModel.setDisabled(true);
		TextControl disabledField = new TextControl(new TestReactContext(new CapturingQueue()), disabledModel);

		assertEquals(Boolean.TRUE, disabledField.state(FieldState.DISABLED__PROP));
		assertEquals(Boolean.FALSE, disabledField.state(FieldState.EDITABLE__PROP));
	}

	/**
	 * A change of the disabled state of the model is pushed to the client together with the
	 * editability it implies.
	 */
	public void testDisabledChangeIsPushed() {
		_model.setDisabled(true);

		assertEquals(Boolean.TRUE, _field.state(FieldState.DISABLED__PROP));
		assertEquals(Boolean.FALSE, _field.state(FieldState.EDITABLE__PROP));
		String patches = _queue.events().stream()
			.filter(PatchEvent.class::isInstance)
			.map(event -> ((PatchEvent) event).getPatch())
			.collect(Collectors.joining());
		assertTrue(patches, patches.contains("\"disabled\":true"));

		_queue.clear();
		_model.setDisabled(false);

		assertEquals(Boolean.FALSE, _field.state(FieldState.DISABLED__PROP));
		assertEquals(Boolean.TRUE, _field.state(FieldState.EDITABLE__PROP));
		assertFalse("A state change must be pushed.", _queue.events().isEmpty());
	}

	/**
	 * A value sent by a client for a disabled field is not written to the model.
	 */
	public void testDisabledFieldIgnoresClientValue() {
		_model.setDisabled(true);

		_field.executeClientCommand("valueChanged", Map.of("value", "typed"));

		assertEquals("", _model.getValue());
	}

	/**
	 * A control displaying a field.
	 */
	private static final class Container extends ReactControl {

		ReactControl _child;

		Container(ReactContext context) {
			super(context, null, "TLPanel");
		}

		/** Sends the state with the child, as a container does whose layout changes. */
		void send() {
			putState("child", _child);
		}
	}

	/**
	 * A text-field control exposing its server-side state for assertions.
	 */
	private static final class TextControl extends ReactFormFieldControl {

		TextControl(ReactContext context, AbstractFieldModel model) {
			super(context, model, "TLTextInput");
		}

		Object state(String key) {
			return getState(key);
		}

		void showOtherText(String text) {
			putState(FieldState.VALUE__PROP, text);
		}
	}

	/**
	 * An {@link SSEUpdateQueue} that captures enqueued events for assertions instead of flushing
	 * them to a connection.
	 */
	private static final class CapturingQueue extends SSEUpdateQueue {

		private final List<SSEEvent> _events = new ArrayList<>();

		@Override
		public void enqueue(SSEEvent event) {
			_events.add(event);
		}

		List<SSEEvent> events() {
			return _events;
		}

		void clear() {
			_events.clear();
		}

		<T extends SSEEvent> T singleEvent(Class<T> type) {
			assertEquals("Expected exactly one event: " + _events, 1, _events.size());
			return type.cast(_events.get(0));
		}
	}

	/**
	 * A minimal {@link ReactContext} backed only by an {@link SSEUpdateQueue}, with no application
	 * services.
	 */
	private static final class TestReactContext implements ReactContext {

		private final SSEUpdateQueue _sseQueue;

		TestReactContext(SSEUpdateQueue queue) {
			_sseQueue = queue;
		}

		@Override
		public String allocateId() {
			return _sseQueue.allocateId();
		}

		@Override
		public String getWindowName() {
			return "testWindow";
		}

		@Override
		public String getContextPath() {
			return "";
		}

		@Override
		public SSEUpdateQueue getSSEQueue() {
			return _sseQueue;
		}

		@Override
		public ReactWindowRegistry getWindowRegistry() {
			return null;
		}

		@Override
		public ModelScope getModelScope() {
			return null;
		}
	}

	/**
	 * The test suite, started with the resource bundles a rejected input needs for its message.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestReactFormFieldControl.class, ResourcesModule.Module.INSTANCE));
	}

}
