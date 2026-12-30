/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.meta;

import static test.com.top_logic.element.meta.TestChangeHandlers.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.element.meta.TestChangeHandlers.Call;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.element.meta.AttributeWithFallbackStorage;
import com.top_logic.element.meta.kbbased.storage.ReverseStorage;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLChangeHandlers;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of {@link TLChangeHandlers} annotated to attributes with
 * {@link AttributeWithFallbackStorage} and to the inverse references of such attributes.
 */
@SuppressWarnings("javadoc")
public class TestFallbackChangeHandlers extends TestWithModelExtension {

	private static final String MODULE = TestFallbackChangeHandlers.class.getName();

	private static final String HOLDER = "Holder";

	/**
	 * Type that inherits {@link #NUMBER} from the same type as {@link #HOLDER}, but stores its
	 * explicit value elsewhere.
	 */
	private static final String OTHER_HOLDER = "OtherHolder";

	private static final String TARGET = "Target";

	private static final String STORAGE_SUFFIX = "Storage";

	private static final String FALLBACK_SUFFIX = "Fallback";

	private static final String TEXT = "text";

	/** Attribute whose fallback attribute is {@link #TEXT}. */
	private static final String CHAIN = "chain";

	/** Attribute whose fallback attribute has this attribute as fallback. */
	private static final String CYCLE = "cycleA";

	private static final String CYCLE_STORAGE = "cycleStorage";

	/** Attribute whose storage attribute is never empty. */
	private static final String FILLED = "filled";

	private static final String NUMBER = "number";

	private static final String REF = "ref";

	/** Inverse reference of {@link #REF}. */
	private static final String REF_HOLDERS = "refHolders";

	/** Reference whose fallback attribute is {@link #LOOP_INVERSE}. */
	private static final String LOOP = "loop";

	/** Inverse reference of {@link #LOOP}. */
	private static final String LOOP_INVERSE = "loopInverse";

