/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.security.selfservice.invitation.script;

import java.util.List;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.GenericMethodWithSecurity;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.operations.AbstractSimpleMethodBuilder;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.search.expr.config.operations.MethodBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.security.selfservice.invitation.InvitationModule;
import com.top_logic.security.selfservice.model.Invitation;
import com.top_logic.security.selfservice.model.TlSecuritySelfserviceFactory;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script function to send an invitation mail.
 *
 * <p>
 * When the function is evaluated {@link #usesSecurity() with security checks}, the current user
 * must be allowed to change the invitation. An invitation created in the same transaction may be
 * sent by its creator.
 * </p>
 *
 * @see InvitationModule#sendInvitation(Invitation)
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class SendInvitation extends GenericMethodWithSecurity {

	/**
	 * Creates a new {@link SendInvitation}.
	 *
	 * @param usesSecurity
	 *        See {@link #usesSecurity()}.
	 */
	protected SendInvitation(String name, SearchExpression[] arguments, boolean usesSecurity) {
		super(name, arguments, usesSecurity);
	}

	@Override
	public GenericMethod copy(SearchExpression[] arguments) {
		return new SendInvitation(getName(), arguments, usesSecurity());
	}

	@Override
	public boolean isSideEffectFree() {
		return false;
	}

	/**
	 * Sending a mail is an effect of the running script, never of its compilation.
	 */
	@Override
	public boolean canEvaluateAtCompileTime(Object[] arguments) {
		return false;
	}

	@Override
	public TLType getType(List<TLType> argumentTypes) {
		return null;
	}

	@Override
	protected Object eval(Object[] arguments, EvalContext definitions) {
		TLObject arg = asTLObjectNonNull(getArguments()[0], arguments[0]);
		if (!TLModelUtil.isCompatibleInstance(TlSecuritySelfserviceFactory.getInvitationType(), arg)) {
			throw new TopLogicException(
				I18NConstants.ERROR_NOT_AN_INVITATION__VAL_EXPR.fill(arg, getArguments()[0]));
		}

		Invitation invitation = (Invitation) arg;
		ObjectChangeCheck.check(usesSecurity(), getName(), invitation);
		return InvitationModule.getInstance().sendInvitation(invitation);
	}

	/**
	 * {@link MethodBuilder} for {@link SendInvitation}s.
	 */
	public static class Builder extends AbstractSimpleMethodBuilder<SendInvitation> {

		/** Description of parameters for a {@link SendInvitation}. */
		public static final ArgumentDescriptor DESCRIPTOR = ArgumentDescriptor.builder()
			.mandatory("invitation")
			.build();

		/**
		 * Creates a {@link Builder}.
		 */
		public Builder(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public ArgumentDescriptor descriptor() {
			return DESCRIPTOR;
		}

		@Override
		public SendInvitation build(Expr expr, SearchExpression[] args)
				throws ConfigurationException {
			return new SendInvitation(getName(), args, true);
		}

	}

}

