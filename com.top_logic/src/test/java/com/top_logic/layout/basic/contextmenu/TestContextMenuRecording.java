/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.basic.contextmenu;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.TestControl;

import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.layout.DialogWindowScope;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.AbstractCommandModel;
import com.top_logic.layout.basic.ActivateCommand;
import com.top_logic.layout.basic.Command;
import com.top_logic.layout.basic.CommandHandlerCommand;
import com.top_logic.layout.basic.CommandModel;
import com.top_logic.layout.basic.CommandModelFactory;
import com.top_logic.layout.basic.I18NConstants;
import com.top_logic.layout.basic.component.ControlSupport;
import com.top_logic.layout.form.control.ButtonControl;
import com.top_logic.layout.form.popupmenu.PopupCommandNaming;
import com.top_logic.layout.internal.SubsessionHandler;
import com.top_logic.layout.internal.WindowId;
import com.top_logic.layout.scripting.action.ApplicationAction;
import com.top_logic.layout.scripting.action.LabeledButtonAction;
import com.top_logic.layout.scripting.action.CommandExecution;
import com.top_logic.layout.scripting.recorder.ScriptingRecorder;
import com.top_logic.layout.scripting.recorder.ScriptingRecorder.Event;
import com.top_logic.layout.scripting.runtime.LiveActionContext;
import com.top_logic.layout.scripting.runtime.action.ApplicationActionOp;
import com.top_logic.layout.scripting.runtime.action.ApplicationAssertion;
import com.top_logic.layout.scripting.runtime.action.ExpectedFailureActionOp.ExpectedFailureAction;
import com.top_logic.layout.structure.DialogModel;
import com.top_logic.layout.structure.DialogWindowControl;
import com.top_logic.layout.table.control.TableControl;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.html.layout.MainLayout;
import com.top_logic.tool.boundsec.AbstractCommandHandler;
import com.top_logic.tool.boundsec.CommandHandler;
import com.top_logic.tool.boundsec.HandlerResult;
import com.top_logic.tool.boundsec.confirm.CommandConfirmation;
import com.top_logic.tool.boundsec.confirm.DefaultConfirmation;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests recording and replaying commands chosen from the context menu of a table row.
 */
@SuppressWarnings("javadoc")
public class TestContextMenuRecording extends AbstractElementContextMenuTest {

	private static final ResKey FAILURE = I18NConstants.ERROR_BUTTON_INACTIVE;

	/** The problem the commands currently fail with, <code>null</code> for success. */
	static RuntimeException _problem;

	/** Number of successful or failed command executions. */
	static int _executionCount;

	private TableControl _control;

	private Iterator<Event> _newEvents;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_problem = null;
		_executionCount = 0;
		// Recording requires a user and the main layout.
		TLSubSessionContext subSession = displayContext().getSubSessionContext();
		subSession.setPerson(PersonManager.getManager().getRoot());
		MainLayout mainLayout = component().getMainLayout();
		TLContextManager.initLayoutContext(subSession,
			new SubsessionHandler(new ContentHandlersRegistry(), new WindowId("test"), null, null) {
				@Override
				public MainLayout getMainLayout() {
					return mainLayout;
				}
			});
		enableUpdates();
		assertTrue("Recording is not enabled.", ScriptingRecorder.isEnabled());

