/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;

import java.util.Map;

import com.google.common.base.Objects;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.CommandGroupReference;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.tool.execution.service.AbstractConfiguredApprovalRule;
import com.top_logic.tool.execution.service.ApprovalContext;
import com.top_logic.tool.execution.service.CommandApprovalRule;
import com.top_logic.tool.execution.service.CommandApprovalService;

/**
 * {@link CommandApprovalRule} that delegates to another check.
 */
@InApp
public class DelegationApprovalRule extends AbstractConfiguredApprovalRule<DelegationApprovalRule.Config<?>> {

	/**
	 * Configuration options for {@link DelegationApprovalRule}.
	 */
	@TagName("delegation-rule")
	public interface Config<I extends DelegationApprovalRule> extends AbstractConfiguredApprovalRule.Config<I> {

		/** Configuration name for {@link #getCommandGroup()}. */
		String COMMAND_GROUP = "command-group";

		/** Configuration name for {@link #getTransformation()}. */
		String TRANSFORMATION = "transformation";

		/**
		 * The other {@link BoundCommandGroup} to check.
		 * 
		 * <p>
		 * If not given, the original group is checked.
		 * </p>
		 */
		@Name(COMMAND_GROUP)
		CommandGroupReference getCommandGroup();

		/**
		 * Function taking the target model as single argument and computing another object on which
		 * the check should take place, see {@link ModelTransformation}.
		 *
		 * <p>
		 * As TL-Script a function taking the target model, e.g. <code>model -&gt; ...</code>; a
		 * Java class implementing {@link ModelTransformation} can be given instead. If not given,
		 * the check takes place on the target model itself.
		 * </p>
		 */
		@Name(TRANSFORMATION)
		PolymorphicConfiguration<? extends ModelTransformation> getTransformation();

		/**
		 * Computation of the object on which a {@link DelegationApprovalRule} checks the command.
		 *
		 * @see Config#getTransformation()
		 */
		interface ModelTransformation {

			/**
			 * Computes the object on which the check takes place.
			 *
			 * @param model
			 *        The target model of the command.
			 * @return The object on which the {@link Config#getCommandGroup() command group} is
			 *         checked.
			 */
			Object transform(Object model);

		}
	}

	private final Config.ModelTransformation _transformation;

	private BoundCommandGroup _checkGroup;

	/**
	 * Creates a {@link DelegationApprovalRule} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public DelegationApprovalRule(InstantiationContext context, Config<?> config) {
		super(context, config);

		_checkGroup = config.getCommandGroup() == null ? null : config.getCommandGroup().resolve();
		_transformation = context.getInstance(config.getTransformation());
	}

	/**
	 * Delegates the check to the transformed model.
	 *
	 * <p>
	 * If the transformation reads a value the user must not read ({@link ReadDenied}), the command
	 * is not executable, with the reason {@link ReadDenied#getErrorKey()}.
	 * </p>
	 */
	@Override
	protected ExecutableState applyRule(ApprovalContext component, BoundCommandGroup commandGroup, String commandId,
			Object model, Map<String, Object> arguments) {
		BoundCommandGroup checkGroup = _checkGroup != null ? _checkGroup : commandGroup;
		Object checkModel;
		try {
			checkModel = _transformation == null ? model : _transformation.transform(model);
		} catch (ReadDenied ex) {
			return ExecutableState.createDisabledState(ex.getErrorKey());
		}

		if (checkGroup.equals(commandGroup) && Objects.equal(checkModel, model)) {
			// Make stack overflow less likely.
			return ExecutableState.EXECUTABLE;
		}

		return CommandApprovalService.getInstance().isExecutable(component, checkGroup, commandId, checkModel,
			arguments);
	}

}
