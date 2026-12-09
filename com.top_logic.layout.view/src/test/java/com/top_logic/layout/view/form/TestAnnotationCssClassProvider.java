/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import static com.top_logic.layout.view.form.CssClassFixture.*;

import java.util.function.BiFunction;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.view.form.IdentifiedObject;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.AnnotationLookup;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.annotate.ui.TLCssClass;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.model.ModelService;

/**
 * Tests {@link AnnotationCssClassProvider}: the CSS class a {@link TLCssClass} annotation gives the
 * displays of an attribute.
 */
@SuppressWarnings("javadoc")
public class TestAnnotationCssClassProvider extends BasicTestCase {

	private CssClassFixture _fixture;

	private IdentifiedObject _small;

	private IdentifiedObject _large;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_fixture = new CssClassFixture();
		_small = _fixture.newOrder(LIMIT);
		_large = _fixture.newOrder(LIMIT + 1);
	}

	@Override
	protected void tearDown() throws Exception {
		_fixture = null;
		_small = null;
		_large = null;
		super.tearDown();
	}

	/** A static class alone is the class of every display, whatever the value. */
	public void testStaticClass() {
		BiFunction<Object, Object, String> cssClass = function(FIXED);

		assertEquals(MARKED, cssClass.apply(_small, LIMIT));
		assertEquals(MARKED, cssClass.apply(_large, LIMIT + 1));
		assertEquals(MARKED, cssClass.apply(null, null));
	}

	/**
	 * A computed class alone follows the value, and its algorithm is handed the object, the
	 * attribute and the value.
	 */
	public void testComputedClass() {
		BiFunction<Object, Object, String> cssClass = function(DYNAMIC);

		assertEquals(HIGH, cssClass.apply(_large, LIMIT + 1));
		assertSame(_large, Threshold.lastModel);
		assertSame(_fixture.part(DYNAMIC), Threshold.lastAttribute);

		assertNull("A value the algorithm computes no class for has none.", cssClass.apply(_small, LIMIT));
		assertSame(_small, Threshold.lastModel);

		assertEquals("The class is computed for the given value, not for the one the object holds.", HIGH,
			cssClass.apply(_small, LIMIT + 1));
	}

	/** Where no object is known to hold the value, the algorithm is handed none. */
	public void testComputedClassWithoutObject() {
		BiFunction<Object, Object, String> cssClass = function(DYNAMIC);

		assertEquals(HIGH, cssClass.apply("no object", LIMIT + 1));
		assertNull(Threshold.lastModel);
		assertEquals(HIGH, cssClass.apply(null, LIMIT + 1));
		assertNull(Threshold.lastModel);
	}

	/** The static and the computed class apply next to each other. */
	public void testStaticAndComputedClass() {
		BiFunction<Object, Object, String> cssClass = function(BOTH);

		assertEquals(MARKED + " " + HIGH, cssClass.apply(_large, LIMIT + 1));
		assertEquals("Without a computed class, the static one stays.", MARKED, cssClass.apply(_small, LIMIT));
	}

	/** An annotation of the value type applies to an attribute without one of its own. */
	public void testAnnotationOfValueType() {
		assertNull(_fixture.part(TYPED).getAnnotationLocal(TLCssClass.class));

		assertEquals(RATED, function(TYPED).apply(_small, LIMIT));
	}

	/** Without an annotation, and with an annotation stating no class, there is no function. */
	public void testNoClass() {
		assertNull(function(PLAIN));
		assertNull(function(EMPTY));
	}

	/** Replacing the default classes changes nothing: there are none to replace. */
	public void testOverride() {
		assertTrue(_fixture.part(OVERRIDING).getAnnotation(TLCssClass.class).getOverride());
		BiFunction<Object, Object, String> cssClass = function(OVERRIDING);

		assertEquals(MARKED + " " + HIGH, cssClass.apply(_large, LIMIT + 1));
		assertEquals(MARKED, cssClass.apply(_small, LIMIT));
	}

	/** The annotations of a display take the place of the ones of the attribute. */
	public void testAnnotationsOfDisplay() throws Exception {
		TLCssClass own = cssClass("<css-class value='own'/>");
		TLStructuredTypePart part = _fixture.part(BOTH);

		BiFunction<Object, Object, String> cssClass =
			AnnotationCssClassProvider.forAttribute(new SingleAnnotation(own), part);

		assertEquals("own", cssClass.apply(_large, LIMIT + 1));
	}

	/** A class computed by a script: nothing is no class, a list all of its members. */
	public void testScriptedClass() throws Exception {
		TLCssClass scripted = cssClass("<css-class value='" + MARKED + "'>"
			+ "<cell-class-by-expression>"
			+ "<css-classes>value -> row -> $value == null ? null : ($value > " + LIMIT
			+ " ? ['over', $row == null ? 'unowned' : 'owned'] : '')</css-classes>"
			+ "</cell-class-by-expression></css-class>");

		BiFunction<Object, Object, String> cssClass =
			AnnotationCssClassProvider.forAttribute(new SingleAnnotation(scripted), _fixture.part(PLAIN));

		assertEquals(MARKED + " over owned", cssClass.apply(_large, LIMIT + 1));
		assertEquals(MARKED + " over unowned", cssClass.apply(null, LIMIT + 1));
		assertEquals("An empty result is no class.", MARKED, cssClass.apply(_small, LIMIT));
		assertEquals(MARKED, cssClass.apply(_small, null));
	}

	/** Joined functions answer the classes of both, and a missing function is left out. */
	public void testJoin() {
		BiFunction<Object, Object, String> first = (object, value) -> "a".equals(value) ? "first" : "";
		BiFunction<Object, Object, String> second = (object, value) -> "none".equals(value) ? null : "second";

		assertNull(AnnotationCssClassProvider.join(null, null));
		assertSame(first, AnnotationCssClassProvider.join(first, null));
		assertSame(second, AnnotationCssClassProvider.join(null, second));

		BiFunction<Object, Object, String> joined = AnnotationCssClassProvider.join(first, second);
		assertEquals("first second", joined.apply(null, "a"));
		assertEquals("An empty class counts as none.", "second", joined.apply(null, "b"));
		assertNull(joined.apply(null, "none"));
	}

	private BiFunction<Object, Object, String> function(String attribute) {
		return AnnotationCssClassProvider.forAttribute(_fixture.part(attribute));
	}

	/**
	 * Annotations consisting of a single {@link TLCssClass}.
	 */
	private record SingleAnnotation(TLCssClass cssClass) implements AnnotationLookup {

		@Override
		public <T extends TLAnnotation> T getAnnotation(Class<T> annotationType) {
			return annotationType.isInstance(cssClass) ? annotationType.cast(cssClass) : null;
		}

	}

	/**
	 * The suite of tests.
	 *
	 * @implNote The scripted class is compiled and evaluated against the application model and the
	 *           knowledge base.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestAnnotationCssClassProvider.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE));
	}

}
