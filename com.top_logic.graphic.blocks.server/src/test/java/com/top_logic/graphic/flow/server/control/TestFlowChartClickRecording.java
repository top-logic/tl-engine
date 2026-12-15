/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.graphic.flow.server.control;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.graphic.flow.callback.ClickHandler;
import com.top_logic.graphic.flow.data.Box;
import com.top_logic.graphic.flow.data.ClickTarget;
import com.top_logic.graphic.flow.data.MouseButton;
import com.top_logic.graphic.flow.server.script.FlowFactory;
import com.top_logic.graphic.flow.server.scripting.DiagramElementNaming;
import com.top_logic.graphic.flow.server.scripting.FlowChartClickActionOp.FlowChartClickAction;
import com.top_logic.graphic.flow.server.ui.ScriptFlowChartBuilder.Config.HandlerDefinition;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.scripting.action.ApplicationAction;

/**
 * Test of recording and replaying clicks on elements of a flow chart.
 * 
 * @see DiagramControl#processClick(int, Set)
 * @see FlowChartClickAction
 */
@SuppressWarnings("javadoc")
public class TestFlowChartClickRecording extends AbstractFlowChartRecordingTest {

	/** The clicks performed so far. */
	static final List<Click> _clicks = new ArrayList<>();

	private record Click(ClickHandler handler, ClickTarget target, Set<MouseButton> buttons) {
		// Pure data.
	}

	@Override
	protected void setUp() throws Exception {
		_clicks.clear();
		super.setUp();
	}

	public void testPersistentObject() throws Throwable {
		display(() -> row(target("first", _allowed), target("first", _denied)));

		FlowChartClickAction action = recordClick(target(1), MouseButton.LEFT);
		assertClick("first", target(1), MouseButton.LEFT);

		rebuild();
		replay(action);
		assertClick("first", target(1), MouseButton.LEFT);
	}

	public void testTransientObject() throws Throwable {
		display(() -> row(target("first", node("n", _allowed)), target("first", node("n", _denied))));

		FlowChartClickAction action = recordClick(target(1), MouseButton.LEFT);

		rebuild();
		replay(action);
		assertClick("first", target(1), MouseButton.LEFT);
	}

	public void testButtons() throws Throwable {
		display(() -> target("first", _allowed));

		for (MouseButton[] buttons : new MouseButton[][] {
			{},
			{ MouseButton.RIGHT },
			{ MouseButton.MIDDLE, MouseButton.LEFT },
			{ MouseButton.LEFT, MouseButton.RIGHT, MouseButton.MIDDLE } }) {
			FlowChartClickAction action = recordClick(target(0), buttons);
			replay(action);
			assertClick("first", target(0), buttons);
		}

		assertEquals("The order is independent of the order of the pressed buttons.",
			list(MouseButton.LEFT, MouseButton.MIDDLE),
			recordClick(target(0), MouseButton.MIDDLE, MouseButton.LEFT).getButtons());
	}

	public void testHandlersOfSameObject() throws Throwable {
		display(() -> row(target("first", _allowed), target("second", _allowed)));

		FlowChartClickAction action = recordClick(target(1), MouseButton.LEFT);
		assertEquals("second", ((DiagramElementNaming.Name) action.getElement()).getHandler());

		rebuild();
		replay(action);
		assertClick("second", target(1), MouseButton.LEFT);
	}

	public void testElementWithoutObject() throws Throwable {
		display(() -> row(target("first", _allowed), target("first", null)));

		FlowChartClickAction action = recordClick(target(1), MouseButton.LEFT);
		replay(action);
		assertClick("first", target(1), MouseButton.LEFT);
	}

	public void testDifferentHandlersWithoutName() throws Throwable {
		display(() -> row(target(new UnnamedHandler(), _allowed), target(new UnnamedHandler(), _allowed)));

		assertFailed(click(target(0), MouseButton.LEFT), "different handler");
		assertEquals("The click is performed.", 1, _clicks.size());
	}

	public void testAmbiguousObject() throws Throwable {
		display(() -> row(target("first", node("n", _allowed)), target("first", node("n", _allowed))));

		assertFailed(click(target(0), MouseButton.LEFT), "same attribute values");
		assertEquals("The click is performed.", 1, _clicks.size());
	}

