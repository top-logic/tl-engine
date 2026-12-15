/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.selfservice.invitation.script;

import com.top_logic.base.mail.MailSenderService;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.security.selfservice.invitation.InvitationModule;

/**
 * TL-Script functions for the password reset by the user who has forgotten the password.
 *
 * @implNote Every public static method here is a TL-Script function named by the
 *           {@link ScriptPrefix} of this class followed by the capitalized method name, so
 *           {@link #enabled()} is called <code>passwordResetEnabled</code>.
 */
@ScriptPrefix(PasswordResetFunctions.PREFIX)
public class PasswordResetFunctions extends TLScriptFunctions {

	/** Prefix all function names of this class start with. */
	public static final String PREFIX = "passwordReset";

	/**
	 * Whether users can reset a forgotten password in this application.
	 *
	 * <p>
	 * The reset proves the account holder with a verification code sent by mail, so it needs the
	 * {@link InvitationModule} and a configured mail server.
	 * </p>
	 *
	 * @return <code>true</code> if the {@link InvitationModule} is active and the application can
	 *         send mails.
	 *
	 * @implNote Checks {@link InvitationModule.Module#isActive()} and
	 *           {@link MailSenderService#isConfigured()}.
	 */
	@Label("Password reset enabled")
	@SideEffectFree
	public static boolean enabled() {
		return InvitationModule.Module.INSTANCE.isActive() && MailSenderService.isConfigured();
	}

}
