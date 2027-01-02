/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.model;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.demo.DemoSetup;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.demo.model.migration.TestComputedAttributesTransform;
import com.top_logic.demo.model.types.A;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.structured.StructuredElement;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.Document;
import com.top_logic.knowledge.wrap.WebFolder;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Tests the computed attributes of the demo types.
 */
@SuppressWarnings("javadoc")
public class TestDemoComputedAttributes extends TestCase {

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

	/** An object of type X shows the values of its container. */
	public void testValuesOfContainer() {
		Map<String, Object> values = inSystem(() -> Map.ofEntries(
			Map.entry("string", "some text"),
			Map.entry("long", 42L),
			Map.entry("encryptedLong", 4711L),
			Map.entry("float", 0.5),
			Map.entry("date", new Date(0)),
			Map.entry("responsible", root()),
			Map.entry("stringSet", Set.of("a", "b"))));
		TLObject[] objects = new TLObject[3];
		inTransaction(() -> {
			StructuredElement a = objectOfTypeA("container");
			StructuredElement x = a.createChild("computed", type("DemoTypes:X"));
			StructuredElement c = a.createChild("listed", type("DemoTypes:B"));
			values.forEach(a::tUpdateByName);
			a.tUpdateByName("list", List.of(c, a));
			objects[0] = a;
			objects[1] = x;
			objects[2] = c;
		});
		TLObject a = objects[0];
		TLObject x = objects[1];

		inSystem(() -> {
			int computed = 0;
			for (TLStructuredTypePart part : type("DemoTypes:DemoTypes.X").getLocalParts()) {
				if (!AttributeOperations.isReadOnly(part)) {
					continue;
				}
				String name = part.getName();
				boolean unordered = part.isMultiple() && !part.isOrdered();
				assertEquals(name, value(a, name, unordered), value(x, name, unordered));
				computed++;
			}
			assertEquals(76, computed);

			values.keySet().forEach(name -> assertNotNull(name, x.tValueByName(name)));
			assertEquals("some text", x.tValueByName("string"));
			assertEquals(4711L, x.tValueByName("encryptedLong"));
			assertEquals(List.of(objects[2], a), x.tValueByName("list"));
			return null;
		});
	}

	private static Object value(TLObject object, String attribute, boolean unordered) {
		Object value = object.tValueByName(attribute);
		return unordered ? CollectionUtil.toSet((Collection<?>) value) : value;
	}

	/** The life-cycle of an object is computed from its first and its last revision. */
	public void testLifeCycle() {
		checkLifeCycle(() -> objectOfTypeA("lifeCycle"));
		checkLifeCycle(() -> newDemoPlain("lifeCycle"));
	}

	private void checkLifeCycle(Supplier<TLObject> factory) {
		TLObject[] created = new TLObject[1];
		inTransaction(() -> created[0] = factory.get());
		TLObject object = created[0];
		inTransaction(() -> object.tUpdateByName("string", "changed"));

		inSystem(() -> {
			assertEquals(root(), object.tValueByName("createdBy"));
			assertEquals(object.tCreationDate(), object.tValueByName("createdDate"));
			assertEquals(root(), object.tValueByName("modifiedBy"));
			assertEquals(object.tLastModificationDate(), object.tValueByName("modifiedDate"));
			return null;
		});
	}

	/** The backwards references find the objects referring to an object. */
	public void testBackwardsReferences() {
		TLObject[] objects = new TLObject[2];
		// The type of the target is created with the commit of its parent.
		inTransaction(() -> objects[0] = objectOfTypeA("source"));
		inTransaction(() -> {
			StructuredElement a = (StructuredElement) objects[0];
			StructuredElement target = a.createChild("target", A.childTypeAt(a));
			a.tUpdateByName("structure", Set.of(target));
			a.tUpdateByName("typedWrapperC", target);
			objects[1] = target;
		});

		inSystem(() -> {
			assertEquals(Set.of(objects[0]), objects[1].tValueByName("structureReverse"));
			assertEquals(Set.of(objects[0]), objects[1].tValueByName("typedWrapperCReverse"));
			return null;
		});
	}

	/** An uploaded document is stored in the folder of its object. */
	public void testDocumentFolder() {
		checkDocumentFolder(() -> objectOfTypeA("document"));
		checkDocumentFolder(() -> newDemoPlain("document"));
	}

	private void checkDocumentFolder(Supplier<TLObject> factory) {
		TLObject[] created = new TLObject[1];
		inTransaction(() -> {
			TLObject object = factory.get();
			object.tUpdateByName("document",
				BinaryDataFactory.createBinaryData("content".getBytes(StandardCharsets.UTF_8), "text/plain", "upload.txt"));
			created[0] = object;
		});

		inSystem(() -> {
			Document document = (Document) created[0].tValueByName("document");
			WebFolder folder = (WebFolder) created[0].tValueByName("webFolder");
			assertEquals("upload.txt", document.getName());
			assertTrue(folder.getContent().contains(document));
			return null;
		});
	}

