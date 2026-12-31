/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2.expr.transform;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.LocalTestSetup;
import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.knowledge.service.db2.AbstractDBKnowledgeBaseTest;
import test.com.top_logic.knowledge.service.db2.DBKnowledgeBaseTestSetup;
import test.com.top_logic.knowledge.service.db2.KnowledgeBaseTestScenarioImpl;

import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.db.schema.setup.config.TypeProvider;
import com.top_logic.dob.ex.DuplicateAttributeException;
import com.top_logic.dob.meta.DeferredMetaObject;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.HistoryType;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.search.AllOf;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.Filter;
import com.top_logic.knowledge.search.None;
import com.top_logic.knowledge.search.SetExpression;
import com.top_logic.knowledge.service.BasicTypes;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.MOKnowledgeItemImpl;
import com.top_logic.knowledge.service.db2.MOKnowledgeItemUtil;
import com.top_logic.knowledge.service.db2.StaticKnowledgeObjectFactory;
import com.top_logic.knowledge.service.db2.expr.visit.ConcreteTypeComputation;
import com.top_logic.knowledge.service.db2.expr.visit.PolymorphicTypeComputation;
import com.top_logic.knowledge.service.db2.expr.visit.TypeBinding;

/**
 * Tests that {@link ConstantFolding} decides tests that depend only on types. The type check of a
 * referenced object is decided only, if there is always an object.
 */
@SuppressWarnings("javadoc")
public class TestConstantFolding extends AbstractDBKnowledgeBaseTest {

	private static final String OWNER_NAME = "FoldingOwner";

	/** Monomorphic reference that always has a value. */
	private static final String MANDATORY = "mandatoryRef";

	/** Monomorphic reference that may be empty. */
	private static final String OPTIONAL = "optionalRef";

	private static MOKnowledgeItemImpl createOwnerType() {
		MOKnowledgeItemImpl result = new MOKnowledgeItemImpl(OWNER_NAME);
		result.setAbstract(false);
		result.setSuperclass(new DeferredMetaObject(BasicTypes.KNOWLEDGE_OBJECT_TYPE_NAME));
		MOKnowledgeItemUtil.setImplementationFactory(result, StaticKnowledgeObjectFactory.INSTANCE);
		MOReference mandatory = newOwnerReference(MANDATORY);
		mandatory.setMandatory(true);
		try {
			result.addAttribute(mandatory);
			result.addAttribute(newOwnerReference(OPTIONAL));
		} catch (DuplicateAttributeException ex) {
			throw new UnreachableAssertion(ex);
		}
		return result;
	}

	private static MOReference newOwnerReference(String name) {
		return KnowledgeBaseTestScenarioImpl.newReferenceById(name, new DeferredMetaObject(REFERENCE_TYPE_NAME),
			MONOMORPHIC, HistoryType.CURRENT, BRANCH_GLOBAL);
	}

	@Override
	protected LocalTestSetup createSetup(Test self) {
		return new DBKnowledgeBaseTestSetup(self, TestConstantFolding::testTypes);
	}

	private static List<TypeProvider> testTypes() {
		List<TypeProvider> result = new ArrayList<>(KnowledgeBaseTestScenarioImpl.INSTANCE.getTestTypes());
		result.add(KnowledgeBaseTestScenarioImpl.newCopyProvider(createOwnerType()));
		return result;
	}

	public void testMandatoryReference() {
		Expression reference = reference(OWNER_NAME, MANDATORY);

		assertFolded(AllOf.class, hasType(deepClone(reference), REFERENCE_TYPE_NAME));
		assertFolded(AllOf.class, instanceOf(deepClone(reference), REFERENCE_TYPE_NAME));
		assertFolded(None.class, not(hasType(deepClone(reference), REFERENCE_TYPE_NAME)));
		assertFolded(None.class, hasType(deepClone(reference), B_NAME));
	}