	public void testElementNotDisplayed() throws Throwable {
		display(() -> row(target("first", _allowed), target("first", node("n", _allowed))));
		FlowChartClickAction persistent = recordClick(target(0), MouseButton.LEFT);
		FlowChartClickAction described = recordClick(target(1), MouseButton.LEFT);

		display(() -> row(target("second", _allowed), target("first", node("n", _denied)),
			FlowFactory.dropRegion(empty(), (target, data) -> fail("Not a click target."), null, _allowed)));
		assertNotDisplayed(persistent);
		assertNotDisplayed(described);
		assertTrue(_clicks.isEmpty());
	}

	public void testNoHandler() throws Throwable {
		display(() -> target((ClickHandler) null, _allowed));

		assertNull(click(target(0), MouseButton.LEFT));
	}

	public void testScriptedHandler() throws Throwable {
		display(() -> target("script", _allowed));

		assertScriptExecuted(() -> recording(() -> control().processClick(target(0), Set.of(MouseButton.LEFT))));
		ApplicationAction action = lastAction();
		assertInstanceof(action, FlowChartClickAction.class);
		assertScriptExecuted(() -> replay(action));
	}

	/**
	 * The command sent by the client identifies the element and the buttons.
	 */
	public void testClientCommand() throws Throwable {
		display(() -> row(target("first", _allowed), target("first", _denied)));
		int nodeId = renderedId("ClickTarget", 1);

		ApplicationAction action = record(() -> control().executeCommand(DefaultDisplayContext.getDisplayContext(),
			"dispatchClick", Map.of("nodeId", nodeId, "mouseButtons", List.of("RIGHT", "LEFT"))));
		assertClick("first", target(1), MouseButton.LEFT, MouseButton.RIGHT);

		replay(action);
		assertClick("first", target(1), MouseButton.LEFT, MouseButton.RIGHT);
	}

	public void testNotRecording() throws Throwable {
		display(() -> target("first", _allowed));
		int before = events().size();

		control().processClick(target(0), Set.of(MouseButton.LEFT));

		assertEquals(1, _clicks.size());
		assertEquals(before, events().size());
	}

	private ClickTarget target(int index) {
		return (ClickTarget) element(index);
	}

	private Box target(String handler, Object userObject) {
		return target((ClickHandler) builder().handler(handler), userObject);
	}

	private Box target(ClickHandler handler, Object userObject) {
		return register(
			FlowFactory.clickTarget(empty(), handler, List.of(MouseButton.values()), false, null, userObject));
	}

	private ApplicationAction click(ClickTarget target, MouseButton... buttons) {
		_clicks.clear();
		return record(() -> control().processClick(target, Set.of(buttons)));
	}

	private FlowChartClickAction recordClick(ClickTarget target, MouseButton... buttons) {
		ApplicationAction action = click(target, buttons);
		assertInstanceof(action, FlowChartClickAction.class);
		return (FlowChartClickAction) action;
	}

	private void assertClick(String handlerName, ClickTarget target, MouseButton... buttons) {
		assertEquals(1, _clicks.size());
		Click click = _clicks.get(0);
		assertSame(builder().handler(handlerName), click.handler());
		assertSame("The displayed element is passed to the handler.", target, click.target());
		assertEquals(Set.of(buttons), click.buttons());
	}

	@Override
	protected void replay(ApplicationAction action) {
		_clicks.clear();
		super.replay(action);
	}

	private static final class UnnamedHandler implements ClickHandler {

		UnnamedHandler() {
			super();
		}

		@Override
		public void onClick(ClickTarget target, Set<MouseButton> buttons) {
			_clicks.add(new Click(this, target, buttons));
		}
	}

	/**
	 * {@link ClickHandler} not implemented in TL-Script.
	 */
	public static class TestHandler extends AbstractConfiguredInstance<TestHandler.Config> implements ClickHandler {

		public interface Config extends HandlerDefinition<TestHandler> {
			// Pure sum interface.
		}

		public TestHandler(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		public void onClick(ClickTarget target, Set<MouseButton> buttons) {
			_clicks.add(new Click(this, target, buttons));
		}
	}

	public static Test suite() {
		return recordingSuite(TestFlowChartClickRecording.class);
	}

}
