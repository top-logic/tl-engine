/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.io;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * {@link OutputStream} an algorithm can be given to write to a target that the caller of the
 * algorithm completes.
 * 
 * <p>
 * The algorithm cannot {@link #close() close} the target: Closing marks the output as complete, but
 * an algorithm that writes within a try-with-resources statement closes its stream also when it
 * fails. The caller closes the target after the algorithm has ended successfully. If the algorithm
 * fails, {@link #hasFailed()} tells the caller whether the target was the reason.
 * </p>
 */
public class ShieldedOutputStream extends FilterOutputStream {

	private boolean _failed;

	/**
	 * Creates a {@link ShieldedOutputStream}.
	 * 
	 * @param target
	 *        The stream to write to.
	 */
	public ShieldedOutputStream(OutputStream target) {
		super(target);
	}

	/**
	 * Whether the target has refused some output, e.g. because nobody reads it any longer.
	 */
	public boolean hasFailed() {
		return _failed;
	}

	@Override
	public void write(int b) throws IOException {
		try {
			out.write(b);
		} catch (IOException ex) {
			_failed = true;
			throw ex;
		}
	}

	@Override
	public void write(byte[] b, int off, int len) throws IOException {
		try {
			out.write(b, off, len);
		} catch (IOException ex) {
			_failed = true;
			throw ex;
		}
	}

	@Override
	public void flush() throws IOException {
		try {
			out.flush();
		} catch (IOException ex) {
			_failed = true;
			throw ex;
		}
	}

	/**
	 * Only {@link #flush() flushes} the target, see {@link ShieldedOutputStream}.
	 */
	@Override
	public void close() throws IOException {
		flush();
	}
}
