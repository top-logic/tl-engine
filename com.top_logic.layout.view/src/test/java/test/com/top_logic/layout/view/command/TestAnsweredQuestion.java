/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.json.JSON;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.MessageButtonType;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.overlay.ReactDialogManagerControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ButtonState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DirtyChannel;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.ConfirmAction;
import com.top_logic.layout.view.command.DirtyCheckScope;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.command.I18NConstants;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that a command whose {@link ConfirmAction question} the user has answered runs, or says why
 * it is not possible any more.
 */
public class TestAnsweredQuestion extends AbstractModelAccessTest {

	/** The reason of the rule of the tested command. */
	private static final ExecutableState REFUSED =
		ExecutableState.createDisabledState(I18NConstants.ERROR_UPLOAD_NOT_DISPLAYED);

	private SSEUpdateQueue _sseQueue;

	private ViewContext _page;

	private ReactDialogManagerControl _dialogs;

	/** What the rule of the tested command answers. */
	private ExecutableState _state = ExecutableState.EXECUTABLE;

	@Override
	protected Person initialUser() {
		return _root;
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ArgumentsProbe.reset();
		_sseQueue = new SSEUpdateQueue();
		_page = new DefaultViewContext(
			new DefaultReactContext("", "test", _sseQueue, new ReactWindowRegistry("test")));
		_dialogs = new ReactDialogManagerControl(_page);
	}

	@Override
	protected void tearDown() throws Exception {
		ArgumentsProbe.reset();
		_dialogs.cleanupTree();
		_sseQueue.shutdown();
		super.tearDown();
	}

	/** The confirmed command runs with what it was asked for. */
	public void testRunsAfterYes() throws Exception {
		model(DirtyCheckScope.NONE).execute(_task);
		assertEquals(List.of(), executed());

		assertNull(answer(MessageButtonType.YES));

		assertEquals(List.of(_task), executed());
	}

	/** A command that is asked again after a declined question runs once confirmed. */
	public void testRunsAfterNoAndYes() throws Exception {
		ViewCommandModel model = model(DirtyCheckScope.NONE);
		model.execute(_task);
		assertNull(answer(MessageButtonType.NO));
		assertEquals(List.of(), executed());

		model.execute(_task);
		assertNull(answer(MessageButtonType.YES));

		assertEquals(List.of(_task), executed());
	}

	/** A command its rule forbids while the question is open gives the reason instead of running. */
	public void testForbiddenMeanwhile() throws Exception {
		model(DirtyCheckScope.NONE).execute(_task);
		_state = REFUSED;

		TopLogicException failure = answer(MessageButtonType.YES);

		assertEquals(List.of(), executed());
		assertNotNull("The reason is told.", failure);
		assertEquals(I18NConstants.ERROR_UPLOAD_NOT_DISPLAYED, failure.getDetails());
	}

	/** Declining a command that is forbidden meanwhile needs no explanation. */
	public void testForbiddenMeanwhileAndDeclined() throws Exception {
		model(DirtyCheckScope.NONE).execute(_task);
		_state = REFUSED;

		assertNull(answer(MessageButtonType.NO));

		assertEquals(List.of(), executed());
	}

	/** An object that is deleted while the question is open is named as the reason. */
	public void testDeletedMeanwhile() throws Exception {
		model(DirtyCheckScope.NONE).execute(_task);
		deleteTask();

		TopLogicException failure = answer(MessageButtonType.YES);

		assertEquals(List.of(), executed());
		assertNotNull("The reason is told.", failure);
		assertNotNull(failure.getDetails());
	}

	/** One of several objects being deleted refuses the command, which was confirmed for all of them. */
	public void testOneOfSeveralDeletedMeanwhile() throws Exception {
		model(DirtyCheckScope.NONE).execute(List.of(_project, _task));
		deleteTask();

		assertNotNull("The reason is told.", answer(MessageButtonType.YES));

		assertEquals(List.of(), executed());
	}

