/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.meta.form.overlay;

import junit.framework.Test;

import test.com.top_logic.element.model.typed.AbstractTypedObjectTest;
import test.com.top_logic.element.model.typed.Named;
import test.com.top_logic.element.model.typed.Node;

import com.top_logic.element.meta.AttributeUpdateContainer;
import com.top_logic.element.meta.form.AttributeFormContext;
import com.top_logic.element.meta.form.overlay.ObjectConstructor;
import com.top_logic.element.meta.form.overlay.ObjectCreation;
import com.top_logic.element.meta.form.overlay.ObjectEditing;
import com.top_logic.element.meta.form.overlay.TLFormObject;
import com.top_logic.element.structured.StructuredElement;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.layout.ResPrefix;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLNamed;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TypedObjectClasses;

/**
 * Test for the form buffers {@link ObjectEditing} and {@link ObjectCreation} of an
 * {@link AttributeUpdateContainer} implementing the generated Java interfaces of their type, see
 * {@link TypedObjectClasses}.
 */
@SuppressWarnings("javadoc")
public class TestTypedFormObjectOverlay extends AbstractTypedObjectTest {

	private AttributeFormContext _form;

	/**
	 * Creates persistent objects with the factory of the test.
	 */
	private final ObjectConstructor _constructor = new ObjectConstructor() {
		@Override
		public TLObject newInstance(TLFormObject overlay) {
			return getFactory().createObject((TLClass) overlay.tType(), overlay.tContainer());
		}

		@Override
		public boolean isTransient(TLFormObject overlay) {
			return false;
		}
	};

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_form = new AttributeFormContext(ResPrefix.forTest(MODULE));
	}

	@Override
	protected void tearDown() throws Exception {
		_form = null;
		super.tearDown();
	}

	private TLObject persistent(String typeName, String name) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject result = newPersistent(typeName);
			result.tUpdateByName(TLNamed.NAME_ATTRIBUTE, name);
			tx.commit();
			return result;
		}
	}

	private TLFormObject create(String typeName) {
		return _form.createObject(type(MODULE + ":" + typeName), null, null, _constructor);
	}

	private TLObject allocate(TLFormObject creation) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			((ObjectCreation) creation).create();
			tx.commit();
		}
		TLObject created = creation.getEditedObject();
		assertNotNull(created);
		return created;
	}

	/**
	 * The buffer of a persistent object implements the Java interface of its type. Its typed
	 * accessors read and write the buffered value, the persistent object is not changed.
	 */
	public void testEditing() {
		TLObject object = persistent("NamedItem", "p1");
		TLFormObject overlay = _form.editObject(object);

		assertTrue(overlay instanceof ObjectEditing);
		assertTrue(overlay instanceof Named);
		Named named = (Named) overlay;
		assertEquals("p1", named.getName());

		overlay.tUpdateByName(Named.NAME_ATTR, "p2");
		assertEquals("p2", named.getName());
		assertEquals("p1", object.tValueByName(Named.NAME_ATTR));

		named.setName("p3");
		assertEquals("p3", overlay.tValueByName(Named.NAME_ATTR));
		assertEquals("p1", object.tValueByName(Named.NAME_ATTR));

		assertSame(overlay, _form.editObject(object));
		assertEquals(object.tId(), overlay.tId());
		assertSame(object.tHandle(), overlay.tHandle());
	}

	/**
	 * The buffer of a new object implements the Java interface of its type. It has no handle
	 * before the object is allocated, and the handle of the allocated object afterwards.
	 */
	public void testCreation() {
		TLFormObject overlay = create("NamedItem");

		assertTrue(overlay instanceof ObjectCreation);
		assertTrue(overlay instanceof Named);
		Named named = (Named) overlay;

		named.setName("c1");
		assertEquals("c1", overlay.tValueByName(Named.NAME_ATTR));
		assertEquals("c1", named.getName());

		assertTrue(overlay.tTransient());
		try {
			overlay.tHandle();
			fail("A new object has no handle before it is allocated.");
		} catch (UnsupportedOperationException ex) {
			// Expected.
		}

		TLObject created = allocate(overlay);
		assertSame(created.tHandle(), overlay.tHandle());
		assertEquals(created.tId(), overlay.tId());
	}

	/**
	 * The buffer of a persistent object of a type below <code>tl.element:StructuredElement</code>
	 * implements {@link StructuredElement}: The name and {@link TLObject#tValueByName(String)},
	 * {@link TLObject#tUpdateByName(String, Object)} access the buffer, the handle is the one of the
	 * persistent object.
	 */
	public void testStructuredElementEditing() {
		TLObject object = persistent("Node", "n1");
		TLFormObject overlay = _form.editObject(object);

		assertTrue(overlay instanceof ObjectEditing);
		assertTrue(overlay instanceof Node);
		assertTrue(overlay instanceof StructuredElement);
		Node node = (Node) overlay;

		assertEquals("n1", node.getName());
		node.tUpdateByName(TLNamed.NAME_ATTRIBUTE, "n2");
		assertEquals("n2", node.getName());
		assertEquals("n2", node.tValueByName(TLNamed.NAME_ATTRIBUTE));
		assertEquals("n2", overlay.tValueByName(TLNamed.NAME_ATTRIBUTE));
		assertEquals("n1", object.tValueByName(TLNamed.NAME_ATTRIBUTE));

		node.setLabel("l1");
		assertEquals("l1", overlay.tValueByName(Node.LABEL_ATTR));
		assertNull(object.tValueByName(Node.LABEL_ATTR));

		assertSame(object.tHandle(), node.tHandle());
	}

	/**
	 * The buffer of a new object of a type below <code>tl.element:StructuredElement</code> has
	 * no handle before it is allocated; afterwards the handle of the allocated object.
	 */
	public void testStructuredElementCreation() {
		TLFormObject overlay = create("Node");

		assertTrue(overlay instanceof ObjectCreation);
		assertTrue(overlay instanceof Node);
		Node node = (Node) overlay;

		node.tUpdateByName(TLNamed.NAME_ATTRIBUTE, "c1");
		assertEquals("c1", node.getName());
		assertEquals("c1", overlay.tValueByName(TLNamed.NAME_ATTRIBUTE));

		try {
			node.tHandle();
			fail("A new object has no handle before it is allocated.");
		} catch (UnsupportedOperationException ex) {
			// Expected.
		}

		TLObject created = allocate(overlay);

		assertSame(created.tHandle(), node.tHandle());
	}

	/**
	 * The life-cycle accessors (e.g. {@link TLObject#tCreator()}) of the buffer of a persistent
	 * object report the creation and modification of the persistent object.
	 */
	public void testLifecycleEditing() {
		TLObject object = persistent("Node", "n1");
		Wrapper persistent = (Wrapper) object;
		Wrapper node = (Wrapper) _form.editObject(object);

		assertNotNull(persistent.tCreationDate());
		assertEquals(persistent.tCreationDate(), node.tCreationDate());
		assertEquals(persistent.tCreator(), node.tCreator());
		assertEquals(persistent.tLastModificationDate(), node.tLastModificationDate());
		assertEquals(persistent.tLastModifier(), node.tLastModifier());
		assertEquals(persistent.tLastModificationTime(), node.tLastModificationTime());
	}

	/**
	 * The buffer of a new object that implements {@link Wrapper} has neither creator nor dates
	 * before the object is allocated; afterwards those of the allocated object.
	 */
	public void testLifecycleCreation() {
		TLFormObject overlay = create("Node");
		Wrapper node = (Wrapper) overlay;

		assertNull(node.tCreator());
		assertNull(node.tCreationDate());
		assertNull(node.tLastModifier());
		assertNull(node.tLastModificationDate());
		assertEquals(0L, node.tLastModificationTime());

		Wrapper created = (Wrapper) allocate(overlay);
		assertNotNull(created.tCreationDate());
		assertEquals(created.tCreationDate(), node.tCreationDate());
		assertEquals(created.tCreator(), node.tCreator());
		assertEquals(created.tLastModificationDate(), node.tLastModificationDate());
	}

	/**
	 * Test suite.
	 */
	public static Test suite() {
		return suite(TestTypedFormObjectOverlay.class);
	}

}
