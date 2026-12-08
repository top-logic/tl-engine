/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react.temperature;

import java.io.File;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.element.config.DefinitionReader;
import com.top_logic.element.config.ModelConfig;
import com.top_logic.element.config.ModuleConfig;
import com.top_logic.element.config.ObjectTypeConfig;
import com.top_logic.element.config.PartConfig;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;
import com.top_logic.model.config.TypeConfig;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the {@link TemperatureUnitAnnotation#getUnit() unit function} of the
 * {@link TemperatureUnitAnnotation}: reading it from the model file of the demo, running scripts,
 * writing them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestTemperatureUnitFunctions extends AbstractConfiguredFunctionTest {

	private static final String MODEL_FILE = "src/main/webapp/WEB-INF/model/demo.temperature.model.xml";

	private static final String MODULE = "demo.temperature";

	private static final String SENSOR_TYPE = "DemoSensor";

	/** The script of the annotations in the model file. */
	private static final String MODEL_SCRIPT = "s -> $s.container().get(`demo.temperature:DemoSite#temperatureUnit`)";

	/**
	 * {@link TemperatureUnitAnnotation.UnitComputation} configured by its class name.
	 */
	public static class NoUnit implements TemperatureUnitAnnotation.UnitComputation {
		@Override
		public TLClassifier unit(TLObject object) {
			return null;
		}
	}

	/**
	 * Class that does not implement {@link TemperatureUnitAnnotation.UnitComputation}.
	 */
	public static class NoComputation {
		// Not a computation.
	}

	/**
	 * The model file reads, and both temperature attributes of the sensor have the unit function
	 * of their site.
	 */
	public void testModelFile() throws Exception {
		ModelConfig model = DefinitionReader.readElementConfig(new File(MODEL_FILE));
		ObjectTypeConfig sensor = sensorType(model);
		int annotated = 0;
		for (PartConfig attribute : sensor.getAttributes()) {
			TemperatureUnitAnnotation annotation = attribute.getAnnotation(TemperatureUnitAnnotation.class);
			if (annotation == null) {
				continue;
			}
			annotated++;
			assertNotNull(instance(annotation.getUnit()));
			assertContainsScript(
				toXML(TemperatureUnitAnnotation.TAG_NAME, TemperatureUnitAnnotation.class, annotation), MODEL_SCRIPT);
		}
		assertEquals("Annotated temperature attributes of " + SENSOR_TYPE, 2, annotated);
	}

	public void testScript() throws ConfigurationException {
		TemperatureUnitAnnotation annotation = readAnnotation("s -> if($s == null, null, null)");
		assertNull(instance(annotation.getUnit()).unit(null));
	}

	/** A script answering a classifier of the unit enumeration of the demo model. */
	public void testClassifierResult() throws ConfigurationException {
		TemperatureUnitAnnotation annotation =
			readAnnotation("s -> `demo.temperature:TemperatureUnit#KELVIN`");
		TLClassifier unit = instance(annotation.getUnit()).unit(null);
		assertEquals(TemperatureUnit.KELVIN, TemperatureUnit.fromClassifier(unit));
	}

	public void testRoundTrip() throws Exception {
		TemperatureUnitAnnotation annotation = readAnnotation(MODEL_SCRIPT);
		String xml = toXML(TemperatureUnitAnnotation.TAG_NAME, TemperatureUnitAnnotation.class, annotation);
		assertContainsScript(xml, MODEL_SCRIPT);
		assertEquals(annotation, read(TemperatureUnitAnnotation.TAG_NAME, TemperatureUnitAnnotation.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		TemperatureUnitAnnotation annotation = readAnnotation(NoUnit.class.getName());
		assertNull(instance(annotation.getUnit()).unit(null));

		TemperatureUnitAnnotation copy = read(TemperatureUnitAnnotation.TAG_NAME, TemperatureUnitAnnotation.class,
			toXML(TemperatureUnitAnnotation.TAG_NAME, TemperatureUnitAnnotation.class, annotation));
		assertTrue(instance(copy.getUnit()) instanceof NoUnit);
	}

	public void testNonImplementingClass() {
		String className = NoComputation.class.getName();
		try {
			readAnnotation(className);
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readAnnotation("s -> -> 1");
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static TemperatureUnitAnnotation readAnnotation(String unit) throws ConfigurationException {
		return read(TemperatureUnitAnnotation.TAG_NAME, TemperatureUnitAnnotation.class,
			"<" + TemperatureUnitAnnotation.TAG_NAME + attribute(TemperatureUnitAnnotation.UNIT, unit) + "/>");
	}

	private static ObjectTypeConfig sensorType(ModelConfig model) {
		for (ModuleConfig module : model.getModules()) {
			if (MODULE.equals(module.getName())) {
				for (TypeConfig type : module.getTypes()) {
					if (SENSOR_TYPE.equals(type.getName())) {
						return (ObjectTypeConfig) type;
					}
				}
			}
		}
		throw new AssertionError("No type " + SENSOR_TYPE + " in " + MODEL_FILE);
	}

	/**
	 * The {@link Test} suite of this test case.
	 *
	 * <p>
	 * The functions do not depend on the database, so the default one is enough; the inherited
	 * suite would repeat the test for every configured database.
	 * </p>
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestTemperatureUnitFunctions.class, getModules()));
	}

}
