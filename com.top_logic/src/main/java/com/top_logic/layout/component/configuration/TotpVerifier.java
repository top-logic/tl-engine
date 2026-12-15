/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.component.configuration;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import com.top_logic.base.security.util.Password;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.knowledge.wrap.person.Person;

import dev.samstevens.totp.code.CodeGenerator;
import dev.samstevens.totp.code.DefaultCodeGenerator;
import dev.samstevens.totp.code.HashingAlgorithm;
import dev.samstevens.totp.exceptions.CodeGenerationException;
import dev.samstevens.totp.exceptions.TimeProviderException;
import dev.samstevens.totp.time.SystemTimeProvider;
import dev.samstevens.totp.time.TimeProvider;

/**
 * Check of time-based one-time codes (TOTP) that accepts every code at most once.
 *
 * <p>
 * A code is valid if it is the code of the secret for a time step within the window of
 * {@link MFAConfig#getAllowedTimePeriodDiscrepancy()} steps around the current one (a time step
 * being {@link MFAConfig#getPeriod()} seconds long). Beyond that, the verifier remembers per account
 * and secret the time step of the last accepted code and accepts a code only for a strictly newer
 * time step. A code that was observed while being entered can therefore not be used a second time,
 * neither can any code of an earlier time step.
 * </p>
 *
 * <p>
 * The accepted time steps are kept in memory of the cluster node checking the code. A remembered
 * time step is dropped as soon as it has left the window, since no code it could forbid would be
 * valid any longer; the memory holds an entry only for the accounts that passed a check within the
 * last window. Two concurrent checks of the same code for the same account and secret accept the
 * code exactly once.
 * </p>
 *
 * @see #getInstance()
 */
public class TotpVerifier {

	private final TimeProvider _timeProvider;

	private final CodeGenerator _codeGenerator;

	private final int _period;

	private final int _discrepancy;

	/**
	 * The time step of the last accepted code per {@link ReplayKey}.
	 */
	private final ConcurrentMap<Object, Long> _lastAcceptedSteps = new ConcurrentHashMap<>();

	/**
	 * Creates a {@link TotpVerifier}.
	 *
	 * @param timeProvider
	 *        The source of the current time in seconds since the epoch.
	 * @param digits
	 *        See {@link MFAConfig#getDigits()}.
	 * @param period
	 *        See {@link MFAConfig#getPeriod()}.
	 * @param discrepancy
	 *        See {@link MFAConfig#getAllowedTimePeriodDiscrepancy()}.
	 */
	public TotpVerifier(TimeProvider timeProvider, int digits, int period, int discrepancy) {
		_timeProvider = timeProvider;
		_codeGenerator = new DefaultCodeGenerator(HashingAlgorithm.SHA1, digits);
		_period = period;
		_discrepancy = discrepancy;
	}

	/**
	 * The verifier shared by all one-time code checks of the application, configured by the
	 * {@link MFAConfig} and working with the system time.
	 */
	public static TotpVerifier getInstance() {
		return Holder.INSTANCE;
	}

	/**
	 * Checks a one-time code entered for an account and, if it is accepted, records it so that it
	 * is not accepted again.
	 *
	 * @param account
	 *        The account the code is entered for.
	 * @param secret
	 *        The TOTP secret the code must be generated from, the one stored on the account or the
	 *        one being set up for it.
	 * @param code
	 *        The entered code.
	 * @return Whether the code is valid and was not accepted before.
	 */
	public boolean verify(Person account, Password secret, String code) {
		if (account == null || secret == null || code == null || code.isEmpty()) {
			return false;
		}
		return verify(new ReplayKey(account.tId(), secret.getCryptedValue()), secret.decrypt(), code);
	}

	/**
	 * Checks a one-time code against a plain-text secret and records the accepted time step under
	 * the given key.
	 *
	 * @param replayKey
	 *        The key under which the time step of an accepted code is remembered.
	 * @param plainSecret
	 *        The Base32 encoded TOTP secret.
	 * @param code
	 *        The entered code.
	 * @return Whether the code is valid and no code of the same or a newer time step was accepted
	 *         under the given key before.
	 */
	boolean verify(Object replayKey, String plainSecret, String code) {
		if (plainSecret == null || code == null || code.isEmpty()) {
			return false;
		}
		long currentStep;
		try {
			currentStep = Math.floorDiv(_timeProvider.getTime(), _period);
		} catch (TimeProviderException ex) {
			return false;
		}
		long oldestStep = currentStep - _discrepancy;
		_lastAcceptedSteps.values().removeIf(step -> step.longValue() < oldestStep);

		byte[] entered = code.getBytes(StandardCharsets.UTF_8);
		for (long step = oldestStep; step <= currentStep + _discrepancy; step++) {
			if (matches(plainSecret, step, entered) && accept(replayKey, step)) {
				return true;
			}
		}
		return false;
	}

	private boolean matches(String plainSecret, long step, byte[] entered) {
		String expected;
		try {
			expected = _codeGenerator.generate(plainSecret, step);
		} catch (CodeGenerationException ex) {
			return false;
		}
		return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), entered);
	}

	/**
	 * Records the given time step as the last accepted one under the given key, if it is newer than
	 * the one remembered.
	 *
	 * @return Whether the time step was recorded.
	 */
	private boolean accept(Object replayKey, long step) {
		boolean[] accepted = { false };
		_lastAcceptedSteps.compute(replayKey, (key, last) -> {
			if (last != null && last.longValue() >= step) {
				return last;
			}
			accepted[0] = true;
			return step;
		});
		return accepted[0];
	}

	/**
	 * Key of the remembered time step: an account together with the secret the code was checked
	 * against, so that setting up a new secret is not blocked by a code just entered for the old
	 * one.
	 *
	 * @param account
	 *        The identity of the account.
	 * @param cryptedSecret
	 *        The encrypted form of the secret.
	 */
	private record ReplayKey(Object account, String cryptedSecret) {

		@Override
		public String toString() {
			return "ReplayKey(" + account + ")";
		}
	}

	private static final class Holder {
		static final TotpVerifier INSTANCE = createDefault();

		private static TotpVerifier createDefault() {
			MFAConfig config = ApplicationConfig.getInstance().getConfig(MFAConfig.class);
			return new TotpVerifier(new SystemTimeProvider(), config.getDigits(), config.getPeriod(),
				config.getAllowedTimePeriodDiscrepancy());
		}
	}

}
