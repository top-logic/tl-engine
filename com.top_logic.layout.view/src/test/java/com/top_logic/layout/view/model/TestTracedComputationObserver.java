/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import junit.framework.Test;

import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.knowledge.service.db2.AbstractDBKnowledgeBaseTest;
import test.com.top_logic.knowledge.service.db2.KnowledgeBaseTestScenarioConstants;
import test.com.top_logic.knowledge.wrap.SimpleWrapperFactoryTestScenario.BObj;
import test.com.top_logic.layout.view.model.CommittedModelChanges;

import com.top_logic.knowledge.service.Transaction;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.listen.ModelChangeEvent;
import com.top_logic.model.util.TLModelUtil;

/**
 * Tests for {@link TracedComputationObserver}.
 *
 * <p>
 * The observed objects are stored in the {@link com.top_logic.knowledge.service.KnowledgeBase} of
 * the test scenario; their changes are committed and delivered as {@link ModelChangeEvent}s by a
 * {@link GlobalModelEventForwarder}, as the scope of a browser window delivers them. The
 * computations read the attributes through {@link com.top_logic.model.TLObject#tValue(TLStructuredTypePart)}
 * with the parts of a test model, which is what the {@link com.top_logic.model.form.TracingScope}
 * records.
 * </p>
 */
public class TestTracedComputationObserver extends AbstractDBKnowledgeBaseTest {

	private GlobalModelEventForwarder _scope;

	/** The attribute {@link BObj#getA1()} of the test model. */
	private TLStructuredTypePart _a1;

	/** The results the observer handed to its callback, in order. */
	private List<Object> _results;

	/** The number of runs of the observed computation. */
	private int _computations;

	private AssertNoErrorLogListener _errors;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		TLModelImpl model = new TLModelImpl();
		TLModule module = TLModelUtil.addModule(model, "test." + getClass().getSimpleName());
		TLPrimitive text = TLModelUtil.addDatatype(module, module, "Text", Kind.STRING);
		TLClass type = TLModelUtil.addClass(module, "B");
		_a1 = TLModelUtil.addProperty(type, KnowledgeBaseTestScenarioConstants.A1_NAME, text);