	private final List<TLObject> _created = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		CALLS.clear();
	}

	@Override
	protected void tearDown() throws Exception {
		delete(_created.toArray(TLObject[]::new));
		_created.clear();
		super.tearDown();
	}

	public void testExplicitValue() {
		TLObject holder = create(HOLDER);

		update(holder, TEXT, "a");
		assertCalls(new Call(holder, TEXT, null, "a"), new Call(holder, CHAIN, null, "a"));

		update(holder, TEXT + STORAGE_SUFFIX, "b");
		assertCalls(new Call(holder, TEXT, "a", "b"), new Call(holder, CHAIN, "a", "b"));
	}

	public void testInheritedValue() {
		TLObject holder = create(HOLDER);

		update(holder, TEXT + FALLBACK_SUFFIX, "a");
		assertCalls(new Call(holder, TEXT, null, "a"), new Call(holder, CHAIN, null, "a"));

		update(holder, TEXT + FALLBACK_SUFFIX, "b");
		assertCalls(new Call(holder, TEXT, "a", "b"), new Call(holder, CHAIN, "a", "b"));
	}

	/**
	 * A handler reacts to a change of the value in force: Neither a change of the fallback value
	 * hidden by an explicit value, nor an explicit value equal to the fallback value is a change.
	 */
	public void testHiddenFallbackValue() {
		TLObject holder = create(HOLDER);
		update(holder, TEXT + FALLBACK_SUFFIX, "a");
		CALLS.clear();

		update(holder, TEXT, "a");
		assertCalls();

		update(holder, TEXT + FALLBACK_SUFFIX, "b");
		assertCalls();

		update(holder, TEXT, null);
		assertCalls(new Call(holder, TEXT, "a", "b"), new Call(holder, CHAIN, "a", "b"));
	}

	/**
	 * A handler is called once for a change of the value in force, also if both the explicit and the
	 * fallback value change in the same transaction.
	 */
	public void testExplicitAndFallbackValueTogether() {
		TLObject holder = create(HOLDER);
		try (Transaction tx = beginTX()) {
			holder.tUpdateByName(TEXT + STORAGE_SUFFIX, "b");
			holder.tUpdateByName(TEXT + FALLBACK_SUFFIX, "a");
			tx.commit();
		}
		assertCalls(new Call(holder, TEXT, null, "b"), new Call(holder, CHAIN, null, "b"));
	}

	/**
	 * Same as {@link #testExplicitAndFallbackValueTogether()} for handlers called before the commit
	 * and once more by the commit.
	 */
	public void testExplicitAndFallbackValueTogetherBeforeCommit() {
		TLObject holder = create(HOLDER);
		try (Transaction tx = beginTX()) {
			holder.tUpdateByName(TEXT + STORAGE_SUFFIX, "b");
			holder.tUpdateByName(TEXT + FALLBACK_SUFFIX, "a");
			_kb.runModificationListeners();
			assertCalls(new Call(holder, TEXT, null, "b"), new Call(holder, CHAIN, null, "b"));

			holder.tUpdateByName(TEXT + STORAGE_SUFFIX, "d");
			holder.tUpdateByName(TEXT + FALLBACK_SUFFIX, "c");
			tx.commit();
		}
		assertCalls(new Call(holder, TEXT, "b", "d"), new Call(holder, CHAIN, "b", "d"));
	}

	public void testChain() {
		TLObject holder = create(HOLDER);
		update(holder, CHAIN, "own");
		assertCalls(new Call(holder, CHAIN, null, "own"));

		update(holder, TEXT, "a");
		assertCalls(new Call(holder, TEXT, null, "a"));
	}

	public void testFallbackNeverApplies() {
		TLObject holder = create(HOLDER);

		update(holder, FILLED + FALLBACK_SUFFIX, true);
		assertCalls();

		update(holder, FILLED, true);
		assertCalls(new Call(holder, FILLED, false, true));
	}

	/**
	 * A change is detected in the storage that the storage attribute has in the type of the changed
	 * object.
	 */
	public void testOverriddenStorageAttribute() {
		for (String type : List.of(HOLDER, OTHER_HOLDER)) {
			TLObject object = create(type);

			update(object, NUMBER, 1);
			assertCalls(new Call(object, NUMBER, null, 1));

			update(object, NUMBER, null);
			assertCalls(new Call(object, NUMBER, 1, null));

			update(object, NUMBER + FALLBACK_SUFFIX, 2);
			assertCalls(new Call(object, NUMBER, null, 2));
		}
	}

	public void testReferenceAndInverse() {
		TLObject holder = create(HOLDER);
		TLObject a = create(TARGET);
		TLObject b = create(TARGET);
		TLObject c = create(TARGET);
		assertTrue(part(TARGET, REF_HOLDERS).getStorageImplementation() instanceof ReverseStorage<?>);

		update(holder, REF + FALLBACK_SUFFIX, a);
		assertCalls(
			new Call(holder, REF, null, a),
			new Call(a, REF_HOLDERS, Set.of(), Set.of(holder)));

		update(holder, REF, b);
		assertCalls(
			new Call(holder, REF, a, b),
			new Call(a, REF_HOLDERS, Set.of(holder), Set.of()),
			new Call(b, REF_HOLDERS, Set.of(), Set.of(holder)));

		// The fallback value is hidden.
		update(holder, REF + FALLBACK_SUFFIX, c);
		assertCalls();

		update(holder, REF, null);
		assertCalls(
			new Call(holder, REF, b, c),
			new Call(b, REF_HOLDERS, Set.of(holder), Set.of()),
			new Call(c, REF_HOLDERS, Set.of(), Set.of(holder)));
	}

	/**
	 * Attributes using each other as fallback or inverse reference are observable, as long as their
	 * values are defined.
	 */
	public void testCycle() {
		TLObject a;
		TLObject b;
		try (Transaction tx = beginTX()) {
			a = newObject(HOLDER);
			b = newObject(HOLDER);
			a.tUpdateByName(CYCLE_STORAGE, "a");
			a.tUpdateByName(LOOP + STORAGE_SUFFIX, Set.of(a));
			b.tUpdateByName(LOOP + STORAGE_SUFFIX, Set.of(b));
			tx.commit();
		}
		assertCalls();

		update(a, CYCLE_STORAGE, "b");
		assertCalls(new Call(a, CYCLE, "a", "b"));

		update(a, LOOP, Set.of(a, b));
		assertCalls(
			new Call(a, LOOP, Set.of(a), Set.of(a, b)),
			new Call(b, LOOP_INVERSE, Set.of(b), Set.of(a, b)));
	}

	public void testDetectableChanges() {
		for (String name : List.of(TEXT, CHAIN, CYCLE, FILLED, NUMBER, REF, LOOP, LOOP_INVERSE,
			"computedNeverApplies")) {
			assertNull(name, problem(HOLDER, name));
		}
		assertNull(problem(TARGET, REF_HOLDERS));
	}

	/**
	 * Change handlers are rejected, if a value can come from an attribute whose changes are not
	 * detected.
	 */
	public void testUndetectableChanges() {
		assertNotNull(problem(HOLDER, "computed"));
		assertNotNull("The fallback is computed.", problem(HOLDER, "computedFallback"));
		assertNotNull("The explicit value is computed.", problem(HOLDER, "computedStorage"));
		assertNotNull("Inverse of a computed reference.", problem(TARGET, "computedHolders"));
		assertNotNull("Inverse of a reference with computed fallback.", problem(TARGET, "computedFallbackHolders"));
	}

	private static String problem(String typeName, String name) {
		return TypedConfiguration.newConfigItem(TLChangeHandlers.class).checkTarget(part(typeName, name));
	}

	private void update(TLObject object, String attribute, Object value) {
		try (Transaction tx = beginTX()) {
			object.tUpdateByName(attribute, value);
			tx.commit();
		}
	}

	private TLObject create(String typeName) {
		try (Transaction tx = beginTX()) {
			TLObject result = newObject(typeName);
			tx.commit();
			return result;
		}
	}

	private TLObject newObject(String typeName) {
		TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(typeName));
		_created.add(result);
		return result;
	}

	private static TLStructuredTypePart part(String typeName, String name) {
		return type(typeName).getPartOrFail(name);
	}

	private static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(MODULE + TLModelUtil.QUALIFIED_NAME_SEPARATOR + name);
	}

	public static Test suite() {
		return suite(new ModelExtensionTestSetup(TestFallbackChangeHandlers.class));
	}

}
