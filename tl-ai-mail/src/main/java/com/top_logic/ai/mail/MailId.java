/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Identifies a mail in a mailbox.
 *
 * @param validity
 *        The version of the numbers of the folder (UIDVALIDITY). When the server numbers the mails of a
 *        folder anew, it changes, and the identifiers from before name no mail any more.
 * @param uid
 *        The number of the mail in the folder.
 * @param folder
 *        The full name of the folder.
 */
record MailId(long validity, long uid, String folder) {

	private static final Pattern FORMAT = Pattern.compile("(\\d{1,18})/(\\d{1,18})/(.+)");

	/**
	 * Reads an identifier written by {@link #toString()}.
	 */
	static MailId parse(String text) {
		Matcher matcher = FORMAT.matcher(text == null ? "" : text.strip());
		if (!matcher.matches()) {
			throw new MailFailure("This is no identifier of a mail. Copy it unchanged from the result of searchMails, "
				+ "readMail or readThread.");
		}
		return new MailId(Long.parseLong(matcher.group(1)), Long.parseLong(matcher.group(2)), matcher.group(3));
	}

	@Override
	public String toString() {
		return validity + "/" + uid + "/" + folder;
	}

}
