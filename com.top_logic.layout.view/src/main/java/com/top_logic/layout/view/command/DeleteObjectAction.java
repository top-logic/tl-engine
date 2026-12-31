/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.Collection;
import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.component.WithCommitMessage;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.ButtonTone;
import com.top_logic.layout.view.security.IntrinsicAccessRules;
import com.top_logic.layout.view.security.WithCommandId;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.operations.ModelFunctions;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;

/**
 * {@link ViewAction} deleting the object it receives.
 *
 * <p>
 * The object is deleted the way the TL-Script function {@code delete()} deletes it, including the
 * parts of its compositions, in a transaction of its own (a transaction nested in an enclosing
 * {@link WithTransactionAction} commits together with that one). The current user must hold the
 * right to delete the object; a refusal aborts the chain with the message of {@code delete()}.
 * A {@link WriteChannelAction} with {@link WriteChannelAction.Config#isClear() clear} following it
 * empties the channel that held the deleted object.
 * </p>
 *
 * <p>
 * The deletion is committed with the configured commit message, by default with a message naming
 * the deleted object.
 * </p>
 *
 * <p>
 * The action brings its executability: a command deleting its input is offered only where the
 * user may delete that input (see {@link IntrinsicAccessRules} for how a refusal is displayed), and it
 * is disabled for an input that vetoes its deletion, or whose deletion is forbidden by a delete
 * constraint of the model (see {@link DeleteVetoDisabled}). The approval
 * rules of the application decide about the deletion as well, a {@link Config#getCommandId() command
 * ID} exempts the action from the rules excluding it. These checks
 * come after the configured rules of the command, so a configured {@link VisibleIf} hides the
 * command even where the checks would only disable it.
 * </p>
 *
 * <p>
 * Example: delete the selected project.
 * </p>
 *
 * <pre>
 * &lt;generic-command inputs="project"&gt;
 *   &lt;executability&gt;
 *     &lt;null-input-disabled/&gt;
 *   &lt;/executability&gt;
 *   &lt;delete-object/&gt;
 *   &lt;write-channel name="project" clear="true"/&gt;
 * &lt;/generic-command&gt;
 * </pre>
 *
 * @implNote Deletion and the permission check are {@link ModelFunctions#delete(Object, boolean)}.
 */
@InApp
public class DeleteObjectAction implements ViewAction {

	/**
	 * Configuration for {@link DeleteObjectAction}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<DeleteObjectAction>, WithCommitMessage, WithValueArgument, WithCommandId {

		/** Tag name of a {@link DeleteObjectAction} in an action chain. */
		String TAG_NAME = "delete-object";

		@Override
		@ClassDefault(DeleteObjectAction.class)
		Class<? extends DeleteObjectAction> getImplementationClass();

		/**
		 * The message to annotate to the deletion.
		 *
		 * <p>
		 * If not set, the message names the deleted object.
		 * </p>
		 *
		 * <p>
		 * A message may contain the placeholder '{0}' that is replaced with the label of the deleted
		 * object.
		 * </p>
		 */
		@Override
		ResKey1 getCommitMessage();
	}

	private final ViewCommitMessage _commitMessage;

	private final String _commandId;

	/**
	 * Creates a {@link DeleteObjectAction} from configuration.
	 */
	@CalledByReflection
	public DeleteObjectAction(InstantiationContext context, Config config) {
		_commitMessage = new ViewCommitMessage(context, config,
			com.top_logic.layout.form.component.I18NConstants.DELETED__MODEL);
		_commandId = config.getCommandId();
	}

	/**
	 * The deletion right on the command input, and that neither the input nor a delete constraint of the
	 * model vetoes its deletion.
	 */
	@Override
	public ViewExecutabilityRule getIntrinsicRule() {
		return CombinedViewExecutabilityRule.combine(List.of(
			IntrinsicAccessRules.onInput(SimpleBoundCommandGroup.DELETE, _commandId),
			new DeleteVetoDisabled()));
	}

	/**
	 * Deleting is destructive.
	 */
	@Override
	public ButtonTone getTone() {
		return ButtonTone.DANGER;
	}

	@Override
	public Object execute(ReactContext context, Object input) {
		if (input == null) {
			return null;
		}
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction(_commitMessage.create(input))) {
			if (input instanceof TLObject || input instanceof Collection<?>) {
				ModelFunctions.delete(input, true);
			}
			tx.commit();
		}
		return null;
	}
}
