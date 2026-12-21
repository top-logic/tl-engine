/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.model.types.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.demo.DemoSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.demo.model.types.A;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.layout.create.CreateTypeOptions;
import com.top_logic.element.structured.StructuredElement;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.knowledge.service.migration.StartupAction;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.model.config.annotation.TableName;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.providers.CreateTypeOptionsByExpression;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of the local types of {@link A} created by {@link LocalTypesInitializer} and of the choice of
 * the type of "Demo C" children.
 */
@SuppressWarnings("javadoc")
public class TestLocalTypesInitializer extends TestCase {

	private static final String TYPE_A = "DemoTypes:A";

	private static final String[] MANDATORY_BOOLEANS =
		{ "booleanMandatory", "booleanRadioMandatory", "booleanSelectMandatory" };

	private final List<StructuredElement> _created = new ArrayList<>();

	private A _a1;

	private A _a2;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		inSystem(() -> {
			inTransaction(() -> {
				_a1 = createA(root(), "localTypesA1");
				_a2 = createA(root(), "localTypesA2");
			});
			return null;
		});
	}

	@Override
	protected void tearDown() throws Exception {
		inSystem(() -> {
			inTransaction(() -> {
				for (StructuredElement element : _created) {
					if (element.tValid()) {
						element.tDelete();
					}
				}
			});
			return null;
		});
		_created.clear();
		super.tearDown();
	}

	@Override
	protected void runTest() throws Throwable {
		Throwable[] failure = new Throwable[1];
		inSystem(() -> {
			try {
				super.runTest();
			} catch (Throwable ex) {
				failure[0] = ex;
			}
			return null;
		});
		if (failure[0] != null) {
			throw failure[0];
		}
	}

	public void testLocalTypes() {
		TLClass c = _a1.getChildType();
		assertNotNull(c);
		assertEquals("C", c.getName());
		assertSame(_a1, c.getScope());
		assertFalse(c.isAbstract());
		assertEquals("DemoTypesC", TLAnnotations.getAnnotation(c, TableName.class).getName());

		TLClass localInterface = (TLClass) _a1.getType("DemoTypes.C");
		assertNotNull(localInterface);
		assertTrue(localInterface.isAbstract());
		assertEquals(List.of(TLModelUtil.findType("DemoTypes:DemoTypes.C.All")),
			localInterface.getGeneralizations());

		assertEquals(List.of(localInterface, TLModelUtil.findType("DemoTypes:C")), c.getGeneralizations());

		assertNotSame(c, _a2.getChildType());
		assertSame(_a2, _a2.getChildType().getScope());
	}

	public void testChildCreatedWithLocalType() {
		StructuredElement c1 = inSystem(() -> {
			StructuredElement[] result = new StructuredElement[1];
			inTransaction(() -> result[0] = _a1.createChild("localTypesC1", _a1.getChildType()));
			return result[0];
		});
		assertSame(_a1.getChildType(), c1.tType());
	}

	public void testChildTypeOptions() throws ConfigurationException {
		CreateTypeOptions options = typeOptions("parent -> demoCType($parent)");

		assertEquals(List.of(_a1.getChildType()), options.getPossibleTypes(_a1));
		assertEquals(_a1.getChildType(), options.getDefaultType(_a1, options.getPossibleTypes(_a1)));
		assertEquals(List.of(_a2.getChildType()), options.getPossibleTypes(_a2));
		assertFalse(options.supportsContext(root()));

		StructuredElement c1 = inSystem(() -> {
			StructuredElement[] result = new StructuredElement[1];
			inTransaction(() -> result[0] = _a1.createChild("localTypesC1", _a1.getChildType()));
			return result[0];
		});
		assertEquals(List.of(_a1.getChildType()), options.getPossibleTypes(c1));
	}

	public void testNoLocalTypesInChildrenTypes() {
		for (TLClass type : _a1.getChildrenTypes()) {
			assertTrue("Not a global type: " + type, type.getScope() instanceof TLModule);
		}
	}

	public void testRevertDeletion() {
		ObjectKey cKey = _a1.getChildType().tId();
		ObjectKey localInterfaceKey = _a1.getType("DemoTypes.C").tId();
		ObjectKey key = _a1.tId();
		Revision afterDelete = ThreadContext.withoutSecurityChecks(() -> {
			try (Transaction tx = kb().beginTransaction()) {
				_a1.tDelete();
				tx.commit();
				return tx.getCommitRevision();
			}
		});
		assertFalse(_a1.tValid());
		HistoryManager hm = kb().getHistoryManager();
		Revision beforeDelete = hm.getRevision(afterDelete.getCommitNumber() - 1);

		/* Revert only the deletion: The running application (e.g. the scheduler) may commit
		 * concurrently, and these commits must neither be reverted nor conflict with the revert. */
		ThreadContext.withoutSecurityChecks(
			() -> KBUtils.revert(kb(), afterDelete, hm.getTrunk(), beforeDelete, hm.getTrunk()));

		A restored = (A) root().getChildren().stream()
			.filter(child -> key.equals(child.tId()))
			.findFirst()
			.orElseThrow(() -> new AssertionError("Deletion not reverted."));
		_created.add(restored);
		// The restored local types, no new ones.
		TLClass c = restored.getChildType();
		assertEquals(cKey, c.tId());
		assertSame(restored, c.getScope());
		assertEquals(Set.of(localInterfaceKey, cKey),
			restored.getClasses().stream().map(TLClass::tId).collect(Collectors.toSet()));
	}

	public void testMigrationFillsChildType() {
		TLClass c = _a1.getChildType();
		inSystem(() -> {
			inTransaction(() -> _a1.setChildType(null));
			return null;
		});
		assertNull(_a1.getChildType());

		BufferingProtocol log = new BufferingProtocol();
		MigrationConfig migration = MigrationUtil.readMigration(log, "tl-demo",
			"Ticket_30513_A_child_type" + MigrationUtil.MIGRATION_FILE_SUFFIX);
		log.checkErrors();
		inSystem(() -> {
			ThreadContext.withoutSecurityChecks(() -> {
				for (StartupAction action : TypedConfigUtil.createInstanceList(migration.getStartupActions())) {
					try (Transaction tx = kb().beginTransaction()) {
						action.perform();
						tx.commit();
					}
				}
			});
			return null;
		});
		assertSame(c, _a1.getChildType());
	}

	private static CreateTypeOptions typeOptions(String possibleTypes) throws ConfigurationException {
		@SuppressWarnings("unchecked")
		CreateTypeOptionsByExpression.Config<CreateTypeOptionsByExpression<?>> config =
			TypedConfiguration.newConfigItem(CreateTypeOptionsByExpression.Config.class);
		config.update(config.descriptor().getProperty("possible-types"),
			ExprFormat.INSTANCE.getValue("possible-types", possibleTypes));
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	private A createA(StructuredElement parent, String name) {
		A result = (A) parent.createChild(name, (TLClass) TLModelUtil.findType(TYPE_A));
		for (String attribute : MANDATORY_BOOLEANS) {
			result.tUpdateByName(attribute, Boolean.TRUE);
		}
		_created.add(result);
		return result;
	}

	private static StructuredElement root() {
		return (StructuredElement) ((TLClass) TLModelUtil.findType("DemoTypes:Root")).getModule()
			.getSingleton("ROOT");
	}

	private static <T> T inSystem(Supplier<T> job) {
		return ThreadContext.inContextOrSystem(TestLocalTypesInitializer.class, job::get);
	}

	private static void inTransaction(Runnable modification) {
		ThreadContext.withoutSecurityChecks(() -> {
			try (Transaction tx = kb().beginTransaction()) {
				modification.run();
				tx.commit();
			}
		});
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/** Return the suite of tests to perform. */
	public static Test suite() {
		return DemoSetup.createDemoSetup(TestLocalTypesInitializer.class);
	}

}
