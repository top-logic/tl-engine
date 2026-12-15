/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.selfservice;

import com.top_logic.base.mail.MailSenderService;
import com.top_logic.base.user.UserInterface;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.security.selfservice.invitation.InvitationModule;

/**
 * TL-Script functions for the reset of a lost authenticator app by the user logging in, see
 * {@link RequestSecondFactorResetAction}.
 *
 * @implNote Every public static method here is a TL-Script function named by the
 *           {@link ScriptPrefix} of this class followed by the capitalized method name, so
 *           {@link #available()} is called <code>secondFactorResetAvailable</code>.
 */
@ScriptPrefix(SecondFactorResetFunctions.PREFIX)
public class SecondFactorResetFunctions extends TLScriptFunctions {

	/** Prefix all function names of this class start with. */
	public static final String PREFIX = "secondFactorReset";

	/**
	 * Whether the user logging in in the current window can reset the authenticator app of the
	 * account now.
	 *
	 * <p>
	 * The reset proves the account holder with a verification code sent by mail, so it needs the
	 * {@link InvitationModule}, a configured mail server and an e-mail address of the account. It
	 * is offered while a login, after the password, is due to confirm the authenticator app - not
	 * during the replacement of a forgotten password, which has proven the mailbox already.
	 * </p>
	 *
	 * @return <code>true</code> if the authenticator app of the account logging in can be reset.
	 *
	 * @implNote The login is checked by {@link RequestSecondFactorResetAction#resettableAccount()}.
	 */
	@Label("Authenticator app reset available")
	@SideEffectFree
	public static boolean available() {
		if (!InvitationModule.Module.INSTANCE.isActive() || !MailSenderService.isConfigured()) {
			return false;
		}
		Person account = RequestSecondFactorResetAction.resettableAccount();
		return account != null && hasEMail(account);
	}

	private static boolean hasEMail(Person account) {
		UserInterface user = account.getUser();
		String email = user == null ? null : user.getEMail();
		return email != null && !email.isEmpty();
	}

}
