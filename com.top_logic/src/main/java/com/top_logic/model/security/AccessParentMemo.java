/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.security;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.service.InteractionRevisionMemo;
import com.top_logic.model.TLObject;
import com.top_logic.tool.boundsec.BoundCommandGroup;

/**
 * Memo of the access parents a relation leads to, kept for the current interaction.
 *
 * <p>
 * An access check asks the access parents of an object for the requested operation and for every
 * operation implying it, and for each of them every candidate of the access parent delegating it.
 * Where the operation is denied, no candidate stops the search early, and a relation would be
 * resolved once per operation, a script run or a search for referers repeated each time. The
 * access parents a relation leads to do not depend on the operation (only whether the relation
 * delegates it does), and not on the person asking either: a script runs without security, and
 * whether an object gives a verdict depends on the object alone. They are resolved once per
 * relation, object and interaction instead.
 * </p>
 *
 * <p>
 * The memo is the one of {@link InteractionRevisionMemo}: it is discarded with the interaction and
 * replaced by a newer revision of the knowledge base. While the current thread has uncommitted
 * changes, and for an object not committed yet (such as an object being created), the relation is
 * resolved directly, since such changes may alter its access parents.
 * </p>
 */
public final class AccessParentMemo {

	private static final InteractionRevisionMemo<Map<Key, List<TLObject>>> MEMO =
		new InteractionRevisionMemo<>("accessParents", kb -> new HashMap<>());

	/**
	 * A relation and the object whose access parents it yields.
	 *
	 * @param relation
	 *        The relation, distinguished by its equality: relations equal to each other lead to the
	 *        same access parents.
	 * @param object
	 *        The delegating object.
	 */
	private record Key(AccessParentFunction relation, ObjectKey object) {
		// Pure value.
	}

	private AccessParentMemo() {
		// Static utility.
	}

	/**
	 * The access parents the given relation leads to from the given object, from the memo of the
	 * current interaction where possible.
	 *
	 * <p>
	 * The caller checks whether the relation {@link AccessParentFunction#delegates(BoundCommandGroup)
	 * delegates} the operation in question before: that depends on the operation, the result of the
	 * resolution does not.
	 * </p>
	 *
	 * @param relation
	 *        The relation leading to the access parents, a single candidate and not a combination
	 *        of them: the access parents of an {@link AnyOfRelation} depend on the operation.
	 * @param object
	 *        The delegating object.
	 * @param resolution
	 *        Computes the access parents of an object independently of the operation and of the
	 *        person asking.
	 * @return The access parents, not to be modified.
	 */
	public static List<TLObject> resolveAll(AccessParentFunction relation, TLObject object,
			Function<? super TLObject, List<TLObject>> resolution) {
		if (!SecurityConfigurationService.isCommitted(object)) {
			return resolution.apply(object);
		}
		Map<Key, List<TLObject>> memo = MEMO.current(object.tKnowledgeBase());
		if (memo == null) {
			return resolution.apply(object);
		}
		Key key = new Key(relation, object.tId());
		List<TLObject> result = memo.get(key);
		if (result == null) {
			// Not computeIfAbsent(): resolving may resolve other access parents and so modify the
			// memo.
			result = List.copyOf(resolution.apply(object));
			memo.put(key, result);
		}
		return result;
	}

}
