/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2.expr.visit;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.TypeSystem;
import com.top_logic.knowledge.search.AllOf;
import com.top_logic.knowledge.search.AnyOf;
import com.top_logic.knowledge.search.InSet;
import com.top_logic.knowledge.search.QueryPart;
import com.top_logic.knowledge.search.SetExpression;
import com.top_logic.knowledge.search.Union;
import com.top_logic.knowledge.service.db2.expr.transform.AnyExpansion;
import com.top_logic.knowledge.service.db2.expr.transform.ExpressionCompileProtocol;

/**
 * Checks that the tested value of each {@link InSet} may be contained in the set according to the
 * types given in the query.
 * 
 * <p>
 * The check must happen before {@link AnyExpansion polymorphic sets are expanded}: The expansion
 * creates tests for each pair of concrete types, of which only some have common instances.
 * </p>
 */
public class SetTestCheck extends PolymorphicTypeComputation {

	private final TypeSystem _typeSystem;

	private final ExpressionCompileProtocol _log;

	private SetTestCheck(TypeSystem typeSystem, ExpressionCompileProtocol log) {
		// Other type errors are reported when the types of the expanded query are computed.
		super(typeSystem, new ExpressionCompileProtocol(new BufferingProtocol()));
		_typeSystem = typeSystem;
		_log = log;
	}

	/**
	 * Reports an error for each {@link InSet} in the given query that is <code>false</code> due to
	 * the declared types.
	 * 
	 * @param query
	 *        The query with {@link TypeBinding bound types}.
	 */
	public static void checkSetTests(TypeSystem typeSystem, ExpressionCompileProtocol log, QueryPart query) {
		query.visitQuery(new SetTestCheck(typeSystem, log), typeSystem.getItemType());
	}

	@Override
	public MetaObject visitInSet(InSet expr, MetaObject contextType) {
		MetaObject result = super.visitInSet(expr, contextType);

		SetExpression setExpr = expr.getSetExpr();
		MetaObject testedType = expr.getContext().getPolymorphicType();
		MetaObject setType = setExpr.getPolymorphicType();
		if (!isTypeCheck(setExpr) && !_typeSystem.hasCommonInstances(testedType, setType)) {
			_log.error(expr, "Contains test with incompatible types ({0} vs. {1}).", testedType, setType);
		}
		return result;
	}

	/**
	 * Whether the given set contains all objects of certain types.
	 * 
	 * <p>
	 * The test for such a set is a type check, which is possible for objects of each type.
	 * </p>
	 */
	private static boolean isTypeCheck(SetExpression setExpr) {
		if (setExpr instanceof Union union) {
			return isTypeCheck(union.getLeftExpr()) && isTypeCheck(union.getRightExpr());
		}
		return setExpr instanceof AllOf || setExpr instanceof AnyOf;
	}

}
