/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.layout.scripting.recorder.ref;

import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.meta.TestWithModelExtension;

import com.top_logic.basic.col.Maybe;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.equal.ConfigEquality;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.scripting.recorder.ScriptingRecorder;
import com.top_logic.layout.scripting.recorder.ref.ModelName;
import com.top_logic.layout.scripting.recorder.ref.ModelNamingScheme;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.scripting.recorder.ref.TransientTLObjectMatcher;
import com.top_logic.layout.scripting.recorder.ref.TransientTLObjectNaming;
import com.top_logic.layout.scripting.recorder.ref.TransientTLObjectNaming.Name;
import com.top_logic.layout.scripting.recorder.ref.value.object.GlobalVariableNaming;
import com.top_logic.layout.scripting.runtime.GlobalVariableStore;
import com.top_logic.layout.scripting.runtime.LiveActionContext;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TransientObject;
import com.top_logic.model.impl.TransientModelFactory;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Test for {@link TransientTLObjectNaming}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class TestTransientTLObjectNaming extends TestWithModelExtension {

	/**
	 * Basic test for {@link Name}.
	 */
	public void testName() {
		Date dateVal = new Date();
		String stringVal = "string value";
		TLObject aObj = TransientModelFactory.createTransientObject(getAType());
		aObj.tUpdateByName("dateProp", dateVal);
		aObj.tUpdateByName("stringProp", stringVal);
		aObj.tUpdateByName("persistentRef", getAType());

		TLObject bObj1 = TransientModelFactory.createTransientObject(getBType());
		bObj1.tUpdateByName("name", "b1");
		TLObject bObj2 = TransientModelFactory.createTransientObject(getBType());
		bObj2.tUpdateByName("name", "b2");

		aObj.tUpdateByName("transientRef", bObj1);
		aObj.tUpdateByName("multipleTransientRef", set(bObj1, bObj2));

		ModelName modelName = createName(aObj);

		TLObject located = (TLObject) ModelResolver.locateModel(actionContext(), modelName);

		assertEquals(dateVal, located.tValueByName("dateProp"));
		assertEquals(stringVal, located.tValueByName("stringProp"));
		assertEquals(getAType(), located.tValueByName("persistentRef"));
		TLObject locatedB1 = (TLObject) located.tValueByName("transientRef");
		assertEquals(getBType(), locatedB1.tType());
		assertEquals("b1", locatedB1.tValueByName("name"));
		Set<?> multipleTransientRef = new HashSet<>((Set<?>) located.tValueByName("multipleTransientRef"));
		assertEquals(2, multipleTransientRef.size());
		assertTrue(multipleTransientRef.remove(locatedB1));
		assertEquals("b2", ((TLObject) multipleTransientRef.iterator().next()).tValueByName("name"));
	}

	/**
	 * A transient object has no name, unless its creation is requested explicitly.
	 */
	public void testNoNameWithoutForce() {
		TLObject bObj = TransientModelFactory.createTransientObject(getBType());
		bObj.tUpdateByName("name", "b1");

		ModelNamingScheme<?, ?, ?> scheme = ModelResolver.getInstance().getSchemeForNameType(Name.class);
		assertFalse(((TransientTLObjectNaming) scheme).buildName(bObj).hasValue());
		assertFalse(ModelResolver.buildModelNameIfAvailable(bObj).hasValue());

		createName(bObj);
		assertFalse("Forcing a name has no effect on later names.",
			ModelResolver.buildModelNameIfAvailable(bObj).hasValue());
	}

	/**
	 * Separately created names of the same object are complete and equal.
	 */
	public void testRepeatedName() {
		TLObject aObj = newCycle();

		Name first = (Name) createName(aObj);
		Name second = (Name) createName(aObj);

		assertComplete(first);
		assertComplete(second);
		assertEquals(Integer.valueOf(1), first.getId());
		assertSameName(first, second);

		LiveActionContext context = actionContext();
		for (Name name : list(first, second)) {
			TLObject located = (TLObject) ModelResolver.locateModel(context, name);
			assertSame(located, ((TLObject) located.tValueByName("transientRef")).tValueByName("a"));
		}
	}

	/**
	 * Names created in a common scope refer to each other.
	 */
	public void testNamingScope() {
		TLObject aObj = newCycle();

		List<Name> names = TransientTLObjectNaming.inNamingScope(() -> {
			Name first = (Name) createName(aObj);
			// A nested scope belongs to the outer one.
			Name second = TransientTLObjectNaming.inNamingScope(() -> (Name) createName(aObj));
			Name third = (Name) createName(aObj);
			return list(first, second, third);
		});

		Name first = names.get(0);
		assertComplete(first);
		assertNotNull(first.getId());
		for (Name reference : names.subList(1, names.size())) {
			assertEquals(first.getId(), reference.getRef());
			assertTrue(reference.getAttributes().isEmpty());
		}

		LiveActionContext context = actionContext();
		Object located = ModelResolver.locateModel(context, first);
		assertSame(located, ModelResolver.locateModel(context, names.get(1)));
		assertSame(located, ModelResolver.locateModel(context, names.get(2)));

		Name afterScope = (Name) createName(aObj);
		assertComplete(afterScope);
		assertSameName(first, afterScope);
	}

	/**
	 * A failure does not influence names created later on.
	 */
	public void testFailure() {
		TLObject aObj = newCycle();
		Name expected = (Name) createName(aObj);

		RuntimeException failure = new RuntimeException("Expected failure.");
		try {
			TransientTLObjectNaming.inNamingScope(() -> {
				createName(aObj);
				throw failure;
			});
			fail("Failure must be propagated.");
		} catch (RuntimeException ex) {
			assertSame(failure, ex);
		}
		assertSameName(expected, createName(aObj));

		try {
			TransientTLObjectNaming.forceBuildName(null);
			fail("An object is required.");
		} catch (RuntimeException ex) {
			// Expected.
		}
		assertSameName(expected, createName(aObj));
		assertFalse(ModelResolver.buildModelNameIfAvailable(aObj).hasValue());
	}

	/**
	 * The name of an object without undescribable values is the same as the one created without check.
	 */
	public void testCompleteName() {
		TLObject aObj = newCycle();
		aObj.tUpdateByName("multiplePersistentRef", set(getAType(), getBType()));
		aObj.tUpdateByName("multipleTransientRef", set(newB("b2", aObj)));

		Name name = TransientTLObjectNaming.buildCompleteName(aObj);
		assertSameName(createName(aObj), name);

		TLObject located = (TLObject) ModelResolver.locateModel(actionContext(), name);
		assertEquals(set(getAType(), getBType()), located.tValueByName("multiplePersistentRef"));
		TLObject locatedB = (TLObject) located.tValueByName("transientRef");
		assertEquals(set(located), locatedB.tValueByName("users"));
	}

	/**
	 * A value without name is only left out, if no complete name is requested.
	 */
	public void testValueWithoutName() {
		TLObject aObj = newCycle();
		TLObject bObj = (TLObject) aObj.tValueByName("transientRef");
		TLObject listed = newB("b2", aObj);
		aObj.tUpdateByName("multipleTransientRef", set(newB("b3", null), listed));

		for (TLObject incomplete : list(bObj, listed)) {
			incomplete.tUpdateByName("persistentRef", newUnnamed());
			createName(aObj);
			createName(incomplete);
			assertIncomplete("The value", aObj);
			assertIncomplete("The value", incomplete);
			incomplete.tUpdateByName("persistentRef", null);
		}

		aObj.tUpdateByName("multiplePersistentRef", set(getAType(), newUnnamed()));
		createName(aObj);
		assertIncomplete("The value", aObj);
		assertIncomplete("The value", bObj);

		aObj.tUpdateByName("multiplePersistentRef", null);
		TransientTLObjectNaming.buildCompleteName(aObj);
	}

	/**
	 * The value of a reverse reference is only available, if the referring object is described.
	 */
	public void testRefererNotDescribed() {
		TLObject bObj = newB("b", null);
		TLObject aObj = TransientModelFactory.createTransientObject(getAType());
		aObj.tUpdateByName("transientRef", bObj);

		createName(bObj);
		assertIncomplete("in its reverse reference", bObj);

		bObj.tUpdateByName("a", aObj);
		TLObject located =
			(TLObject) ModelResolver.locateModel(actionContext(), TransientTLObjectNaming.buildCompleteName(bObj));
		assertEquals(set(located.tValueByName("a")), located.tValueByName("users"));
	}

	/**
	 * An object of a type that is not part of the model cannot be created from its name.
	 */
	public void testTypeNotInModel() {
		TLClass type = TransientModelFactory.createTransientClass(getAType().getModel(), "LocalType");
		assertIncomplete("its type", TransientModelFactory.createTransientObject(type));
	}

	/** Creates an object that can neither be referenced nor described. */
	private static TLObject newUnnamed() {
		return new TransientObject() {
			// No type.
		};
	}

	private static void assertIncomplete(String reason, TLObject object) {
		try {
			TransientTLObjectNaming.buildCompleteName(object);
		} catch (TopLogicException ex) {
			String message = Resources.getInstance(Locale.ENGLISH).getString(ex.getErrorKey());
			assertTrue(message, message.contains(reason));
			return;
		}
		fail("The name must not be created.");
	}

	/**
	 * Finding the described object among existing ones.
	 */
	public void testMatch() {
		TLObject aObj = newCycle();
		aObj.tUpdateByName("persistentRef", getAType());
		TransientTLObjectMatcher matcher = matcher(createName(aObj));

		assertTrue(matcher.matches(aObj));

		TLObject sameDescription = newCycle();
		sameDescription.tUpdateByName("persistentRef", getAType());
		assertTrue(matcher.matches(sameDescription));

		TLObject otherString = newCycle();
		otherString.tUpdateByName("persistentRef", getAType());
		otherString.tUpdateByName("stringProp", "other");
		assertFalse(matcher.matches(otherString));

		TLObject otherReference = newCycle();
		otherReference.tUpdateByName("persistentRef", getBType());
		assertFalse(matcher.matches(otherReference));

		assertFalse("Value missing.", matcher.matches(newCycle()));

		TLObject otherNested = newCycle();
		otherNested.tUpdateByName("persistentRef", getAType());
		((TLObject) otherNested.tValueByName("transientRef")).tUpdateByName("name", "other");
		assertFalse(matcher.matches(otherNested));

		assertFalse(matcher.matches(aObj.tValueByName("transientRef")));
		assertFalse("Not a transient object.", matcher.matches(getAType()));
		assertFalse(matcher.matches(null));
		assertTrue(matcher.getProblems().isEmpty());
	}

	/**
	 * References to enclosing objects are compared by structure.
	 */
	public void testMatchCycle() {
		TLObject aObj = newCycle();
		aObj.tUpdateByName("multipleTransientRef", new LinkedHashSet<>(list(newB("b2", aObj), newB("b3", null))));
		TransientTLObjectMatcher matcher = matcher(createName(aObj));

		TLObject same = newWithOtherName(createName(aObj), () -> {
			TLObject result = newCycle();
			result.tUpdateByName("multipleTransientRef", set(newB("b3", null), newB("b2", result)));
			return result;
		});
		assertTrue(matcher.matches(same));

		TLObject otherTarget = newCycle();
		TLObject unrelated = TransientModelFactory.createTransientObject(getAType());
		otherTarget.tUpdateByName("multipleTransientRef", set(newB("b3", null), newB("b2", unrelated)));
		assertFalse("Refers to another object instead of the enclosing one.", matcher.matches(otherTarget));
	}

	/**
	 * The order of an unordered reference is irrelevant.
	 */
	public void testMatchUnordered() {
		TLObject aObj = TransientModelFactory.createTransientObject(getAType());
		List<TLObject> entries = list(newB("b1", null), newB("b2", null), newB("b3", null));
		aObj.tUpdateByName("multipleTransientRef", new LinkedHashSet<>(entries));
		aObj.tUpdateByName("multiplePersistentRef", new LinkedHashSet<>(list(getAType(), getBType())));
		Name name = (Name) createName(aObj);

		TLObject reordered = newWithOtherName(name, () -> {
			TLObject result = TransientModelFactory.createTransientObject(getAType());
			result.tUpdateByName("multipleTransientRef", set(newB("b3", null), newB("b1", null), newB("b2", null)));
			result.tUpdateByName("multiplePersistentRef", set(getBType(), getAType()));
			return result;
		});
		assertTrue(matcher(name).matches(reordered));

		reordered.tUpdateByName("multiplePersistentRef", set(getBType()));
		assertFalse(matcher(name).matches(reordered));

		reordered.tUpdateByName("multiplePersistentRef", set(getAType(), getBType()));
		reordered.tUpdateByName("multipleTransientRef", set(newB("b1", null), newB("b2", null), newB("b2", null)));
		assertFalse(matcher(name).matches(reordered));
	}

	/**
	 * Creates objects until one has another name than the given one.
	 * 
	 * <p>
	 * The order of the values of an unordered reference depends on the identity of the values and is
	 * therefore arbitrary.
	 * </p>
	 */
	private static TLObject newWithOtherName(ModelName name, Supplier<TLObject> factory) {
		for (int n = 0; n < 1000; n++) {
			TLObject result = factory.get();
			if (!ConfigEquality.INSTANCE_ALL_BUT_DERIVED.equals(name, createName(result))) {
				return result;
			}
		}
		throw fail("All objects have the same name.", null);
	}

	/**
	 * Entries with equal descriptions are not exchangeable, if one of them is referenced elsewhere.
	 */
	public void testMatchSharedEntry() {
		for (boolean sharedFirst : new boolean[] { true, false }) {
			TLObject aObj = newShared(sharedFirst);
			TransientTLObjectMatcher matcher = matcher(createName(aObj));

			assertTrue(matcher.matches(newShared(true)));
			assertTrue(matcher.matches(newShared(false)));

			TLObject notShared = newShared(true);
			notShared.tUpdateByName("transientRef", newB("b", null));
			assertFalse(matcher.matches(notShared));
		}
	}

	private TLObject newShared(boolean sharedFirst) {
		TLObject shared = newB("b", null);
		TLObject other = newB("b", null);
		TLObject result = TransientModelFactory.createTransientObject(getAType());
		result.tUpdateByName("transientRef", shared);
		result.tUpdateByName("multipleTransientRef",
			new LinkedHashSet<>(sharedFirst ? list(shared, other) : list(other, shared)));
		return result;
	}

	/**
	 * An object stored in a global variable is found, also if its description was created without
	 * the variable.
	 */
	public void testMatchWithGlobalVariable() {
		TLObject aObj = newCycle();
		aObj.tUpdateByName("persistentRef", getAType());
		Name name = (Name) createName(aObj);

		GlobalVariableStore variables = GlobalVariableStore.getElseCreateFromSession();
		variables.set("type", getAType());
		try {
			Name nameWithVariable = (Name) createName(aObj);
			assertFalse("Test expects that the names differ.",
				ConfigEquality.INSTANCE_ALL_BUT_DERIVED.equals(name, nameWithVariable));

			assertTrue(matcher(name).matches(aObj));
			assertTrue(matcher(nameWithVariable).matches(aObj));
			aObj.tUpdateByName("persistentRef", getBType());
			assertFalse(matcher(name).matches(aObj));
			assertFalse(matcher(nameWithVariable).matches(aObj));
		} finally {
			variables.del("type");
		}
	}

	/**
	 * A value that cannot be resolved is only reported, if it is the only obstacle.
	 */
	public void testMatchUnresolvable() {
		TLObject aObj = newCycle();
		aObj.tUpdateByName("persistentRef", getAType());
		Name name = (Name) createName(aObj);
		GlobalVariableNaming.GlobalVariableName undefined =
			TypedConfiguration.newConfigItem(GlobalVariableNaming.GlobalVariableName.class);
		undefined.setName("undefinedVariable");
		name.getAttributes().get("persistentRef").setValue(undefined);

		TransientTLObjectMatcher matcher = matcher(name);
		assertFalse(matcher.matches(aObj));
		assertEquals(1, matcher.getProblems().size());

		aObj.tUpdateByName("stringProp", "other");
		matcher = matcher(name);
		assertFalse(matcher.matches(aObj));
		assertTrue(matcher.getProblems().isEmpty());
	}

	private TransientTLObjectMatcher matcher(ModelName name) {
		return new TransientTLObjectMatcher(actionContext(), (Name) name);
	}

	private TLObject newB(String name, TLObject a) {
		TLObject result = TransientModelFactory.createTransientObject(getBType());
		result.tUpdateByName("name", name);
		result.tUpdateByName("a", a);
		return result;
	}

	private TLObject newCycle() {
		TLObject aObj = TransientModelFactory.createTransientObject(getAType());
		TLObject bObj = TransientModelFactory.createTransientObject(getBType());
		aObj.tUpdateByName("stringProp", "a1");
		aObj.tUpdateByName("transientRef", bObj);
		bObj.tUpdateByName("name", "b1");
		bObj.tUpdateByName("a", aObj);
		return aObj;
	}

	private static void assertSameName(ModelName expected, ModelName actual) {
		assertTrue("Expected '" + expected + "', got '" + actual + "'.",
			ConfigEquality.INSTANCE_ALL_BUT_DERIVED.equals(expected, actual));
	}

	private static void assertComplete(Name name) {
		assertNull(name.getRef());
		assertTrue(name.getAttributes().containsKey("stringProp"));
		assertTrue(name.getAttributes().containsKey("transientRef"));
	}

	private static ModelName createName(TLObject object) {
		Maybe<? extends ModelName> modelNameMaybe = TransientTLObjectNaming.forceBuildName(object);
		assertTrue(modelNameMaybe.hasValue());
		ModelName modelName = modelNameMaybe.get();
		assertTrue("This is a test for " + TransientTLObjectNaming.class,
			modelName instanceof TransientTLObjectNaming.Name);
		return modelName;
	}

	private LiveActionContext actionContext() {
		return new LiveActionContext(null, null, DefaultDisplayContext.getDisplayContext());
	}

	/**
	 * Basic cycles in {@link TLObject} value hierarchy.
	 */
	public void testCycle() {
		TLObject aObj = TransientModelFactory.createTransientObject(getAType());
		TLObject bObj = TransientModelFactory.createTransientObject(getBType());
		aObj.tUpdateByName("transientRef", bObj);
		bObj.tUpdateByName("name", "b1");
		bObj.tUpdateByName("a", aObj);

		ModelName aModelName = createName(aObj);
		TLObject locatedA = (TLObject) ModelResolver.locateModel(actionContext(), aModelName);
		TLObject b = (TLObject) locatedA.tValueByName("transientRef");
		assertSame(locatedA, b.tValueByName("a"));

		ModelName bModelName = createName(bObj);
		TLObject locatedB = (TLObject) ModelResolver.locateModel(actionContext(), bModelName);
		TLObject a = (TLObject) locatedB.tValueByName("a");
		assertSame(locatedB, a.tValueByName("transientRef"));
	}

	/**
	 * The object created from a name inherits the values the described object inherits.
	 */
	public void testInheritedValue() {
		for (Name name : list((Name) createName(newC(null)), withoutOwnValue())) {
			TLObject located = (TLObject) ModelResolver.locateModel(actionContext(), name);
			for (String attribute : list("first", "last")) {
				assertNull(attribute, located.tValueByName(attribute + "Storage"));
				assertEquals("inherited", located.tValueByName(attribute));
			}
			assertTrue(matcher(name).matches(newC(null)));
			assertFalse(matcher(name).matches(newC("own")));
			assertFalse("The value is an explicit one.", matcher(name).matches(newC("inherited")));
		}
		assertNotNull(TransientTLObjectNaming.buildCompleteName(newC(null)));
	}

	/**
	 * The object created from a name has the explicit values of the described object.
	 */
	public void testExplicitValue() {
		Name name = (Name) createName(newC("own"));
		TLObject located = (TLObject) ModelResolver.locateModel(actionContext(), name);
		for (String attribute : list("first", "last")) {
			assertEquals("own", located.tValueByName(attribute + "Storage"));
			assertEquals("own", located.tValueByName(attribute));
		}
		assertTrue(matcher(name).matches(newC("own")));
		assertFalse(matcher(name).matches(newC(null)));
	}

	/** A name that gives the inherited value for the attributes with fallback. */
	private Name withoutOwnValue() {
		Name result = (Name) createName(newC(null));
		for (String attribute : list("first", "last")) {
			result.getAttributes().get(attribute)
				.setValue(result.getAttributes().get(attribute + "Fallback").getValue());
		}
		return result;
	}

	private TLObject newC(String explicitValue) {
		TLObject result = TransientModelFactory.createTransientObject((TLClass) module().getType("C"));
		for (String attribute : list("first", "last")) {
			result.tUpdateByName(attribute + "Fallback", "inherited");
			result.tUpdateByName(attribute, explicitValue);
		}
		return result;
	}

	private TLClass getAType() {
		return (TLClass) module().getType("A");
	}

	private TLClass getBType() {
		return (TLClass) module().getType("B");
	}

	private TLModule module() {
		String moduleName = "test.com.top_logic.element.layout.scripting.recorder.ref.TestTransientTLObjectNaming";
		return (TLModule) TLModelUtil.resolveModelPart(moduleName);
	}

	/**
	 * @return a cumulative {@link Test} for all Tests in {@link TestTransientTLObjectNaming}.
	 */
	public static Test suite() {
		Test test = new TestSuite(TestTransientTLObjectNaming.class);
		test = new ModelExtensionTestSetup(test, TestTransientTLObjectNaming.class);
		test = ServiceTestSetup.createSetup(test, ModelResolver.Module.INSTANCE);
		test = ServiceTestSetup.createSetup(test, ScriptingRecorder.Module.INSTANCE);
		return suite(test);
	}

}

