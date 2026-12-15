/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.wrap.person;

import org.junit.Assume;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.base.accesscontrol.LoginCredentials;
import com.top_logic.base.security.device.interfaces.AuthenticationDevice;
import com.top_logic.basic.Environment;
import com.top_logic.basic.encryption.SecureRandomService;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.RestartException;

/**
 * Test of {@link PersonManager#takeInitialPasswordNotice()}.
 */
public class TestInitialPasswordNotice extends BasicTestCase {

	private String _resetPasswordBefore;

	private String _initialPasswordBefore;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_resetPasswordBefore = System.getProperty(PersonManager.RESET_PASSWORD_VARIABLE);
		_initialPasswordBefore = System.getProperty(PersonManager.INITIAL_PASSWORD_VARIABLE);
	}

	@Override
	protected void tearDown() throws Exception {
		restoreProperty(PersonManager.RESET_PASSWORD_VARIABLE, _resetPasswordBefore);
		restoreProperty(PersonManager.INITIAL_PASSWORD_VARIABLE, _initialPasswordBefore);

		// Leave a service behind that has been started without the settings of this test and that
		// has no notice pending.
		restartPersonManager().takeInitialPasswordNotice();
		super.tearDown();
	}

	/**
	 * A password reset without a given password generates a password and announces it exactly once.
	 */
	public void testGeneratedPasswordAnnouncedOnce() throws RestartException {
		System.setProperty(PersonManager.RESET_PASSWORD_VARIABLE, Boolean.TRUE.toString());
		System.clearProperty(PersonManager.INITIAL_PASSWORD_VARIABLE);
		Assume.assumeTrue("Initial password given by the environment of the build.",
			Environment.getSystemPropertyOrEnvironmentVariable(PersonManager.INITIAL_PASSWORD_VARIABLE, null) == null);

		PersonManager manager = restartPersonManager();
		String loginName = manager.getSuperUserName();

		String notice = manager.takeInitialPasswordNotice();
		assertNotNull("No notice for a generated password.", notice);

		String passwordPrefix = "'" + loginName + "': ";
		int prefixIndex = notice.indexOf(passwordPrefix);
		assertTrue("Notice does not name the login.", prefixIndex >= 0);
		String password = notice.substring(prefixIndex + passwordPrefix.length());
		assertFalse("Notice does not contain a password.", password.isEmpty());

		assertTrue("Login with the announced password failed.", authenticates(loginName, password));
		assertFalse("Login with a wrong password succeeded.", authenticates(loginName, password + "x"));

		assertNull("Notice handed out twice.", manager.takeInitialPasswordNotice());
	}

	/**
	 * A password reset with a given password sets that password and announces nothing.
	 */
	public void testNoNoticeForGivenPassword() throws RestartException {
		String givenPassword = SecureRandomService.getInstance().getRandomString();
		System.setProperty(PersonManager.RESET_PASSWORD_VARIABLE, Boolean.TRUE.toString());
		System.setProperty(PersonManager.INITIAL_PASSWORD_VARIABLE, givenPassword);

		PersonManager manager = restartPersonManager();

		assertNull("Notice for a given password.", manager.takeInitialPasswordNotice());
		assertTrue("Given password has not been set.", authenticates(manager.getSuperUserName(), givenPassword));
	}

	private static PersonManager restartPersonManager() throws RestartException {
		ModuleUtil.INSTANCE.restart(PersonManager.Module.INSTANCE);
		return PersonManager.getManager();
	}

	private static boolean authenticates(String loginName, String password) {
		Person account = Person.byName(loginName);
		assertNotNull("No account '" + loginName + "'.", account);
		AuthenticationDevice device = account.getAuthenticationDevice();
		return device.authentify(LoginCredentials.fromUserAndPassword(account, password.toCharArray()));
	}

	private static void restoreProperty(String name, String value) {
		if (value == null) {
			System.clearProperty(name);
		} else {
			System.setProperty(name, value);
		}
	}

	/**
	 * Suite of {@link TestInitialPasswordNotice}.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(new TestSuite(TestInitialPasswordNotice.class));
	}

}
