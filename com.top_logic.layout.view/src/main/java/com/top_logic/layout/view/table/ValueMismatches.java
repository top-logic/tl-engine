/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;

/**
 * Reports the values of the columns of one declaration that do not fit the type the declaration
 * states.
 *
 * <p>
 * A value of another type cannot be sorted, filtered and shown as the {@link ColumnType type} of the
 * column says, so its cell stays empty. The author of the view finds the reason in the log: the
 * declaration, the column, the declared type and the class of the value. The value itself is never
 * logged, since it may be confidential.
 * </p>
 *
 * <p>
 * An instance belongs to a declaration, not to a table built from it: each kind of problem is
 * reported once, however many cells, columns, tables and users are concerned. It may be used by
 * several threads at the same time.
 * </p>
 *
 * @see ColumnSetup#mismatches()
 */
public final class ValueMismatches {

	/** The instances of the columns no declaration describes, by the name of their attribute. */
	private static final ConcurrentHashMap<String, ValueMismatches> BY_ATTRIBUTE = new ConcurrentHashMap<>();

	private final String _declaration;

	private final AtomicBoolean _mismatchReported = new AtomicBoolean();

	private final AtomicBoolean _failureReported = new AtomicBoolean();

	private ValueMismatches(String declaration) {
		_declaration = declaration;
	}

	/**
	 * Creates the {@link ValueMismatches} of the columns the given configuration declares.
	 */
	public static ValueMismatches of(ConfigurationItem declaration) {
		return new ValueMismatches("declared at " + declaration.location());
	}

	/**
	 * Creates the {@link ValueMismatches} of columns an application creates without a configuration.
	 */
	public static ValueMismatches undeclared() {
		return new ValueMismatches("created by the application");
	}

	/**
	 * The {@link ValueMismatches} of a column of the given type that no configuration declares: the
	 * one of the attribute holding its values, which all columns over the attribute share, or an
	 * own one for a column over no attribute.
	 */
	public static ValueMismatches of(ColumnType type) {
		TLStructuredTypePart part = type.part();
		if (part == null) {
			return undeclared();
		}
		return BY_ATTRIBUTE.computeIfAbsent(TLModelUtil.qualifiedName(part),
			name -> new ValueMismatches("derived from the attribute '" + name + "'"));
	}

	/**
	 * Reports a value that does not fit the type of its column.
	 *
	 * <p>
	 * A value the current user may not see, or a collection containing one, is not reported.
	 * </p>
	 *
	 * @param column
	 *        The name of the column.
	 * @param type
	 *        What the values of the column are declared to be.
	 * @param value
	 *        The value not fitting that type.
	 */
	void report(String column, ColumnType type, Object value) {
		if (_mismatchReported.get() || hasPlaceholder(value)) {
			return;
		}
		if (_mismatchReported.compareAndSet(false, true)) {
			Logger.warn(describe(column, type, value) + " The type does not display such a value, its cell stays"
				+ " empty unless the column has a display of its own. Further values of this declaration are not"
				+ " reported.", ValueMismatches.class);
		}
	}

	/**
	 * Reports that the {@link ColumnSetup#display() display} of a column failed to show a value that
	 * does not fit the type of the column.
	 *
	 * @param column
	 *        The name of the column.
	 * @param type
	 *        What the values of the column are declared to be.
	 * @param value
	 *        The value not fitting that type.
	 * @param failure
	 *        The failure of the display. Its messages are not logged, since they may quote the
	 *        value.
	 */
	void reportFailure(String column, ColumnType type, Object value, Throwable failure) {
		if (_failureReported.compareAndSet(false, true)) {
			Logger.warn(describe(column, type, value) + " The display of the column fails for such a value, its cell"
				+ " stays empty. The messages of the exception are left out, since they may contain the value."
				+ " Further failures of this declaration are not reported.",
				FailureWithoutMessage.of(failure), ValueMismatches.class);
		}
	}

	private String describe(String column, ColumnType type, Object value) {
		return "The column '" + column + "' " + _declaration + " has the type '"
			+ TLModelUtil.qualifiedName(type.type()) + "', but computes a value of the Java class '"
			+ value.getClass().getName() + "'.";
	}

	/**
	 * Whether the given value is or contains one shown by a placeholder, see
	 * {@link ColumnProviderService#isPlaceholder(Object)}.
	 */
	private static boolean hasPlaceholder(Object value) {
		return ColumnProviderService.isPlaceholder(value) || value instanceof Collection<?> collection
			&& collection.stream().anyMatch(ColumnProviderService::isPlaceholder);
	}

	/**
	 * Stands in the log for an exception whose message may quote a confidential value: it has the
	 * stack trace and the causes of that exception, but names only its class.
	 */
	private static final class FailureWithoutMessage extends Exception {

		private FailureWithoutMessage(Throwable failure, Throwable cause) {
			super(failure.getClass().getName(), cause, false, true);
			setStackTrace(failure.getStackTrace());
		}

		static FailureWithoutMessage of(Throwable failure) {
			return of(failure, Collections.newSetFromMap(new IdentityHashMap<>()));
		}

		private static FailureWithoutMessage of(Throwable failure, Set<Throwable> seen) {
			if (failure == null || !seen.add(failure)) {
				return null;
			}
			return new FailureWithoutMessage(failure, of(failure.getCause(), seen));
		}

	}

}
