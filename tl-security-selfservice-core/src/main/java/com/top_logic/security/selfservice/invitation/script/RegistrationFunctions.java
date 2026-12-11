/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.selfservice.invitation.script;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.model.search.expr.config.operations.UsesSecurity;
import com.top_logic.model.security.DeleteRight;
import com.top_logic.security.selfservice.invitation.SelfRegistration;
import com.top_logic.security.selfservice.model.Registration;

/**
 * TL-Script functions for accounts registered by visitors without an invitation.
 *
 * <p>
 * {@link #approve(Registration, boolean)} opens a transaction of its own, so it is called from a command
 * without transaction. {@link #reject(Registration, boolean)} changes data in the transaction of its caller,
 * so it is called from a command with transaction.
 * </p>
 *
 * @implNote Every public static method here is a TL-Script function named by the
 *           {@link ScriptPrefix} of this class followed by the capitalized method name, so
 *           {@link #approve(Registration, boolean)} is called <code>registrationApprove</code>.
 *
 * @see SelfRegistration
 */
@ScriptPrefix(RegistrationFunctions.PREFIX)
public class RegistrationFunctions extends TLScriptFunctions {

	/** Prefix all function names of this class start with. */
	public static final String PREFIX = "registration";

	/** Name of the TL-Script function {@link #approve(Registration, boolean)}. */
	public static final String APPROVE = PREFIX + "Approve";

	/** Name of the TL-Script function {@link #reject(Registration, boolean)}. */
	public static final String REJECT = PREFIX + "Reject";

	/** Name of the TL-Script function {@link #pending(Person, boolean)}. */
	public static final String PENDING = PREFIX + "Pending";

	/**
	 * Whether visitors can register an account of their own in this application.
	 *
	 * @return <code>true</code> if registration is switched on and the application can send mails.
	 *
	 * @implNote Calls {@link SelfRegistration#isEnabled()}.
	 */
	@Label("Registration enabled")
	@SideEffectFree
	public static boolean enabled() {
		return SelfRegistration.getInstance().isEnabled();
	}

	/**
	 * Whether a visitor registering an account must solve a captcha before a verification code is
	 * sent.
	 *
	 * @return <code>true</code> if the self-registration requires a captcha.
	 *
	 * @implNote Calls {@link SelfRegistration#isCaptchaRequired()}.
	 */
	@Label("Registration requires captcha")
	@SideEffectFree
	public static boolean captcha() {
		return SelfRegistration.getInstance().isCaptchaRequired();
	}

	/**
	 * Approves a pending registration: unlocks the registered account and sends the approval mail.
	 *
	 * <p>
	 * Fails for a registration that is not pending.
	 * </p>
	 *
	 * <p>
	 * In a script evaluated with the access rights of the current user, the function requires the
	 * right to change the registration.
	 * </p>
	 *
	 * @param registration
	 *        The registration to approve.
	 * @param usesSecurity
	 *        Whether the call is evaluated with the access rights of the current user.
	 * @return The result of the approval mail script, by default whether the mail was sent;
	 *         <code>null</code> if no approval mail is configured.
	 *
	 * @implNote Calls {@link SelfRegistration#approve(Registration)}.
	 */
	@Label("Approve registration")
	public static Object approve(@Mandatory Registration registration, @UsesSecurity boolean usesSecurity) {
		ObjectChangeCheck.check(usesSecurity, APPROVE, registration);
		return SelfRegistration.getInstance().approve(registration);
	}

	/**
	 * Rejects a pending registration: deletes the registered account with its personal data, and
	 * with them the registration. The person gets no mail.
	 *
	 * <p>
	 * Fails for a registration that is not pending. Must be called within a transaction.
	 * </p>
	 *
	 * <p>
	 * In a script evaluated with the access rights of the current user, the function requires the
	 * right to delete the account.
	 * </p>
	 *
	 * @param registration
	 *        The registration to reject.
	 * @param usesSecurity
	 *        Whether the call is evaluated with the access rights of the current user.
	 *
	 * @implNote Calls {@link SelfRegistration#reject(Registration)}, after
	 *           {@link DeleteRight#checkDeletePermission(com.top_logic.model.TLObject)} for the
	 *           account of a pending registration.
	 */
	@Label("Reject registration")
	public static void reject(@Mandatory Registration registration, @UsesSecurity boolean usesSecurity) {
		if (usesSecurity && SelfRegistration.isPending(registration)) {
			DeleteRight.checkDeletePermission(registration.getAccount());
		}
		SelfRegistration.getInstance().reject(registration);
	}

	/**
	 * The registration of an account that waits for its approval.
	 *
	 * <p>
	 * In a script evaluated with the access rights of the current user, the function answers only a
	 * registration the user may see, <code>null</code> otherwise.
	 * </p>
	 *
	 * @param account
	 *        The account.
	 * @param usesSecurity
	 *        Whether the call is evaluated with the access rights of the current user.
	 * @return The pending registration of the account; <code>null</code> if the account was not
	 *         registered by its owner, its registration is approved or the account is not locked.
	 *
	 * @implNote Calls {@link SelfRegistration#pendingRegistration(Person)}.
	 */
	@Label("Pending registration")
	@SideEffectFree
	public static Registration pending(Person account, @UsesSecurity boolean usesSecurity) {
		return (Registration) SearchExpression.discoverable(SelfRegistration.pendingRegistration(account), usesSecurity);
	}
}