	/**
	 * An activation that asked about unsaved changes gives the reason when it has become impossible:
	 * the user has decided to go on.
	 */
	public void testActivationForbiddenAfterUnsavedChanges() throws Exception {
		DirtyChannel dirty = _page.getDirtyChannel();
		UnsavedInput input = new UnsavedInput();
		dirty.updateState(input, true);
		ViewCommandModel model = model(DirtyCheckScope.VIEW);
		ChannelVetoException veto = CommandFailures.outcome(ChannelVetoException.class, () -> model.activate(_task));
		assertNotNull("Asks about the unsaved changes.", veto);

		dirty.updateState(input, false);
		_state = REFUSED;
		TopLogicException failure = CommandFailures.outcome(() -> veto.getContinuation().run());

		assertNotNull("The reason is told.", failure);
		assertEquals(I18NConstants.ERROR_UPLOAD_NOT_DISPLAYED, failure.getDetails());
	}

	/** An activation the user is not asked about stays silent. */
	public void testForbiddenActivationIsSilent() throws Exception {
		_state = REFUSED;

		model(DirtyCheckScope.NONE).activate(_task);

		assertEquals(0, _dialogs.displayedChildren().size());
	}

	/** A command asking before it runs, with a rule answering the {@link #_state}. */
	private ViewCommandModel model(DirtyCheckScope check) throws Exception {
		GenericViewCommand.Config config = TestActionTone.parseCommand(
			ViewCommand.Config.CHECK_DIRTY + "='" + check.name() + "'",
			"<confirm expr=\"'Really?'\"/>" + TestConfiguredActionArguments.PROBE);
		return new ViewCommandModel(_page, TestActionTone.instantiate(config), config, null, input -> _state,
			_page.getDirtyChannel());
	}

	/** The inputs the action behind the question ran with. */
	private static List<Object> executed() {
		List<Object> result = new ArrayList<>();
		for (ActionArguments arguments : ArgumentsProbe.SEEN) {
			result.add(arguments.value());
		}
		return result;
	}

	private void deleteTask() {
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			_task.tDelete();
			tx.commit();
		}
	}

	/**
	 * Clicks the given button of the question.
	 *
	 * @return The failure shown to the user, <code>null</code> for none.
	 */
	private TopLogicException answer(MessageButtonType type) throws Exception {
		assertEquals("The user is asked.", 1, _dialogs.displayedChildren().size());
		ReactButtonControl button = button(_dialogs, Resources.getInstance().getString(type.getButtonLabelKey()));
		assertNotNull(button);
		TopLogicException failure =
			CommandFailures.outcome(() -> button.executeCommand(ReactButtonControl.CMD_CLICK, Map.of()));
		assertEquals("The question is closed.", 0, _dialogs.displayedChildren().size());
		return failure;
	}

	private static ReactButtonControl button(ReactControl root, String label) throws Exception {
		if (root instanceof ReactButtonControl button
			&& label.equals(((Map<?, ?>) JSON.fromString(button.stateAsJSON())).get(ButtonState.LABEL__PROP))) {
			return button;
		}
		for (ReactControl child : root.displayedChildren()) {
			ReactButtonControl result = button(child, label);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	/** Input a form holds unsaved. */
	private static final class UnsavedInput implements StateHandler {

		@Override
		public boolean isDirty() {
			return true;
		}

		@Override
		public boolean hasErrors() {
			return false;
		}

		@Override
		public void executeSave() {
			throw new UnsupportedOperationException("The tests settle the input themselves.");
		}

		@Override
		public void executeDiscard() {
			throw new UnsupportedOperationException("The tests settle the input themselves.");
		}

		@Override
		public String getDescription() {
			return "input";
		}
	}

	/** The suite of tests, with the model of {@link AbstractModelAccessTest}. */
	public static Test suite() {
		return suite(TestAnsweredQuestion.class);
	}
}
