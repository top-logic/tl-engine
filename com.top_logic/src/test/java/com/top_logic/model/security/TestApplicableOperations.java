/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.security;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.TestCase;

import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.CommandGroupType;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;

/**
 * Tests the order {@link ApplicableOperations} lists its operations in.
 */
public class TestApplicableOperations extends TestCase {

	/** Names of declared operations, in the expected order. */
	private static final List<String> NAMES = List.of("Approve", "Audit", "Finish", "Inspect", "Review", "Show");

	/**
	 * The built-in operations come first, followed by the declared ones ordered by their names,
	 * whatever the hash codes of the operations and the order of the declarations are.
	 */
	public void testOrder() {
		for (int direction : new int[] { 1, -1 }) {
			List<BoundCommandGroup> declared = new ArrayList<>();
			for (int n = 0; n < NAMES.size(); n++) {
				declared.add(new Operation(NAMES.get(n), direction * n));
			}
			List<BoundCommandGroup> expected = new ArrayList<>(ApplicableOperations.BUILT_IN);
			expected.addAll(declared);

			assertEquals(expected, operations(declared));
			assertEquals(expected, operations(declared.reversed()));
		}
	}

	/** Declaring what implies a built-in operation does not move it. */
	public void testDeclaredBuiltIn() {
		List<BoundCommandGroup> declared = List.of(SimpleBoundCommandGroup.EXPORT, SimpleBoundCommandGroup.READ);

		assertEquals(List.copyOf(ApplicableOperations.BUILT_IN), operations(declared));
	}

	private static List<BoundCommandGroup> operations(List<BoundCommandGroup> declared) {
		Map<BoundCommandGroup, Set<BoundCommandGroup>> declarations = new LinkedHashMap<>();
		for (BoundCommandGroup operation : declared) {
			declarations.put(operation, Set.of(SimpleBoundCommandGroup.WRITE));
		}
		return List.copyOf(new ApplicableOperations(declarations).getOperations());
	}

	/**
	 * A declared operation with a given hash code.
	 */
	private static final class Operation implements BoundCommandGroup {

		private final String _name;

		private final int _hash;

		Operation(String name, int hash) {
			_name = name;
			_hash = hash;
		}

		@Override
		public String getID() {
			return _name;
		}

		@Override
		public CommandGroupType getCommandType() {
			return CommandGroupType.WRITE;
		}

		@Override
		public int hashCode() {
			return _hash;
		}

		@Override
		public boolean equals(Object obj) {
			return this == obj;
		}

		@Override
		public String toString() {
			return _name;
		}

	}

}
