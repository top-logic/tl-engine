/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.selfservice.invitation.script;

import static com.top_logic.model.search.expr.SearchExpression.*;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.model.search.expr.config.operations.Unfiltered;
import com.top_logic.model.search.expr.config.operations.UsesSecurity;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.security.selfservice.invitation.InvitationModule;
import com.top_logic.security.selfservice.model.Invitation;
import com.top_logic.security.selfservice.model.TlSecuritySelfserviceFactory;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions sending {@link Invitation}s within the transaction of the script.
 *
 * @see InvitationFunctions
 */
@ScriptPrefix("")
public class SendInvitationFunctions extends TLScriptFunctions {

	/** Name of the TL-Script function {@link #sendInvitation(Object, boolean)}. */
	private static final String SEND_INVITATION = "sendInvitation";

	/**
	 * Sends an invitation e-mail to the recipient specified in the <code>invitation</code> object.
	 * The e-mail contains a registration link that the invitee can use to create their account. The
	 * e-mail is sent by the <code>invitation-mail</code> expression configured in the
	 * <code>InvitationModule</code>, with the subject and content of its option
	 * <code>invitation-text</code>, in the language of the invitation.
	 *
	 * <p>
	 * The registration link is built from the public address of the application (variable
	 * <code>tl_host</code>, alias <code>%HOST%</code>) and the page configured in the option
	 * <code>invitation-link</code> of the <code>InvitationModule</code>. It also names the language
	 * of the invitation, so that the page appears in the language of the e-mail. Without a
	 * configured public address, scheme, host and port are taken from the current request; the
	 * function then only works while a request is processed, e.g. in a command of the classic or the
	 * React user interface, but not in a scheduled script.
	 * </p>
	 *
	 * <p>
	 * Only an open invitation can be sent. An expired invitation must be renewed first, which gives
	 * it a new link and a new validity.
	 * </p>
	 *
	 * <p>
	 * In an evaluation with security checks (a script of the user interface, of an API endpoint, of
	 * an agent tool or of the console), the function requires the right to change the invitation.
	 * Other users get an error. An invitation created in the same transaction may be sent by its
	 * creator. Without security checks (a privileged function, model logic), the function is not
	 * restricted.
	 * </p>
	 *
	 * <p>
	 * To use this function, the <code>tl-security-selfservice-core</code> module must be included in
	 * the application and e-mail dispatch must be configured.
	 * </p>
	 *
	 * <p>
	 * <b>Send an invitation</b>
	 * </p>
	 *
	 * <pre>sendInvitation($invitation)</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * Sends the invitation e-mail to the address stored in the <code>email</code> attribute of
	 * <code>$invitation</code>.
	 * </p>
	 *
	 * <p>
	 * <b>Create and send an invitation</b>
	 * </p>
	 *
	 * <pre>{
	 *   invitation = new(`tl.security.selfservice:Invitation`);
	 *   set($invitation, `tl.security.selfservice:Invitation#email`, "new.user&#64;example.com");
	 *   sendInvitation($invitation);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * Creates a new invitation for the given e-mail address and immediately sends the invitation
	 * e-mail.
	 * </p>
	 *
	 * @param invitation
	 *        The open invitation whose recipient should receive the invitation e-mail. The invitation must
	 *        have a valid e-mail address set in its <code>email</code> attribute. Type: Business object
	 *        (<code>tl.security.selfservice:Invitation</code>).
	 * @return Whether the invitation e-mail was sent successfully.
	 */
	@Label("Send invitation e-mail")
	@Unfiltered
	public static Object sendInvitation(@Mandatory Object invitation, @UsesSecurity boolean withSecurity) {
		TLObject object = asTLObjectNonNull(argument(0), invitation);
		if (!TLModelUtil.isCompatibleInstance(TlSecuritySelfserviceFactory.getInvitationType(), object)) {
			throw new TopLogicException(I18NConstants.ERROR_NOT_AN_INVITATION__VAL_EXPR.fill(object, argument(0)));
		}
		Invitation target = (Invitation) object;
		ObjectChangeCheck.check(withSecurity, SEND_INVITATION, target);
		return InvitationModule.getInstance().sendInvitation(target);
	}

}