		_scope = CommittedModelChanges.modelScope();
		_results = new ArrayList<>();
		_computations = 0;
		_errors = new AssertNoErrorLogListener(false);
	}

	@Override
	protected void tearDown() throws Exception {
		_errors.deactivate();
		_errors = null;
		_results = null;
		_scope = null;
		_a1 = null;

		super.tearDown();
	}

	/**
	 * Tests that committing a new value of an attribute the computation read runs it again and
	 * hands the new result to the callback.
	 */
	public void testChangeOfReadAttributeRecomputes() throws Exception {
		BObj b1 = create("b1");
		TracedComputationObserver<Object> observer = observer(readA1(b1));
		observer.attach(_scope);
		assertEquals("Attaching runs the computation.", List.of("b1"), _results);

		setA1(b1, "b1 updated");

		assertEquals(2, _computations);
		assertEquals(List.of("b1", "b1 updated"), _results);
		assertEquals("b1 updated", observer.getResult());
		_errors.assertNoErrorLogged("Delivering a change must not fail the observer.");
	}

	/**
	 * Tests that a change of an object read before its creation is delivered runs the computation,
	 * although only the creation is reported; the delivery of the creation alone runs nothing.
	 */
	public void testChangeOfJustCreatedObject() throws Exception {
		BObj unchanged = createUndelivered("unchanged");
		TracedComputationObserver<Object> observer = observer(readA1(unchanged));
		observer.attach(_scope);
		_scope.synthesizeModelEvents();
		assertEquals("Nothing changed since the object was read.", List.of("unchanged"), _results);

		BObj b1 = createUndelivered("b1");
		observer.setComputation(counted(readA1(b1)));
		setA1(b1, "b1 updated");
		assertEquals(List.of("unchanged", "b1", "b1 updated"), _results);
	}

	/**
	 * Tests that committing an attribute the computation did not read, of an object it read, runs
	 * nothing.
	 */
	public void testChangeOfUnreadAttributeIsIgnored() throws Exception {
		BObj b1 = create("b1");
		TracedComputationObserver<Object> observer = observer(readA1(b1));
		observer.attach(_scope);

		setA2(b1, "other");

		assertEquals("The object read is observed.", 1, removeRegistration(observer, b1));
		assertEquals("A change of an attribute not read runs no computation.", 1, _computations);
		assertEquals(List.of("b1"), _results);
	}

	/**
	 * Tests that committing a change of an object the computation did not read runs nothing.
	 */
	public void testChangeOfForeignObjectIsIgnored() throws Exception {
		BObj b1 = create("b1");
		BObj other = create("other");
		TracedComputationObserver<Object> observer = observer(readA1(b1));
		observer.attach(_scope);

		setA1(other, "other updated");

		assertEquals("A change of an object not read runs no computation.", 1, _computations);
		assertEquals(List.of("b1"), _results);
	}

	/**
	 * Tests that deleting an object the computation read runs it again.
	 */
	public void testDeletionOfReadObjectRecomputes() throws Exception {
		BObj b1 = create("b1");
		BObj b2 = create("b2");
		TracedComputationObserver<Object> observer =
			observer(() -> b1.tValid() ? b1.tValue(_a1) + "/" + b2.tValue(_a1) : "deleted");
		observer.attach(_scope);

		delete(b1);

		assertEquals(2, _computations);
		assertEquals(List.of("b1/b2", "deleted"), _results);
	}

	/**
	 * Tests that a branch of the computation reading other objects points the observation at them:
	 * the objects read before do not run the computation any more.
	 */
	public void testObservationFollowsTheReads() throws Exception {
		BObj b1 = create("b1");
		BObj b2 = create("b2");
		BObj selector = create("first");
		TracedComputationObserver<Object> observer =
			observer(() -> "first".equals(selector.tValue(_a1)) ? b1.tValue(_a1) : b2.tValue(_a1));
		observer.attach(_scope);

		setA1(selector, "second");
		assertEquals(List.of("b1", "b2"), _results);

		setA1(b1, "b1 updated");
		assertEquals("The object no longer read runs nothing.", 2, _computations);

		setA1(b2, "b2 updated");
		assertEquals("The object read now is observed.", List.of("b1", "b2", "b2 updated"), _results);
	}

	/**
	 * Tests that exchanging the computation runs the new one and observes only what it reads.
	 */
	public void testExchangedComputation() throws Exception {
		BObj b1 = create("b1");
		BObj b2 = create("b2");
		TracedComputationObserver<Object> observer = observer(readA1(b1));
		observer.attach(_scope);

		observer.setComputation(counted(readA1(b2)));
		assertEquals("Exchanging the computation runs it.", List.of("b1", "b2"), _results);

		setA1(b1, "b1 updated");
		assertEquals("The object of the former computation runs nothing.", 2, _computations);

		setA1(b2, "b2 updated");
		assertEquals(List.of("b1", "b2", "b2 updated"), _results);
	}

	/**
	 * Tests that a detached observer registers no listener and runs nothing, and that attaching
	 * catches up with a change made in the meantime.
	 */
	public void testDetachedObserverCatchesUpOnAttach() throws Exception {
		BObj b1 = create("b1");
		TracedComputationObserver<Object> observer = observer(readA1(b1));
		observer.attach(_scope);
		observer.detach();

		setA1(b1, "b1 updated");
		assertEquals("A detached observer registers no listener.", 0, removeRegistration(observer, b1));
		assertEquals("A detached observer runs nothing.", 1, _computations);

		observer.attach(_scope);

		assertEquals("Attaching catches up with the change.", List.of("b1", "b1 updated"), _results);

		setA1(b1, "b1 again");
		assertEquals("After attaching, the object is observed again.", "b1 again", observer.getResult());
	}

	/**
	 * Tests that an observer attached without a scope - a display built outside a browser window -
	 * computes once and fails nothing.
	 */
	public void testAttachWithoutScope() throws Exception {
		BObj b1 = create("b1");
		TracedComputationObserver<Object> observer = observer(readA1(b1));
		observer.attach(null);

		setA1(b1, "b1 updated");

		assertEquals(List.of("b1"), _results);
		observer.detach();
		_errors.assertNoErrorLogged("An observer without a scope must not fail.");
	}

	/**
	 * The number of listeners of the given observer registered for the given object, found by
	 * removing them (which the test does not need afterwards).
	 */
	@SuppressWarnings("deprecation")
	private int removeRegistration(TracedComputationObserver<?> observer, BObj object) {
		return _scope.removeModelListener(object, observer) ? 1 : 0;
	}

	private TracedComputationObserver<Object> observer(Supplier<Object> computation) {
		return new TracedComputationObserver<>(counted(computation), _results::add);
	}

	private Supplier<Object> counted(Supplier<Object> computation) {
		return () -> {
			_computations++;
			return computation.get();
		};
	}

	private Supplier<Object> readA1(BObj object) {
		return () -> object.tValue(_a1);
	}

	private BObj create(String name) throws Exception {
		BObj result = createUndelivered(name);
		_scope.synthesizeModelEvents();
		return result;
	}

	private BObj createUndelivered(String name) throws Exception {
		try (Transaction tx = begin()) {
			BObj result = BObj.newBObj(name);
			tx.commit();
			return result;
		}
	}

	private void setA1(BObj object, String value) throws Exception {
		try (Transaction tx = begin()) {
			object.setA1(value);
			tx.commit();
		}
		_scope.synthesizeModelEvents();
	}

	private void setA2(BObj object, String value) throws Exception {
		try (Transaction tx = begin()) {
			object.setA2(value);
			tx.commit();
		}
		_scope.synthesizeModelEvents();
	}

	private void delete(BObj object) throws Exception {
		try (Transaction tx = begin()) {
			object.tDelete();
			tx.commit();
		}
		_scope.synthesizeModelEvents();
	}

	/**
	 * Suite of tests.
	 */
	public static Test suite() {
		return suiteDefaultDB(TestTracedComputationObserver.class);
	}

}
