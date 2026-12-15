/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.NamePath.PathStep;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.Step;
import com.top_logic.basic.config.misc.PropertyValue;
import com.top_logic.basic.reflect.TypeIndex;

/**
 * Test of {@link NamePath#resolve(ConfigurationItem)}, in particular of steps with an explicit
 * {@link Step#type() type}.
 */
@SuppressWarnings("javadoc")
public class TestNamePath extends TestCase {

	public interface Holder extends ConfigurationItem {

		String PART = "part";

		@Name(PART)
		Part getPart();

		void setPart(Part value);

		/**
		 * Carries the typed path resolved in {@link TestNamePath#testRefWithTypedStep()}.
		 */
		@Name("annotated")
		@Ref(steps = { @Step(PART), @Step(value = TypedPart.VALUE, type = TypedPart.class) })
		String getAnnotated();

	}

	public interface Part extends ConfigurationItem {
		// Base type of the parts.
	}

	public interface TypedPart extends Part {

		String VALUE = "value";

		String INNER = "inner";

		@Name(VALUE)
		String getValue();

		void setValue(String value);

		@Name(INNER)
		TypedPart getInner();

		void setInner(TypedPart value);

	}

	public interface OtherPart extends Part {
		// A part not declaring the properties of TypedPart.
	}

	public void testUntypedPath() {
		Holder holder = holder(typedPart("a"));

		PropertyValue value = path(step(Holder.PART), step(TypedPart.VALUE)).resolve(holder);

		assertEquals("a", value.get());
	}

	public void testTypedLastStepOnMatchingItem() {
		Holder holder = holder(typedPart("a"));

		PropertyValue value = path(step(Holder.PART), typedStep(TypedPart.VALUE)).resolve(holder);

		assertSame(holder.getPart(), value.getItem());
		assertEquals("a", value.get());
	}

	public void testTypedLastStepOnOtherItem() {
		Holder holder = holder(TypedConfiguration.newConfigItem(OtherPart.class));

		assertNull(path(step(Holder.PART), typedStep(TypedPart.VALUE)).resolve(holder));
	}

	public void testTypedFirstStepOnOtherItem() {
		Holder holder = holder(typedPart("a"));

		assertNull(path(typedStep(TypedPart.VALUE)).resolve(holder));
	}

	public void testTypedIntermediateStepOnMatchingItem() {
		TypedPart part = typedPart("a");
		part.setInner(typedPart("b"));
		Holder holder = holder(part);

		PropertyValue value =
			path(step(Holder.PART), typedStep(TypedPart.INNER), step(TypedPart.VALUE)).resolve(holder);

		assertEquals("b", value.get());
	}

	public void testTypedIntermediateStepOnOtherItem() {
		Holder holder = holder(TypedConfiguration.newConfigItem(OtherPart.class));

		assertNull(path(step(Holder.PART), typedStep(TypedPart.INNER), step(TypedPart.VALUE)).resolve(holder));
	}

	public void testRefWithTypedStep() {
		Ref ref = TypedConfiguration.getConfigurationDescriptor(Holder.class).getProperty("annotated")
			.getAnnotation(Ref.class);

		assertEquals("a", NamePath.resolve(ref, holder(typedPart("a"))).get());
		assertNull(NamePath.resolve(ref, holder(TypedConfiguration.newConfigItem(OtherPart.class))));
	}

	private static Holder holder(Part part) {
		Holder holder = TypedConfiguration.newConfigItem(Holder.class);
		holder.setPart(part);
		return holder;
	}

	private static TypedPart typedPart(String value) {
		TypedPart part = TypedConfiguration.newConfigItem(TypedPart.class);
		part.setValue(value);
		return part;
	}

	private static NamePath path(PathStep... steps) {
		return new NamePath(steps);
	}

	private static PathStep step(String name) {
		return new PathStep(null, name);
	}

	private static PathStep typedStep(String name) {
		return new PathStep(TypedPart.class, name);
	}

	/**
	 * A cumulative {@link Test} for all tests in {@link TestNamePath}, run with the
	 * {@link TypeIndex} the configuration descriptors require.
	 */
	public static Test suite() {
		return ServiceTestSetup.createSetup(TestNamePath.class, TypeIndex.Module.INSTANCE);
	}

}
