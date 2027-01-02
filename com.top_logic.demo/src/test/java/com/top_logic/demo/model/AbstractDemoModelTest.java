/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import junit.framework.TestCase;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.structured.StructuredElement;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Base class for tests that create objects of the demo types in the running demo application.
 */
public abstract class AbstractDemoModelTest extends TestCase {

	private static final Set<String> MANDATORY_BOOLEANS =
		Set.of("booleanMandatory", "booleanRadioMandatory", "booleanSelectMandatory");

	private final List<TLObject> _created = new ArrayList<>();

	@Override
	protected void tearDown() throws Exception {
		inTransaction(() -> {
			Collections.reverse(_created);
			_created.stream().filter(TLObject::tValid).forEach(TLObject::tDelete);
		});
		_created.clear();
		super.tearDown();
	}

	/** Creates an object of type {@code DemoTypes:A} below the root of the demo structure. */
	protected StructuredElement objectOfTypeA(String name) {
		StructuredElement root =
			(StructuredElement) ModelService.getApplicationModel().getModule("DemoTypes").getSingleton("ROOT");
		StructuredElement result = created(root.createChild(name, type("DemoTypes:A")));
		initMandatory(result);
		return result;
	}

	/** Creates an object of type {@code DemoPlain:A}. */
	protected TLObject newDemoPlain(String name) {
		TLObject result = newObject("DemoPlain:A");
		result.tUpdateByName("name", name);
		initMandatory(result);
		return result;
	}

	private static void initMandatory(TLObject object) {
		MANDATORY_BOOLEANS.forEach(attribute -> object.tUpdateByName(attribute, Boolean.TRUE));
	}

	/** Creates an object of the given type that is deleted after the test. */
	protected TLObject newObject(String type) {
		return created(ModelService.getInstance().getFactory().createObject(type(type)));
	}

	/** Marks the given object for deletion after the test. */
	protected <T extends TLObject> T created(T object) {
		_created.add(object);
		return object;
	}

	/** The type with the given qualified name. */
	protected static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(name);
	}

	/** The administrator. */
	protected static Person root() {
		return PersonManager.getManager().getRoot();
	}

	/** Runs the given job in the system context. */
	protected static <T> T inSystem(Supplier<T> job) {
		return ThreadContext.inSystemContext(AbstractDemoModelTest.class, job::get);
	}

	/** Commits the given modification as administrator. */
	protected static void inTransaction(Runnable modification) {
		inSystem(() -> TLContextManager.<Void, RuntimeException, RuntimeException> inPersonContext(root(), () -> {
			ThreadContext.withoutSecurityChecks(() -> {
				try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
					modification.run();
					tx.commit();
				}
				return null;
			});
			return null;
		}));
	}

}
