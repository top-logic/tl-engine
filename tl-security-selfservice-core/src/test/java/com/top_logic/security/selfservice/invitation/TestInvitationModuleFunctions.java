/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.selfservice.invitation;

import java.util.Arrays;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.mail.MailText;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;
import com.top_logic.security.selfservice.model.Invitation;

/**
 * Test of the mail functions of the {@link InvitationModule.Config} and the functions of the
 * {@link SelfRegistration.Config}: reading scripts in the forms of the shipped configuration,
 * running them, writing them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestInvitationModuleFunctions extends AbstractConfiguredFunctionTest {

	private static final String TAG = "config";

	private static final String TITLE = "My App";

	/**
	 * The mail script of the shipped configuration taking an invitation and a link.
	 */
	private static final String SHIPPED_INVITATION_MAIL = """
		invitation -> applicationName -> link -> subject -> body -> {
		  mailBody = $body.fill($applicationName, regex('&').regexReplace($link, '&amp;')).localize();
		  mailSubject = $subject.fill($applicationName).localize();
		  emailAddr = $invitation.get(`tl.security.selfservice:Invitation#email`);

		  try(
		    sendMail(
		      subject: $mailSubject,
		      to: $emailAddr,
		      body: binary(name: "mail.html", contentType: "text/html", encoding: "utf-8", data: $mailBody)
		    ),
		    catch: mailError -> {
		      log("Sending mail to {0} failed. reason: {1}", $emailAddr, $mailError, level: "warn");
		      false
		    }
		  );
		}""";

	/**
	 * The mail script of the shipped configuration taking an address and a code.
	 */
	private static final String SHIPPED_CODE_MAIL = """
		email -> applicationName -> code -> subject -> body -> {
		  mailBody = $body.fill($applicationName, $code).localize();
		  mailSubject = $subject.fill($applicationName).localize();

		  try(
		    sendMail(
		      subject: $mailSubject,
		      to: $email,
		      body: binary(name: "mail.html", contentType: "text/html", encoding: "utf-8", data: $mailBody)
		    ),
		    catch: mailError -> {
		      log("Sending mail to {0} failed. reason: {1}", $email, $mailError, level: "warn");
		      false
		    }
		  );
		}""";

	/**
	 * Script answering its arguments with the filled subject, like the scripts of the test
	 * configuration recording the mails.
	 */
	private static final String CODE_SCRIPT = "email -> applicationName -> code -> subject -> body -> "
		+ "list($email, $code, $subject.fill($applicationName, $code).localize(), $body.fill($applicationName, $code).localize())";

	private static final String INVITATION_SCRIPT = "invitation -> applicationName -> link -> subject -> body -> "
		+ "list($invitation, $link, $subject.fill($applicationName, $link).localize())";

	/** The content of the invitation mail, with the link escaped as in the shipped configuration. */
	private static final String INVITATION_BODY_SCRIPT = "invitation -> applicationName -> link -> subject -> body -> "
		+ "$body.fill($applicationName, regex('&').regexReplace($link, '&amp;')).localize()";

	private static final String EXISTS_SCRIPT = "email -> applicationName -> subject -> body -> "
		+ "list($email, $subject.fill($applicationName).localize())";

	/** Script declaring only the first parameters, ignoring the texts. */
	private static final String SHORT_SCRIPT = "email -> applicationName -> code -> $code";

	private static final String CALLBACK_SCRIPT =
		"account -> if($account.get(`tl.accounts:Person#name`) == 'root', \"Refused by test\", null)";

	/**
	 * {@link InvitationModule.Config.CodeMail} configured by its class name.
	 */
	public static class CodeMailImpl implements InvitationModule.Config.CodeMail {
		@Override
		public Object send(String email, String applicationTitle, String code, ResKey subject, ResKey body) {
			return code;
		}
	}

	/**
	 * {@link InvitationModule.Config.InvitationMail} configured by its class name.
	 */
	public static class InvitationMailImpl implements InvitationModule.Config.InvitationMail {
		@Override
		public Object send(Invitation invitation, String applicationTitle, String link, ResKey subject,
				ResKey body) {
			return link;
		}
	}

	/**
	 * {@link SelfRegistration.Config.AccountCallback} configured by its class name.
	 */
	public static class RefuseAll implements SelfRegistration.Config.AccountCallback {
		@Override
		public ResKey registered(Person account) {
			return ResKey.text("Refused.");
		}
	}

	/**
	 * Class that does not implement a function interface of the self-service.
	 */
	public static class NoFunction {
		// Not a function.
	}

	/** The scripts of the shipped configuration are read in their element form. */
	public void testShippedScripts() throws ConfigurationException {
		InvitationModule.Config config = readModule(SHIPPED_INVITATION_MAIL, SHIPPED_INVITATION_MAIL,
			SHIPPED_CODE_MAIL, SHIPPED_CODE_MAIL, "");
		assertNotNull(instance(config.getInvitationMail()));
		assertNotNull(instance(config.getVerificationMail()));
		assertNotNull(instance(config.getResetPasswordMail()));
		assertNotNull(instance(config.getResetMFAMail()));
	}

	public void testCodeMails() throws ConfigurationException {
		InvitationModule.Config config = readModule(INVITATION_SCRIPT, SHIPPED_INVITATION_MAIL, CODE_SCRIPT,
			CODE_SCRIPT, element(SelfRegistration.Config.REGISTRATION_MAIL, CODE_SCRIPT));
		List<Object> expected = List.of("a@example.com", "123", "Subject My App", "Body My App 123");
		assertEquals(expected, send(config.getResetPasswordMail(), config.getResetPasswordText()));
		assertEquals(expected, send(config.getResetMFAMail(), config.getResetMFAText()));
		assertEquals(expected,
			send(config.getSelfRegistration().getRegistrationMail(), config.getSelfRegistration().getRegistrationText()));
	}

	public void testInvitationMail() throws ConfigurationException {
		InvitationModule.Config config =
			readModule(INVITATION_SCRIPT, SHIPPED_INVITATION_MAIL, CODE_SCRIPT, CODE_SCRIPT, "");
		MailText text = config.getInvitationText();
		assertEquals(Arrays.asList(null, "https://app.example.com/x", "Subject My App"),
			instance(config.getInvitationMail()).send(null, TITLE, "https://app.example.com/x", text.getSubject(),
				text.getBody()));
	}

	/** The link with its two parameters is written as HTML, where <code>&amp;lang</code> can be read as an entity. */
	public void testLinkInHtmlContent() throws ConfigurationException {
		InvitationModule.Config config =
			readModule(INVITATION_BODY_SCRIPT, SHIPPED_INVITATION_MAIL, CODE_SCRIPT, CODE_SCRIPT, "");
		MailText text = config.getInvitationText();
		assertEquals("Body My App https://app.example.com/x?invitation=1&amp;lang=de",
			instance(config.getInvitationMail()).send(null, TITLE, "https://app.example.com/x?invitation=1&lang=de",
				text.getSubject(), text.getBody()));
	}

	public void testScriptWithoutTexts() throws ConfigurationException {
		InvitationModule.Config config = readModule(INVITATION_SCRIPT, SHIPPED_INVITATION_MAIL, SHORT_SCRIPT,
			CODE_SCRIPT, "");
		assertEquals("123", send(config.getResetPasswordMail(), config.getResetPasswordText()));
	}

	public void testSelfRegistrationScripts() throws ConfigurationException {
		InvitationModule.Config config = readModule(INVITATION_SCRIPT, SHIPPED_INVITATION_MAIL, CODE_SCRIPT,
			CODE_SCRIPT, attribute(SelfRegistration.Config.CALLBACK, CALLBACK_SCRIPT),
			element(SelfRegistration.Config.REGISTRATION_EXISTS_MAIL, EXISTS_SCRIPT)
				+ element(SelfRegistration.Config.APPROVAL_MAIL, CODE_SCRIPT));
		SelfRegistration.Config registration = config.getSelfRegistration();

		MailText existsText = registration.getRegistrationExistsText();
		assertEquals(List.of("a@example.com", "Subject My App"),
			instance(registration.getRegistrationExistsMail()).send("a@example.com", TITLE,
				existsText.getSubject(), existsText.getBody()));

		MailText approvalText = registration.getApprovalText();
		assertEquals(List.of("a@example.com", "https://app.example.com/", "Subject My App",
			"Body My App https://app.example.com/"),
			instance(registration.getApprovalMail()).send("a@example.com", TITLE, "https://app.example.com/",
				approvalText.getSubject(), approvalText.getBody()));

		SelfRegistration.Config.AccountCallback callback = instance(registration.getCallback());
		assertEquals(ResKey.text("Refused by test"), callback.registered(root()));
	}

	public void testCallbackAccepts() throws ConfigurationException {
		InvitationModule.Config config = readModule(INVITATION_SCRIPT, SHIPPED_INVITATION_MAIL, CODE_SCRIPT,
			CODE_SCRIPT, attribute(SelfRegistration.Config.CALLBACK, "account -> null"), "");
		assertNull(instance(config.getSelfRegistration().getCallback()).registered(root()));
	}

	public void testNoSelfRegistrationScripts() throws ConfigurationException {
		InvitationModule.Config config =
			readModule(INVITATION_SCRIPT, SHIPPED_INVITATION_MAIL, CODE_SCRIPT, CODE_SCRIPT, "");
		SelfRegistration.Config registration = config.getSelfRegistration();
		assertNull(instance(registration.getCallback()));
		assertNull(instance(registration.getRegistrationMail()));
		assertNull(instance(registration.getRegistrationExistsMail()));
		assertNull(instance(registration.getApprovalMail()));
	}

	public void testRoundTrip() throws Exception {
		InvitationModule.Config config = readModule(SHIPPED_INVITATION_MAIL, INVITATION_SCRIPT, SHIPPED_CODE_MAIL,
			CODE_SCRIPT, attribute(SelfRegistration.Config.CALLBACK, CALLBACK_SCRIPT),
			element(SelfRegistration.Config.REGISTRATION_MAIL, SHIPPED_CODE_MAIL)
				+ element(SelfRegistration.Config.REGISTRATION_EXISTS_MAIL, EXISTS_SCRIPT)
				+ element(SelfRegistration.Config.APPROVAL_MAIL, SHORT_SCRIPT));
		String xml = toXML(TAG, InvitationModule.Config.class, config);
		assertContainsScript(xml, SHIPPED_INVITATION_MAIL);
		assertContainsScript(xml, INVITATION_SCRIPT);
		assertContainsScript(xml, SHIPPED_CODE_MAIL);
		assertContainsScript(xml, CODE_SCRIPT);
		assertContainsScript(xml, CALLBACK_SCRIPT);
		assertContainsScript(xml, EXISTS_SCRIPT);
		assertContainsScript(xml, SHORT_SCRIPT);
		assertEquals(config, read(TAG, InvitationModule.Config.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		InvitationModule.Config config = read(TAG, InvitationModule.Config.class, module(
			attribute(InvitationModule.Config.INVITATION_MAIL, InvitationMailImpl.class.getName())
				+ attribute(InvitationModule.Config.RESET_PASSWORD_MAIL, CodeMailImpl.class.getName()),
			element(InvitationModule.Config.VERIFICATION_MAIL, SHIPPED_INVITATION_MAIL)
				+ element(InvitationModule.Config.RESET_MFA_MAIL, CodeMailImpl.class.getName()),
			attribute(SelfRegistration.Config.CALLBACK, RefuseAll.class.getName())
				+ attribute(SelfRegistration.Config.REGISTRATION_MAIL, CodeMailImpl.class.getName()),
			""));
		assertEquals("123", send(config.getResetPasswordMail(), config.getResetPasswordText()));
		assertEquals("123",
			send(config.getSelfRegistration().getRegistrationMail(), config.getSelfRegistration().getRegistrationText()));
		assertEquals(ResKey.text("Refused."), instance(config.getSelfRegistration().getCallback()).registered(root()));

		InvitationModule.Config copy =
			read(TAG, InvitationModule.Config.class, toXML(TAG, InvitationModule.Config.class, config));
		assertTrue(instance(copy.getInvitationMail()) instanceof InvitationMailImpl);
		assertTrue(instance(copy.getResetPasswordMail()) instanceof CodeMailImpl);
		assertTrue("Class name given as element content.", instance(copy.getResetMFAMail()) instanceof CodeMailImpl);
		assertTrue(instance(copy.getSelfRegistration().getRegistrationMail()) instanceof CodeMailImpl);
		assertTrue(instance(copy.getSelfRegistration().getCallback()) instanceof RefuseAll);
	}

	public void testNonImplementingClass() {
		String className = NoFunction.class.getName();
		try {
			read(TAG, InvitationModule.Config.class, module(
				attribute(InvitationModule.Config.INVITATION_MAIL, className),
				element(InvitationModule.Config.VERIFICATION_MAIL, SHIPPED_INVITATION_MAIL)
					+ element(InvitationModule.Config.RESET_PASSWORD_MAIL, CODE_SCRIPT)
					+ element(InvitationModule.Config.RESET_MFA_MAIL, CODE_SCRIPT),
				"", ""));
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readModule(INVITATION_SCRIPT, SHIPPED_INVITATION_MAIL, CODE_SCRIPT, CODE_SCRIPT,
				attribute(SelfRegistration.Config.CALLBACK, "account -> -> 1"), "");
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static Object send(
			PolymorphicConfiguration<? extends InvitationModule.Config.CodeMail> mail,
			MailText text) {
		return instance(mail).send("a@example.com", TITLE, "123", text.getSubject(), text.getBody());
	}

	private static InvitationModule.Config readModule(String invitationMail, String verificationMail,
			String resetPasswordMail, String resetMfaMail, String registrationContent) throws ConfigurationException {
		return readModule(invitationMail, verificationMail, resetPasswordMail, resetMfaMail, "", registrationContent);
	}

	private static InvitationModule.Config readModule(String invitationMail, String verificationMail,
			String resetPasswordMail, String resetMfaMail, String registrationAttributes, String registrationContent)
			throws ConfigurationException {
		return read(TAG, InvitationModule.Config.class, module("",
			element(InvitationModule.Config.INVITATION_MAIL, invitationMail)
				+ element(InvitationModule.Config.VERIFICATION_MAIL, verificationMail)
				+ element(InvitationModule.Config.RESET_PASSWORD_MAIL, resetPasswordMail)
				+ element(InvitationModule.Config.RESET_MFA_MAIL, resetMfaMail),
			registrationAttributes, registrationContent));
	}

	/**
	 * The XML of an {@link InvitationModule.Config} with the mandatory texts and options.
	 */
	private static String module(String attributes, String content, String registrationAttributes,
			String registrationContent) {
		return "<" + TAG
			+ attribute(InvitationModule.Config.CODE_VALIDITY, "5min")
			+ attribute(InvitationModule.Config.VERIFICATION_CODE_SIZE, "6")
			+ attributes + ">"
			+ text(InvitationModule.Config.INVITATION_TEXT)
			+ text(InvitationModule.Config.VERIFICATION_TEXT)
			+ text(InvitationModule.Config.RESET_PASSWORD_TEXT)
			+ text(InvitationModule.Config.RESET_MFA_TEXT)
			+ content
			+ "<" + InvitationModule.Config.SELF_REGISTRATION + registrationAttributes + ">"
			+ text(SelfRegistration.Config.REGISTRATION_TEXT)
			+ text(SelfRegistration.Config.REGISTRATION_EXISTS_TEXT)
			+ text(SelfRegistration.Config.APPROVAL_TEXT)
			+ registrationContent
			+ "</" + InvitationModule.Config.SELF_REGISTRATION + ">"
			+ "</" + TAG + ">";
	}

	/**
	 * A {@link MailText} with the given name, whose subject and body show the application title
	 * and whose body shows the second parameter as well.
	 */
	private static String text(String name) {
		return "<" + name + ">"
			+ "<" + MailText.SUBJECT + "><en>Subject {0}</en><de>Betreff {0}</de></" + MailText.SUBJECT + ">"
			+ "<" + MailText.BODY + "><en>Body {0} {1}</en><de>Inhalt {0} {1}</de></" + MailText.BODY + ">"
			+ "</" + name + ">";
	}

	private static String element(String name, String script) {
		return "<" + name + "><![CDATA[" + script + "]]></" + name + ">";
	}

	/**
	 * The {@link Test} suite of this test case.
	 *
	 * <p>
	 * The functions do not depend on the database, so the default one is enough; the inherited
	 * suite would repeat the test for every configured database.
	 * </p>
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestInvitationModuleFunctions.class, getModules()));
	}

}
