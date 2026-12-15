/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.bpe.execution.engine;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;

/**
 * TL-Script functions of {@link TestStepRoleRules} counting the evaluations of an actor function.
 */
@ScriptPrefix("testStepRoles")
public class StepRoleTestFunctions extends TLScriptFunctions {

	private static final Map<Object, AtomicInteger> COUNTS = new ConcurrentHashMap<>();

	/**
	 * Counts an evaluation for the given object.
	 *
	 * @return Always <code>true</code>.
	 */
	public static boolean count(Object object) {
		COUNTS.computeIfAbsent(object, unused -> new AtomicInteger()).incrementAndGet();
		return true;
	}

	/**
	 * The number of evaluations counted for the given object since the last {@link #reset()}.
	 */
	static int counted(Object object) {
		AtomicInteger count = COUNTS.get(object);
		return count == null ? 0 : count.get();
	}

	/**
	 * Resets all counts.
	 */
	static void reset() {
		COUNTS.clear();
	}

}