	/** An override computes its value with its own expression or the inherited one. */
	public void testOverriddenExpression() {
		TLObject[] objects = new TLObject[3];
		inTransaction(() -> {
			TLObject b = newAspect("BNode");
			TLObject a = newAspect("ANode");
			a.tUpdateByName("override", b);
			TLObject c = newAspect("CNode");
			c.tUpdateByName("override", b);
			objects[0] = a;
			objects[1] = b;
			objects[2] = c;
		});
		TLObject a = objects[0];
		TLObject b = objects[1];
		TLObject c = objects[2];

		inSystem(() -> {
			assertEquals(b, a.tValueByName("overrideDerivedSameAlgorithm"));
			assertEquals(b, a.tValueByName("overrideDerivedDifferentAlgorithm"));
			assertEquals(b, c.tValueByName("overrideDerivedSameAlgorithm"));
			assertEquals(c, c.tValueByName("overrideDerivedDifferentAlgorithm"));
			return null;
		});
	}

	/**
	 * The scripts that the migration writes read an attribute by its name, so that they also compute
	 * the value of an attribute that another module has defined with the same computation.
	 */
	public void testMigratedScriptsOfForeignAttributes() {
		TLObject[] objects = new TLObject[6];
		inTransaction(() -> {
			StructuredElement a = objectOfTypeA("container");
			a.tUpdateByName("string", "some text");
			StructuredElement b = a.createChild("part", type("DemoTypes:B"));
			TLObject plain = newDemoPlain("plain");
			TLObject target = newAspect("BNode");
			TLObject source = newAspect("ANode");
			source.tUpdateByName("override", target);
			objects[0] = a;
			objects[1] = b;
			objects[2] = b.createChild("partOfPart", type("DemoTypes:C"));
			objects[3] = plain;
			objects[4] = source;
			objects[5] = target;
		});
		TLObject a = objects[0];
		TLObject b = objects[1];
		TLObject partOfB = objects[2];
		TLObject plain = objects[3];

		inSystem(() -> {
			for (String script : List.of(TestComputedAttributesTransform.STRING_OF_PARENT,
				TestComputedAttributesTransform.STRING_OF_TYPED_PARENT)) {
				assertEquals("some text", execute(script, b));
				assertNull("The container has no such attribute.", execute(script, partOfB));
				assertNull("There is no container.", execute(script, plain));
			}

			String folder = TestComputedAttributesTransform.WEB_FOLDER;
			for (TLObject object : List.of(a, plain)) {
				assertNotNull(object.tValueByName("webFolder"));
				assertEquals(object.tValueByName("webFolder"), execute(folder, object));
			}
			assertNull("The type has no such attribute.", execute(folder, b));

			String override = TestComputedAttributesTransform.OVERRIDE;
			assertEquals(objects[5], execute(override, objects[4]));
			assertNull("The type has no such attribute.", execute(override, a));
			return null;
		});
	}

	private static Object execute(String script, TLObject argument) {
		try {
			return QueryExecutor.compile(ExprFormat.INSTANCE.getValue("script", script)).execute(argument);
		} catch (ConfigurationException ex) {
			throw new AssertionError("Invalid script: " + script, ex);
		}
	}

	private StructuredElement objectOfTypeA(String name) {
		StructuredElement root =
			(StructuredElement) ModelService.getApplicationModel().getModule("DemoTypes").getSingleton("ROOT");
		StructuredElement result = root.createChild(name, type("DemoTypes:A"));
		_created.add(result);
		initMandatory(result);
		return result;
	}

	private TLObject newDemoPlain(String name) {
		TLObject result = newObject("DemoPlain:A");
		result.tUpdateByName("name", name);
		initMandatory(result);
		return result;
	}

	private TLObject newAspect(String type) {
		TLObject result = newObject("tl.demo.aspect:" + type);
		result.tUpdateByName("name", type);
		return result;
	}

	private static void initMandatory(TLObject object) {
		MANDATORY_BOOLEANS.forEach(attribute -> object.tUpdateByName(attribute, Boolean.TRUE));
	}

	private TLObject newObject(String type) {
		TLObject result = ModelService.getInstance().getFactory().createObject(type(type));
		_created.add(result);
		return result;
	}

	private static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(name);
	}

	private static Person root() {
		return PersonManager.getManager().getRoot();
	}

	private static <T> T inSystem(Supplier<T> job) {
		return ThreadContext.inSystemContext(TestDemoComputedAttributes.class, job::get);
	}

	private static void inTransaction(Runnable modification) {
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

	/** The test in the running demo application. */
	public static Test suite() {
		return DemoSetup.createDemoSetup(TestDemoComputedAttributes.class);
	}

}
