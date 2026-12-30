/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.persistency.TLDeleteConstraints;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.tool.execution.DeleteVetoDisabledRule;
import com.top_logic.tool.execution.ExecutableState;

/**
 * {@link ViewExecutabilityRule} disabling a command whose input is an object that must not be
 * deleted.
 *
 * <p>
 * An object vetoing its deletion (see {@link TLObject}), and an object whose deletion is forbidden by
 * the {@link TLDeleteConstraints} of the model, cannot be deleted, independent of the access rights
 * of the user: the deletion would be rejected at commit. The command is disabled and gives the veto
 * as its reason. For a collection input, each object in it is checked, the first veto decides. An
 * input that is no object is nothing to check: the rule answers executable, so that it composes with
 * a rule like {@link NullInputDisabled} that decides about a missing input. If a constraint cannot
 * be evaluated, the problem is logged and the command is disabled.
 * </p>
 *
 * <p>
 * The constraints of the parts deleted together with the input are checked at commit only.
 * </p>
 *
 * <p>
 * A constraint may read any object, e.g. those referring to the one to be deleted. The rule therefore
 * decides again after each change of any object, for as long as the command is displayed.
 * </p>
 *
 * <p>
 * The {@link DeleteObjectAction} brings this rule of its own. Configure it explicitly for a command
 * deleting its input by other means, e.g. by a script:
 * </p>
 *
 * <pre>
 * &lt;executability&gt;
 *   &lt;null-input-disabled/&gt;
 *   &lt;delete-veto-disabled/&gt;
 * &lt;/executability&gt;
 * </pre>
 *
 * @implNote The decision is {@link DeleteVetoDisabledRule#deletability(Object)}.
 */
public class DeleteVetoDisabled implements ViewExecutabilityRule, ContextDependentRule, ObservableRule {

	/**
	 * Configuration for {@link DeleteVetoDisabled}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends ViewExecutabilityRule.Config {

		/** Tag name of a {@link DeleteVetoDisabled} in a list of executability rules. */
		String TAG_NAME = "delete-veto-disabled";

		@Override
		@ClassDefault(DeleteVetoDisabled.class)
		Class<? extends ViewExecutabilityRule> getImplementationClass();
	}

	private final DeleteVetoCheck _check = new DeleteVetoCheck();

	private ViewContext _context;

	/**
	 * Creates a {@link DeleteVetoDisabled}.
	 */
	public DeleteVetoDisabled() {
		// No configuration.
	}

	/**
	 * Creates a {@link DeleteVetoDisabled} from configuration.
	 */
	@CalledByReflection
	public DeleteVetoDisabled(InstantiationContext context, Config config) {
		this();
	}

	@Override
	public void bind(ViewContext context) {
		_context = context;
	}

	@Override
	public Runnable observe(Runnable revalidate) {
		ModelScope scope = _context == null ? null : _context.getModelScope();
		Registration registration =
			scope == null ? Registration.NONE : scope.addModelListener(change -> {
				_check.modelChanged();
				revalidate.run();
			});
		return registration::dispose;
	}

	@Override
	public ExecutableState isExecutable(Object input) {
		return _check.deletability(input);
	}
}
