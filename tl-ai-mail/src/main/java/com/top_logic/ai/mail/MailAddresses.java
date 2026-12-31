/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import java.net.IDN;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

import jakarta.mail.Address;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;

import com.top_logic.basic.util.InvisibleCharacters;

/**
 * The addresses of mails.
 */
final class MailAddresses {

	/** The part of an address before the @, without the quoted form nobody uses. */
	private static final Pattern LOCAL_PART = Pattern.compile("[A-Za-z0-9!#$%&'*+/=?^_`{|}~.-]{1,64}");

	private MailAddresses() {
		// Static utility.
	}

	/**
	 * The recipients the agent named, each as the bare address: a name beside it could tell the user
	 * something else than the address does.
	 *
	 * @throws MailFailure
	 *         If one of the texts is not exactly one address.
	 */
	static List<InternetAddress> parse(Collection<String> texts) {
		List<InternetAddress> result = new ArrayList<>();
		if (texts != null) {
			for (String text : texts) {
				result.add(parse(text));
			}
		}
		return result;
	}

	/**
	 * The bare address in the given text, which holds exactly one.
	 *
	 * @throws MailFailure
	 *         If it does not.
	 */
	static InternetAddress parse(String text) {
		if (text == null || text.isBlank() || !InvisibleCharacters.isVisibleLine(text)) {
			throw invalid(text);
		}
		try {
			InternetAddress[] parsed = InternetAddress.parse(text, true);
			if (parsed.length != 1 || parsed[0].isGroup()) {
				throw invalid(text);
			}
			return bare(parsed[0].getAddress());
		} catch (AddressException ex) {
			throw invalid(text);
		}
	}

	private static InternetAddress bare(String address) throws AddressException {
		int at = address.lastIndexOf('@');
		if (at < 0 || !LOCAL_PART.matcher(address.substring(0, at)).matches()) {
			throw new AddressException("Not supported.");
		}
		String domain;
		try {
			// As the mail system knows it, so that a domain with a letter that only looks like another one
			// is recognized on the card.
			domain = IDN.toASCII(address.substring(at + 1), IDN.USE_STD3_ASCII_RULES);
		} catch (IllegalArgumentException ex) {
			throw new AddressException("Invalid domain.");
		}
		InternetAddress result = new InternetAddress(address.substring(0, at) + "@" + domain, true);
		result.validate();
		return result;
	}

	/**
	 * The addresses of a header of a received mail that a mail can be sent to, each as the bare address.
	 */
	static List<InternetAddress> usable(Address[] addresses) {
		List<InternetAddress> result = new ArrayList<>();
		if (addresses != null) {
			for (Address address : addresses) {
				if (address instanceof InternetAddress internet && internet.getAddress() != null && !internet.isGroup()) {
					try {
						result.add(bare(internet.getAddress()));
					} catch (AddressException ex) {
						// Malformed or a list without addresses, e.g. "undisclosed-recipients:;".
					}
				}
			}
		}
		return result;
	}

	/** Whether both address the same mailbox. */
	static boolean same(InternetAddress first, InternetAddress second) {
		return first.getAddress().equalsIgnoreCase(second.getAddress());
	}

	/** Adds the given address unless it is contained. */
	static void addNew(List<InternetAddress> addresses, InternetAddress address) {
		if (addresses.stream().noneMatch(existing -> same(existing, address))) {
			addresses.add(address);
		}
	}

	private static MailFailure invalid(String text) {
		String shown = text == null ? "" : MailHeaders.oneLine(text);
		return new MailFailure("\"" + (shown.length() > 100 ? shown.substring(0, 100) + "..." : shown)
			+ "\" is not one mail address. Give each recipient as an entry of its own, e.g. \"anna@example.com\".");
	}

}
