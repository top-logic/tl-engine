/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.selfservice.invitation.script;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.model.search.expr.config.operations.UsesSecurity;
import com.top_logic.security.selfservice.invitation.InvitationModule;
import com.top_logic.security.selfservice.model.Invitation;

/**
 * TL-Script functions managing {@link Invitation}s.
 *
 * <p>
 * The functions open a transaction of their own, so they are called from a command without
 * transaction.
 * </p>
 *
 * @implNote Every public static method here is a TL-Script function named by the
 *           {@link ScriptPrefix} of this class followed by the capitalized method name, so
 *           {@link #resend(Invitation, boolean)} is called <code>invitationResend</code>.
 *
 * @see SendInvitationFunctions#sendInvitation
 */
@ScriptPrefix(InvitationFunctions.PREFIX)
public class InvitationFunctions extends TLScriptFunctions {

	/** Prefix all function names of this class start with. */
	public static final String PREFIX = "invitation";

	/** Name of the TL-Script function {@link #renew(Invitation, boolean)}. */
	public static final String RENEW = PREFIX + "Renew";

	/** Name of the TL-Script function {@link #resend(Invitation, boolean)}. */
	public static final String RESEND = PREFIX + "Resend";

	/** Name of the TL-Script function {@link #existingAccount(String, boolean)}. */
	public static final String EXISTING_ACCOUNT = PREFIX + "ExistingAccount";

	/**
	 * Gives an open or expired invitation a new link and a new expiry date, without sending it.
	 *
	 * <p>
	 * The previous link of the invitation is no longer valid. An accepted invitation is refused.
	 * </p>
	 *
	 * <p>
	 * In a script evaluated with the access rights of the current user, the function requires the
	 * right to change the invitation.
	 * </p>
	 *
	 * @param invitation
	 *        The invitation to renew.
	 * @param usesSecurity
	 *        Whether the call is evaluated with the access rights of the current user.
	 *
	 * @implNote Calls {@link InvitationModule#renewInvitation(Invitation)}.
	 */
	@Label("Renew invitation")
	public static void renew(@Mandatory Invitation invitation, @UsesSecurity boolean usesSecurity) {
		ObjectChangeCheck.check(usesSecurity, RENEW, invitation);
		InvitationModule.getInstance().renewInvitation(invitation);
	}

	/**
	 * Sends an open or expired invitation again.
	 *
	 * <p>
	 * An open invitation is sent with its link, an expired invitation is renewed first and sent
	 * with a new link and a new expiry date. An accepted invitation is refused.
	 * </p>
	 *
	 * <p>
	 * In a script evaluated with the access rights of the current user, the function requires the
	 * right to change the invitation.
	 * </p>
	 *
	 * @param invitation
	 *        The invitation to send again.
	 * @param usesSecurity
	 *        Whether the call is evaluated with the access rights of the current user.
	 * @return The result of the invitation mail script, by default whether the mail was sent.
	 *
	 * @implNote Calls {@link InvitationModule#resendInvitation(Invitation)}.
	 */
	@Label("Send invitation again")
	public static Object resend(@Mandatory Invitation invitation, @UsesSecurity boolean usesSecurity) {
		ObjectChangeCheck.check(usesSecurity, RESEND, invitation);
		return InvitationModule.getInstance().resendInvitation(invitation);
	}

	/**
	 * The reason why the invitation of a link cannot be accepted.
	 *
	 * <p>
	 * The page an invitation link leads to shows the reason to the visitor, who is not logged in.
	 * The lookup does not depend on access rights: the token of the link is the proof.
	 * </p>
	 *
	 * @param token
	 *        The token from the invitation link.
	 * @return The message telling that there is no invitation with the token, or that it has
	 *         expired or has been accepted; <code>null</code> if the invitation is open.
	 *
	 * @implNote Calls {@link InvitationModule#refusal(String)}.
	 */
	@Label("Refusal of an invitation")
	@SideEffectFree
	public static ResKey refusal(String token) {
		return InvitationModule.getInstance().refusal(token);
	}

	/**
	 * Why a value is not accepted as e-mail address of an invitation or a registration.
	 *
	 * @param email
	 *        The address to check.
	 * @return The message telling that the address is invalid; <code>null</code> if it is
	 *         valid.
	 *
	 * @implNote Calls {@link InvitationModule#emailRefusal(String)}.
	 */
	@Label("Refusal of an e-mail address")
	@SideEffectFree
	public static ResKey emailRefusal(String email) {
		return InvitationModule.emailRefusal(email);
	}

	/**
	 * The account that has taken an e-mail address.
	 *
	 * <p>
	 * An address is taken by an account that has it as user name, compared ignoring case, or as
	 * e-mail address, compared ignoring case and leading and trailing whitespace. An account
	 * synchronized from a directory or provisioned by an external login has e.g. a user name that
	 * is not its e-mail address.
	 * </p>
	 *
	 * <p>
	 * In a script evaluated with the access rights of the current user, the function answers only an
	 * account the user may see, <code>null</code> otherwise. The constraint of the e-mail address of
	 * an invitation is evaluated without access checks, so it detects every taken address.
	 * </p>
	 *
	 * @param email
	 *        The address to check.
	 * @param usesSecurity
	 *        Whether the call is evaluated with the access rights of the current user.
	 * @return The account that has taken the address; <code>null</code> if the address is free.
	 *
	 * @implNote Calls {@link InvitationModule#existingAccount(String)}.
	 */
	@Label("Account of an e-mail address")
	@SideEffectFree
	public static Person existingAccount(String email, @UsesSecurity boolean usesSecurity) {
		return (Person) SearchExpression.discoverable(InvitationModule.existingAccount(email), usesSecurity);
	}
}
