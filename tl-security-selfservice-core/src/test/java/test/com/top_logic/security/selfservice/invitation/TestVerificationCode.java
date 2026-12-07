/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.security.selfservice.invitation;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.accesscontrol.LoginFailuresModule;
import com.top_logic.base.mail.MailSenderService;
import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.security.captcha.CaptchaService;
import com.top_logic.security.selfservice.I18NConstants;
import com.top_logic.security.selfservice.invitation.InvitationModule;
import com.top_logic.security.selfservice.invitation.VerificationCode;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests the limits of a {@link VerificationCode}: wrong entries, and the
 * {@link VerificationCode#unmatchable() code that no entry matches}.
 */
public class TestVerificationCode extends BasicTestCase {

	/** The correct code is accepted, also after fewer wrong entries than allowed. */
	public void testCorrectCodeAccepted() {
		VerificationCode code = new VerificationCode();
		assertRefused(I18NConstants.ERROR_VERIFICATION_CODE_MISMATCH, () -> code.check(wrong(code)));

		code.check(code.getCode());
		code.check(" " + code.getCode() + " ");
	}

	/**
	 * After {@link VerificationCode#MAX_MISMATCHES} wrong entries, the code is no longer accepted,
	 * not even the correct one.
	 */
	public void testWrongEntriesInvalidateCode() {
		VerificationCode code = new VerificationCode();
		assertEquals(3, VerificationCode.MAX_MISMATCHES);

		assertRefused(I18NConstants.ERROR_VERIFICATION_CODE_MISMATCH, () -> code.check(wrong(code)));
		assertRefused(I18NConstants.ERROR_VERIFICATION_CODE_MISMATCH, () -> code.check(null));
		assertRefused(I18NConstants.ERROR_VERIFICATION_CODE_TOO_MANY_MISMATCHES, () -> code.check(wrong(code)));

		assertRefused(I18NConstants.ERROR_VERIFICATION_CODE_EXPIRED, () -> code.check(code.getCode()));
	}

	/**
	 * An {@link VerificationCode#unmatchable()} code answers every entry as a sent code answers a
	 * wrong one, and is refused altogether after as many entries.
	 */
	public void testUnmatchableAnswersLikeWrongEntries() {
		VerificationCode code = VerificationCode.unmatchable();
		assertNull("Nothing to send.", code.getCode());
		String guess = new VerificationCode().getCode();

		assertRefused(I18NConstants.ERROR_VERIFICATION_CODE_MISMATCH, () -> code.check(guess));
		assertRefused(I18NConstants.ERROR_VERIFICATION_CODE_MISMATCH, () -> code.check(""));
		assertRefused(I18NConstants.ERROR_VERIFICATION_CODE_TOO_MANY_MISMATCHES, () -> code.check(null));

		assertRefused(I18NConstants.ERROR_VERIFICATION_CODE_EXPIRED, () -> code.check(guess));
	}

	/**
	 * A code of the same size differing from the given one.
	 */
	private static String wrong(VerificationCode code) {
		String digits = code.getCode();
		char last = digits.charAt(digits.length() - 1);
		return digits.substring(0, digits.length() - 1) + (last == '0' ? '1' : '0');
	}

	private static void assertRefused(ResKey expected, Runnable action) {
		try {
			action.run();
			fail("Expected failure: " + expected);
		} catch (TopLogicException ex) {
			assertEquals(expected.plain().getKey(), ex.getErrorKey().plain().getKey());
		}
	}

	/**
	 * The suite, with the {@link InvitationModule} that configures the codes.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestVerificationCode.class),
				ModelService.Module.INSTANCE,
				PersonManager.Module.INSTANCE,
				TLSecurityDeviceManager.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE,
				LoginFailuresModule.Module.INSTANCE,
				MailSenderService.Module.INSTANCE,
				CaptchaService.Module.INSTANCE,
				InvitationModule.Module.INSTANCE));
	}

}
