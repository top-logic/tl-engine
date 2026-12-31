/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Properties;

import com.icegreen.greenmail.store.MailFolder;
import com.icegreen.greenmail.user.GreenMailUser;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;

import jakarta.mail.Flags;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.service.signin.PasswordSignIn;
import com.top_logic.service.signin.SignIn;

/**
 * Mail servers and providers for the tests.
 */
final class MailTestSupport {

	/** The name of the provider. */
	static final String PROVIDER = "test-mail";

	private MailTestSupport() {
		// Static helpers only.
	}

	/** A mail server in memory. */
	static GreenMail server() {
		GreenMail result = new GreenMail(new ServerSetup[] {
			new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_IMAP),
			new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_SMTP) });
		result.start();
		return result;
	}

	/** The XML of a provider with the given servers on this machine. */
	static String provider(String name, int imapPort, int smtpPort, Class<? extends SignIn<?>> signIn, String attributes) {
		return "<provider name='" + name + "' timeout-seconds='5' " + attributes + "><imap host='127.0.0.1' port='" + imapPort
			+ "' security='NONE'/><smtp host='127.0.0.1' port='" + smtpPort + "' security='NONE'/><sign-in class='"
			+ signIn.getName() + "'><label><en>Test mail</en><de>Testpost</de></label></sign-in></provider>";
	}

	/** The XML of a provider with password at the given server. */
	static String provider(String name, GreenMail server) {
		return provider(name, server.getImap().getPort(), server.getSmtp().getPort(), PasswordSignIn.class, "");
	}

	/** A service with the given providers, not started. */
	static MailboxService service(String... providers) throws Exception {
		MailboxService.Config<?> config = (MailboxService.Config<?>) TypedConfiguration.parse(CharacterContents.newContent(
			"<service xmlns:config='http://www.top-logic.com/ns/config/6.0' config:interface='"
				+ MailboxService.Config.class.getName() + "'><providers>" + String.join("", providers)
				+ "</providers></service>"));
		return new MailboxService(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
	}

	/** Puts a mail into a folder of a mailbox, which is created if needed. */
	static void deliver(GreenMail server, GreenMailUser user, String folder, String source) throws MessagingException {
		MailFolder target = folder(server, user, folder);
		MimeMessage mail = new MimeMessage(Session.getInstance(new Properties()),
			new ByteArrayInputStream(source.replace("\n", "\r\n").getBytes(StandardCharsets.UTF_8)));
		target.appendMessage(mail, new Flags(), new Date());
	}

	/** The folder of the given name, which is created if needed. */
	static MailFolder folder(GreenMail server, GreenMailUser user, String name) {
		var hosts = server.getManagers().getImapHostManager();
		MailFolder result = hosts.getFolder(user, name);
		if (result != null) {
			return result;
		}
		try {
			return hosts.createMailbox(user, name);
		} catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

}