	public void testOptionalReference() {
		Expression reference = reference(OWNER_NAME, OPTIONAL);

		assertFolded(Filter.class, hasType(deepClone(reference), REFERENCE_TYPE_NAME));
		assertFolded(Filter.class, instanceOf(deepClone(reference), REFERENCE_TYPE_NAME));
		assertFolded(Filter.class, eval(deepClone(reference), hasType(REFERENCE_TYPE_NAME)));
		assertFolded(Filter.class, not(hasType(deepClone(reference), REFERENCE_TYPE_NAME)));
		// Neither null nor an object of another type matches.
		assertFolded(None.class, hasType(deepClone(reference), B_NAME));
		assertFolded(AllOf.class, not(hasType(deepClone(reference), B_NAME)));
	}

	public void testContext() {
		assertFolded(AllOf.class, hasType(OWNER_NAME));
		assertFolded(None.class, not(hasType(OWNER_NAME)));
	}

	/**
	 * A constant result does not depend on the context it is evaluated in.
	 */
	public void testConstantInContext() {
		assertFolded(None.class, eval(context(), hasType(B_NAME)));
		assertFolded(AllOf.class, eval(context(), not(hasType(B_NAME))));
		assertFolded(None.class, eval(reference(OWNER_NAME, OPTIONAL), hasType(B_NAME)));
		assertFolded(AllOf.class, eval(reference(OWNER_NAME, OPTIONAL), not(hasType(B_NAME))));
		assertFolded(AllOf.class,
			or(eval(reference(OWNER_NAME, OPTIONAL), hasType(B_NAME)), hasType(OWNER_NAME)));
	}

	/**
	 * A set that cannot contain the tested object due to its type is not searched.
	 */
	public void testDisjointTypes() {
		Expression inSet = inSet(filter(allOf(B_NAME), eqBinary(attribute(A_NAME, A1_NAME), literal("v"))));

		assertFolded(None.class, deepClone(inSet));
		assertFolded(AllOf.class, not(deepClone(inSet)));
		assertFolded(AllOf.class, eqBinary(deepClone(inSet), literal(false)));
	}

	public void testSearch() {
		Transaction tx = begin();
		KnowledgeObject target = newD("target");
		KnowledgeObject with = kb().createKnowledgeObject(OWNER_NAME);
		with.setAttributeValue(MANDATORY, target);
		with.setAttributeValue(OPTIONAL, target);
		KnowledgeObject without = kb().createKnowledgeObject(OWNER_NAME);
		without.setAttributeValue(MANDATORY, target);
		commit(tx);

		assertEquals(set(with, without), search(hasType(reference(OWNER_NAME, MANDATORY), REFERENCE_TYPE_NAME)));
		assertEquals(set(), search(not(hasType(reference(OWNER_NAME, MANDATORY), REFERENCE_TYPE_NAME))));
		assertEquals(set(with), search(hasType(reference(OWNER_NAME, OPTIONAL), REFERENCE_TYPE_NAME)));
		assertEquals(set(without), search(not(hasType(reference(OWNER_NAME, OPTIONAL), REFERENCE_TYPE_NAME))));
	}

	private Set<KnowledgeObject> search(Expression filter) {
		List<KnowledgeObject> result = kb().search(queryUnresolved(filter(allOf(OWNER_NAME), filter)));
		return new HashSet<>(result);
	}

	private void assertFolded(Class<? extends SetExpression> expected, Expression filter) {
		SetExpression search = filter(allOf(OWNER_NAME), filter);
		ExpressionCompileProtocol log = new ExpressionCompileProtocol(new AssertProtocol());
		TypeBinding.bindTypes(typeSystem(), log, search);
		PolymorphicTypeComputation.computeTypes(typeSystem(), log, search);
		ConcreteTypeComputation.computeTypes(typeSystem(), log, search);
		log.checkErrors();
		assertInstanceof(ConstantFolding.foldConstants(typeSystem(), search), expected);
	}

	public static Test suite() {
		return suite(TestConstantFolding.class);
	}

}
