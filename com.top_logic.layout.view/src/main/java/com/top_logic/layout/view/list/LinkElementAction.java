/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import com.top_logic.layout.view.command.WithValueArgument;
import com.top_logic.layout.view.command.WithResultActions;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link ViewAction} that attaches the chain's current input value through the enclosing
 * {@link ObjectListElement &lt;object-list&gt;}.
 *
 * <p>
 * Runs the list's configured link function with the values of the list's inputs and the element in
 * a transaction, then resets the list's new-element channel to a fresh transient element. Typical
 * usage in a new-element template, over the transient element the entered field values have been
 * written to:
 * </p>
 *
 * <pre>
 * &lt;generic-command placement="TOOLBAR"&gt;
 *   &lt;store-form-state&gt;
 *     &lt;with-result&gt;
 *       &lt;link-element/&gt;
 *     &lt;/with-result&gt;
 *   &lt;/store-form-state&gt;
 * &lt;/generic-command&gt;
 * </pre>
 */
@InApp
public class LinkElementAction implements ViewAction {

	/**
	 * Configuration for {@link LinkElementAction}.
	 */
	@TagName("link-element")
	public interface Config extends PolymorphicConfiguration<LinkElementAction>, WithResultActions, WithValueArgument {

		@Override
		@ClassDefault(LinkElementAction.class)
		Class<? extends LinkElementAction> getImplementationClass();
	}

	/**
	 * Creates a new {@link LinkElementAction}.
	 */
	@CalledByReflection
	public LinkElementAction(InstantiationContext context, Config config) {
		// No configuration state.
	}

	@Override
	public Object execute(ReactContext context, Object input) {
		ObjectListScope scope = listScope(context);
		Object result = scope.linkElement(input);

		// The entered values are stored in the linked element now: drop the enclosing form's edit
		// session before switching the new-element channel, so the reset is not vetoed as
		// discarding unsaved changes.
		FormModel formModel = ((ViewContext) context).getFormModel();
		FormControl form = formModel == null ? null : formModel.getCommandForm();
		if (form != null) {
			form.executeCancel();
		}

		scope.resetNewElement();
		return result;
	}

	/**
	 * The access checks the enclosing list declares for linking the processed element, see
	 * {@link ObjectListElement.Config#getLinkAccess()}, applied to the main argument of the command.
	 */
	@Override
	public ViewExecutabilityRule getIntrinsicRule() {
		return new ListAccessRule(ObjectListScope::linkAccess);
	}

	/**
	 * The {@link ObjectListScope} of the given context.
	 *
	 * @throws TopLogicException
	 *         if the action executes outside an {@link ObjectListElement} template.
	 */
	static ObjectListScope listScope(ReactContext context) {
		ObjectListScope scope = ((ViewContext) context).getScope(ObjectListScope.class);
		if (scope == null) {
			throw new TopLogicException(I18NConstants.ERROR_NO_OBJECT_LIST_SCOPE);
		}
		return scope;
	}

	/**
	 * Ends the edit session of the form and resets the channel of the new element.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}
}
