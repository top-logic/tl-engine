/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.mail.script;

import static com.top_logic.model.search.expr.SearchExpression.*;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.RequiresOperation;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;

/**
 * TL-Script functions sending mails.
 */
@ScriptPrefix("")
public class MailFunctions extends TLScriptFunctions {

	/**
	 * Sends an e-mail with the specified parameters. To be able to use this function, e-mail
	 * dispatch must be activated in the application.
	 *
	 * <p>
	 * <b>Attachment description</b>
	 * </p>
	 *
	 * <p>
	 * Either a binary value can be passed directly as an attachment or a JSON object that describes
	 * the attachment in more detail:
	 * </p>
	 *
	 * <pre>{
	 *     "filename": "policies.pdf",
	 *     "disposition": "attachment",
	 *     "description": "Some attachment.",
	 *     "cid": "id1",
	 *     "headers": {
	 *         "key": "value"
	 *     },
	 *     "data": $binaryData
	 * }</pre>
	 *
	 * <p>
	 * The attributes of the attachment description have the following meaning:
	 * </p>
	 *
	 * <ul>
	 * <li><code>"filename"</code>: The file name for the attachment as it should be displayed in the
	 * recipient's email program. When the attachment is saved, this file name is suggested to the
	 * user.</li>
	 * <li><code>"disposition"</code>: <code>"inline"</code> or <code>"attachment".</code> If
	 * <code>"inline"</code> is specified, the attachment is hidden from the recipient. This is
	 * useful if, for example, an image is sent that is embedded in the content of the e-mail. See
	 * <code>"cid"</code>.</li>
	 * <li><code>"description"</code> An optional description of the attachment.</li>
	 * <li><code>"cid"</code> The content ID of the attachment. This ID can be used, for example, to
	 * embed an attached image in an HTML email. If the value <code>"id1"</code> has been specified
	 * as <code>"cid"</code>, this attachment can be referenced from the HTML content of the email
	 * via <code>&lt;img src="cid:id1"/&gt;</code>, for example.</li>
	 * <li><code>"headers"</code> Further optional header information that is set on the
	 * attachment.</li>
	 * <li><code>"data"</code> The actual content of the attachment. Like the content of the e-mail,
	 * the content can be either a character string, HTML or binary data.</li>
	 * </ul>
	 *
	 * @param subject
	 *        The subject of the e-mail. Type: Character string.
	 * @param to
	 *        The recipient(s) of the email. For reasons of data protection, only one recipient should ever
	 *        be specified for a mass e-mail and the function should be called up individually for all
	 *        recipients. Type: Character string/list of character strings.
	 * @param body
	 *        The content of the email. Type: Character string/HTML/binary data.
	 * @param attachments
	 *        Additional content that is sent in the email. Type: List of binary data or attachment
	 *        descriptions (see below). Default: <code>[]</code>.
	 * @param cc
	 *        List of recipients who should receive a copy of the e-mail. Type: Character string/list of
	 *        character strings. Default: <code>[]</code>.
	 * @param bcc
	 *        List of recipients who should receive a copy of the e-mail without the other recipients seeing
	 *        their e-mail addresses. Type: String/list of strings. Default: <code>[]</code>.
	 * @return Whether the email was sent successfully.
	 */
	@Label("Send e-mail")
	@RequiresOperation(FunctionOperations.EXTERNAL_COMMUNICATION)
	public static boolean sendMail(@Mandatory Object subject, @Mandatory Object to, @Mandatory Object body,
			Object attachments, Object cc, Object bcc) {
		return SendMail.send(asString(subject), to, body, attachments, cc, bcc);
	}

}
