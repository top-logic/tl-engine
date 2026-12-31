/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.compile.eval;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import com.top_logic.dob.meta.MOReference.HistoryType;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.ModelKind;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.security.AccessScope;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.security.ReferenceContext;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;

/**
 * What a user may see of the objects a database query selects from, known without looking at the
 * single objects.
 *
 * <p>
 * The answers are kept in this object. They hold for the committed state at the time of the question,
 * so an instance is only used for a single execution of a query.
 * </p>
 *
 * @see CompiledValue#isReadable(QueryRights, EvalContext)
 */
public class QueryRights {

	private final Person _user;

	private final ModelAccessRights _rights;

	private final ReferenceContext _context;

	private final Collection<TLClass> _types;

	private final Map<TLClass, AccessScope> _discoverTargets = new HashMap<>();

	/**
	 * Creates a {@link QueryRights}.
	 *
	 * @param user
	 *        The user the query is executed for, <code>null</code> for an anonymous one.
	 * @param rights
	 *        The rights to ask.
	 * @param context
	 *        The references with a known target on all hits of the query.
	 * @param types
	 *        The concrete types of the hits.
	 */
	public QueryRights(Person user, ModelAccessRights rights, ReferenceContext context,
			Collection<TLClass> types) {
		_user = user;
		_rights = rights;
		_context = context;
		_types = types;
	}

	/**
	 * Whether the user may read the given attribute on every hit of the query.
	 *
	 * @see #canRead(Collection, TLStructuredTypePart)
	 */
	boolean canReadOnHits(TLStructuredTypePart part) {
		return canRead(_types, part, _context);
	}

	/**
	 * Whether the user may read the given attribute on every object of the given types.
	 */
	boolean canRead(Collection<TLClass> types, TLStructuredTypePart part) {
		return canRead(types, part, _context.withoutTargets());
	}

	private boolean canRead(Collection<TLClass> types, TLStructuredTypePart part, ReferenceContext context) {
		for (TLClass type : types) {
			if (_rights.getAccessScope(_user, type, part, SimpleBoundCommandGroup.READ, context) != AccessScope.ALL) {
				return false;
			}
		}
		return !types.isEmpty();
	}

	/**
	 * Whether the user may discover every object the given reference can point to.
	 */
	boolean canDiscoverTargets(TLReference reference) {
		if (reference.getHistoryType() != HistoryType.CURRENT) {
			// The rights on a historic version are not known in advance.
			return false;
		}
		TLType targetType = reference.getType();
		if (targetType.getModelKind() == ModelKind.ENUMERATION) {
			// Classifiers are model elements, which everybody may discover.
			return true;
		}
		Collection<TLClass> types = targetTypes(reference);
		if (types.isEmpty()) {
			return false;
		}
		for (TLClass type : types) {
			AccessScope scope = _discoverTargets.computeIfAbsent(type,
				t -> _rights.getAccessScope(_user, t, SimpleBoundCommandGroup.DISCOVER, _context.withoutTargets()));
			if (scope != AccessScope.ALL) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The concrete types of the objects the given reference can point to, empty, if they are not known.
	 */
	static Collection<TLClass> targetTypes(TLReference reference) {
		if (!(reference.getType() instanceof TLClass targetType)) {
			return Set.of();
		}
		return AttributeOperations.typesByTableName(targetType).values().stream().flatMap(Set::stream).toList();
	}

	/**
	 * Whether the user may discover the given object.
	 */
	boolean canDiscover(TLObject object) {
		return DiscoverRight.isDiscoverable(_user, object);
	}

}
