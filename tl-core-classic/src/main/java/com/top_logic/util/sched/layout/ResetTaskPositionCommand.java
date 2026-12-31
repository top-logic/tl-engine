/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout;

import java.util.Date;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.DisplayUnit;
import com.top_logic.layout.basic.CommandModel;
import com.top_logic.layout.form.model.DateTimeField;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.layout.messagebox.MessageBox;
import com.top_logic.layout.messagebox.MessageBox.ButtonType;
import com.top_logic.layout.messagebox.SimpleFormDialog;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.tool.boundsec.CommandHandler;
import com.top_logic.tool.boundsec.HandlerResult;
import com.top_logic.tool.boundsec.conditional.CommandStep;
import com.top_logic.tool.boundsec.conditional.Failure;
import com.top_logic.tool.boundsec.conditional.Hide;
import com.top_logic.tool.boundsec.conditional.PreconditionCommandHandler;
import com.top_logic.tool.boundsec.conditional.Success;
import com.top_logic.layout.form.component.AbstractApplyCommandHandler;
import com.top_logic.util.sched.Scheduler;
import com.top_logic.util.sched.task.duedate.DueDateTask;

/**
 * {@link CommandHandler} letting a {@link DueDateTask} process everything again since a time the
 * user enters.
 *
 * <p>
 * Only displayed for a task that {@link DueDateTask#isPositionRemembered() remembers its position}.
 * </p>
 *
 * @see DueDateTask#resetPosition(Date)
 */
public class ResetTaskPositionCommand extends PreconditionCommandHandler {

	/**
	 * The {@link CommandHandler#getID() id} of the {@link ResetTaskPositionCommand}.
	 */
	public static final String COMMAND_ID = "resetTaskPosition";

	/**
	 * Creates a {@link ResetTaskPositionCommand} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ResetTaskPositionCommand(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	protected CommandStep prepare(LayoutComponent component, Object model, Map<String, Object> arguments) {
		if (!(model instanceof DueDateTask<?, ?> task) || !task.isPositionRemembered()) {
			return new Hide();
		}
		ResKey problem = task.getPositionResetProblem();
		if (problem != null) {
			return new Failure(problem);
		}
		return new Success() {
			@Override
			protected void doExecute(DisplayContext context) {
				new PositionDialog(component, task).open(context);
			}
		};
	}

	/**
	 * Dialog asking for the time since which everything is processed again.
	 */
	private static final class PositionDialog extends SimpleFormDialog {

		private final LayoutComponent _component;

		private final DueDateTask<?, ?> _task;

		PositionDialog(LayoutComponent component, DueDateTask<?, ?> task) {
			super(I18NConstants.RESET_POSITION_TITLE, I18NConstants.RESET_POSITION_HEADER,
				I18NConstants.RESET_POSITION_MESSAGE__TASK.fill(Scheduler.getTaskLabel(task)),
				DisplayDimension.dim(450, DisplayUnit.PIXEL), DisplayDimension.dim(250, DisplayUnit.PIXEL));
			_component = component;
			_task = task;
		}

		@Override
		protected void fillFormContext(FormContext context) {
			DateTimeField time = new DateTimeField(INPUT_FIELD, _task.getPosition(), false);
			time.setMandatory(true);
			time.setLabel(I18NConstants.RESET_POSITION_HEADER);
			context.addMember(time);
		}

		@Override
		protected void fillButtons(List<CommandModel> buttons) {
			buttons.add(MessageBox.button(ButtonType.OK, this::reset));
			buttons.add(MessageBox.button(ButtonType.CANCEL, getDiscardClosure()));
		}

		private HandlerResult reset(DisplayContext context) {
			FormContext form = getFormContext();
			if (!form.checkAll()) {
				return AbstractApplyCommandHandler.createErrorResult(form);
			}
			_task.resetPosition((Date) form.getField(INPUT_FIELD).getValue());
			_component.fireModelModifiedEvent(_task, _component);
			return getDiscardClosure().executeCommand(context);
		}
	}

}
