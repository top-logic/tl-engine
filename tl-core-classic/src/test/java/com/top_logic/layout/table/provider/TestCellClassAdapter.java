/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.table.provider;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.layout.table.CellClassProvider;
import com.top_logic.layout.table.TableRenderer.Cell;
import com.top_logic.layout.tree.model.DefaultMutableTLTreeModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ui.ContextCssClassProvider;
import com.top_logic.model.annotate.ui.CssClassProvider;
import com.top_logic.model.util.TypePartContext;

/**
 * Test case for {@link CellClassAdapter}.
 */
@SuppressWarnings("javadoc")
public class TestCellClassAdapter extends TestCase {

	private static final String CSS_CLASS = "tl-warning";

	private static final String VALUE = "value";

	private TLObject _object;

	private TLStructuredTypePart _attribute;

	private List<List<Object>> _calls;

	private CellClassProvider _adapter;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_object = stub(TLObject.class);
		_attribute = stub(TLStructuredTypePart.class);
		_calls = new ArrayList<>();
		CssClassProvider provider = (model, attribute, value) -> {
			_calls.add(Arrays.asList(model, attribute, value));
			return CSS_CLASS;
		};
		_adapter = CellClassAdapter.wrap(new TypePartContext(_attribute), provider);
	}

	@Override
	protected void tearDown() throws Exception {
		_object = null;
		_attribute = null;
		_calls = null;
		_adapter = null;
		super.tearDown();
	}

	/**
	 * The row object of a plain table is the object itself.
	 */
	public void testObjectRow() {
		assertEquals(CSS_CLASS, _adapter.getCellClass(cell(_object)));
		assertEquals(List.of(Arrays.asList(_object, _attribute, VALUE)), _calls);
	}

	/**
	 * The row object of a tree table is a node, whose business object is passed to the
	 * {@link CssClassProvider}.
	 */
	public void testTreeNodeRow() {
		Object node = new DefaultMutableTLTreeModel(_object).getRoot();

		assertEquals(CSS_CLASS, _adapter.getCellClass(cell(node)));
		assertEquals(List.of(Arrays.asList(_object, _attribute, VALUE)), _calls);
	}

	/**
	 * A row that displays no {@link TLObject} gets no CSS class.
	 */
	public void testNonObjectRow() {
		assertNull(_adapter.getCellClass(cell("no object")));
		assertNull(_adapter.getCellClass(cell(new DefaultMutableTLTreeModel("no object").getRoot())));
		assertNull(_adapter.getCellClass(cell(null)));
		assertTrue("The provider is not asked.", _calls.isEmpty());
	}

	/**
	 * A provider that is a {@link CellClassProvider} itself is used directly.
	 */
	public void testCellClassProviderIsNotWrapped() {
		class Both implements CssClassProvider, CellClassProvider {
			@Override
			public String getCssClass(TLObject model, TLStructuredTypePart attribute, Object value) {
				return CSS_CLASS;
			}

			@Override
			public String getCellClass(Cell cell) {
				return CSS_CLASS;
			}
		}
		Both provider = new Both();
		assertSame(provider, CellClassAdapter.wrap(new TypePartContext(_attribute), provider));
	}

	/**
	 * A {@link ContextCssClassProvider} gets the value and the business object of any row.
	 */
	public void testContextProvider() {
		class Both implements CssClassProvider, ContextCssClassProvider {
			@Override
			public String getCssClass(TLObject model, TLStructuredTypePart attribute, Object value) {
				throw new AssertionError("Not called for a table cell.");
			}

			@Override
			public String getCssClass(Object value, Object row, Object contextModel) {
				_calls.add(Arrays.asList(value, row, contextModel));
				return CSS_CLASS;
			}
		}
		CellClassProvider adapter = CellClassAdapter.wrap(new TypePartContext(_attribute), new Both());
		assertEquals(CSS_CLASS, adapter.getCellClass(cell(new DefaultMutableTLTreeModel("no object").getRoot())));
		assertEquals(List.of(Arrays.asList(VALUE, "no object", null)), _calls);
	}

	private static Cell cell(Object rowObject) {
		return (Cell) Proxy.newProxyInstance(Cell.class.getClassLoader(), new Class<?>[] { Cell.class },
			(proxy, method, args) -> switch (method.getName()) {
				case "getRowObject" -> rowObject;
				case "getValue" -> VALUE;
				default -> throw new UnsupportedOperationException(method.getName());
			});
	}

	/**
	 * Creates an object of the given interface that only has an identity.
	 */
	private static <T> T stub(Class<T> type) {
		Object result = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
			(proxy, method, args) -> switch (method.getName()) {
				case "equals" -> proxy == args[0];
				case "hashCode" -> System.identityHashCode(proxy);
				case "toString" -> type.getSimpleName();
				default -> throw new UnsupportedOperationException(method.getName());
			});
		return type.cast(result);
	}

}