		_newEvents = ScriptingRecorder.getInstance().getEventPointer();
		events();
		_control = control(table("first", "second"));
	}

	public void testConfirmed() {
		menu(confirmedCommand());

		assertEquals(list(), record(() -> click(0)));
		assertEquals("Waiting for confirmation.", 0, _executionCount);

		ApplicationAction action = single(record(() -> confirm()));
		assertEquals(1, _executionCount);
		assertEntry(action);

		replay(action);
		assertEquals(2, _executionCount);
		assertEquals(list(), openDialogs());
	}

	/** A command that is not confirmed has no effect that could be replayed. */
	public void testRefused() {
		menu(confirmedCommand());

		assertEquals(list(), record(() -> click(0)));
		assertEquals(list(), record(() -> refuse()));
		assertEquals(0, _executionCount);
	}

	/** The command confirmed is not dispatched by the button itself. */
	public void testIndirectlyConfirmed() {
		CommandModel dispatching = confirmedCommand();
		menu(plain(context -> dispatching.executeCommand(context)));

		ApplicationAction action = single(record(() -> click(0)));
		assertEntry(action);
		assertEquals("The click is recorded only once.", list(), record(() -> confirm()));
		assertEquals(1, _executionCount);

		replay(action);
		assertEquals(2, _executionCount);
		assertEquals(list(), openDialogs());
	}

	public void testFailingResult() {
		menu(plain(context -> {
			_executionCount++;
			return _problem == null ? HandlerResult.DEFAULT_RESULT : HandlerResult.error(FAILURE);
		}));
		assertFailureExpected(() -> click(0));
	}

	public void testFailingException() {
		menu(plain(TestContextMenuRecording::execute));
		assertFailureExpected(() -> {
			try {
				click(0);
			} catch (TopLogicException ex) {
				return;
			}
			fail("Problem must be reported to the user.");
		});
	}

	/** The problem is unknown to the command. */
	public void testInternalError() {
		menu(plain(TestContextMenuRecording::execute));
		_problem = new IllegalStateException("internal");

		ApplicationAction action = single(record(() -> {
			try {
				click(0);
			} catch (IllegalStateException ex) {
				return;
			}
			fail("Problem must be reported to the user.");
		}));
		replay(action);
	}

	public void testFailingComponentCommand() {
		menu(componentCommand(Map.of()));
		assertFailureExpected(() -> click(0));
	}

	public void testFailingAfterConfirmation() {
		menu(confirmedCommand());
		assertFailureExpected(() -> {
			click(0);
			newInteraction();
			ScriptingRecorder.getInstance().setRecordingActive(true);
			confirm();
		});
	}

	public void testDoNotRecord() {
		menu(componentCommand(Map.of(AbstractCommandHandler.DO_NOT_RECORD, true)));

		assertEquals(list(), record(() -> click(0)));
		assertEquals(1, _executionCount);
	}

	/** The handler is not called by a component command. */
	public void testDoNotRecordHandler() {
		menu(CommandModelFactory.commandModel(
			new CommandHandlerCommand(AbstractCommandHandler.newInstance(TestHandler.class, "test"), component(),
				Map.of(AbstractCommandHandler.DO_NOT_RECORD, true))));

		assertEquals(list(), record(() -> click(0)));
		assertEquals(1, _executionCount);
	}

	/** An entry that is not found by its label is recorded without its menu. */
	public void testSameLabels() {
		Command command = TestContextMenuRecording::execute;
		menu(plain(command), plain(command));

		assertEntry(single(record(() -> click(0))));
		assertInstanceof(single(record(() -> click(1))), LabeledButtonAction.class);
	}

	/**
	 * Checks that a failure in the given interaction is recorded exactly once and that the recorded
	 * action only succeeds, if the command fails.
	 */
	private void assertFailureExpected(Runnable interaction) {
		_problem = new TopLogicException(FAILURE);
		ApplicationAction action = single(record(interaction));
		assertEquals(1, _executionCount);

		assertInstanceof(action, ExpectedFailureAction.class);
		ExpectedFailureAction expectation = (ExpectedFailureAction) action;
		assertFalse(expectation.getExpectedFailureMessage().isEmpty());
		assertEntry(expectation.getFailureAction());

		replay(action);
		assertEquals(2, _executionCount);
		assertEquals(list(), openDialogs());

		_problem = null;
		try {
			replay(action);
		} catch (ApplicationAssertion ex) {
			assertEquals(3, _executionCount);
			return;
		}
		fail("Missing failure not detected.");
	}

	private static void assertEntry(ApplicationAction action) {
		assertInstanceof(action, CommandExecution.class);
		assertInstanceof(((CommandExecution) action).getModelName(), PopupCommandNaming.Name.class);
	}

	private void menu(CommandModel... entries) {
		for (CommandModel entry : entries) {
			entry.setLabel(OPEN);
		}
		_menu = () -> List.of(entries);
	}

	private static CommandModel plain(Command command) {
		return new AbstractCommandModel() {
			@Override
			protected HandlerResult internalExecuteCommand(DisplayContext context) {
				return command.executeCommand(context);
			}
		};
	}

	private CommandModel componentCommand(Map<String, Object> arguments) {
		return command(TestHandler.class, arguments);
	}

	private CommandModel confirmedCommand() {
		return command(ConfirmedHandler.class, Map.of());
	}

	private CommandModel command(Class<? extends CommandHandler> handler, Map<String, Object> arguments) {
		return CommandModelFactory.commandModel(AbstractCommandHandler.newInstance(handler, "test"), component(),
			arguments);
	}

	private LayoutComponent component() {
		return scope().getComponent();
	}

	private ControlSupport scope() {
		return (ControlSupport) displayContext().getExecutionScope();
	}

	/** Opens the context menu of the second row and presses the entry with the given index. */
	private void click(int index) {
		press(buttons(_control, rowId(_control, 1)).get(index));
	}

	/** Presses the OK button of the open dialog, which closes the dialog before executing the command. */
	private void confirm() {
		DialogModel dialog = refuse();
		press(new ButtonControl((CommandModel) dialog.getDefaultCommand()));
	}

	/** Closes the open dialog. */
	private DialogModel refuse() {
		DialogModel dialog = openDialogs().get(0).getDialogModel();
		dialog.getCloseAction().executeCommand(displayContext());
		return dialog;
	}

	private void press(ButtonControl button) {
		writeControl(button);
		scope().executeCommand(displayContext(), button.getID(),
			ActivateCommand.COMMAND_ID, Map.of());
	}

	private List<DialogWindowControl> openDialogs() {
		List<DialogWindowControl> result = new ArrayList<>();
		for (DialogWindowControl dialog : DialogWindowScope.of(displayContext().getWindowScope()).getDialogs()) {
			if (!dialog.getDialogModel().isClosed()) {
				result.add(dialog);
			}
		}
		return result;
	}

	private List<ApplicationAction> record(Runnable interaction) {
		newInteraction();
		ScriptingRecorder.getInstance().setRecordingActive(true);
		interaction.run();
		ScriptingRecorder.getInstance().setRecordingActive(false);
		return events();
	}

	private void replay(ApplicationAction action) {
		ApplicationActionOp<?> op = (ApplicationActionOp<?>) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY
			.getInstance((PolymorphicConfiguration<?>) reload(action));
		newInteraction();
		op.process(new LiveActionContext(null, component().getMainLayout(), displayContext()), null);
	}

	private static ApplicationAction reload(ApplicationAction action) {
		try {
			return (ApplicationAction) TypedConfiguration.fromString(TypedConfiguration.toString(action));
		} catch (Exception ex) {
			throw fail("Cannot load action.", ex);
		}
	}

	private List<ApplicationAction> events() {
		List<ApplicationAction> result = new ArrayList<>();
		while (_newEvents.hasNext()) {
			result.add(_newEvents.next().getAction());
		}
		return result;
	}

	private static ApplicationAction single(List<ApplicationAction> actions) {
		assertEquals(actions.toString(), 1, actions.size());
		return actions.get(0);
	}

	static HandlerResult execute(DisplayContext context) {
		_executionCount++;
		if (_problem != null) {
			throw _problem;
		}
		return HandlerResult.DEFAULT_RESULT;
	}

	public static class TestHandler extends AbstractCommandHandler {

		public TestHandler(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		public HandlerResult handleCommand(DisplayContext context, LayoutComponent component, Object model,
				Map<String, Object> arguments) {
			return execute(context);
		}
	}

	public static class ConfirmedHandler extends TestHandler {

		public interface Config extends AbstractCommandHandler.Config {
			@Override
			@ItemDefault(DefaultConfirmation.class)
			PolymorphicConfiguration<? extends CommandConfirmation> getConfirmation();
		}

		public ConfirmedHandler(InstantiationContext context, Config config) {
			super(context, config);
		}
	}

	public static Test suite() {
		Test test = contextMenuSetup(TestContextMenuRecording.class);
		test = ServiceTestSetup.createSetup(test, PersonManager.Module.INSTANCE);
		return TestControl.suite(new CustomPropertiesSetup(test,
			CustomPropertiesDecorator.createFileName(TestContextMenuRecording.class), true));
	}

}
