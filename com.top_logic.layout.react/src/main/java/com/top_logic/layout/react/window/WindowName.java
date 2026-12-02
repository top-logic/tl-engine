/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.window;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * The form of the name identifying a browser window of the React UI.
 *
 * <p>
 * A window name is {@link #PREFIX} followed by {@link #BYTES} random bytes as lower-case hex
 * digits. The server creates names of this form for the windows it opens itself (see
 * {@link ReactWindowRegistry}); the bootstrap page of the view application creates them in the
 * browser, from these same constants.
 * </p>
 */
public final class WindowName {

	/**
	 * The first character of every window name.
	 */
	public static final char PREFIX = 'v';

	/**
	 * The number of random bytes of a window name.
	 */
	public static final int BYTES = 8;

	/**
	 * The form of a window name: {@link #PREFIX} followed by the {@link #BYTES} random bytes as
	 * lower-case hex digits.
	 *
	 * <p>
	 * The expression uses only syntax Java and JavaScript read alike, so that a page can check a
	 * name in the browser against it.
	 * </p>
	 */
	public static final Pattern PATTERN = Pattern.compile(PREFIX + "[0-9a-f]{" + (2 * BYTES) + "}");

	/** The source of the random bytes of the names created here. */
	private static final SecureRandom RANDOM = new SecureRandom();

	private WindowName() {
		// Constants only.
	}

	/**
	 * A fresh window name.
	 */
	public static String create() {
		byte[] random = new byte[BYTES];
		RANDOM.nextBytes(random);
		return PREFIX + HexFormat.of().formatHex(random);
	}

	/**
	 * Whether the given text is a window name, of exactly the form {@link #create()} produces.
	 *
	 * @param name
	 *        The text to check, {@code null} for none.
	 */
	public static boolean isValid(String name) {
		return name != null && PATTERN.matcher(name).matches();
	}

}
