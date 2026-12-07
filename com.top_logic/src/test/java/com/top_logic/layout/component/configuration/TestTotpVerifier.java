/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.component.configuration;

import junit.framework.TestCase;

import dev.samstevens.totp.code.DefaultCodeGenerator;
import dev.samstevens.totp.code.HashingAlgorithm;
import dev.samstevens.totp.exceptions.CodeGenerationException;

/**
 * Test case for {@link TotpVerifier}.
 */
public class TestTotpVerifier extends TestCase {

	private static final String SECRET = "JBSWY3DPEHPK3PXP";

	private static final int DIGITS = 6;

	private static final int PERIOD = 30;

	private static final int DISCREPANCY = 1;

	private static final String ACCOUNT = "account";

	private static final String OTHER_ACCOUNT = "other-account";

	/** Time step the tests start in. */
	private static final long STEP = 56_000_000L;

	private long _time;

	private TotpVerifier _verifier;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		// In the middle of the time step.
		_time = STEP * PERIOD + PERIOD / 2;
		_verifier = new TotpVerifier(() -> _time, DIGITS, PERIOD, DISCREPANCY);
	}

	/** A valid code of the current time step is accepted, but only once. */
	public void testCodeAcceptedOnce() throws CodeGenerationException {
		String code = code(STEP);
		assertTrue("A current code is accepted.", _verifier.verify(ACCOUNT, SECRET, code));
		assertFalse("The same code is not accepted again.", _verifier.verify(ACCOUNT, SECRET, code));
	}

	/** After a code was accepted, the code of an earlier time step within the window is refused. */
	public void testOlderStepRejectedAfterNewer() throws CodeGenerationException {
		assertTrue(_verifier.verify(ACCOUNT, SECRET, code(STEP)));
		assertFalse("The code of the previous time step is refused after a newer one was accepted.",
			_verifier.verify(ACCOUNT, SECRET, code(STEP - 1)));
	}

	/** A code of the previous time step is accepted while no newer one was. */
	public void testPreviousStepAcceptedWithinWindow() throws CodeGenerationException {
		assertTrue("A code of the previous time step lies in the window.",
			_verifier.verify(ACCOUNT, SECRET, code(STEP - 1)));
		assertTrue("A newer code is accepted after an older one.", _verifier.verify(ACCOUNT, SECRET, code(STEP)));
	}

	/** After a code was accepted, the code of the next time step is accepted. */
	public void testNextStepAccepted() throws CodeGenerationException {
		assertTrue(_verifier.verify(ACCOUNT, SECRET, code(STEP)));

		_time += PERIOD;
		assertTrue("The code of the next time step is accepted.", _verifier.verify(ACCOUNT, SECRET, code(STEP + 1)));
		assertFalse(_verifier.verify(ACCOUNT, SECRET, code(STEP + 1)));
	}

	/** A code of a time step outside the window is refused. */
	public void testOutsideWindowRejected() throws CodeGenerationException {
		assertFalse(_verifier.verify(ACCOUNT, SECRET, code(STEP - DISCREPANCY - 1)));
		assertFalse(_verifier.verify(ACCOUNT, SECRET, code(STEP + DISCREPANCY + 1)));
	}

	/** A wrong code is refused. */
	public void testWrongCodeRejected() throws CodeGenerationException {
		String code = code(STEP);
		String wrong = code.equals("000000") ? "000001" : "000000";
		assertFalse(_verifier.verify(ACCOUNT, SECRET, wrong));
		assertFalse(_verifier.verify(ACCOUNT, SECRET, ""));
		assertFalse(_verifier.verify(ACCOUNT, SECRET, null));
		assertTrue("A wrong code does not block the right one.", _verifier.verify(ACCOUNT, SECRET, code));
	}

	/** The accepted time steps are remembered per account. */
	public void testStepsPerAccount() throws CodeGenerationException {
		String code = code(STEP);
		assertTrue(_verifier.verify(ACCOUNT, SECRET, code));
		assertTrue("The same code is accepted for another account with the same secret.",
			_verifier.verify(OTHER_ACCOUNT, SECRET, code));
		assertFalse(_verifier.verify(OTHER_ACCOUNT, SECRET, code));
	}

	private static String code(long step) throws CodeGenerationException {
		return new DefaultCodeGenerator(HashingAlgorithm.SHA1, DIGITS).generate(SECRET, step);
	}

}
